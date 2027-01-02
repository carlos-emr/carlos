/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The JSON answer of {@code /schedule/workspace/events} (#7452): everything one calendar range needs,
 * already filtered by privilege and site.
 *
 * <p>Times are offset-free wall-clock ISO strings ({@code yyyy-MM-ddTHH:mm:ss}); every end is
 * exclusive. Text is sent as plain text and the page writes it with {@code textContent}, never as
 * markup. URLs are application paths built and encoded here; the page only opens them.</p>
 *
 * @param mode          the view ({@code day}, {@code week}, {@code month} or {@code timeline})
 * @param start         the first date covered, {@code yyyy-MM-dd}
 * @param end           the day after the last date covered
 * @param today         the clinic's current date, for the booking rules
 * @param now           the clinic's current time, for the current-time line: the computer's own clock may
 *                      be wrong or in another time zone
 * @param slotMinutes   the day sheet's slot length
 * @param slotMinTime   the first slot, {@code HH:mm:ss}
 * @param slotMaxTime   the end of the last slot, {@code HH:mm:ss} (may be {@code 24:00:00})
 * @param canEdit       the caller may move appointments and change their status ({@code _appointment w})
 * @param resources     the provider columns, in order
 * @param appointments  the appointments drawn
 * @param templates     the template strip intervals
 * @param shifts        the month view's provider shifts
 * @param holidays      the clinic holidays in the range
 * @param selection     the group and site this range was read for, and the week view's providers
 * @param clinicMessages the clinic messages now active, added by the controller that answers the read
 * @param warnings      tokens of auxiliary data that could not be read (for example
 *                      {@code preventions}); the schedule itself is complete
 * @since 2026-12-21
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ScheduleRangeDto(String mode, String start, String end, String today, String now, int slotMinutes,
                               String slotMinTime, String slotMaxTime, boolean canEdit,
                               List<ResourceDto> resources, List<AppointmentEventDto> appointments,
                               List<TemplateEventDto> templates, List<ShiftEventDto> shifts,
                               List<HolidayDto> holidays, SelectionDto selection,
                               ClinicMessagesDto clinicMessages, List<String> warnings) {

    /**
     * @param messages the clinic messages now active
     * @return this range with them
     */
    public ScheduleRangeDto withClinicMessages(ClinicMessagesDto messages) {
        return new ScheduleRangeDto(mode, start, end, today, now, slotMinutes, slotMinTime, slotMaxTime, canEdit, resources,
                appointments, templates, shifts, holidays, selection, messages, warnings);
    }

    /**
     * What the range was read for. Another tab of the same session can change it, so the page
     * compares it with its own selectors.
     *
     * @param group         the group selector's value ({@code _grp_<group>}, a provider number or
     *                      {@code .default})
     * @param site          the selected site, or {@code none}
     * @param weekProviders the providers the week view can switch to: the group's, and the one shown;
     *                      {@code null} in every other view
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SelectionDto(String group, String site, List<WeekProviderDto> weekProviders) {
    }

    /**
     * A provider the week view can show.
     *
     * @param id   the provider number
     * @param name the provider's name
     */
    public record WeekProviderDto(String id, String name) {
    }

    /**
     * The clinic messages.
     *
     * @param messages the active ones, in the legacy order
     * @param failed   whether they could not be read
     */
    public record ClinicMessagesDto(List<ClinicMessageDto> messages, boolean failed) {
    }

    /**
     * One clinic message.
     *
     * @param dismissKey the {@code sessionStorage} key that hides it once dismissed; the legacy
     *                   schedule writes the same key, so dismissing it on either page hides it on both
     * @param text       the message
     */
    public record ClinicMessageDto(String dismissKey, String text) {
    }

    /**
     * A provider column.
     *
     * @param id    the provider number
     * @param title the provider's name
     * @param order the column position
     * @param self  the caller's own column
     * @param days  the column's header state on each date covered (one date in the day views,
     *              each weekday in the week view, none in the month view)
     * @param links the header's links (day sheet, search, flip view); the zoom and week buttons
     *              are the page's own
     */
    public record ResourceDto(String id, String title, int order, boolean self, List<ColumnDayDto> days,
                              List<LinkDto> links) {
    }

    /**
     * A provider's header on one date.
     *
     * @param date      the date
     * @param scheduled the provider has an available schedule that day (otherwise the legacy header
     *                  reads "not on schedule" and the column is greyed)
     * @param count     appointments counted in the header (cancelled, no-show, unassigned and
     *                  other-site appointments excluded, as on the legacy header)
     * @param slotMinutes the column's own slot length; beside a provider with shorter slots it is
     *                  longer than the range's {@code slotMinutes}, and not always a multiple of it
     *                  (15 beside 10)
     * @param site      the site the provider works at that day, in a multisite clinic and when the caller is
     *                  offered it
     * @param siteShort its short name, empty when it has none
     * @param siteColour its colour, when it has one a page can use
     */
    public record ColumnDayDto(String date, boolean scheduled, int count, int slotMinutes, String site,
                               String siteShort, String siteColour) {
    }

    /**
     * An appointment. For a patient the caller may not see ({@code restricted}) only the id, column,
     * times and {@code restricted} are sent: no name, reason, status or link.
     *
     * @param id                 the appointment number as text
     * @param resourceId         the provider column
     * @param start              first minute
     * @param end                exclusive end
     * @param restricted         the patient is hidden from the caller
     * @param editable           the caller may drag it (write privilege, for this patient too,
     *                           both times stored, ending on its own date, not restricted)
     * @param valid              both its times are stored
     * @param appointmentNo      the appointment number
     * @param demographicNo      the patient number, {@code 0} for an unassigned booking
     * @param editVersion        the version to echo when moving it
     * @param status             the stored status
     * @param nextStatus         the status a click moves it to, empty when none or when the caller may
     *                           not change it
     * @param statusTitle        the status's localized name
     * @param statusIcon         the status icon's path, relative to the context
     * @param shortLetters       the status's short letters, when the clinic shows them
     * @param shortLetterColour  their colour
     * @param background         the status colour
     * @param name               the patient's name as the legacy cell shows it
     * @param age                the patient's age today
     * @param reason             reason code label and reason text (with the type when configured)
     * @param type               the appointment type
     * @param notes              the appointment notes
     * @param urgency            the urgency ({@code critical} shows a warning icon)
     * @param site               the appointment's site
     * @param siteColour         its colour
     * @param doctorColour       the colour of the patient's MRP, when the clinic shows it
     * @param cancelled          cancelled or no-show
     * @param billed             billed
     * @param birthday           the patient's birthday is today
     * @param badges             the small markers after the name
     * @param tooltip            the hover lines, in the legacy order
     * @param links              the cell's links
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AppointmentEventDto(String id, String resourceId, String start, String end, boolean restricted,
                                      boolean editable, boolean valid, Integer appointmentNo,
                                      Integer demographicNo, String editVersion, String status, String nextStatus,
                                      String statusTitle, String statusIcon, String shortLetters,
                                      String shortLetterColour, String background, String name, String age,
                                      String reason, String type, String notes, String urgency, String site,
                                      String siteColour, String doctorColour, Boolean cancelled, Boolean billed,
                                      Boolean birthday, List<BadgeDto> badges, List<TooltipLineDto> tooltip,
                                      List<LinkDto> links) {
    }

    /**
     * A marker after the patient's name.
     *
     * @param kind  {@code tickler}, {@code alert}, {@code notes}, {@code version}, {@code feeForService},
     *              {@code notRostered}, {@code prevention} or {@code urgent}
     * @param text  the marker's text ({@code !}, {@code A}, {@code N}, {@code *}, {@code $}, {@code #})
     * @param title the hover text
     */
    public record BadgeDto(String kind, String text, String title) {
    }

    /**
     * One hover line.
     *
     * @param kind {@code name}, {@code time}, {@code type}, {@code reason}, {@code notes},
     *             {@code tickler}, {@code alert}, {@code patientNotes} or {@code prevention}; all but
     *             {@code name} and {@code time} are hidden while the provider's reasons are hidden
     * @param text the line's text
     */
    public record TooltipLineDto(String kind, String text) {
    }

    /**
     * A link the page opens.
     *
     * @param kind    what it opens ({@code edit}, {@code encounter}, {@code billing}, {@code master},
     *                {@code rx}, {@code tickler}, {@code program}, {@code eform}, {@code form},
     *                {@code quickLink}, {@code blockedQuickLink}, {@code week}, {@code daySheet}, {@code search},
     *                {@code flip})
     * @param label   the link text
     * @param title   the hover text
     * @param url     the application path (with context) or, for a clinic quick link, the
     *                configured web address. A blocked quick link has no URL.
     * @param window  the window name, or {@code null} for the popup default
     * @param width   the popup width
     * @param height  the popup height
     * @param warning the link exposes a health number
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LinkDto(String kind, String label, String title, String url, String window, Integer width,
                          Integer height, Boolean warning) {
    }

    /**
     * A template strip interval.
     *
     * @param resourceId    the provider column
     * @param start         first minute
     * @param end           exclusive end
     * @param code          the template code letter
     * @param description   its description
     * @param colour        its colour
     * @param confirm       its booking rule
     * @param duration      the appointment length it books
     * @param allowDay      the date is today (the {@code Day} and {@code Onc} rules)
     * @param allowWeek     the date is within the next week (the {@code Wk} rule)
     * @param periodMinutes the template's slice length
     */
    public record TemplateEventDto(String resourceId, String start, String end, String code, String description,
                                   String colour, String confirm, int duration, boolean allowDay,
                                   boolean allowWeek, int periodMinutes) {
    }

    /**
     * A provider's working day in the month view, as the legacy month cell lists it.
     *
     * @param resourceId the provider
     * @param title      the provider's name as the month cell prints it ({@code Last,First}, at most
     *                   15 characters)
     * @param date       the date
     * @param template   the schedule template applied that day
     * @param site       the day's site in a multisite clinic, when the view shows it; otherwise
     *                   {@code null}
     * @param siteShort  the site's short name
     * @param siteColour the site's colour
     */
    public record ShiftEventDto(String resourceId, String title, String date, String template, String site,
                                String siteShort, String siteColour) {
    }

    /**
     * A clinic holiday.
     *
     * @param date the date
     * @param name its name
     */
    public record HolidayDto(String date, String name) {
    }
}
