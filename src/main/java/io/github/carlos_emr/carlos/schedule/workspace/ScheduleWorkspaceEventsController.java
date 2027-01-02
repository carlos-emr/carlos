/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.schedule.service.ScheduleViewAuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * The Schedule Workspace's read endpoints (#7452): {@code /schedule/workspace/events}, the range the
 * page asks for when the user navigates, and {@code /schedule/workspace/poll}, the same read on the
 * page's refresh timer. They differ in the login filter, where a poll does not count as activity, so
 * an open schedule does not keep an idle session alive; and in the audit trail, where a poll is not a
 * view someone opened ({@link ScheduleViewAuditService}).
 *
 * <p>GET or HEAD only (405 otherwise). The parameters are checked by
 * {@link ScheduleWorkspaceRequestValidator} (400 on a malformed or over-wide range); a missing
 * privilege, or a week or zoom for a provider the caller is not offered, is a
 * {@link SecurityException}, which the scheduling package answers with its 403 page. The answer is
 * {@link ScheduleRangeDto} as JSON, never cached.</p>
 *
 * @since 2026-12-21
 */
@Controller
public class ScheduleWorkspaceEventsController {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ScheduleWorkspaceRequestValidator validator;
    private final ScheduleRangeComposer rangeComposer;
    private final ScheduleViewContextLoader viewContextLoader;
    private final ScheduleClinicMessageLoader clinicMessageLoader;
    private final ScheduleViewAuditService auditService;

    /**
     * @param validator           refuses a range the login may not read
     * @param rangeComposer       reads and composes the range
     * @param viewContextLoader   the session's group and site
     * @param clinicMessageLoader the clinic messages sent with every range
     * @param auditService        records who was shown to whom
     */
    public ScheduleWorkspaceEventsController(ScheduleWorkspaceRequestValidator validator,
                                         ScheduleRangeComposer rangeComposer,
                                         ScheduleViewContextLoader viewContextLoader,
                                         ScheduleClinicMessageLoader clinicMessageLoader,
                                         ScheduleViewAuditService auditService) {
        this.validator = validator;
        this.rangeComposer = rangeComposer;
        this.viewContextLoader = viewContextLoader;
        this.clinicMessageLoader = clinicMessageLoader;
        this.auditService = auditService;
    }

    /** The range that the user has gone to. */
    @GetMapping("/schedule/workspace/events")
    @RequiresPrivilege("_appointment")
    public void show(HttpServletRequest request, HttpServletResponse response) throws IOException {
        answer(request, response, false);
    }

    /** The page refreshes itself here. {@code LoginFilter} does not count it as activity. */
    @GetMapping("/schedule/workspace/poll")
    @RequiresPrivilege("_appointment")
    public void refresh(HttpServletRequest request, HttpServletResponse response) throws IOException {
        answer(request, response, true);
    }

    /**
     * Writes the range asked for as JSON, or lets the validator answer instead.
     *
     * <p>{@link ScheduleWorkspaceRequestValidator#validateRange} checks the method and the
     * parameters and writes the 405 or 400 itself; then nothing else is written. Otherwise the range
     * is composed with the session's view (its site, mobile flag and group, read as one snapshot by
     * {@link ScheduleViewContextLoader}) and written with {@code Cache-Control: no-store}; a
     * {@code HEAD} gets the headers only.</p>
     *
     * @throws IOException       when the response cannot be written
     * @throws SecurityException without a session or a schedule read privilege (the validator), or
     *                           for a week or zoom of a provider the caller's view does not offer
     *                           (the composer)
     */
    private void answer(HttpServletRequest request, HttpServletResponse response, boolean refresh) throws IOException {
        Optional<ScheduleWorkspaceRequest> validated = validator.validateRange(request, response);
        if (validated.isEmpty()) {
            return;
        }
        ScheduleRangeDto range = rangeComposer.compose(validated.get(),
                viewContextLoader.load(request, validated.get().providerNo()));
        HttpSession session = request.getSession(false);
        // Null only when it ended since the validator read the login from it: nothing is started here.
        if (session != null) {
            String site = range.selection().site();
            range = range.withClinicMessages(clinicMessageLoader.load(validated.get().loggedInInfo(),
                    ScheduleRangeComposer.ALL_SITES.equals(site) ? null : site, session.getCreationTime()));
        }
        byte[] body = JSON.writeValueAsBytes(range);
        audit(request, refresh, validated.get(), range);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!"HEAD".equals(request.getMethod())) {
            response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/json serialized by Jackson from ScheduleRangeDto; nothing submitted is echoed raw
        }
    }

    /** Before the answer is written: patients who may have been seen are on record even if it breaks off. */
    private void audit(HttpServletRequest request, boolean refresh, ScheduleWorkspaceRequest asked, ScheduleRangeDto range) {
        if (asked.mode() == ScheduleWorkspaceMode.MONTH) {
            // Shifts and holidays only: it shows no patient.
            return;
        }
        ScheduleViewAuditService.View view = new ScheduleViewAuditService.View("workspace", asked.mode().parameter(),
                asked.start(), asked.end().minusDays(1),
                range.resources().stream().map(ScheduleRangeDto.ResourceDto::id).toList());
        // A visit whose patient is hidden from the caller has no patient number here: nobody was shown.
        List<Integer> patients = range.appointments().stream()
                .map(ScheduleRangeDto.AppointmentEventDto::demographicNo).filter(Objects::nonNull).toList();
        if (refresh) {
            auditService.recordRefreshed(request, asked.loggedInInfo(), view, patients);
        } else {
            auditService.recordOpened(request, asked.loggedInInfo(), view, patients);
        }
    }
}
