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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.eform.EFormNotice;
import io.github.carlos_emr.carlos.eform.util.EFormPrintPDFUtil;
import io.github.carlos_emr.carlos.eform.util.GrowthGraphUnavailableException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SafeEncode;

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
 * <p>The {@code printAll} branch still redirects and so still loses its data: it has no known
 * caller, carries no eForm identity ({@code newID} is never assigned, so it always sends
 * {@code formId=0}), and is left as found.</p>
 */
@PageController
public final class PrintPDFController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private Logger log = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;

    public PrintPDFController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = {"/eform/efmPrintPDF", "/eform/efmPrintPDF.do"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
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

        int newID = 0;
        try {
            Properties props = new Properties();

            for (Enumeration<?> e = request.getParameterNames(); e.hasMoreElements(); ) {
                String name = (String) e.nextElement();
                props.setProperty(name, request.getParameter(name));
            }

            String submit = request.getParameter("submit");
            log.info("SUBMIT {}", LogSafe.sanitize(submit)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

            Optional<String> actionValue = findActionValue(submit);
            if (!actionValue.isPresent()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unsupported submit action");
                return NONE;
            }
            String strAction = actionValue.get();

            //if we are graphing, we need to grab info from db and add it to request object
            if ("graph".equals(strAction)) {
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

                try {
                    props = EFormPrintPDFUtil.getFrmRourkeGraph(loggedInInfo, props);
                } catch (GrowthGraphUnavailableException unavailable) {
                    // A graph that cannot be drawn for a reason the clinician can act on (most
                    // often a record with no date of birth) is explained on a page, in the window
                    // the form opened for the chart, instead of the 500 it used to end in.
                    EFormNotice.forward(request, response, unavailable.getStatus(),
                            EFormPrintPDFUtil.NOTICE_TITLE_KEY, unavailable.getMessageKey(), null,
                            unavailable.getAdviceKey());
                    return NONE;
                }

                for (Enumeration<?> e = props.propertyNames(); e.hasMoreElements(); ) {
                    String name = (String) e.nextElement();
                    request.setAttribute(name, props.getProperty(name));
                }

                // Forward, not redirect: EFormPDFServlet reads the posted chart parameters and the
                // plot attributes set just above, and a redirect discards both (see class javadoc).
                // The servlet writes the PDF itself, so Struts must not render a result afterwards.
                request.getRequestDispatcher("/eform/createpdf").forward(request, response);
                return NONE;
            }
            //if we are printing all pages of form, grab info from db and merge with current page info
            else if ("printAll".equals(strAction)) {
                String name;
                for (Enumeration<?> e = props.propertyNames(); e.hasMoreElements(); ) {
                    name = (String) e.nextElement();
                    if (request.getParameter(name) == null)
                        request.setAttribute(name, props.getProperty(name));
                }
            }

            String createPdfPath = request.getContextPath() + "/eform/createpdf";
            String redirectUrl = createActionURL(createPdfPath, strAction, demographicNo, "" + newID);
            response.sendRedirect(redirectUrl);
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

    private String createActionURL(String where, String action, String demoId, String formId) {
        String temp = null;

        if (action.equals("printAll")) {
            temp = where
                    + "?demographic_no=" + SafeEncode.forUriComponent(demoId)
                    + "&formId=" + SafeEncode.forUriComponent(formId);
        } else {
            temp = where;
        }

        return temp;
    }

}
