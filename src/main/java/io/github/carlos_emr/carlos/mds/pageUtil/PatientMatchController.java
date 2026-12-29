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


package io.github.carlos_emr.carlos.mds.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;

import org.owasp.encoder.Encode;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action that links a lab result to a demographic record and then
 * redirects the user to the patient's E-Chart view.
 *
 * <p>Invoked after {@code SearchPatientController} resolves (or the user manually
 * selects) a demographic match for an MDS lab. Updates the lab-to-demographic
 * routing and MRP access atomically via {@link MrpRoutingService#matchSelectedPatientLab} then
 * redirects to {@code /oscarMDS/ViewOpenEChart} (the {@code _lab r} gate
 * for {@code OpenEChart.jsp}) rather than self-redirecting.
 *
 * <p>Request parameters:
 * <ul>
 *   <li>{@code demographicNo} — target demographic id</li>
 *   <li>{@code labNo} — lab segment id being linked</li>
 *   <li>{@code labType} — lab result type (e.g. {@code HL7})</li>
 *   <li>{@code assignmentRevision} — stored assignment shown when the form opened</li>
 * </ul>
 *
 * <p>When the clinic has Provider Linking Rules turned on, the selected report is also
 * routed to the patient's Most Responsible Provider; see {@link MrpRoutingService}.
 *
 * <p>Security: POST only (GET and HEAD answer 405 before anything else runs), then {@code _lab}
 * write privilege; throws {@code SecurityException} on failure. All user-provided URL components
 * are encoded via {@link org.owasp.encoder.Encode#forUriComponent(String)}.
 *
 * @since 2004-02-04
 */
@PageController
public class PatientMatchController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    // transient: ActionSupport implements Serializable; Spring-managed beans are not serializable.
    private final transient MrpRoutingService mrpRoutingService;

    public PatientMatchController() {
        this(SpringUtils.getBean(MrpRoutingService.class));
    }

    PatientMatchController(MrpRoutingService mrpRoutingService) {
        this.mrpRoutingService = mrpRoutingService;
    }

    /**
     * Matches a lab to a patient through an authorized POST. Fetch callers explicitly
     * accepting application/json receive a JSON success response; normal form callers retain the chart redirect.
     *
     * @return no Struts view because the HTTP response is completed here
     * @throws ServletException if servlet processing fails
     * @throws IOException if the response cannot be written
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/oscarMDS/PatientMatch", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute()
            throws ServletException, IOException {

        // Matching rewrites the lab's patient routing (and may route it to the MRP), so a crafted
        // link must not reach it: CSRFGuard does not protect GET. The only caller posts.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        String demographicNo = request.getParameter("demographicNo");
        String labNo = request.getParameter("labNo");
        String labType = request.getParameter("labType");

        String newURL;

        try {
            mrpRoutingService.matchSelectedPatientLab(labNo, labType, Integer.parseInt(demographicNo == null ? "" : demographicNo.trim()),
                    request.getParameter("assignmentRevision"), loggedInInfo);
            newURL = request.getContextPath() + "/oscarMDS/ViewOpenEChart"
                    + "?demographicNo=" + Encode.forUriComponent(demographicNo == null ? "" : demographicNo);
        } catch (LabAssignmentReviewService.Changed conflict) {
            response.sendError(HttpServletResponse.SC_CONFLICT, conflict.getMessage());
            return NONE;
        } catch (SecurityException denied) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        } catch (IllegalArgumentException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        } catch (Exception e) {
            MiscUtils.getLogger().error("Patient match failed: {}", LogSafe.exceptionTrace(e));
            // The popup uses fetch(response.ok); redirecting to a 200 error page falsely closes it.
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }

        if (explicitlyAcceptsJson()) {
            response.setContentType("application/json");
            response.getWriter().write("{\"success\":true}");
        } else {
            response.sendRedirect(newURL);
        }
        return NONE;
    }

    /** Recognizes explicit JSON media ranges while preserving ordinary browser/form redirects. */
    @SuppressFBWarnings(value = "SERVLET_HEADER", justification = "Accept selects response format only; POST and _lab write authorization are independently enforced before matching")
    private boolean explicitlyAcceptsJson() {
        try {
            // MediaType normalizes both tokens with Locale.ROOT during construction.
            return MediaType.parseMediaTypes(request.getHeader("Accept")).stream()
                    .anyMatch(type -> "application".equals(type.getType())
                            && "json".equals(type.getSubtype()) && type.getQualityValue() > 0);
        } catch (IllegalArgumentException e) {
            // A malformed preference header must not turn an already saved match into a failure.
            return false;
        }
    }

}
