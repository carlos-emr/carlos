/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.Map;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class FrmBCAR2020Controller extends PageSupport {
    private final transient FormBCAR2020Dao bcar2020Dao;
    private final transient BCAR2020FormSaveService formSaveService;
    private final transient SecurityInfoManager securityInfoManager;

    public FrmBCAR2020Controller(FormBCAR2020Dao bcar2020Dao, BCAR2020FormSaveService formSaveService,
            SecurityInfoManager securityInfoManager) {
        this.bcar2020Dao = bcar2020Dao;
        this.formSaveService = formSaveService;
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/form/BCAR2020")
    @RequiresSignIn("checks _form and _demographic for the patient")
    @Outcome(name = "pg1", view = "/WEB-INF/jsp/form/formBCAR2020pg1.jsp")
    @Outcome(name = "exit", view = "/WEB-INF/jsp/encounter/close.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if ("saveAndExit".equals(request.getParameter("method"))) {
            return saveAndExit(request, response);
        }
        if ("save".equals(request.getParameter("method"))) {
            return save(request, response);
        }
        if ("print".equals(request.getParameter("method"))) {
            return print(request, response);
        }
        String patient = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(request.getParameter("demographic_no"));
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (patient == null || !securityInfoManager.hasPrivilege(actor, "_form", "r", patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(actor, Integer.valueOf(patient))) {
            throw new SecurityException("BC-AR access denied");
        }
        return "pg1";
    }

    /**
     * Stores the form and closes its window ({@code exit}, encounter/close.jsp). It does not redirect: a redirect
     * already sent by {@link #save} would have committed the response before the close page (issue #4919).
     */
    public String saveAndExit(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return savePage(request, response, true);
    }

    /** Stores the form and shows the page it was asked to go to next ({@code forwardTo}). */
    public String save(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return savePage(request, response, false);
    }

    private boolean acceptsPost(HttpServletRequest request, HttpServletResponse response) {
        if ("POST".equals(request.getMethod())) return true;
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return false;
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "The target uses a validated BC-AR page and IDs from the committed header.")
    private String savePage(HttpServletRequest request, HttpServletResponse response, boolean exit) throws Exception {
        if (!acceptsPost(request, response)) return NONE;
        try {
            String next = persistForm(request);
            if (exit) return "exit";
            response.sendRedirect(request.getContextPath() + next);
        } catch (StaleFormRevisionException stale) {
            LegacyFormRefusal.reject(request, response, stale);
        }
        return NONE;
    }

    /**
     * The extensionless route of a BC-AR 2020 page: 1 to 5, or 6 for Attachments. The pages live under WEB-INF and
     * are served only at these routes; the public {@code formBCAR2020pg<N>.jsp} addresses no longer exist.
     */
    static String pageRoute(int pageNo) {
        return pageNo == 6 ? "/form/formBCAR2020Attachments" : "/form/formBCAR2020pg" + pageNo;
    }

    /** Stores a new version of the form from the request and returns the application path of the next page. */
    private String persistForm(HttpServletRequest request) throws Exception {
        int formId = StringUtils.isNotEmpty(request.getParameter("formId")) ? Integer.parseInt(request.getParameter("formId")) : 0;
        int demographicNo = StringUtils.isNotEmpty(request.getParameter("demographicNo")) ? Integer.parseInt(request.getParameter("demographicNo")) : 0;
        int page = StringUtils.isNotEmpty(request.getParameter("pageNo")) ? Integer.parseInt(request.getParameter("pageNo")) : 1;
        int forwardTo = StringUtils.isNotEmpty(request.getParameter("forwardTo")) ? Integer.parseInt(request.getParameter("forwardTo")) : page;
        if (page < 1 || page > 6 || forwardTo < 1 || forwardTo > 6) {
            throw new IllegalArgumentException("Unknown BC-AR page");
        }
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        Map<String, String> values = new HashMap<>();
        for (String key : request.getParameterMap().keySet()) {
            values.put(key, request.getParameter(key));
        }
        FormBCAR2020 saved = formSaveService.saveVersion(actor, formId, demographicNo, page, values);
        return pageRoute(forwardTo) + "?demographic_no=" + demographicNo + "&formId=" + saved.getId()
                + "&provNo=" + saved.getProviderNo();
    }

    /**
     * Says that the paper of this record is not installed. Its six pages are pictures that travel with the form's package,
     * and the package prints them; this action only answers when it is not installed.
     */
    public String print(HttpServletRequest request, HttpServletResponse response) {
        if (!acceptsPost(request, response)) return NONE;
        Integer demographicNo = Integer.parseInt(request.getParameter("demographicNo"));
        Integer formId = Integer.parseInt(request.getParameter("formId"));
        requirePatientRights(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo, "r");
        FrmBCAR2020Record.requireFormOfPatient(bcar2020Dao, formId, demographicNo);
        LegacyFormRefusal.withoutPrintedPage(request, response);
        return NONE;
    }

    /**
     * Requires the BC-AR rights ({@code _form}) and the rights to this patient's record ({@code _demographic}), as
     * {@code FrmFormController} does: a per-patient restriction is held on {@code _demographic$N}, which a
     * {@code _form} check alone never reads.
     */
    private void requirePatientRights(LoggedInInfo loggedInInfo, int demographicNo, String rights) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", rights, demographicNo)) {
            throw new SecurityException("missing required sec object (_form)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", rights, demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }
}
