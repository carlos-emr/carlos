/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
@PageController
public class ScheduleWorkspaceEventsController extends PageSupport {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient ScheduleWorkspaceRequestValidator validator;
    private final transient ScheduleRangeComposer rangeComposer;
    private final transient ScheduleViewContextLoader viewContextLoader;
    private final transient ScheduleClinicMessageLoader clinicMessageLoader;
    private final transient ScheduleViewAuditService auditService;

    /**
     * @param validator           refuses a range the login may not read
     * @param rangeComposer       reads and composes the range
     * @param viewContextLoader   the session's group and site
     * @param clinicMessageLoader the clinic messages sent with every range
     * @param auditService        records who was shown to whom
     */
    @Autowired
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

    /**
     * Writes the range asked for as JSON, or lets the validator answer instead.
     *
     * <p>{@link ScheduleWorkspaceRequestValidator#validateRange} checks the method and the
     * parameters and writes the 405 or 400 itself; then nothing else is written. Otherwise the range
     * is composed with the session's view (its site, mobile flag and group, read as one snapshot by
     * {@link ScheduleViewContextLoader}) and written with {@code Cache-Control: no-store}; a
     * {@code HEAD} gets the headers only.</p>
     *
     * @return {@link #NONE} always: the response is written here, never through a result
     * @throws IOException       when the response cannot be written
     * @throws SecurityException without a session or a schedule read privilege (the validator), or
     *                           for a week or zoom of a provider the caller's view does not offer
     *                           (the composer)
     */
    // The page refreshes itself through poll, which LoginFilter does not count as activity.
    @RequestMapping(path = {"/schedule/workspace/events", "/schedule/workspace/poll"},
            method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        Optional<ScheduleWorkspaceRequest> validated = validator.validateRange(request, response);
        if (validated.isEmpty()) {
            return NONE;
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
        audit(request, ContainerRequestPath.of(request).endsWith("/poll"), validated.get(), range);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!"HEAD".equals(request.getMethod())) {
            response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/json serialized by Jackson from ScheduleRangeDto; nothing submitted is echoed raw
        }
        return NONE;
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
