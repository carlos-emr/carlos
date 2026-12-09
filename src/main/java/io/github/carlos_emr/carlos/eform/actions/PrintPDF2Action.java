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


// form_class - a part of class name
// c_lastVisited, formId - if the form has multiple pages
package io.github.carlos_emr.carlos.eform.actions;

import java.io.IOException;
import java.util.Enumeration;
import java.util.Optional;
import java.util.Properties;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.eform.EFormNotice;
import io.github.carlos_emr.carlos.eform.util.EFormPrintPDFUtil;
import io.github.carlos_emr.carlos.eform.util.GrowthGraphUnavailableException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Legacy {@code eform/efmPrintPDF} route into {@code /eform/createpdf}.
 *
 * <p><strong>Caller: the OSCAR 19 "Rourke Baby Record" eForm</strong> (Rourke 2014, script
 * {@code rbr2014.js}). Its three growth-graph buttons ("Length/Wt GRAPH &lt;24m", "Height/Wt GRAPH
 * &gt;2yr", "HC GRAPH &lt;24m") POST the whole form here with {@code submit=graph} and a
 * {@code __template}/{@code __cfgfile}/{@code __cfgGraphicFile} set naming growth-chart files in the
 * eForm image directory; {@code getFrmRourkeGraph} then adds the patient's measurements and any
 * {@code formGrowth0_36} data. It reaches this action through the {@code eform/efmPrintPDF.do}
 * alias in {@code struts-eform.xml}. (An earlier audit found no caller among CARLOS's own pages or
 * the 199-package third-party corpus; this OSCAR 19 form was not in that corpus.)</p>
 *
 * <p>The {@code graph} branch <em>forwards</em> to {@code /eform/createpdf}, as OSCAR 19 did:
 * {@code EFormPDFServlet} reads both the posted parameters ({@code __template}, {@code __numPages},
 * {@code __cfgfile}, the visit dates and measurements) and the plot request attributes set here,
 * and a redirect would discard both. The output is a chart PDF drawn from the values on the
 * clinician's screen, shown in the browser; it is not stored or sent anywhere, which is why the
 * completeness gate and render approval of the stored-eForm PDF path
 * ({@code EformDataManagerImpl.createEformPDF}) do not apply.</p>
 *
 * <p>Because that branch reads the patient's stored measurements and Growth 0-36 form, it also
 * requires {@code _measurement} and {@code _form} read for the named patient, access to that
 * patient's record (no {@code _demographic$N} or {@code _eChart$N} lockout), and a
 * {@code demographic_no} in canonical form; eForm read alone does not open those records. These
 * are the checks the measurement pages make, through {@link PatientRecordAccess#require}.</p>
 *
 * <p>Only what {@code getFrmRourkeGraph} returns becomes a request attribute: a fixed list of
 * Rourke field names and the values it computes or loads ({@code c_Age}, {@code __startDate},
 * {@code xVal_}/{@code yVal_} plot points, Growth 0-36 values). The servlet reads every posted
 * field as a parameter on its own, so nothing the browser names is copied into the request's
 * attributes, where filters and the container keep their own state.</p>
 *
 * <p>The {@code printAll} branch prints the posted form onto its template, as OSCAR 19's did: it
 * forwards to {@code /eform/createpdf} with the request as posted. It used to redirect there with
 * only {@code demographic_no} and a {@code formId} that was always {@code 0}, so the servlet never
 * saw {@code __template} and every request ended in a 400. It reads nothing stored, so it needs
 * no more than the eForm read checked here and again by the servlet: the same request posted to
 * {@code /eform/createpdf} directly produces the same PDF. No known form calls it.</p>
 */
public final class PrintPDF2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private Logger log = MiscUtils.getLogger();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    /** The servlet that draws the PDF; mapped in {@code web.xml}. */
    static final String CREATE_PDF_PATH = "/eform/createpdf";

    public String execute() throws ServletException, IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Scoped to the requested patient rather than the null (unscoped) demographic this used to
        // pass. Naming another patient's demographic only makes the check harder to pass, never
        // easier, so taking it from the request is safe here.
        //
        // It is still weaker in kind than the modern path: EformDataManagerImpl.createEformPDF
        // resolves the demographic from the STORED eForm and checks against that, which proves the
        // caller may read that record. This route carries no fdid at all — see the class javadoc —
        // so the strongest available check is "may this caller read eForms for this patient".
        String demographicNo = request.getParameter("demographic_no");
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "r", demographicNo)) {
            throw new SecurityException("missing required sec object (_eform)");
        }

        try {
            String submit = request.getParameter("submit");
            log.info("SUBMIT {}", LogSafe.sanitize(submit)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

            Optional<String> actionValue = findActionValue(submit);
            if (!actionValue.isPresent()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unsupported submit action");
                return NONE;
            }

            //if we are graphing, we need to grab info from db and add it to request object
            if ("graph".equals(actionValue.get())) {
                // The plot is drawn from the patient's stored height and weight measurements and
                // their Growth 0-36 form, which the loader reads without asking who the caller is.
                // The eForm privilege above does not cover either record, so both are required
                // here, with access to the patient's record itself, for the same patient the loader
                // will read: a number that is missing or not in canonical form is refused before
                // anything is loaded. A record lockout is checked here too, although the PDF
                // servlet would refuse it, so that nothing is read for a locked-out caller.
                String graphPatient = PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo);
                if (graphPatient == null) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "A valid demographic_no is required");
                    return NONE;
                }
                PatientRecordAccess.require(securityInfoManager, loggedInInfo, graphPatient,
                        "_measurement", SecurityInfoManager.READ);
                PatientRecordAccess.require(securityInfoManager, loggedInInfo, graphPatient,
                        "_form", SecurityInfoManager.READ);

                Properties posted = new Properties();
                for (Enumeration<?> e = request.getParameterNames(); e.hasMoreElements(); ) {
                    String name = (String) e.nextElement();
                    posted.setProperty(name, request.getParameter(name));
                }

                Properties plot;
                try {
                    plot = EFormPrintPDFUtil.getFrmRourkeGraph(loggedInInfo, posted);
                } catch (GrowthGraphUnavailableException unavailable) {
                    // A graph that cannot be drawn for a reason the clinician can act on (most
                    // often a record with no date of birth) is explained on a page, in the window
                    // the form opened for the chart, instead of the 500 it used to end in.
                    EFormNotice.forward(request, response, unavailable.getStatus(),
                            EFormPrintPDFUtil.NOTICE_TITLE_KEY, unavailable.getMessageKey(), null,
                            unavailable.getAdviceKey());
                    return NONE;
                }

                // Only the loader's answer, never the posted fields: the loader returns a new set
                // holding its fixed Rourke field names and what it computed or loaded, and the
                // servlet reads the posted fields as parameters on its own. A posted name copied
                // here would sit beside the attributes filters and the container rely on.
                for (Enumeration<?> e = plot.propertyNames(); e.hasMoreElements(); ) {
                    String name = (String) e.nextElement();
                    request.setAttribute(name, plot.getProperty(name));
                }
            }

            // Forward, not redirect, for both graph and printAll: EFormPDFServlet reads the posted
            // chart and form fields (and, for a graph, the plot attributes set above), and a
            // redirect discards both. The servlet writes the PDF, or its own error, itself, so
            // Struts must not render a result afterwards.
            request.getRequestDispatcher(CREATE_PDF_PATH).forward(request, response);
        } catch (SecurityException ex) {
            // A refusal stays a refusal: wrapped in a ServletException it would be reported as a
            // server error instead of reaching the SecurityException mapping.
            throw ex;
        } catch (Exception ex) {
            throw new ServletException(ex);
        }

        return NONE;
    }


    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private Optional<String> findActionValue(String submit) {
        if (submit != null && submit.equalsIgnoreCase("graph")) {
            return Optional.of("graph");
        } else if (submit != null && submit.equalsIgnoreCase("printall")) {
            return Optional.of("printAll");
        } else {
            return Optional.empty();
        }
    }

}
