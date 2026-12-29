/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Query;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import java.util.UUID;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Administration review and the sole mutator, a per-list acknowledgment. */
@PageController
public class PhoneReviewController extends PageSupport {
    private final transient SecurityInfoManager security;
    private final transient PhoneReviewDao dao;
    private final transient ClinicDAO clinics;

    public PhoneReviewController() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(PhoneReviewDao.class),
                SpringUtils.getBean(ClinicDAO.class));
    }

    PhoneReviewController(SecurityInfoManager security, PhoneReviewDao dao, ClinicDAO clinics) {
        this.security = security;
        this.dao = dao;
        this.clinics = clinics;
    }

    @RequestMapping(path = "/admin/phoneReview", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/phoneReview.jsp")
    public String execute() throws IOException {
        var request = CurrentRequest.getRequest();
        var response = CurrentRequest.getResponse();
        var login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!security.hasPrivilege(login, "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        response.setHeader("Cache-Control", "no-store");
        String method = Objects.toString(request.getParameter("method"), "view");
        boolean mark = "markSeen".equals(method);
        if (!mark && !"view".equals(method)) return error(response, 400);
        String verb = mark ? "POST" : "GET";
        if (!verb.equals(request.getMethod())) {
            response.setHeader("Allow", verb);
            return error(response, 405);
        }
        boolean write = security.hasPrivilege(login, "_admin", "w", null);
        if (mark && !write) throw new SecurityException("missing required sec object (_admin)");
        Query query;
        try {
            query = new Query(ListName.valueOf(Objects.toString(request.getParameter("list"), "toReview")),
                    Integer.parseInt(Objects.toString(request.getParameter("page"), "1")),
                    "1".equals(request.getParameter("includeDeleted")), "1".equals(request.getParameter("group")),
                    "1".equals(request.getParameter("history")), emptyToNull(request.getParameter("table")),
                    request.getParameter("record"));
        } catch (IllegalArgumentException invalid) {
            return error(response, 400);
        }
        if (mark) return markSeen(request, response, query.list());

        LogAction.log("read", "phone review", null, request);
        boolean demographic = security.hasPrivilegeReadOnly(login, "_demographic", "r", null);
        String managed = null;
        if (write && "clinic".equals(query.table()) && query.record() != null && Integer.parseInt(query.record()) > 0) {
            var clinic = clinics.getClinic();
            if (clinic != null) managed = Objects.toString(clinic.getId(), null);
        }
        // Grouping and archive history can encounter the same chart many times.
        // Keep decisions for this request only.
        var decisions = new java.util.HashMap<String, Boolean>();
        var model = dao.page(query, write, demographic, id -> decisions.computeIfAbsent(id,
                chart -> security.hasPrivilegeReadOnly(login, "_demographic", "r", chart)
                        && security.isAllowedAccessToPatientRecord(login, Integer.valueOf(chart))), managed);
        if (query.record() != null && model.rows().isEmpty()) return error(response, 404);
        if (write && query.list().notes() && !query.history() && model.through() > 0) {
            String token = UUID.randomUUID().toString();
            request.getSession().setAttribute(query.list().marker(), new Seen(token, model.through()));
            request.setAttribute("seenToken", token);
        }
        request.setAttribute("phoneReview", model);
        return SUCCESS;
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    /** Never take the archive high-water mark from the request. */
    private record Seen(String token, long through) implements java.io.Serializable {}

    private String markSeen(HttpServletRequest request, HttpServletResponse response, ListName list) throws IOException {
        if (!list.notes()) return error(response, 400);
        var session = request.getSession();
        if (!(session.getAttribute(list.marker()) instanceof Seen seen)
                || !seen.token().equals(request.getParameter("seenToken"))) return error(response, 400);
        dao.markSeen(list, seen.through());
        session.removeAttribute(list.marker());
        response.sendRedirect(request.getContextPath() + "/admin/phoneReview?method=view&list=" + list.name());
        return NONE;
    }

    private static String error(HttpServletResponse response, int status) throws IOException {
        response.sendError(status);
        return NONE;
    }
}
