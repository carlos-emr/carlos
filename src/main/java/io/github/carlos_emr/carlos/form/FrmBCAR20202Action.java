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

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.dao.PrintResourceLogDao;
import io.github.carlos_emr.carlos.commn.model.PrintResourceLog;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.util.BcarPdf;
import io.github.carlos_emr.carlos.form.util.JasperTextGuard;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.io.UncheckedIOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class FrmBCAR20202Action extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final transient FormBCAR2020Dao bcar2020Dao;
    private final transient BCAR2020FormSaveService formSaveService;
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public FrmBCAR20202Action() {
        this(SpringUtils.getBean(FormBCAR2020Dao.class),
                SpringUtils.getBean(BCAR2020FormSaveService.class),
                SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param bcar2020Dao FormBCAR2020Dao DAO for BCAR 2020 form records
     * @param formSaveService BCAR2020FormSaveService service that persists BCAR 2020 versions
     * @param securityInfoManager SecurityInfoManager authorization manager
     */
    public FrmBCAR20202Action(FormBCAR2020Dao bcar2020Dao,
            BCAR2020FormSaveService formSaveService,
            SecurityInfoManager securityInfoManager) {
        this.bcar2020Dao = bcar2020Dao;
        this.formSaveService = formSaveService;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/form/BCAR2020", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "pg1", view = "/WEB-INF/jsp/form/formBCAR2020pg1.jsp")
    @Outcome(name = "exit", view = "/WEB-INF/jsp/encounter/close.jsp")
    public String execute() throws Exception {
        if ("saveAndExit".equals(request.getParameter("method"))) {
            return saveAndExit();
        }
        if ("save".equals(request.getParameter("method"))) {
            return save();
        }
        if ("print".equals(request.getParameter("method"))) {
            return print();
        }
        return "pg1";
    }

    /**
     * Stores the form and closes its window ({@code exit}, encounter/close.jsp). It does not redirect: a redirect
     * already sent by {@link #save()} would have committed the response before the close page (issue #4919).
     */
    public String saveAndExit() throws Exception {
        return savePage(true);
    }

    /** Stores the form and shows the page it was asked to go to next ({@code forwardTo}). */
    public String save() throws Exception {
        return savePage(false);
    }

    private boolean acceptsPost() {
        if ("POST".equals(request.getMethod())) return true;
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return false;
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "The target uses a validated BC-AR page and IDs from the committed header.")
    private String savePage(boolean exit) throws Exception {
        if (!acceptsPost()) return NONE;
        try {
            String next = persistForm();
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
    private String persistForm() throws Exception {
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

    public String print() {
        if (!acceptsPost()) return NONE;
        Integer demographicNo = Integer.parseInt(request.getParameter("demographicNo"));
        Integer formId = Integer.parseInt(request.getParameter("formId"));
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requirePatientRights(loggedInInfo, demographicNo, "r");
        FrmBCAR2020Record.requireFormOfPatient(bcar2020Dao, formId, demographicNo);

        List<Integer> pagesToPrint = new ArrayList<>();
        // Loops through checking which pages were selected for printing
        for (int page = 1; page <= 6; page++) {
            // If a page was selected to print, adds it to the list to print
            if (Boolean.parseBoolean(request.getParameter("printPg" + page))) {
                pagesToPrint.add(page);
            }
        }

        response.setHeader("Cache-Control", "private, no-store");
        if (pagesToPrint.isEmpty()) {
            return printFailure(HttpServletResponse.SC_BAD_REQUEST, "Choose at least one BC-AR page.");
        }
        var output = new ByteArrayOutputStream();
        try {
            printPdf(output, loggedInInfo, demographicNo, formId, pagesToPrint);
        } catch (JasperTextGuard.RenderingFailure failure) {
            return switch (failure.reason()) {
                case FONT_UNAVAILABLE -> printFailure(HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                        "The BC-AR report font is unavailable. Ask your administrator to restore the bundled fonts.");
                case UNSUPPORTED_CHARACTER -> printFailure(422,
                        "The BC-AR font cannot display all the selected text. Review the record before printing.");
                case TEXT_OVERFLOW -> printFailure(422,
                        "Text does not fit the selected BC-AR pages. Review the record and attachment options.");
            };
        }
        response.setContentType("application/pdf");
        response.setContentLength(output.size());
        response.setHeader("Content-Disposition", "attachment; filename=\"BCAR2020_" + formId + ".pdf\"");

        try {
            output.writeTo(response.getOutputStream());
        } catch (IOException e) {
            throw new UncheckedIOException("BC-AR download failed", e);
        }

        return null;
    }

    // A fixed message is visible in the print window even when the generic error JSP hides details.
    private String printFailure(int status, String message) {
        response.setStatus(status);
        response.setContentType("text/plain;charset=UTF-8");
        try {
            response.getOutputStream().write((message + " No PDF was generated.").getBytes(StandardCharsets.UTF_8));
        } catch (IOException failure) {
            throw new UncheckedIOException("BC-AR print warning could not be delivered", failure);
        }
        return NONE;
    }

    /**
     * Requires the BC-AR rights ({@code _form}) and the rights to this patient's record ({@code _demographic}), as
     * {@code FrmForm2Action} does: a per-patient restriction is held on {@code _demographic$N}, which a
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

    public void printPdf(OutputStream os, LoggedInInfo loggedInInfo, Integer demographicNo, Integer formId, List<Integer> pagesToPrint) {

        var formReader = new FrmBCAR2020Record();
        byte[] pdf = BcarPdf.render(pagesToPrint,
                page -> formReader.getFormRecord(loggedInInfo, demographicNo, formId, page));

        // Creates a new print resource log item so we can track who has printed the perinatal form
        PrintResourceLog item = new PrintResourceLog();
        item.setDateTime(new Date());
        item.setExternalLocation("None");
        item.setExternalMethod("None");
        item.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        item.setResourceId(demographicNo.toString());
        item.setResourceName("BCAR2020");

        PrintResourceLogDao printLogDao = SpringUtils.getBean(PrintResourceLogDao.class);
        printLogDao.persist(item);


        try {
            os.write(pdf);
        } catch (IOException ex) {
            throw new UncheckedIOException("BC-AR export failed", ex);
        }
    }
}
