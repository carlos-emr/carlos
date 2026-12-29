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
package io.github.carlos_emr.carlos.commn.web;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.util.WebUtils;
import java.util.HashMap;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.db.ReportSession;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.ReportRun;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.query.JRJdbcQueryExecuterFactory;

import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** Renders complete referral-label batches, preserving the selection if generation fails. */
@PageController
public class PrintReferralLabelController extends PageSupport {
    /** Maximum label count per request, including duplicates, to bound rendering work. */
    public static final int MAX_LABELS_PER_BATCH = 200;
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    public PrintReferralLabelController() {
    }

    JasperReport loadTemplate() throws Exception {
        Path custom = Path.of(System.getProperty("user.home"), "reflabel.xml");
        // An absent override is normal; an unreadable/broken override must fail,
        // rather than silently substituting a different clinic label layout.
        try (InputStream template = Files.notExists(custom)
                ? getClass().getResourceAsStream("/org/oscarehr/common/web/reflabel.xml")
                : new FileInputStream(custom.toFile())) {
            if (template == null) throw new IOException("Referral label template is unavailable");
            return JasperCompileManager.compileReport(template);
        }
    }

    private static final String JDBC_QUERY_TIMEOUT_PROPERTY =
            JRJdbcQueryExecuterFactory.PROPERTY_JDBC_QUERY_TIMEOUT;
    private static final String DEFAULT_QUERY_TIMEOUT_SECONDS = "30";

    byte[] renderLabel(JasperReport template, String id) throws Exception {
        if (template.getProperty(JDBC_QUERY_TIMEOUT_PROPERTY) == null) {
            template.setProperty(JDBC_QUERY_TIMEOUT_PROPERTY, DEFAULT_QUERY_TIMEOUT_SECONDS);
        }
        HashMap<String, Object> parameters = new HashMap<>();
        parameters.put("billingreferral_no", id);
        JasperPrint print;
        try (var session = ReportSession.open(template.getProperty(JDBC_QUERY_TIMEOUT_PROPERTY),
                    Integer.parseInt(DEFAULT_QUERY_TIMEOUT_SECONDS))) {
            print = JasperFillManager.fillReport(template, parameters, session.connection());
        }
        if (print.getPages().isEmpty()) throw new MissingReferralException();
        return JasperExportManager.exportReportToPdf(print);
    }

    private static final class MissingReferralException extends Exception { }

    @RequestMapping(path = "/printReferralLabelAction", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        boolean checklist = "true".equals(request.getParameter("useCheckList"));
        List<String> ids = new ArrayList<>();
        Object selected = null;
        if (checklist) {
            var session = request.getSession();
            synchronized (WebUtils.getSessionMutex(session)) {
                String revision = Long.toString(ReferralLabelChecklist.revision(session));
                if (!revision.equals(request.getParameter("revision"))) {
                    response.setHeader(ReferralLabelChecklist.REVISION_HEADER, revision);
                    response.sendError(HttpServletResponse.SC_CONFLICT,
                            "The label selection has changed. Reload the checklist before printing.");
                    return NONE;
                }
                selected = session.getAttribute(ReferralLabelChecklist.SELECTION);
                if (selected instanceof List<?> entries) {
                    for (Object entry : entries) {
                        if (entry instanceof ProfessionalSpecialist specialist) {
                            ids.add(String.valueOf(specialist.getId()));
                        } else {
                            // A malformed cached selection must not silently print a partial batch.
                            ids.add("");
                        }
                    }
                }
            }
        } else {
            String list = request.getParameter("ids");
            if (StringUtils.isBlank(list)) list = request.getParameter("billingreferralNo");
            if (StringUtils.isNotBlank(list)) ids.addAll(List.of(list.split(",", -1)));
        }
        if (ids.size() > MAX_LABELS_PER_BATCH) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "Select no more than " + MAX_LABELS_PER_BATCH + " referrals per batch.");
            return NONE;
        }
        if (ids.isEmpty() || ids.stream().anyMatch(id -> !id.matches("[1-9][0-9]{0,9}"))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Select a referral to print.");
            return NONE;
        }
        try {
            JasperReport template = loadTemplate();
            List<Object> labels = new ArrayList<>();
            // One database session for the whole batch.
            ReportRun.call(() -> {
                for (String id : ids) labels.add(new ByteArrayInputStream(renderLabel(template, id)));
                return null;
            });
            // Validate and merge every label before committing HTTP 200 or PDF bytes.
            // Required merging refuses a partial batch if any label cannot be read.
            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            ConcatPDF.concatRequired(labels, pdf);
            response.setContentType("application/pdf");
            response.setHeader("Content-Disposition", "inline; filename=label_.pdf");
            response.setHeader("Cache-Control", "no-store");
            response.setDateHeader("Expires", 0);
            pdf.writeTo(response.getOutputStream());
            if (checklist) {
                var session = request.getSession();
                synchronized (WebUtils.getSessionMutex(session)) {
                    // Another tab may have edited or reselected these labels during PDF rendering.
                    // Only consume the exact selection this response printed.
                    if (session.getAttribute(ReferralLabelChecklist.SELECTION) == selected) {
                        ReferralLabelChecklist.publish(session, List.of());
                    }
                }
            }
        } catch (MissingReferralException e) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "A selected referral no longer exists.");
        } catch (Exception e) {
            if (ReportBusyNotice.send(request, response, e)) return NONE;
            MiscUtils.getLogger().error("Referral label generation failed ({})", e.getClass().getSimpleName());
            if (response.isCommitted()) throw new IOException("Referral label response failed", e);
            response.reset();
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Referral labels could not be generated. Please try again.");
        }
        return NONE;
    }
}
