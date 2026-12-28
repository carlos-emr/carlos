/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Checks a drag or resize from the Schedule Workspace before it is stored (#7452).
 *
 * <p>The page sends the appointment, the version it drew, the new interval (ISO local times, the end
 * exclusive) and the target provider column. The rules, in order:</p>
 * <ol>
 *   <li>every field is well formed, the version included (a move is never last-writer-wins), the
 *       times are whole minutes and the end is after the start: 400;</li>
 *   <li>the target column is one the caller's own selector offers: 403;</li>
 *   <li>the interval ends on the day it starts, as an appointment row stores one date: 422
 *       {@code crossesMidnight};</li>
 *   <li>the appointment exists and is not deleted ({@code status D}, never drawn): 404
 *       {@code notFound};</li>
 *   <li>the caller may write the patient's appointments ({@link AppointmentPatientAccess}), the
 *       appointment is at a site the view draws, and the column it leaves is one the caller may see:
 *       403. These come before anything else is said about the appointment, so a caller who may not
 *       see it learns nothing of its version, its slot or its neighbours;</li>
 *   <li>it is still the version the page drew: 409 {@code stale};</li>
 *   <li>in a multisite clinic, a provider it is moved to works at the appointment's site, which the
 *       move does not change: 422 {@code siteMismatch};</li>
 *   <li>the template rules of every slot it would cover, as the legacy booking prompt: a same-day
 *       ({@code Day}) or same-week ({@code Wk}) code refuses a date outside its window (422
 *       {@code templateSameDay} or {@code templateSameWeek}); a {@code Yes} code, or an on-call
 *       ({@code Onc}) code on another day, needs the user's confirmation;</li>
 *   <li>in a multisite clinic, a move to a day its provider works at another site than the appointment's
 *       needs the user's confirmation;</li>
 *   <li>an overlap with another active appointment of the target provider needs the user's
 *       confirmation. The day is read as booking reads it: a visit stored ending before it starts
 *       runs past midnight and occupies the next morning too.</li>
 * </ol>
 * <p>A move that needs confirming is refused with 428 and the list of what to confirm. The page asks
 * once and sends the move again with {@code acknowledged} set to the codes the user confirmed, comma
 * separated. A move is accepted only when every code it needs is among them: confirming one prompt
 * never covers a different one that has appeared since. {@link ScheduleMovePersister} checks the
 * template rules, the day's site and the overlap again under the provider lock before storing.</p>
 *
 * @since 2026-12-21
 */
@Component
public class ScheduleMoveValidator {

    private static final Pattern APPOINTMENT_NO = Pattern.compile("[1-9]\\d{0,9}");
    private static final Pattern PROVIDER_NO = Pattern.compile("[A-Za-z0-9._-]{1,32}");
    /** The version of an appointment a page drew ({@code Appointment.getEditVersion}), as a change sends it back. */
    static final Pattern VERSION = Pattern.compile("[A-Za-z0-9:._+-]{1,64}");
    private static final Pattern LOCAL_DATE_TIME = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(:\\d{2})?");
    static final int PRECONDITION_REQUIRED = 428;
    /** The midnight that ends 2999, the last year a visit may be in. */
    private static final LocalDateTime LATEST_END = LocalDateTime.of(3000, 1, 1, 0, 0);

    private static final int UNPROCESSABLE = 422;

    /** A {@code Yes} template code: the legacy booking prompt asks before booking into it. */
    static final String CONFIRM_BOOKING = "confirmBooking";
    /** An on-call ({@code Onc}) template code on a day other than today. */
    static final String CONFIRM_ON_CALL = "confirmOnCall";
    /** The target provider works at another site than the appointment's on the new day. */
    static final String OTHER_SITE = "otherSite";
    /** Another active appointment of the target provider meets the new interval. */
    static final String OVERLAP = "overlap";
    /** The status of a deleted appointment, which no schedule draws. */
    private static final String DELETED = "D";
    private static final Set<String> CONFIRM_CODES = Set.of(CONFIRM_BOOKING, CONFIRM_ON_CALL, OTHER_SITE, OVERLAP);

    private final ScheduleWorkspaceSettingsLoader settingsLoader;
    private final ScheduleResourceResolver resourceResolver;
    private final ScheduleTemplateComposer templateComposer;
    private final OscarAppointmentDao appointmentDao;
    private final SecurityInfoManager securityInfoManager;
    private final Clock clock;

    /**
     * @param settingsLoader      the caller's schedule settings (view, multisite and mobile rules)
     * @param resourceResolver    which provider columns the caller may see and move into
     * @param templateComposer    the template code at the target slot
     * @param appointmentDao      the appointment as stored, and the target provider's day for the
     *                            overlap check
     * @param securityInfoManager the caller's write access to the appointment's patient
     */
    @Autowired
    public ScheduleMoveValidator(ScheduleWorkspaceSettingsLoader settingsLoader,
                                 ScheduleResourceResolver resourceResolver,
                                 ScheduleTemplateComposer templateComposer, OscarAppointmentDao appointmentDao,
                                 SecurityInfoManager securityInfoManager) {
        this(settingsLoader, resourceResolver, templateComposer, appointmentDao, securityInfoManager,
                Clock.systemDefaultZone());
    }

    ScheduleMoveValidator(ScheduleWorkspaceSettingsLoader settingsLoader, ScheduleResourceResolver resourceResolver,
                          ScheduleTemplateComposer templateComposer, OscarAppointmentDao appointmentDao,
                          SecurityInfoManager securityInfoManager, Clock clock) {
        this.settingsLoader = settingsLoader;
        this.resourceResolver = resourceResolver;
        this.templateComposer = templateComposer;
        this.appointmentDao = appointmentDao;
        this.securityInfoManager = securityInfoManager;
        this.clock = clock;
    }

    /**
     * @param request      the move request
     * @param loggedInInfo the caller
     * @param view         the session state the caller's selector depends on
     * @return the move to store, or why it is refused
     */
    public Result validate(HttpServletRequest request, LoggedInInfo loggedInInfo,
                           ScheduleRangeComposer.ViewContext view) {
        String appointmentNo = request.getParameter("appointmentNo");
        String version = request.getParameter("editVersion");
        String providerNo = request.getParameter("providerNo");
        LocalDateTime start = dateTime(request.getParameter("start"));
        LocalDateTime end = dateTime(request.getParameter("end"));
        Set<String> acknowledged = acknowledged(request.getParameter("acknowledged"));
        // Ten digits fit the pattern but not always an int: past Integer.MAX_VALUE is malformed
        // (400), never a NumberFormatException from the parse below.
        if (appointmentNo == null || !APPOINTMENT_NO.matcher(appointmentNo).matches()
                || Long.parseLong(appointmentNo) > Integer.MAX_VALUE
                || version == null || !VERSION.matcher(version).matches()
                || providerNo == null || !PROVIDER_NO.matcher(providerNo).matches()
                || start == null || end == null || !end.isAfter(start)
                || acknowledged == null) {
            return Result.refused(400, "badRequest");
        }

        ScheduleWorkspaceSettings settings = settingsLoader.load(loggedInInfo.getLoggedInProviderNo())
                .withMyGroupNo(view.group());
        ScheduleSiteScope sites = resourceResolver.siteScope(loggedInInfo, view.rememberedSite(), settings.multisites());
        if (!resourceResolver.mayView(loggedInInfo, settings, sites, view.mobile(), providerNo)) {
            return Result.refused(403, "forbidden");
        }
        Optional<ScheduleWallClock.Stored> stored = ScheduleWallClock.write(start, end);
        if (stored.isEmpty()) {
            return Result.refused(UNPROCESSABLE, "crossesMidnight");
        }
        int id = Integer.parseInt(appointmentNo);
        // The page's copy must still be the stored one: a moved or edited appointment is refused here,
        // before the user is asked to confirm anything about it. This plain read also tells the
        // persister which column the appointment leaves, so it can take that column's lock before it
        // reads anything itself.
        Appointment current = appointmentDao.find(id);
        if (isGone(current)) {
            return Result.refused(404, "notFound");
        }
        if (!mayMove(loggedInInfo, settings, sites, view.mobile(), providerNo, current)) {
            return Result.refused(403, "forbidden");
        }
        if (!version.equals(current.getEditVersion())) {
            return Result.refused(409, "stale");
        }
        if (!providerNo.equals(current.getProviderNo())
                && !resourceResolver.worksAt(sites, providerNo, current.getLocation())) {
            return Result.refused(UNPROCESSABLE, "siteMismatch");
        }
        LocalDate date = start.toLocalDate();
        List<String> confirm = new ArrayList<>();
        // The rule as stored, past this server's cache: a code an administrator has relaxed (here or on
        // another server, which never evicts this one's copy) must not be refused or asked about here,
        // since a refusal or an unneeded prompt ends the move before the persister reads the rule again.
        String refused = templateRule(templateComposer.codesInForce(providerNo, stored.get()), date,
                LocalDate.now(clock), confirm);
        if (refused != null) {
            return Result.refused(UNPROCESSABLE, refused);
        }
        // Every active site of the clinic, not only those the caller is offered; none in a clinic of one.
        Set<String> clinicSites = sites.shortNames().keySet();
        if (atOtherSite(templateComposer, clinicSites, current, providerNo, date)) {
            confirm.add(OTHER_SITE);
        }
        // A first look without locks, so one prompt lists everything; the persister reads the slot's
        // rule and the day again under the provider lock and asks again if either has changed since.
        if (overlaps(appointmentDao.findDayForAvailability(providerNo, ScheduleWallClock.date(date)), id,
                stored.get())) {
            confirm.add(OVERLAP);
        }
        if (!acknowledged.containsAll(confirm)) {
            return confirmation(confirm);
        }
        return new Result(new Move(id, version, current.getProviderNo(), current.getLocation(), providerNo,
                stored.get(), Set.copyOf(acknowledged), clinicSites), 200, null, null);
    }

    /**
     * The template rules of the slots a move would cover, each as the legacy booking prompt applies
     * it: a same-day ({@code Day}) or same-week ({@code Wk}) code refuses a date outside its window; a
     * {@code Yes} code, or an on-call ({@code Onc}) code on another day, needs the user's
     * confirmation. Every covered slot counts, not only the first, as when an interval is dragged to
     * book it: an appointment lengthened into a same-day block takes that block's time too.
     *
     * @param codes   the template codes from the first minute through the last, in time order
     * @param date    the new date
     * @param today   the clinic's current date
     * @param confirm receives each code the user must confirm, once
     * @return the first refusal ({@code templateSameDay} or {@code templateSameWeek}), or {@code null}
     */
    static String templateRule(List<ScheduleReferenceLoader.TemplateCode> codes, LocalDate date,
                               LocalDate today, List<String> confirm) {
        for (ScheduleReferenceLoader.TemplateCode code : codes) {
            String rule = code.confirm();
            if ("Day".equals(rule) && !date.equals(today)) {
                return "templateSameDay";
            }
            if ("Wk".equals(rule) && !date.isBefore(today.plusDays(7))) {
                return "templateSameWeek";
            }
            if ("Yes".equals(rule) && !confirm.contains(CONFIRM_BOOKING)) {
                confirm.add(CONFIRM_BOOKING);
            } else if ("Onc".equals(rule) && !date.equals(today) && !confirm.contains(CONFIRM_ON_CALL)) {
                confirm.add(CONFIRM_ON_CALL);
            }
        }
        return null;
    }

    /**
     * Whether a move takes an appointment to a day its provider works at another site. A move keeps the
     * appointment's site ({@code siteMismatch} only asks whether the provider ever works there), so the
     * patient would be expected where the provider is not. Another time on the same provider's same day
     * moves nobody between sites.
     *
     * @param templates   reads the day's site as stored
     * @param clinicSites the clinic's active sites by name, empty without multisite scheduling: any other
     *                    text stored with a day, the setup's {@code NONE} included, names no site
     * @param current     the appointment as stored
     * @param providerNo  the target provider
     * @param date        the new date
     * @return whether the user must confirm it
     */
    static boolean atOtherSite(ScheduleTemplateComposer templates, Set<String> clinicSites, Appointment current,
                               String providerNo, LocalDate date) {
        if (clinicSites.isEmpty() || (providerNo.equals(current.getProviderNo())
                && date.equals(ScheduleWallClock.localDate(current.getAppointmentDate())))) {
            return false;
        }
        String site = templates.siteInForce(providerNo, date);
        return site != null && clinicSites.contains(site) && !site.equals(trim(current.getLocation()));
    }

    /**
     * Whether the caller may move this appointment at all: write access to its patient, as the
     * versioned edit checks again before storing; a program and a site the view draws; and a column
     * the caller may see, unless the row names no provider.
     */
    private boolean mayMove(LoggedInInfo loggedInInfo, ScheduleWorkspaceSettings settings, ScheduleSiteScope sites,
                            boolean mobile, String targetProviderNo, Appointment current) {
        try {
            AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, current.getDemographicNo(),
                    SecurityInfoManager.WRITE);
        } catch (SecurityException | io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException denied) {
            return false;
        }
        String source = current.getProviderNo();
        return ScheduleRangeComposer.drawsProgram(current) && sites.shows(current.getLocation())
                && (source == null || targetProviderNo.equals(source)
                || resourceResolver.mayView(loggedInInfo, settings, sites, mobile, source));
    }

    /**
     * @param appointment an appointment as read, or {@code null}
     * @return whether it is missing or deleted ({@code D}), which no schedule draws. The case counts:
     *         the status column is binary ({@code utf8mb4_bin}), and {@code d} is one of the clinic's
     *         own statuses ("Customized 4" in the seed data)
     */
    static boolean isGone(Appointment appointment) {
        return appointment == null || DELETED.equals(trim(appointment.getStatus()));
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * @param confirm what the user must confirm
     * @return the 428 refusal that asks for it
     */
    static Result confirmation(List<String> confirm) {
        return new Result(null, PRECONDITION_REQUIRED, "confirm", List.copyOf(confirm));
    }

    /**
     * Whether a stored interval meets another active appointment of the day: one that is not
     * deleted, cancelled or a no-show.
     *
     * @param day   the target provider's appointments that may occupy the day: that date's rows and
     *              the previous date's overnight rows ({@code findDayForAvailability} or
     *              {@code findDayForBooking})
     * @param id    the appointment being moved, which never meets itself
     * @param moved the interval it would occupy
     * @return whether any other active appointment occupies a minute of it
     */
    static boolean overlaps(List<Appointment> day, int id, ScheduleWallClock.Stored moved) {
        LocalDateTime from = moved.date().atTime(moved.start());
        LocalDateTime to = moved.date().atTime(moved.end()).plusMinutes(1);
        for (Appointment other : day) {
            String status = other.getStatus() == null ? "" : other.getStatus().trim();
            // A deleted row is not drawn on any schedule, so it occupies nothing (the range query
            // leaves it out), as cancelled and no-show bookings do not.
            if (other.getId() == null || other.getId() == id || isGone(other)
                    || ScheduleAppointmentComposer.CANCELLED_STATUSES.contains(status)) {
                continue;
            }
            Optional<ScheduleWallClock.Interval> interval = ScheduleWallClock.occupied(moved.date(),
                    ScheduleWallClock.localDate(other.getAppointmentDate()),
                    ScheduleWallClock.localTime(other.getStartTime()), ScheduleWallClock.localTime(other.getEndTime()));
            if (interval.isPresent() && interval.get().start().isBefore(to) && from.isBefore(interval.get().end())) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param value the {@code acknowledged} parameter: absent, empty or {@code 0} for none, else the
     *              confirmed codes, comma separated
     * @return the confirmed codes, or {@code null} when the value is malformed
     */
    private static Set<String> acknowledged(String value) {
        if (value == null || value.isEmpty() || "0".equals(value)) {
            return Set.of();
        }
        if (value.length() > 64) {
            return null;
        }
        Set<String> codes = new LinkedHashSet<>();
        for (String code : value.split(",", -1)) {
            if (!CONFIRM_CODES.contains(code)) {
                return null;
            }
            codes.add(code);
        }
        return codes;
    }

    /**
     * An ISO local time in whole minutes (a seconds field other than {@code :00} is malformed) in the
     * years 1900 to 2999, whose last midnight is the end of a visit and never the start of one: an end
     * must come after the start, and none does.
     */
    private static LocalDateTime dateTime(String value) {
        if (value == null || !LOCAL_DATE_TIME.matcher(value).matches()) {
            return null;
        }
        LocalDateTime parsed = ScheduleWallClock.parse(value);
        return parsed == null || parsed.getYear() < 1900 || parsed.isAfter(LATEST_END) ? null : parsed;
    }

    /**
     * A move that passed every rule.
     *
     * @param appointmentNo    the appointment
     * @param editVersion      the version the page drew
     * @param sourceProviderNo the provider the appointment was booked with when the move was checked,
     *                         or {@code null} for a row with none; the persister locks this column too
     * @param sourceLocation   the appointment's site when the move was checked; the persister refuses
     *                         the move as stale if it has changed
     * @param providerNo       the target provider
     * @param stored           the date and times to store
     * @param acknowledged     the codes the user confirmed
     * @param sites            the clinic's active sites by name, empty without multisite scheduling
     */
    public record Move(int appointmentNo, String editVersion, String sourceProviderNo, String sourceLocation,
                       String providerNo, ScheduleWallClock.Stored stored, Set<String> acknowledged,
                       Set<String> sites) {
    }

    /**
     * The outcome of a check.
     *
     * @param move    the move to store, or {@code null} when refused
     * @param status  the HTTP status of a refusal
     * @param error   the refusal's token
     * @param confirm what the user must confirm, for a 428
     */
    public record Result(Move move, int status, String error, List<String> confirm) {

        static Result refused(int status, String error) {
            return new Result(null, status, error, null);
        }

        /** @return whether the move may be stored */
        public boolean accepted() {
            return move != null;
        }
    }
}
