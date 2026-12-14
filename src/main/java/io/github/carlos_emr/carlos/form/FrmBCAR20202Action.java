/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.pdf.JRPdfExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.PrintResourceLogDao;
import io.github.carlos_emr.carlos.commn.model.PrintResourceLog;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.util.LanguageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class FrmBCAR20202Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private final transient FormBCAR2020Dao bcar2020Dao;
    private final transient BCAR2020FormSaveService formSaveService;
    private final transient SecurityInfoManager securityInfoManager;
    private final Logger logger = MiscUtils.getLogger();
    private final String RECORD_NAME = "BCAR2020";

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

    public String execute() throws Exception {
        if ("saveAndExit".equals(request.getParameter("method"))) {
            return saveAndExit();
        }
        if ("save".equals(request.getParameter("method"))) {
            return save();
        }if ("print".equals(request.getParameter("method"))) {
            return print();
        }
        return "pg1";
    }

    /**
     * Stores the form and closes its window ({@code exit}, encounter/close.jsp). It does not redirect: a redirect
     * already sent by {@link #save()} would have committed the response before the close page (issue #4919).
     */
    public String saveAndExit() throws Exception {
        persistForm();
        return "exit";
    }

    /** Stores the form and shows the page it was asked to go to next ({@code forwardTo}). */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String save() throws Exception {
        response.sendRedirect(request.getContextPath() + persistForm());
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
        Map<String, String> values = new HashMap<>();
        for (String key : request.getParameterMap().keySet()) {
            values.put(key, request.getParameter(key));
        }
        FormBCAR2020 saved = formSaveService.saveVersion(LoggedInInfo.getLoggedInInfoFromSession(request),
                formId, demographicNo, page, values);
        return pageRoute(forwardTo) + "?demographic_no=" + demographicNo + "&formId=" + saved.getId()
                + "&provNo=" + saved.getProviderNo();
    }

    public String print() {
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

        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "attachment; filename=\"BCAR2020_" + formId + ".pdf\"");

        try {
            printPdf(response.getOutputStream(), loggedInInfo, demographicNo, formId, pagesToPrint);
        } catch (IOException e) {
            logger.error("Could not retrieve OutputStream from the response to print the perinatal form", e);
        }

        return null;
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


        final String RESOURCE_PATH = "/oscar/form/bcar2020/BCAR2020_pg";
        ClassLoader cl = getClass().getClassLoader();

        try {
            FrmBCAR2020Record bcar2020Record = (FrmBCAR2020Record) (new FrmRecordFactory()).factory(RECORD_NAME);

            try {
                List<JasperPrint> pages = new ArrayList<>();
                for (Integer pageNumber : pagesToPrint) {
                    String pageImage = RESOURCE_PATH + pageNumber + ".png";
                    String reportUri = RESOURCE_PATH + pageNumber + ".jrxml";

                    Properties recordData = bcar2020Record.getFormRecord(loggedInInfo, demographicNo, formId, pageNumber);
                    recordData.setProperty("background_image", cl.getResource(pageImage).toString());
                    recordData.setProperty("s_languagePreferred", LanguageUtil.getLanguage(recordData.getProperty("s_languagePreferred", "")));

                    JasperReport report = JasperCompileManager.compileReport(cl.getResource(reportUri).toURI().getPath());
                    JasperPrint jasperPrint = JasperFillManager.fillReport(report, (Map) recordData, new JREmptyDataSource());

                    pages.add(jasperPrint);
                }

                JRPdfExporter exporter = new JRPdfExporter();
                exporter.setExporterInput(SimpleExporterInput.getInstance(pages));
                exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(os));
                exporter.exportReport();

            } catch (URISyntaxException e) {
                logger.error("Could not get URI of the BCAR2020 pages for " + pagesToPrint.toString(), e);
            }
        } catch (NumberFormatException e) {
            logger.error("Could not parse formId for " + formId);
        } catch (JRException e) {
            MiscUtils.getLogger().error("Could not parse Report Template for the BCAR2020 form", e);
        } catch (SQLException e) {
            logger.error("Could not retrieve record for BCAR2020 form", e);
        }
    }

}
