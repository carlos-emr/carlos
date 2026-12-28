/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import io.github.carlos_emr.CarlosProperties;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleAppointmentComposer.CellContext;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleAppointmentComposer.CellRights;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleDayDataLoader.ScheduleDayData;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.AppointmentEventDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.ColumnDayDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.LinkDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.ResourceDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.SelectionDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.ShiftEventDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.TemplateEventDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.WeekProviderDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleResourceResolver.ScheduleResource;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleTemplateComposer.Column;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds one Schedule Workspace range, the JSON the page draws (#7452).
 *
 * <p>The steps follow the legacy day sheet: the caller's settings and sites, the provider columns,
 * which of them have an available schedule (with {@code viewall=0} the day views leave out the
 * others, except the caller's own column), the appointments of the visible columns in one query,
 * which patients the caller may read, the patients' data in batches, and then each appointment,
 * template interval, header count and holiday. The month view, as the legacy month page, lists
 * each provider's working days instead of appointments.</p>
 *
 * <p>A patient the caller may not read (the appointment read policy, the patient's access rule or
 * {@code _demographic r} fails for that patient) is drawn as a restricted block: the slot reads as
 * taken without saying by whom. It still counts in the header, as on the legacy page. When that
 * booking is cancelled or a no-show, its time is free and nothing is drawn.</p>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleRangeComposer {

    /** The site selector's value for all clinics. */
    static final String ALL_SITES = "none";
    /** The program the legacy day sheet reads: CARLOS's schedule always passes {@code 0}. */
    private static final int PROGRAM = 0;
    /** The legacy month cell prints at most this many characters of a provider's name. */
    private static final int MONTH_NAME_LENGTH = 15;
    /** The rights a cell checks, read once per range. */
    private static final List<String> GENERAL_OBJECTS = List.of("_demographic", "_appointment", "_tickler",
            "_prevention", "_billing", "_appointment.doctorLink", "_masterLink", "_program");
    /** The patient-specific rules each drawn patient is checked against. */
    private static final List<String> PATIENT_OBJECTS = List.of("_demographic", "_appointment", "_eChart",
            "_tickler", "_prevention");

    private final ScheduleWorkspaceSettingsLoader settingsLoader;
    private final ScheduleResourceResolver resourceResolver;
    private final ScheduleShiftLoader shiftLoader;
    private final ScheduleTemplateComposer templateComposer;
    private final ScheduleReferenceLoader referenceLoader;
    private final ScheduleDayDataLoader dayDataLoader;
    private final ScheduleAppointmentComposer appointmentComposer;
    private final OscarAppointmentDao appointmentDao;
    private final SecurityInfoManager securityInfoManager;
    private final Clock clock;

    /**
     * @param settingsLoader      the login's settings
     * @param resourceResolver    the providers offered, by group, site and view
     * @param shiftLoader         the days they work, and the holidays
     * @param templateComposer    their templates, in the slots of each
     * @param referenceLoader     the names of the appointment reasons
     * @param dayDataLoader       what is read about the patients of the range, together
     * @param appointmentComposer one appointment's cell
     * @param appointmentDao      the appointments of the range
     * @param securityInfoManager the login's rights
     */
    @Autowired
    public ScheduleRangeComposer(ScheduleWorkspaceSettingsLoader settingsLoader,
                                 ScheduleResourceResolver resourceResolver, ScheduleShiftLoader shiftLoader,
                                 ScheduleTemplateComposer templateComposer, ScheduleReferenceLoader referenceLoader,
                                 ScheduleDayDataLoader dayDataLoader, ScheduleAppointmentComposer appointmentComposer,
                                 OscarAppointmentDao appointmentDao, SecurityInfoManager securityInfoManager) {
        this(settingsLoader, resourceResolver, shiftLoader, templateComposer, referenceLoader, dayDataLoader,
                appointmentComposer, appointmentDao, securityInfoManager, Clock.systemDefaultZone());
    }

    ScheduleRangeComposer(ScheduleWorkspaceSettingsLoader settingsLoader, ScheduleResourceResolver resourceResolver,
                          ScheduleShiftLoader shiftLoader, ScheduleTemplateComposer templateComposer,
                          ScheduleReferenceLoader referenceLoader, ScheduleDayDataLoader dayDataLoader,
                          ScheduleAppointmentComposer appointmentComposer, OscarAppointmentDao appointmentDao,
                          SecurityInfoManager securityInfoManager, Clock clock) {
        this.settingsLoader = settingsLoader;
        this.resourceResolver = resourceResolver;
        this.shiftLoader = shiftLoader;
        this.templateComposer = templateComposer;
        this.referenceLoader = referenceLoader;
        this.dayDataLoader = dayDataLoader;
        this.appointmentComposer = appointmentComposer;
        this.appointmentDao = appointmentDao;
        this.securityInfoManager = securityInfoManager;
        this.clock = clock;
    }

    /**
     * Composes a validated range.
     *
     * @param request the validated read
     * @param view    the session state the read depends on
     * @return the range, never {@code null}
     * @throws SecurityException when the read names a provider (week view or zoom) the caller is
     *                           not offered
     */
    public ScheduleRangeDto compose(ScheduleWorkspaceRequest request, ViewContext view) {
        LoggedInInfo loggedInInfo = request.loggedInInfo();
        ScheduleWorkspaceSettings settings = settingsLoader.load(request.providerNo()).withMyGroupNo(view.group());
        ScheduleSiteScope sites = resourceResolver.siteScope(loggedInInfo, view.rememberedSite(), settings.multisites());
        requireOffered(request, settings, sites, view.mobile());
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        boolean canEdit = securityInfoManager.hasPrivilegeOrThrow(loggedInInfo, "_appointment",
                SecurityInfoManager.WRITE, null);
        String slotMin = String.format(Locale.ROOT, "%02d:00:00", settings.startHour());
        String slotMax = String.format(Locale.ROOT, "%02d:00:00", settings.endHour() + 1);
        if (request.mode() == ScheduleWorkspaceMode.MONTH) {
            return month(request, settings, sites, view.mobile(), now, canEdit, slotMin, slotMax);
        }

        List<LocalDate> dates = dates(request);
        List<ScheduleResource> candidates = resourceResolver.resolve(request, settings, sites, view.mobile());
        Map<Column, ScheduleDate> scheduled = shiftLoader.scheduleDates(providerNos(candidates), request.start(),
                request.end());
        List<ScheduleResource> resources = visible(request, candidates, scheduled);
        List<String> providerNos = providerNos(resources);

        List<Appointment> appointments = providerNos.isEmpty() ? List.of()
                : appointmentDao.findByProvidersAndDateRange(providerNos, ScheduleWallClock.date(request.start()),
                ScheduleWallClock.date(request.end().minusDays(1)), PROGRAM, null);
        // A visit of the day before that runs past midnight is among them: drawn, and counted on its own
        // day, which no header of this range shows.
        Map<Column, Integer> counts = new HashMap<>();
        List<Appointment> drawn = new ArrayList<>();
        Set<Integer> patients = new LinkedHashSet<>();
        for (Appointment appointment : appointments) {
            LocalDate date = ScheduleWallClock.localDate(appointment.getAppointmentDate());
            if (counted(appointment, sites)) {
                counts.merge(new Column(appointment.getProviderNo(), date), 1, Integer::sum);
            }
            if (sites.shows(appointment.getLocation())) {
                drawn.add(appointment);
                if (appointment.getDemographicNo() > 0) {
                    patients.add(appointment.getDemographicNo());
                }
            }
        }
        // One read-only snapshot answers every privilege question of the range: two batched reads
        // instead of several per patient, and no account lock from a passive read or poll. A right
        // that could not be read is not taken for a refusal, which would silently hide patients or
        // links: the range fails, and the page says so.
        SecurityInfoManager.PrivilegeSnapshot access = securityInfoManager.readOnlySnapshot(loggedInInfo,
                privilegeObjects(patients));
        Set<Integer> readable = readable(access, patients);
        Map<Integer, Set<LocalDate>> datesByPatient = new HashMap<>();
        for (Appointment appointment : drawn) {
            if (readable.contains(appointment.getDemographicNo())) {
                datesByPatient.computeIfAbsent(appointment.getDemographicNo(), patient -> new TreeSet<>())
                        .add(ScheduleWallClock.localDate(appointment.getAppointmentDate()));
            }
        }
        CellRights rights = new CellRights(canEdit,
                access.hasPrivilegeOrThrow("_billing", SecurityInfoManager.READ, null),
                access.hasPrivilegeOrThrow("_appointment.doctorLink", SecurityInfoManager.READ, null),
                access.hasPrivilegeOrThrow("_masterLink", SecurityInfoManager.READ, null),
                access.hasPrivilegeOrThrow("_program", SecurityInfoManager.WRITE, null));
        // MRP colours are shown only with the doctor link, so a caller without it reads none.
        ScheduleDayData data = dayDataLoader.load(access, readable, datesByPatient,
                settings.doctorColour() && rights.doctorLink());
        CellContext context = new CellContext(view.contextPath(), loggedInInfo, request, settings, sites, today,
                ScheduleMessages.of(request.locale()), rights, referenceLoader.reasonLabels(), data,
                ScheduleAppointmentComposer.nameLength(settings), RxPageResolver.prescribe(loggedInInfo));
        CellContext readOnly = context.withoutEdit();
        List<AppointmentEventDto> events = new ArrayList<>();
        for (Appointment appointment : drawn) {
            boolean restricted = appointment.getDemographicNo() > 0 && !readable.contains(appointment.getDemographicNo());
            if (restricted && cancelled(appointment)) {
                // Its time is free again. The block says only that a time is taken, so there is
                // nothing true left for it to say.
                continue;
            }
            events.add(appointmentComposer.compose(appointment, restricted,
                    changeable(access, appointment) ? context : readOnly));
        }

        Map<Column, String> timecodes = templateComposer.timecodes(scheduled, providerNos, dates);
        List<TemplateEventDto> templates = templateComposer.events(timecodes, today);
        int slotMinutes = templateComposer.slotMinutes(settings, timecodes, providerNos.size() * dates.size());

        List<ResourceDto> resourceDtos = new ArrayList<>();
        for (ScheduleResource resource : resources) {
            List<ColumnDayDto> days = new ArrayList<>();
            for (LocalDate date : dates) {
                Column column = new Column(resource.providerNo(), date);
                boolean works = ScheduleShiftLoader.available(scheduled.get(column));
                String site = works ? sites.daySite(scheduled.get(column).getReason()) : null;
                days.add(new ColumnDayDto(date.toString(), works,
                        counts.getOrDefault(column, 0),
                        templateComposer.columnSlotMinutes(settings, timecodes.get(column)), site,
                        site == null ? null : sites.shortNames().getOrDefault(site, ""),
                        site == null ? null : sites.colours().get(site)));
            }
            resourceDtos.add(new ResourceDto(resource.providerNo(), resource.name(), resource.order(), resource.self(),
                    days, headerLinks(resource, request, settings, view.contextPath())));
        }
        return new ScheduleRangeDto(request.mode().parameter(), request.start().toString(), request.end().toString(),
                today.toString(), ScheduleWallClock.iso(now), slotMinutes, slotMin, slotMax, canEdit, resourceDtos, events, templates, List.of(),
                shiftLoader.holidays(request.start(), request.end()),
                selection(request, settings, sites, view.mobile(), resources), null, data.warnings());
    }

    private ScheduleRangeDto month(ScheduleWorkspaceRequest request, ScheduleWorkspaceSettings settings,
                                   ScheduleSiteScope sites, boolean mobile, LocalDateTime now, boolean canEdit,
                                   String slotMin, String slotMax) {
        List<ScheduleResource> resources = resourceResolver.resolveMonth(request, settings, sites);
        Map<Column, ScheduleDate> scheduled = shiftLoader.scheduleDates(providerNos(resources), request.start(),
                request.end());
        Map<String, String> titles = new LinkedHashMap<>();
        List<ResourceDto> resourceDtos = new ArrayList<>();
        for (ScheduleResource resource : resources) {
            String listName = resource.listName();
            titles.put(resource.providerNo(), listName.length() > MONTH_NAME_LENGTH
                    ? listName.substring(0, MONTH_NAME_LENGTH) : listName);
            resourceDtos.add(new ResourceDto(resource.providerNo(), resource.name(), resource.order(), resource.self(),
                    List.of(), List.of()));
        }
        List<ShiftEventDto> shifts = shiftLoader.shifts(scheduled, titles, sites);
        return new ScheduleRangeDto(request.mode().parameter(), request.start().toString(), request.end().toString(),
                now.toLocalDate().toString(), ScheduleWallClock.iso(now), settings.everyMin(), slotMin, slotMax, canEdit, resourceDtos, List.of(), List.of(),
                shifts, shiftLoader.holidays(request.start(), request.end()),
                selection(request, settings, sites, mobile, resources), null, List.of());
    }

    /**
     * The group and site the range was read for, as the page's selectors name them, and for the week
     * view the providers it can switch to: those of the day view, as the legacy week lists, and the
     * one shown when it is not among them.
     */
    private SelectionDto selection(ScheduleWorkspaceRequest request, ScheduleWorkspaceSettings settings,
                                   ScheduleSiteScope sites, boolean mobile, List<ScheduleResource> shown) {
        LoggedInInfo loggedInInfo = request.loggedInInfo();
        String group = ScheduleWorkspaceViewModelAssembler.selectedGroup(settings.myGroupNo(),
                resourceResolver.groupOptions(loggedInInfo, sites));
        List<WeekProviderDto> weekProviders = null;
        if (request.mode() == ScheduleWorkspaceMode.WEEK) {
            ScheduleWorkspaceRequest day = new ScheduleWorkspaceRequest(loggedInInfo, ScheduleWorkspaceMode.DAY,
                    request.start(), request.start().plusDays(1), null, null, true, false, request.locale());
            Map<String, String> names = new LinkedHashMap<>();
            for (ScheduleResource resource : resourceResolver.resolve(day, settings, sites, mobile)) {
                names.put(resource.providerNo(), resource.name());
            }
            for (ScheduleResource resource : shown) {
                names.putIfAbsent(resource.providerNo(), resource.name());
            }
            weekProviders = names.entrySet().stream()
                    .map(entry -> new WeekProviderDto(entry.getKey(), entry.getValue())).toList();
        }
        return new SelectionDto(group, sites.selected() == null ? ALL_SITES : sites.selected(), weekProviders);
    }

    /**
     * A week view or zoomed day sheet names its provider in the address; refuse one the caller's
     * own selector would not offer, so the address cannot reach a schedule the selector withholds.
     */
    private void requireOffered(ScheduleWorkspaceRequest request, ScheduleWorkspaceSettings settings,
                                ScheduleSiteScope sites, boolean mobile) {
        String named = request.mode() == ScheduleWorkspaceMode.WEEK ? request.weekProvider() : request.zoomProvider();
        if (named != null && !resourceResolver.mayView(request.loggedInInfo(), settings, sites, mobile, named)) {
            throw new SecurityException("schedule not offered");
        }
    }

    /**
     * With {@code viewall=0}, the legacy day sheet leaves out every column whose provider has no
     * available schedule that day, except the caller's own. The week view shows its one provider
     * every day and greys the unscheduled ones.
     */
    private static List<ScheduleResource> visible(ScheduleWorkspaceRequest request, List<ScheduleResource> candidates,
                                                  Map<Column, ScheduleDate> scheduled) {
        if (request.viewAll() || request.mode() == ScheduleWorkspaceMode.WEEK) {
            return candidates;
        }
        List<ScheduleResource> visible = new ArrayList<>();
        for (ScheduleResource resource : candidates) {
            if (resource.self() || ScheduleShiftLoader.available(scheduled.get(new Column(resource.providerNo(),
                    request.start())))) {
                visible.add(new ScheduleResource(resource.providerNo(), resource.name(), resource.listName(),
                        visible.size(), resource.self()));
            }
        }
        return visible;
    }

    /** The legacy header count: not cancelled or no-show, a patient booked, and at the selected site. */
    private static boolean counted(Appointment appointment, ScheduleSiteScope sites) {
        return !cancelled(appointment)
                && appointment.getDemographicNo() != 0
                && sites.counts(appointment.getLocation());
    }

    /**
     * Whether a range draws an appointment's program: with programs enabled the schedule reads one
     * program, and an appointment of another is not on it. A move or a status change asks this too,
     * so neither reaches an appointment the workspace does not show.
     *
     * @param appointment the appointment
     * @return {@code true} when its program is the schedule's, or the clinic uses no programs
     */
    static boolean drawsProgram(Appointment appointment) {
        return appointment.getProgramId() == PROGRAM || !CarlosProperties.getInstance().isProgramsEnabled();
    }

    private static boolean cancelled(Appointment appointment) {
        String status = appointment.getStatus() == null ? "" : appointment.getStatus().trim();
        return ScheduleAppointmentComposer.CANCELLED_STATUSES.contains(status);
    }

    /**
     * The security objects a day or week read asks about, so the snapshot reads them in one batch:
     * the cell rights, and for each drawn patient their appointment, demographic, chart and tickler
     * rules.
     *
     * @param patients the drawn patients
     * @return the object names, general ones first
     */
    static List<String> privilegeObjects(Set<Integer> patients) {
        List<String> objects = new ArrayList<>(GENERAL_OBJECTS);
        for (Integer patient : patients) {
            for (String object : PATIENT_OBJECTS) {
                objects.add(object + "$" + patient);
            }
        }
        return objects;
    }

    /**
     * The patients whose appointments the caller may see in full: {@code _demographic r} and the
     * appointment read policy for that patient, and the patient's own access rule. Read-only checks,
     * so looking at a day sheet never locks the account for a patient the caller cannot open. A
     * check that failed is thrown, not answered as a refusal.
     */
    private static Set<Integer> readable(SecurityInfoManager.PrivilegeSnapshot access, Set<Integer> patients) {
        Set<Integer> readable = new HashSet<>();
        for (Integer patient : patients) {
            String id = String.valueOf(patient);
            if (access.hasPrivilegeOrThrow("_demographic", SecurityInfoManager.READ, id)
                    && access.hasPrivilegeOrThrow("_appointment", SecurityInfoManager.READ, id)
                    && access.isAllowedAccessToPatientRecord(patient)) {
                readable.add(patient);
            }
        }
        return readable;
    }

    /**
     * Whether the patient's own appointment rule leaves the caller the write right that the move and
     * status actions ask for. It can take away what the caller has in general; an unassigned booking
     * has no patient and no rule of its own.
     */
    private static boolean changeable(SecurityInfoManager.PrivilegeSnapshot access, Appointment appointment) {
        int patient = appointment.getDemographicNo();
        return patient <= 0 || access.hasPrivilegeOrThrow("_appointment", SecurityInfoManager.WRITE,
                String.valueOf(patient));
    }

    /** The header buttons that open another page: the day sheet report, appointment search, flip view. */
    private static List<LinkDto> headerLinks(ScheduleResource resource, ScheduleWorkspaceRequest request,
                                             ScheduleWorkspaceSettings settings, String contextPath) {
        if (request.mode() == ScheduleWorkspaceMode.WEEK) {
            return List.of();
        }
        ScheduleMessages messages = ScheduleMessages.of(request.locale());
        String provider = ScheduleUrl.encode(resource.providerNo());
        String date = request.start().toString();
        List<LinkDto> links = new ArrayList<>();
        if (settings.daySheetButton()) {
            links.add(new LinkDto("daySheet", "DS", messages.get("report.reportindex.formDaySheet", "Day Sheet"),
                    contextPath + "/report/ViewReportdaysheet?dsmode=all&provider_no=" + provider + "&sdate=" + date
                            + "&edate=" + date + "&sTime=8&eTime=20", null, 750, 600, null));
        }
        links.add(new LinkDto("search", messages.get("provider.appointmentProviderAdminDay.searchLetter", "S"),
                messages.get("provider.appointmentProviderAdminDay.searchView", "Search"),
                contextPath + "/appointment/appointmentsearch?provider_no=" + provider, null, 650, 600, null));
        links.add(new LinkDto("flip", null, messages.get("schedule.scheduleflipview.title", "Flip view"),
                contextPath + "/schedule/FlipView?originalpage=" + ScheduleUrl.encode(contextPath + "/provider/providercontrol")
                        + "&startDate=" + date + "&provider_no=" + provider, "_self", null, null, null));
        return links;
    }

    private static List<LocalDate> dates(ScheduleWorkspaceRequest request) {
        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate date = request.start(); date.isBefore(request.end()); date = date.plusDays(1)) {
            dates.add(date);
        }
        return dates;
    }

    private static List<String> providerNos(List<ScheduleResource> resources) {
        List<String> providerNos = new ArrayList<>();
        for (ScheduleResource resource : resources) {
            providerNos.add(resource.providerNo());
        }
        return providerNos;
    }

    /**
     * What a range read needs from the session.
     *
     * @param contextPath    the application's context path, for links
     * @param rememberedSite the session's selected site ({@code site_selected}), or {@code null}
     * @param mobile         the session uses the mobile schedule ({@code mobileOptimized})
     * @param sessionGroup   the schedule view chosen for this session only, by a caller who may not
     *                       save preferences; {@code null} for the saved one
     * @param group          the schedule view in effect, read with the site under the session lock
     *                       ({@link ScheduleViewContextLoader}): the session-only view, or else the
     *                       saved one; {@code null} to read the saved one when the context is used
     */
    public record ViewContext(String contextPath, String rememberedSite, boolean mobile, String sessionGroup,
                              String group) {

        /** The session attribute holding a session-only schedule view. */
        public static final String SESSION_GROUP = "scheduleWorkspaceGroup";

        /**
         * A context whose saved view is read when it is used: the group in effect is the
         * session-only view, if any.
         */
        public ViewContext(String contextPath, String rememberedSite, boolean mobile, String sessionGroup) {
            this(contextPath, rememberedSite, mobile, sessionGroup, sessionGroup);
        }

        /**
         * @param site the site to read for instead of the remembered one
         * @return this context with that site, the same group snapshot kept
         */
        public ViewContext withRememberedSite(String site) {
            return new ViewContext(contextPath, site, mobile, sessionGroup, group);
        }
    }
}
