/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Checks a drag or resize from the Schedule Workspace before it is stored (#7452).
 *
 * <p>The page sends the appointment, the version it drew, the new interval (ISO local times, the end
 * exclusive) and the target provider column. The rules, in order:</p>
 * <ol>
 *   <li>every field is well formed, the version included (a move is never last-writer-wins): 400;</li>
 *   <li>the target column is one the caller's own selector offers: 403;</li>
 *   <li>the interval is not empty and ends on the day it starts, as an appointment row stores one
 *       date: 422 {@code crossesMidnight};</li>
 *   <li>the target slot's template rule, as the legacy booking prompt: a same-day ({@code Day}) or
 *       same-week ({@code Wk}) code refuses a date outside its window (422 {@code templateSameDay}
 *       or {@code templateSameWeek}); a {@code Yes} code, or an on-call ({@code Onc}) code on another
 *       day, needs the user's confirmation;</li>
 *   <li>an overlap with another active appointment of the target provider needs the user's
 *       confirmation.</li>
 * </ol>
 * <p>A move that needs confirming is refused with 428 and the list of what to confirm; the page asks
 * once and sends the move again with {@code acknowledged=1}.</p>
 *
 * @since 2026-12-21
 */
@Component
public class ScheduleMoveValidator {

    private static final Pattern APPOINTMENT_NO = Pattern.compile("[1-9]\\d{0,9}");
    private static final Pattern PROVIDER_NO = Pattern.compile("[A-Za-z0-9._-]{1,32}");
    private static final Pattern VERSION = Pattern.compile("[A-Za-z0-9:._+-]{1,64}");
    private static final Pattern LOCAL_DATE_TIME = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(:\\d{2})?");
    private static final int PRECONDITION_REQUIRED = 428;
    private static final int UNPROCESSABLE = 422;

    private final ScheduleWorkspaceSettingsLoader settingsLoader;
    private final ScheduleResourceResolver resourceResolver;
    private final ScheduleTemplateComposer templateComposer;
    private final OscarAppointmentDao appointmentDao;
    private final Clock clock;

    @Autowired
    public ScheduleMoveValidator(ScheduleWorkspaceSettingsLoader settingsLoader,
                                 ScheduleResourceResolver resourceResolver,
                                 ScheduleTemplateComposer templateComposer, OscarAppointmentDao appointmentDao) {
        this(settingsLoader, resourceResolver, templateComposer, appointmentDao, Clock.systemDefaultZone());
    }

    ScheduleMoveValidator(ScheduleWorkspaceSettingsLoader settingsLoader, ScheduleResourceResolver resourceResolver,
                          ScheduleTemplateComposer templateComposer, OscarAppointmentDao appointmentDao, Clock clock) {
        this.settingsLoader = settingsLoader;
        this.resourceResolver = resourceResolver;
        this.templateComposer = templateComposer;
        this.appointmentDao = appointmentDao;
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
        String acknowledged = request.getParameter("acknowledged");
        // Ten digits fit the pattern but not always an int: past Integer.MAX_VALUE is malformed
        // (400), never a NumberFormatException from the parse below.
        if (appointmentNo == null || !APPOINTMENT_NO.matcher(appointmentNo).matches()
                || Long.parseLong(appointmentNo) > Integer.MAX_VALUE
                || version == null || !VERSION.matcher(version).matches()
                || providerNo == null || !PROVIDER_NO.matcher(providerNo).matches()
                || start == null || end == null
                || (acknowledged != null && !"0".equals(acknowledged) && !"1".equals(acknowledged))) {
            return Result.refused(400, "badRequest");
        }

        ScheduleWorkspaceSettings settings = settingsLoader.load(loggedInInfo.getLoggedInProviderNo())
                .withMyGroupNo(view.sessionGroup());
        ScheduleSiteScope sites = resourceResolver.siteScope(loggedInInfo, view.rememberedSite(), settings.multisites());
        if (!resourceResolver.mayView(loggedInInfo, settings, sites, view.mobile(), providerNo)) {
            return Result.refused(403, "forbidden");
        }
        Optional<ScheduleWallClock.Stored> stored = ScheduleWallClock.write(start, end);
        if (stored.isEmpty()) {
            return Result.refused(UNPROCESSABLE, "crossesMidnight");
        }
        int id = Integer.parseInt(appointmentNo);
        LocalDate date = start.toLocalDate();
        LocalDate today = LocalDate.now(clock);
        List<String> confirm = new ArrayList<>();
        Optional<ScheduleReferenceLoader.TemplateCode> code = templateComposer.codeAt(providerNo, date,
                start.toLocalTime());
        if (code.isPresent()) {
            String rule = code.get().confirm();
            if ("Day".equals(rule) && !date.equals(today)) {
                return Result.refused(UNPROCESSABLE, "templateSameDay");
            }
            if ("Wk".equals(rule) && !date.isBefore(today.plusDays(7))) {
                return Result.refused(UNPROCESSABLE, "templateSameWeek");
            }
            if ("Yes".equals(rule)) {
                confirm.add("confirmBooking");
            } else if ("Onc".equals(rule) && !date.equals(today)) {
                confirm.add("confirmOnCall");
            }
        }
        if (overlaps(id, providerNo, date, start.toLocalTime(), end)) {
            confirm.add("overlap");
        }
        if (!confirm.isEmpty() && !"1".equals(acknowledged)) {
            return new Result(null, PRECONDITION_REQUIRED, "confirm", List.copyOf(confirm));
        }
        return new Result(new Move(id, version, providerNo, stored.get()), 200, null, null);
    }

    /** Whether the new interval meets another active appointment of the target provider that day. */
    private boolean overlaps(int id, String providerNo, LocalDate date, LocalTime start, LocalDateTime end) {
        LocalDateTime from = date.atTime(start);
        for (Appointment other : appointmentDao.findByProvidersAndDateRange(List.of(providerNo),
                ScheduleWallClock.date(date), ScheduleWallClock.date(date), 0, null)) {
            String status = other.getStatus() == null ? "" : other.getStatus().trim();
            if (other.getId() == null || other.getId() == id
                    || ScheduleAppointmentComposer.CANCELLED_STATUSES.contains(status)) {
                continue;
            }
            ScheduleWallClock.Interval interval = ScheduleWallClock.read(date,
                    ScheduleWallClock.localTime(other.getStartTime()), ScheduleWallClock.localTime(other.getEndTime()));
            if (interval.start().isBefore(end) && from.isBefore(interval.end())) {
                return true;
            }
        }
        return false;
    }

    private static LocalDateTime dateTime(String value) {
        if (value == null || !LOCAL_DATE_TIME.matcher(value).matches()) {
            return null;
        }
        LocalDateTime parsed = ScheduleWallClock.parse(value);
        return parsed == null || parsed.getYear() < 1900 || parsed.getYear() > 2999 ? null : parsed;
    }

    /**
     * A move that passed every rule.
     *
     * @param appointmentNo the appointment
     * @param editVersion   the version the page drew
     * @param providerNo    the target provider
     * @param stored        the date and times to store
     */
    public record Move(int appointmentNo, String editVersion, String providerNo, ScheduleWallClock.Stored stored) {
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
