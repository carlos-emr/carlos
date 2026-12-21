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
import org.springframework.web.util.WebUtils;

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
@Component(ScheduleWorkspaceEventsAction.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ScheduleWorkspaceEventsAction extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "scheduleWorkspaceEventsAction";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient ScheduleWorkspaceRequestValidator validator;
    private final transient ScheduleRangeComposer rangeComposer;

    @Autowired
    public ScheduleWorkspaceEventsAction(ScheduleWorkspaceRequestValidator validator,
                                         ScheduleRangeComposer rangeComposer) {
        this.validator = validator;
        this.rangeComposer = rangeComposer;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        Optional<ScheduleWorkspaceRequest> validated = validator.validateRange(request, response);
        if (validated.isEmpty()) {
            return NONE;
        }
        ScheduleRangeDto range = rangeComposer.compose(validated.get(), viewContext(request));
        byte[] body = JSON.writeValueAsBytes(range);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!"HEAD".equals(request.getMethod())) {
            response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/json serialized by Jackson from ScheduleRangeDto; nothing submitted is echoed raw
        }
        return NONE;
    }

    /**
     * The session state a range depends on: the remembered site, the mobile schedule flag and a
     * schedule view chosen for this session only.
     */
    static ScheduleRangeComposer.ViewContext viewContext(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return new ScheduleRangeComposer.ViewContext(request.getContextPath(), null, false, null);
        }
        Object site;
        boolean mobile;
        Object group;
        // Under the lock the context action changes them under, so a read never pairs one
        // choice's site with another's group.
        synchronized (WebUtils.getSessionMutex(session)) {
            site = session.getAttribute("site_selected");
            mobile = session.getAttribute("mobileOptimized") != null;
            group = session.getAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP);
        }
        return new ScheduleRangeComposer.ViewContext(request.getContextPath(),
                site instanceof String name ? name : null, mobile, group instanceof String chosen ? chosen : null);
    }
}
