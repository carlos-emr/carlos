/*
 * SPDX-License-Identifier: AGPL-3.0-or-later AND GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * The patient's name line comes from the legacy day sheet (appointmentprovideradminday.jsp).
 * That part keeps the day sheet's licence, GPL-3.0-or-later, and its notice:
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.appt.ApptStatusData;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleDayDataLoader.ScheduleDayData;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleDayDataLoader.TicklerKey;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.AppointmentEventDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.BadgeDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.LinkDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.TooltipLineDto;
import io.github.carlos_emr.carlos.util.UtilMisc;
import io.github.carlos_emr.carlos.utility.AppointmentQuickLinks;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds the Schedule Workspace's appointment events (#7452): what the legacy day page writes into
 * each appointment cell, as data.
 *
 * <p>The name, reason text, status colour and icon, the hover lines and their order, the markers
 * ({@code !}, {@code A}, {@code N}, {@code *}, {@code $}, {@code #}, the stop sign), the site and MRP
 * colours, and the cell's links (edit, eForm library, encounter, billing or bill reversal, master
 * record, Rx, program referral, the provider's forms, eForms and quick links, the antenatal record)
 * follow {@code appointmentprovideradminday.jsp} and {@code appointmentFormsLinks.jspf}, including
 * which privilege and clinic property shows each. As there, the week view leaves out the encounter,
 * billing and Rx links.</p>
 *
 * <p>An appointment whose patient the caller may not read becomes a restricted block: its column
 * and times only, so the slot reads as taken without disclosing who, why, or any link.</p>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleAppointmentComposer {

    /** Statuses the legacy schedule greys out and leaves out of the provider count. */
    public static final Set<String> CANCELLED_STATUSES = Set.of("C", "CS", "CV", "N", "NS", "NV");

    private static final Pattern PREVENTION_ENTRY = Pattern.compile("\\[[^=\\]]*=([^\\]]*)\\](?:\\r?\\n)?");
    private static final String ENCOUNTER_TYPE = "face to face encounter with client";

    /**
     * @param appointment the appointment
     * @param restricted  whether its patient is hidden from the caller
     * @param context     the range being composed
     * @return the event
     * @throws IllegalStateException for a row with no appointment date, which no range read returns
     */
    public AppointmentEventDto compose(Appointment appointment, boolean restricted, CellContext context) {
        LocalDate date = ScheduleWallClock.localDate(appointment.getAppointmentDate());
        if (date == null) {
            // The range query matches rows by their date, so every row it returns has one; a row
            // without a date has no place on the calendar and means the caller passed another list.
            throw new IllegalStateException("an appointment to draw needs a date");
        }
        LocalTime startTime = ScheduleWallClock.localTime(appointment.getStartTime());
        LocalTime endTime = ScheduleWallClock.localTime(appointment.getEndTime());
        ScheduleWallClock.Interval interval = ScheduleWallClock.read(date, startTime, endTime);
        String id = String.valueOf(appointment.getId());
        String resource = appointment.getProviderNo();
        String start = ScheduleWallClock.iso(interval.start());
        String end = ScheduleWallClock.iso(interval.end());
        if (restricted) {
            return new AppointmentEventDto(id, resource, start, end, true, false, interval.valid(), null, null, null,
                    null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null);
        }

        int demographicNo = appointment.getDemographicNo();
        ScheduleDayData data = context.data();
        Demographic demographic = demographicNo == 0 ? null : data.demographics().get(demographicNo);
        DemographicCust custom = demographicNo == 0 ? null : data.custom().get(demographicNo);
        ScheduleMessages messages = context.messages();
        ScheduleWorkspaceSettings settings = context.settings();

        String status = trim(appointment.getStatus());
        String reason = trim(appointment.getReason());
        String notes = trim(appointment.getNotes());
        String type = appointment.getType() == null ? "" : appointment.getType();
        String site = trim(appointment.getLocation());
        if (appointment.getReasonCode() != null) {
            String label = context.reasonLabels().get(appointment.getReasonCode());
            if (label != null) {
                reason = label + " " + reason;
            }
        }
        String reasonText = reason;
        if (settings.showTypeWithReason()) {
            reasonText = type + (type.isEmpty() ? "" : " : ") + reasonText;
        }

        String name = name(appointment, demographic);
        // The page's today, as every other date of the range, rather than the server's clock again.
        String age = demographic == null ? null : age(demographic, context);
        String timeRange = range(startTime, endTime);
        boolean hasTicklers = demographicNo != 0 && data.hasTicklers(demographicNo, date);
        String ticklerNote = hasTicklers ? String.join("\n", data.ticklers().get(new TicklerKey(demographicNo, date))) : "";
        String alert = custom == null || custom.getAlert() == null ? "" : custom.getAlert();
        String patientNotes = custom == null || custom.getNotes() == null ? ""
                : DemographicCust.patientNotesText(custom.getNotes());
        String prevention = preventionText(data.preventions().get(demographicNo));

        // The cell shows the name cut to the provider's limit, as the legacy day sheet does; the
        // tooltip keeps it whole.
        String cellName = truncate(name, context.nameLength());
        if (demographicNo == 0) {
            cellName = unregisteredName(cellName);
        }
        List<TooltipLineDto> tooltip = new ArrayList<>();
        line(tooltip, "name", demographic != null && age != null ? name + " - " + age : name);
        line(tooltip, "time", timeRange);
        line(tooltip, "type", type);
        line(tooltip, "reason", reasonText);
        line(tooltip, "notes", notes);
        line(tooltip, "tickler", ticklerNote);
        line(tooltip, "alert", alert);
        line(tooltip, "patientNotes", patientNotes);
        line(tooltip, "prevention", prevention);

        ApptStatusData statusData = new ApptStatusData();
        statusData.setApptStatus(status);
        String nextStatus = context.rights().edit() ? statusData.getNextStatus() : null;
        String statusTitle = statusData.getTitleString(locale(context));
        if (statusTitle == null || statusTitle.isEmpty()) {
            statusTitle = statusData.getTitle();
        }
        String imageName = statusData.getImageName();
        String shortLetters = settings.showShortLetters() ? statusData.getShortLetters() : null;
        String shortColour = shortLetters == null ? null : letterColour(statusData.getShortLetterColour());

        boolean billed = status.indexOf('B') != -1;
        boolean cancelled = CANCELLED_STATUSES.contains(status);
        String urgency = appointment.getUrgency();

        List<BadgeDto> badges = new ArrayList<>();
        if (hasTicklers) {
            badges.add(new BadgeDto("tickler", "!",
                    messages.get("provider.appointmentProviderAdminDay.ticklerMsg", "Tickler Msg") + ": " + ticklerNote));
        }
        if (settings.showAlertBadge() && !alert.isEmpty()) {
            badges.add(new BadgeDto("alert", "A", alert));
        }
        if (settings.showNotesBadge() && !patientNotes.isEmpty()) {
            badges.add(new BadgeDto("notes", "N", patientNotes));
        }
        if (demographic != null && context.rights().doctorLink()) {
            String ver = demographic.getVer();
            if ("##".equals(ver)) {
                badges.add(new BadgeDto("version", "*",
                        messages.get("provider.appointmentProviderAdminDay.versionMsg", "Unknown version code:") + " " + ver));
            }
            String roster = demographic.getRosterStatus() == null ? "" : demographic.getRosterStatus();
            String rosterTitle = messages.get("provider.appointmentProviderAdminDay.rosterMsg", "Roster Status:") + " " + roster;
            BadgeDto rosterBadge = rosterBadge(roster, rosterTitle);
            if (rosterBadge != null) {
                badges.add(rosterBadge);
            }
        }
        if (!prevention.isEmpty()) {
            badges.add(new BadgeDto("prevention", "", prevention));
        }

        String doctorColour = null;
        if (settings.doctorColour() && context.rights().doctorLink() && demographic != null
                && demographic.getProviderNo() != null) {
            doctorColour = data.doctorColours().get(demographic.getProviderNo());
        }

        boolean birthday = demographic != null && birthday(demographic, date);
        // One that runs past midnight is changed in its form: no drop can store a visit on two dates.
        boolean editable = context.rights().edit() && interval.valid() && !interval.overnight();

        return new AppointmentEventDto(id, resource, start, end, false, editable, interval.valid(),
                appointment.getId(), demographicNo, appointment.getEditVersion(), status,
                nextStatus == null ? "" : nextStatus, statusTitle,
                imageName == null ? null : "/images/" + imageName, shortLetters, shortColour,
                statusData.getBgColor(), cellName, age, reasonText, type, notes, urgency,
                settings.multisites() ? site : null,
                settings.multisites() ? context.sites().colours().get(site) : null,
                doctorColour, cancelled, billed, birthday, badges, tooltip,
                links(appointment, demographic, date, startTime, status, reason, context));
    }

    private static List<LinkDto> links(Appointment appointment, Demographic demographic, LocalDate date,
                                       LocalTime startTime, String status, String reason, CellContext context) {
        List<LinkDto> links = new ArrayList<>();
        ScheduleMessages messages = context.messages();
        ScheduleWorkspaceSettings settings = context.settings();
        CellRights rights = context.rights();
        String contextPath = context.contextPath();
        int demographicNo = appointment.getDemographicNo();
        String appointmentNo = String.valueOf(appointment.getId());
        String column = appointment.getProviderNo();
        String self = context.loggedInInfo().getLoggedInProviderNo();
        String year = String.valueOf(date.getYear());
        String month = String.valueOf(date.getMonthValue());
        String day = String.valueOf(date.getDayOfMonth());
        int startHour = startTime == null ? 0 : startTime.getHour();
        int startMinute = startTime == null ? 0 : startTime.getMinute();
        String paddedStart = String.format(Locale.ROOT, "%02d:%02d:00", startHour, startMinute);
        boolean week = context.request().mode() == ScheduleWorkspaceMode.WEEK;

        links.add(new LinkDto("edit", null, null, new ScheduleUrl(contextPath, "/appointment/editappointment")
                .param("appointment_no", appointmentNo).param("provider_no", column).param("year", year)
                .param("month", month).param("day", day).param("start_time", startHour + ":" + startMinute)
                .param("demographic_no", String.valueOf(demographicNo)).param("dboperation", "search").toString(),
                null, 860, 600, null));
        if (demographicNo == 0) {
            return links;
        }
        if (context.data().hasTicklers(demographicNo, date)) {
            // The "!" marker is the link, as on the legacy day sheet: the page draws no word for it.
            links.add(new LinkDto("tickler", null, null, new ScheduleUrl(contextPath, "/tickler/ViewTicklerMain")
                    .param("demoview", String.valueOf(demographicNo)).toString(), null, 1200, 800, null));
        }
        if (settings.eformInAppointment()) {
            links.add(new LinkDto("eformLibrary", "F", messages.get("eform.myform.title", "eForm Library"),
                    new ScheduleUrl(contextPath, "/eform/efmformslistadd").param("parentAjaxId", "eforms")
                            .param("demographic_no", String.valueOf(demographicNo)).param("appointment", appointmentNo)
                            .toString(), null, 1024, 500, null));
        }
        if (!week && settings.showEncounterLink()) {
            Provider user = context.loggedInInfo().getLoggedInProvider();
            String userName = user == null ? "" : nullToEmpty(user.getFirstName()) + " " + nullToEmpty(user.getLastName());
            links.add(new LinkDto("encounter", messages.get("provider.appointmentProviderAdminDay.btnE", "E"),
                    messages.get("global.encounter", "Encounter"),
                    new ScheduleUrl(contextPath, "/encounter/IncomingEncounter").param("providerNo", self)
                            .param("appointmentNo", appointmentNo).param("demographicNo", String.valueOf(demographicNo))
                            .param("curProviderNo", column).param("reason", reason)
                            .param("reasonCode", appointment.getReasonCode() == null ? "" : String.valueOf(appointment.getReasonCode()))
                            .param("encType", ENCOUNTER_TYPE).param("userName", userName)
                            // Two-digit months and days: the chart drops any other date and heads the note with today.
                            .param("curDate", context.today().toString())
                            .param("appointmentDate", date.toString()).param("startTime", paddedStart)
                            .param("status", status).param("apptProvider_no", column).param("providerview", column)
                            .toString(), "encounter", 1200, 800, null));
        }
        if (!week && rights.billing()) {
            links.add(billingLink(appointment, demographicNo, date, paddedStart, status, column, self, context));
        }
        if (rights.masterLink()) {
            links.add(new LinkDto("master", messages.get("provider.appointmentProviderAdminDay.btnM", "M"),
                    messages.get("provider.appointmentProviderAdminDay.msgMasterFile", "Master Record"),
                    new ScheduleUrl(contextPath, "/demographic/DemographicEdit").param("demographic_no", String.valueOf(demographicNo))
                            .param("apptProvider", column).param("appointment", appointmentNo).toString(),
                    "master", 1200, 800, null));
        }
        if (!week && rights.doctorLink()) {
            links.add(new LinkDto("rx", messages.get("global.rx", "Rx"), messages.get("global.prescriptions", "Prescriptions"),
                    new ScheduleUrl(contextPath, context.rxPath()).param("providerNo", self)
                            .param("demographicNo", String.valueOf(demographicNo)).toString(), "rx", 1200, 800, null));
        }
        if (rights.programWrite() && demographicNo > 0) {
            links.add(new LinkDto("program", "P",
                    messages.get("schedule.workspace.programReferral", "Refer to Clinical Program"),
                    new ScheduleUrl(contextPath, "/programs/ProgramReferral").param("demographicNo", String.valueOf(demographicNo))
                            .toString(), null, 760, 680, null));
        }
        screenLinks(links, appointment, demographic, context);
        return links;
    }

    private static LinkDto billingLink(Appointment appointment, int demographicNo, LocalDate date,
                                       String paddedStart, String status, String column, String self,
                                       CellContext context) {
        ScheduleMessages messages = context.messages();
        ScheduleWorkspaceSettings settings = context.settings();
        String label = messages.get("provider.appointmentProviderAdminDay.btnB", "B");
        String title = messages.get("global.billingtag", "Billing");
        String appointmentNo = String.valueOf(appointment.getId());
        if (status.indexOf('B') == -1) {
            return new LinkDto("billing", label, title, new ScheduleUrl(context.contextPath(), "/billing")
                    .param("billRegion", settings.billRegion()).param("billForm", settings.billingDefaultView())
                    .param("hotclick", "").param("appointment_no", appointmentNo).param("status", status)
                    .param("demographic_no", String.valueOf(demographicNo)).param("providerview", column)
                    .param("user_no", self).param("apptProvider_no", column).param("xml_provider", column)
                    .param("appointment_date", date.toString()).param("start_time", paddedStart)
                    .param("bNewForm", "1").toString(), null, 1200, 800, null);
        }
        // A billed appointment offers to reverse the bill (the legacy page's CAISI "=B" variant is
        // never enabled there). A POST: the page confirms first, as the legacy onUnbilled does.
        String region = settings.billRegion().isEmpty() ? "ON" : settings.billRegion();
        return new LinkDto("unbill", "-" + label, title, new ScheduleUrl(context.contextPath(),
                "/billing/CA/" + ScheduleUrl.encode(region) + "/BillingDeleteWithoutNo")
                .param("status", status).param("appointment_no", appointmentNo).toString(),
                "unbilled", 720, 700, null);
    }

    private static void screenLinks(List<LinkDto> links, Appointment appointment, Demographic demographic,
                                    CellContext context) {
        ScheduleWorkspaceSettings.ScreenLinks screen = context.settings().screenLinks();
        String contextPath = context.contextPath();
        String demographicNo = String.valueOf(appointment.getDemographicNo());
        String appointmentNo = String.valueOf(appointment.getId());
        for (String form : screen.forms()) {
            links.add(new LinkDto("form", truncate(form, screen.nameLength()), form,
                    new ScheduleUrl(contextPath, "/form/forwardshortcutname").param("formname", form).param("formId", "0")
                            .param("provNo", appointment.getProviderNo()).param("parentAjaxId", "forms")
                            .param("demographic_no", demographicNo).param("appointmentNo", appointmentNo).toString(),
                    null, null, null, null));
        }
        for (ScheduleWorkspaceSettings.ScreenEForm eform : screen.eforms()) {
            links.add(new LinkDto("eform", truncate(eform.name(), screen.nameLength()), eform.name(),
                    new ScheduleUrl(contextPath, "/eform/efmformadd_data").param("fid", String.valueOf(eform.id()))
                            .param("demographic_no", demographicNo).param("appointment", appointmentNo).toString(),
                    null, null, null, null));
        }
        Provider owner = context.loggedInInfo().getLoggedInProvider();
        for (ScheduleWorkspaceSettings.ScreenQuickLink quickLink : screen.quickLinks()) {
            String url = quickLink.url();
            boolean hinExposed = AppointmentQuickLinks.exposesHealthNumber(url);
            AppointmentQuickLinks.Validation validation = AppointmentQuickLinks.validate(url);
            if (validation == AppointmentQuickLinks.Validation.VALID) {
                url = url.replace("${contextPath}", contextPath)
                        .replace("${demographicId}", ScheduleUrl.encode(demographicNo))
                        .replace("${appointmentId}", ScheduleUrl.encode(appointmentNo))
                        .replace("${providerId}", ScheduleUrl.encode(context.loggedInInfo().getLoggedInProviderNo()))
                        .replace("${providerOhip}", owner == null || owner.getOhipNo() == null ? "" : ScheduleUrl.encode(owner.getOhipNo().trim()))
                        .replace("${demographicHin}", demographic == null || demographic.getHin() == null ? ""
                                : ScheduleUrl.encode(demographic.getHin().trim()))
                        .replace("${demographicVer}", demographic == null || demographic.getVer() == null ? ""
                                : ScheduleUrl.encode(demographic.getVer().trim()));
                validation = AppointmentQuickLinks.validate(url, hinExposed);
            }
            if (validation == AppointmentQuickLinks.Validation.HTTPS_REQUIRED) {
                String explanation = context.messages().get("provider.providerpreference.js.quickLinkHttpsRequired",
                        "External quick links with a health number or version code require HTTPS.");
                links.add(new LinkDto("blockedQuickLink", truncate(quickLink.name(), screen.nameLength()),
                        explanation, null, null, null, null, null));
            }
            if (validation != AppointmentQuickLinks.Validation.VALID) {
                continue;
            }
            String title = hinExposed ? context.messages().get("schedule.workspace.healthNumberExposed",
                    "WARNING-The health number is exposed in $0").replace("$0", quickLink.name()) : quickLink.name();
            links.add(new LinkDto("quickLink", truncate(quickLink.name(), screen.nameLength()), title, url, null,
                    null, null, hinExposed ? Boolean.TRUE : null));
        }
    }

    /** The legacy cell's patient name: last, first (alias); pronoun, or the booking's own name. */
    static String name(Appointment appointment, Demographic demographic) {
        if (demographic == null) {
            return appointment.getName() == null ? "" : appointment.getName();
        }
        StringBuilder name = new StringBuilder()
                .append(UtilMisc.toUpperLowerCase(demographic.getLastName())).append(", ")
                .append(UtilMisc.toUpperLowerCase(demographic.getFirstName()));
        if (demographic.getAlias() != null && !demographic.getAlias().isEmpty()) {
            name.append(" (").append(UtilMisc.toUpperLowerCase(demographic.getAlias())).append(')');
        }
        if (demographic.getPronoun() != null && !demographic.getPronoun().isEmpty()) {
            name.append("; ").append(demographic.getPronoun());
        }
        return name.toString();
    }

    /**
     * A booking without a patient record as the legacy day sheet marks it, a dot and capitals: the name was
     * typed by hand, and must not pass for the registered patient of that name.
     */
    // FindSecBugs IMPROPER_UNICODE: capitals for display only; the result is compared with nothing and
    // decides nothing. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "capitals for display only; the result is compared with nothing and decides nothing")
    private static String unregisteredName(String name) {
        return "." + name.toUpperCase(Locale.ROOT);
    }

    /** The legacy hover line's time range: unpadded hours, padded minutes ({@code 9:00-9:14}). */
    static String range(LocalTime start, LocalTime end) {
        if (start == null || end == null) {
            return "";
        }
        return start.getHour() + ":" + String.format(Locale.ROOT, "%02d", start.getMinute()) + "-"
                + end.getHour() + ":" + String.format(Locale.ROOT, "%02d", end.getMinute());
    }

    /** The prevention warnings as lines: the text of each {@code [key=text]} entry. */
    static String preventionText(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return PREVENTION_ENTRY.matcher(raw).replaceAll("$1\n").strip();
    }

    /**
     * The legacy day sheet's roster marker: {@code $} for fee for service ({@code FS}), {@code #}
     * for not rostered ({@code NR}) or palliative ({@code PL}), compared without case as there.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value
    // (roster status code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of an internal/domain value "
                    + "(roster status code); not a security or authorization decision")
    private static BadgeDto rosterBadge(String roster, String title) {
        if ("FS".equalsIgnoreCase(roster)) {
            return new BadgeDto("feeForService", "$", title);
        }
        if ("NR".equalsIgnoreCase(roster) || "PL".equalsIgnoreCase(roster)) {
            return new BadgeDto("notRostered", "#", title);
        }
        return null;
    }

    /**
     * The patient's age, or {@code null} when the stored birth date is not a date: one such record must
     * not keep everyone else's schedule from loading.
     */
    private static String age(Demographic demographic, CellContext context) {
        try {
            return demographic.getAgeAsOf(ScheduleWallClock.date(context.today()), locale(context));
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static boolean birthday(Demographic demographic, LocalDate date) {
        String month = demographic.getMonthOfBirth();
        String day = demographic.getDateOfBirth();
        if (month == null || day == null) {
            return false;
        }
        try {
            return Integer.parseInt(month.trim()) == date.getMonthValue()
                    && Integer.parseInt(day.trim()) == date.getDayOfMonth();
        } catch (NumberFormatException notANumber) {
            return false;
        }
    }

    private static void line(List<TooltipLineDto> lines, String kind, String text) {
        if (text != null && !text.isEmpty()) {
            lines.add(new TooltipLineDto(kind, text));
        }
    }

    private static String truncate(String value, int length) {
        return value == null ? "" : length > 0 && value.length() > length ? value.substring(0, length) : value;
    }

    /**
     * The short letters' colour as CSS. {@code appointment_status.short_letter_colour} holds a
     * decimal RGB value and {@link ApptStatusData#getShortLetterColour()} turns it into unpadded hex:
     * 255 (blue) comes back as {@code #FF}, which is no CSS colour, and a negative ARGB value as eight
     * digits, which CSS would read as transparent. Pad and mask it to {@code #RRGGBB}; no colour, or
     * one that is not hex, is white, the legacy page's default.
     *
     * @param stored the value {@code ApptStatusData} gives, or {@code null}
     * @return a {@code #RRGGBB} colour
     */
    static String letterColour(String stored) {
        if (stored == null || !stored.matches("#[0-9A-Fa-f]{1,8}")) {
            return "#FFFFFF";
        }
        return String.format(Locale.ROOT, "#%06X", Integer.parseUnsignedInt(stored.substring(1), 16) & 0xFFFFFF);
    }

    /**
     * How many characters of a patient's name a cell shows: the provider's own limit
     * ({@code patientNameLength}) whenever it is set, otherwise the clinic's long length (11, or 25
     * with {@code APPT_SHOW_FULL_NAME=true}). That is what the legacy day sheet shows a provider
     * viewing their own schedule, and a group of three or four scheduled providers.
     *
     * <p>The legacy page also changes the length by how many providers of a group are scheduled
     * that day (30 for one, 20 for two, two letters for five or more). Those are not copied: a
     * workspace cell clips a name at its own width, and its tooltip always has the whole name.</p>
     *
     * @param settings the caller's settings
     * @return the limit, always positive
     */
    static int nameLength(ScheduleWorkspaceSettings settings) {
        if (settings.patientNameLength() > 0) {
            return settings.patientNameLength();
        }
        return Math.max(1, settings.longNameLength());
    }

    /** The page's locale, or the server's when the request named none, as {@link ScheduleMessages} reads it. */
    private static Locale locale(CellContext context) {
        Locale locale = context.request().locale();
        return locale == null ? Locale.getDefault() : locale;
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /**
     * What a cell may show.
     *
     * @param edit         {@code _appointment w}, in general and for the cell's patient: moves and
     *                     status changes
     * @param billing      {@code _billing r}: the billing link
     * @param doctorLink   {@code _appointment.doctorLink r}: Rx, version and roster markers, MRP colour
     * @param masterLink   {@code _masterLink r}: the master record link
     * @param programWrite {@code _program w}: the program referral link
     */
    public record CellRights(boolean edit, boolean billing, boolean doctorLink, boolean masterLink,
                             boolean programWrite) {
    }

    /**
     * The range a cell belongs to.
     *
     * @param contextPath       the application's context path
     * @param loggedInInfo      the caller
     * @param request           the validated request
     * @param settings          the caller's settings
     * @param sites             the view's sites
     * @param today             the clinic's current date
     * @param messages          the request locale's messages
     * @param rights            the caller's cell privileges
     * @param reasonLabels      the reason code labels
     * @param data              the range's patient data
     * @param nameLength        how many characters of a name a cell shows ({@link #nameLength}); {@code 0}
     *                          for the whole name
     * @param rxPath            the signed-in provider’s Rx entry path, resolved once per range
     */
    public record CellContext(String contextPath, LoggedInInfo loggedInInfo, ScheduleWorkspaceRequest request,
                              ScheduleWorkspaceSettings settings, ScheduleSiteScope sites, LocalDate today,
                              ScheduleMessages messages, CellRights rights, Map<Integer, String> reasonLabels,
                              ScheduleDayData data, int nameLength, String rxPath) {

        /**
         * @return the same range for a patient whose appointments the caller may read and not change:
         *         without the controls that the move and status actions would refuse
         */
        public CellContext withoutEdit() {
            return new CellContext(contextPath, loggedInInfo, request, settings, sites, today, messages,
                    new CellRights(false, rights.billing(), rights.doctorLink(), rights.masterLink(),
                            rights.programWrite()), reasonLabels, data, nameLength, rxPath);
        }
    }
}
