/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.io.IOException;
import java.util.Optional;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * The Schedule Workspace's read endpoints (#7452): {@code /schedule/workspace/events}, the range the
 * page asks for when the user navigates, and {@code /schedule/workspace/poll}, the same read on the
 * page's refresh timer. They differ only in the login filter: a poll does not count as activity, so
 * an open schedule does not keep an idle session alive.
 *
 * <p>GET or HEAD only (405 otherwise). The parameters are checked by
 * {@link ScheduleWorkspaceRequestValidator} (400 on a malformed or over-wide range); a missing
 * privilege, or a week or zoom for a provider the caller is not offered, is a
 * {@link SecurityException}, which the scheduling package answers with its 403 page. The answer is
 * {@link ScheduleRangeDto} as JSON, never cached.</p>
 *
 * @since 2026-12-21
 */
@Component(ScheduleWorkspaceEvents2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ScheduleWorkspaceEvents2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "scheduleWorkspaceEvents2Action";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient ScheduleWorkspaceRequestValidator validator;
    private final transient ScheduleRangeComposer rangeComposer;
    private final transient ScheduleViewContextLoader viewContextLoader;
    private final transient ScheduleClinicMessageLoader clinicMessageLoader;

    /**
     * @param validator           refuses a range the login may not read
     * @param rangeComposer       reads and composes the range
     * @param viewContextLoader   the session's group and site
     * @param clinicMessageLoader the clinic messages sent with every range
     */
    @Autowired
    public ScheduleWorkspaceEvents2Action(ScheduleWorkspaceRequestValidator validator,
                                         ScheduleRangeComposer rangeComposer,
                                         ScheduleViewContextLoader viewContextLoader,
                                         ScheduleClinicMessageLoader clinicMessageLoader) {
        this.validator = validator;
        this.rangeComposer = rangeComposer;
        this.viewContextLoader = viewContextLoader;
        this.clinicMessageLoader = clinicMessageLoader;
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
    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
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
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!"HEAD".equals(request.getMethod())) {
            response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/json serialized by Jackson from ScheduleRangeDto; nothing submitted is echoed raw
        }
        return NONE;
    }
}
