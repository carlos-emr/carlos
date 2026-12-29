/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.commn.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.util.ArrayList;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.util.WebUtils;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * @author Toby
 */


@PageController
public class BillingreferralEditController extends PageSupport {
    private final ProfessionalSpecialistDao psDao;
    private final SecurityInfoManager securityInfoManager;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    public BillingreferralEditController(ProfessionalSpecialistDao psDao, SecurityInfoManager securityInfoManager) {
        this.psDao = psDao;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/admin/ManageBillingReferral", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "list", view = "/WEB-INF/jsp/admin/billingreferralAdmin.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute BillingreferralEditForm form) throws Exception {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        String method = request.getParameter("method");
        if ("searchByNo".equals(method)) {
            return searchByNo(request, response, form);
        } else if ("searchBySpecialty".equals(method)) {
            return searchBySpecialty(request, response, form);
        } else if ("searchByName".equals(method)) {
            return searchByName(request, response, form);
        } else if ("modifyBatch".equals(method)) {
            return modifyBatch(request, response);
        } else if ("advancedSearch".equals(method)) {
            return advancedSearch(request, response);
        }
        return list(request, response);
    }

    public String list(HttpServletRequest request, HttpServletResponse response) {
        return directoryPage(request, response, null, null, null, null, null, true, "searchByName");
    }

    public String searchByNo(HttpServletRequest request, HttpServletResponse response, BillingreferralEditForm form) {
        return directoryPage(request, response, form.getSearch(), null, null, null, null, true, "searchByNo");
    }

    public String searchBySpecialty(HttpServletRequest request, HttpServletResponse response, BillingreferralEditForm form) {
        return directoryPage(request, response, null, null, null, form.getSearch(), null, true, "searchBySpecialty");
    }

    public String searchByName(HttpServletRequest request, HttpServletResponse response, BillingreferralEditForm form) {
        String[] names = (form.getSearch() == null ? "" : form.getSearch()).split(",", 2);
        return directoryPage(request, response, null, names[0].trim(), names.length == 2 ? names[1].trim() : "",
                null, null, true, "searchByName");
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String modifyBatch(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing write)");
        }
        boolean clear = "true".equals(request.getParameter("clear"));
        boolean checked = "true".equals(request.getParameter("checked"));
        Integer id = null;
        ProfessionalSpecialist specialist = null;
        if (!clear) {
            try {
                id = Integer.valueOf(request.getParameter("id"));
                if (id <= 0) throw new NumberFormatException();
            } catch (NumberFormatException invalid) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if (checked) {
                specialist = psDao.find(id.intValue());
                if (specialist == null) {
                    response.sendError(HttpServletResponse.SC_NOT_FOUND);
                    return NONE;
                }
            }
        }

        var session = request.getSession();
        List<ProfessionalSpecialist> checkedSpecs;
        synchronized (WebUtils.getSessionMutex(session)) {
            // Published lists are never mutated. Other tabs and in-flight PDF renders
            // can finish reading their snapshot while this request publishes the next one.
            @SuppressWarnings("unchecked")
            var previous = (List<ProfessionalSpecialist>) session.getAttribute(ReferralLabelChecklist.SELECTION);
            checkedSpecs = previous == null ? List.of() : previous;
            long revision = ReferralLabelChecklist.revision(session);
            String expected = request.getParameter("revision");
            final Integer referralId = id;
            boolean adding = !clear && checked && checkedSpecs.stream().noneMatch(entry -> referralId.equals(entry.getId()));
            if (expected != null && !Long.toString(revision).equals(expected)) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
            } else if (adding && checkedSpecs.size() >= PrintReferralLabelController.MAX_LABELS_PER_BATCH) {
                // Return the unchanged selection and revision so the browser can undo just this addition.
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            } else {
                checkedSpecs = clear ? new ArrayList<>() : new ArrayList<>(checkedSpecs);
                if (adding) {
                    checkedSpecs.add(specialist);
                } else if (!clear && !checked) {
                    checkedSpecs.removeIf(entry -> referralId.equals(entry.getId()));
                }
                // Advance even for a no-op: it supersedes an older request that may still arrive.
                revision = ReferralLabelChecklist.publish(session, checkedSpecs);
            }
            response.setHeader(ReferralLabelChecklist.REVISION_HEADER, Long.toString(revision));
        }

        ArrayNode arr = objectMapper.valueToTree(checkedSpecs);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().print(arr); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- JSON API response with application/json content-type

        return null;
    }

    public String advancedSearch(HttpServletRequest request, HttpServletResponse response) {
        String name = request.getParameter("nameQuery");
        String specialty = request.getParameter("specialtyQuery");
        String address = request.getParameter("addressQuery");
        boolean showHidden = "on".equals(request.getParameter("showHidden"));
        request.setAttribute("name", name);
        request.setAttribute("specialty", specialty);
        request.setAttribute("address", address);
        request.setAttribute("showHidden", showHidden);
        if (name != null && !name.isEmpty()) {
            try {
                Integer.valueOf(name);
                String normalizedReferral = name.startsWith("+") ? name.substring(1) : name;
                return directoryPage(request, response,
                        normalizedReferral, null, null, null, null, true, "searchByName");
            } catch (NumberFormatException _) {
                // Preserve the legacy fallback: nonnumeric or overflowing input is a name.
            }
        }
        String[] names = (name == null ? "" : name).split(",", 2);
        return directoryPage(request, response, null, names[0].trim(), names.length == 2 ? names[1].trim() : "",
                specialty, address, showHidden, "searchByName");
    }

    private String directoryPage(HttpServletRequest request, HttpServletResponse response,
            String referral, String last, String first, String specialty,
            String address, boolean includeHidden, String searchBy) {
        int requestedPage;
        try { requestedPage = io.github.carlos_emr.carlos.utility.ServerTablePage.requested(request); }
        catch (IllegalArgumentException invalidPage) {
            response.setStatus(400);
            return NONE;
        }
        var page = psDao.findDirectoryPage(referral, last, first, specialty, address, includeHidden, requestedPage);
        request.setAttribute("referrals", page.getRows());
        java.util.Set<Integer> selectedIds = new java.util.HashSet<>();
        var session = request.getSession();
        Object selected;
        synchronized (WebUtils.getSessionMutex(session)) {
            selected = session.getAttribute(ReferralLabelChecklist.SELECTION);
            request.setAttribute("labelChecklist", selected);
            request.setAttribute("labelChecklistRevision", ReferralLabelChecklist.revision(session));
        }
        if (selected instanceof List<?> rows) {
            for (Object row : rows) if (row instanceof ProfessionalSpecialist specialist) selectedIds.add(specialist.getId());
        }
        request.setAttribute("selectedReferralIds", selectedIds);
        request.setAttribute("searchBy", searchBy);
        java.util.Map<String, String[]> parameters = new java.util.LinkedHashMap<>();
        for (String key : List.of("method", "search", "nameQuery", "specialtyQuery", "addressQuery", "showHidden")) {
            if (request.getParameterValues(key) != null) parameters.put(key, request.getParameterValues(key));
        }
        io.github.carlos_emr.carlos.utility.ServerTablePage.publish(request, page,
                "/admin/ManageBillingReferral", "get", parameters);
        return "list";
    }
}
