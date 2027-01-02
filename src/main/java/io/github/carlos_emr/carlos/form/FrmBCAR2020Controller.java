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
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.web.BcAr2020FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.FormPageAssemblerSupport;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.springframework.ui.Model;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Handles BC Antenatal Record 2020 page entry, versioned saves, save-and-exit, and print refusal.
 */
@Controller
public class FrmBCAR2020Controller {
    private final FormBCAR2020Dao bcar2020Dao;
    private final BCAR2020FormSaveService formSaveService;
    private final SecurityInfoManager securityInfoManager;
    private final BcAr2020FormPageAssembler pageAssembler;

    /**
     * Creates the controller with its BC-AR DAO, transactional save service, security manager, and page assembler.
     *
     * @param bcar2020Dao FormBCAR2020Dao DAO used to verify record ownership before printing
     * @param formSaveService BCAR2020FormSaveService transactional service persisting new form revisions
     * @param securityInfoManager SecurityInfoManager manager checking {@code _form} and {@code _demographic} rights
     * @param pageAssembler BcAr2020FormPageAssembler service preparing the immutable page view model
     */
    public FrmBCAR2020Controller(FormBCAR2020Dao bcar2020Dao, BCAR2020FormSaveService formSaveService,
            SecurityInfoManager securityInfoManager, BcAr2020FormPageAssembler pageAssembler) {
        this.bcar2020Dao = bcar2020Dao;
        this.formSaveService = formSaveService;
        this.securityInfoManager = securityInfoManager;
        this.pageAssembler = pageAssembler;
    }

    /**
     * Opens page 1 of BC-AR 2020 after verifying form read access and patient record access.
     *
     * @param user LoggedInInfo authenticated user context
     * @param model Model view model receiving the assembled {@code page} attribute
     * @param request HttpServletRequest request carrying {@code demographic_no} and optional {@code formId}
     * @return String logical view name {@code form/formBCAR2020pg1}
     */
    @GetMapping(value = "/form/BCAR2020", params = {"method!=save", "method!=saveAndExit", "method!=print"})
    @RequiresSignIn("checks _form and _demographic for the patient")
    public String openPage(LoggedInInfo user, Model model, HttpServletRequest request) {
        String patient = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(
                request.getParameter("demographic_no"));
        LoggedInInfo actor = user != null ? user : LoggedInInfo.getLoggedInInfoFromSession(request);
        if (patient == null || !securityInfoManager.hasPrivilege(actor, "_form", "r", patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(actor, Integer.valueOf(patient))) {
            throw new SecurityException("BC-AR access denied");
        }
        int demographicNo = Integer.parseInt(patient);
        int formId = FormPageAssemblerSupport.parseFormId(request.getParameter("formId"));
        HttpSession session = request.getSession(false);
        String currentProgramId = session != null && session.getAttribute(SessionConstants.CURRENT_PROGRAM_ID) instanceof String s ? s : null;
        String userRole = session != null && session.getAttribute("userrole") instanceof String r ? r : null;
        FormPageRequest pageRequest = new FormPageRequest(
                actor,
                "formBCAR2020pg1",
                demographicNo,
                formId,
                "1".equals(request.getParameter("view")),
                request.getContextPath(),
                LocaleUtils.resolveBundleLocale(request),
                FormPageAssemblerSupport.extractRequestParameters(request),
                currentProgramId,
                userRole);
        pageAssembler.resolve(pageRequest).ifPresent(resolution -> model.addAttribute("page", resolution.pageModel()));
        return "form/formBCAR2020pg1";
    }

    /**
     * Stores a new version of the form and redirects to the requested BC-AR page ({@code forwardTo}).
     *
     * @param request HttpServletRequest submitted BC-AR form data
     * @param response HttpServletResponse redirect target or error response
     * @throws Exception when transactional persistence fails unexpectedly
     */
    @PostMapping("/form/BCAR2020Save")
    @RequiresSignIn("checks _form and _demographic for the patient")
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "The target uses a validated BC-AR page and IDs from the committed header.")
    public void save(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String next = savePage(request, response);
        if (next != null) {
            response.sendRedirect(request.getContextPath() + next);
        }
    }

    /**
     * Stores the form and closes its window ({@code encounter/close}). It does not redirect: a redirect
     * already sent by {@link #save} would have committed the response before the close page (issue #4919).
     *
     * @param request HttpServletRequest submitted BC-AR form data
     * @param response HttpServletResponse error response on invalid parameters or stale revisions
     * @return String {@code encounter/close} after commit, or {@code null} when an error response was sent
     * @throws Exception when transactional persistence fails unexpectedly
     */
    @PostMapping("/form/BCAR2020SaveAndExit")
    @RequiresSignIn("checks _form and _demographic for the patient")
    public String saveAndExit(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return savePage(request, response) != null ? "encounter/close" : null;
    }

    private String savePage(HttpServletRequest request, HttpServletResponse response) throws Exception {
        try {
            return persistForm(request);
        } catch (IllegalArgumentException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid BC-AR form parameters");
            return null;
        } catch (StaleFormRevisionException stale) {
            LegacyFormRefusal.reject(request, response, stale);
            return null;
        }
    }

    /**
     * The extensionless route of a BC-AR 2020 page: 1 to 5, or 6 for Attachments. The pages live under WEB-INF and
     * are served only at these routes; the public {@code formBCAR2020pg<N>.jsp} addresses no longer exist.
     */
    static String pageRoute(int pageNo) {
        return pageNo == 6 ? "/form/formBCAR2020Attachments" : "/form/formBCAR2020pg" + pageNo;
    }

    /** Stores a new version of the form from the request and returns the application path of the next page. */
    private String persistForm(HttpServletRequest request) {
        int formId = parseOptionalInt(request.getParameter("formId"), 0, 0, Integer.MAX_VALUE, "formId");
        int demographicNo = parseRequiredInt(request.getParameter("demographicNo"), 1, Integer.MAX_VALUE,
                "demographicNo");
        int page = parseOptionalInt(request.getParameter("pageNo"), 1, 1, 6, "pageNo");
        int forwardTo = parseOptionalInt(request.getParameter("forwardTo"), page, 1, 6, "forwardTo");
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
     *
     * @param request HttpServletRequest request carrying {@code demographicNo} and {@code formId}
     * @param response HttpServletResponse 400 for malformed IDs or 422 refusal notice
     * @throws IOException when writing a 400 error response fails
     */
    @PostMapping("/form/BCAR2020Print")
    @RequiresSignIn("checks _form and _demographic for the patient")
    public void print(HttpServletRequest request, HttpServletResponse response) throws IOException {
        final int demographicNo;
        final int formId;
        try {
            demographicNo = parseRequiredInt(request.getParameter("demographicNo"), 1, Integer.MAX_VALUE,
                    "demographicNo");
            formId = parseRequiredInt(request.getParameter("formId"), 0, Integer.MAX_VALUE, "formId");
        } catch (IllegalArgumentException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid BC-AR form parameters");
            return;
        }
        requirePatientRights(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo, "r");
        FrmBCAR2020Record.requireFormOfPatient(bcar2020Dao, formId, demographicNo);
        LegacyFormRefusal.withoutPrintedPage(request, response);
    }

    private static int parseOptionalInt(String raw, int defaultValue, int min, int max, String field) {
        if (StringUtils.isEmpty(raw)) {
            return defaultValue;
        }
        return parseBoundedInt(raw, min, max, field);
    }

    private static int parseRequiredInt(String raw, int min, int max, String field) {
        if (StringUtils.isEmpty(raw)) {
            throw new IllegalArgumentException("Missing " + field);
        }
        return parseBoundedInt(raw, min, max, field);
    }

    private static int parseBoundedInt(String raw, int min, int max, String field) {
        final int parsed;
        try {
            parsed = Integer.parseInt(raw);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid " + field, invalid);
        }
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException("Out-of-range " + field);
        }
        return parsed;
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
