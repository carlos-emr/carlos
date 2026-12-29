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


package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.util.RxProfileViews;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;

@PageController
public final class RxChoosePatientController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private static UserPropertyDAO userPropertyDAO = SpringUtils.getBean(UserPropertyDAO.class);
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    public void p(String s) {
        MiscUtils.getLogger().debug(s);
    }

    public void p(String s, String s2) {
        MiscUtils.getLogger().debug(s + "=" + s2);
    }

    @RequestMapping(path = "/carlosrx/prescribe", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    public String prescribe() throws IOException, ServletException {
        return execute();
    }

    @RequestMapping(path = "/rx/choosePatient", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    public String choosePatient() throws IOException, ServletException {
        return execute();
    }

    /**
     * Opens Rx for the patient the request names: makes that patient's session bean the active one
     * (creating it if needed) and keeps its unsaved drafts. Needs global {@code _demographic} read and
     * {@code _rx} read, patient-level access to the named patient, and a well-formed {@code demographicNo}.
     *
     * @return the staging result, or {@code NONE} after a 400 for a missing, malformed or conflicting
     *         patient
     * @throws SecurityException when the caller may not open the patient's Rx
     */
    public String execute() throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        // p("locale", locale.toString());
        // p("messages", messages.toString());
        // Setup variables

        if (request.getSession().getAttribute("user") == null) {
            return "Logout";
        }

        String redirect = "error.html";
        String user_no;
        user_no = (String) request.getSession().getAttribute("user");
        // p("user_no", user_no);
        // p("frm", frm.toString());
        // Setup bean
        // The patient comes from the request through the resolver, which accepts the same
        // demographicNo repeated (URL and form body) and refuses a malformed or conflicting one.
        // Struts no longer binds it: a repeated value used to become "1, 1" here (#3908).
        int demographicNoInt = RxSessionBeanResolver.requestedDemographicNo(request);
        if (demographicNoInt <= 0) {
            // Missing, malformed, non-positive or conflicting (demographicNo and demographic_no
            // naming different patients): a bad request, answered here rather than through the
            // unmapped "error.html" result.
            MiscUtils.getLogger().warn("Rejected Rx open: missing or malformed demographicNo");
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        // Opening Rx renders the patient's medications, allergies and pharmacies: the caller needs
        // _rx read, globally and for this patient with access to the record (#3908). _demographic
        // read above only admits the patient search.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo, demographicNoInt, "_rx", "r");
        this.demographicNo = String.valueOf(demographicNoInt);
        // Per-patient state (#3875): reuse this patient's bean so reopening Rx keeps staged drafts,
        // and never replace another patient's bean that a second window is still using.
        RxSessionBean bean = RxSessionBeanResolver.activate(request, demographicNoInt, user_no);

        RxPatientData rx = null;
        RxPatientData.Patient patient = null;

        patient = RxPatientData.getPatient(loggedInInfo, bean.getDemographicNo());

        String provider = (String) request.getSession().getAttribute("user");
        WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(request.getSession().getServletContext());
        userPropertyDAO = (UserPropertyDAO) ctx.getBean(UserPropertyDAO.class);

        if (patient != null) {

            redirect = "success";

            // set the profile view
            UserProperty prop = userPropertyDAO.getProp(provider, UserProperty.RX_PROFILE_VIEW);
            List<String> shown = RxProfileViews.shown(prop == null ? null : prop.getValue());
            HashMap<String, Boolean> profileViewSpec = new HashMap<>();
            for (String view : RxProfileViews.ALL) {
                profileViewSpec.put(view, shown.contains(view));
            }
            // nosemgrep: tainted-session-from-http-request -- holds only the constant view names and true/false
            request.getSession().setAttribute("profileViewSpec", profileViewSpec);

            // The patient record is no longer parked in the session (it followed the last chart
            // opened); Rx pages load it per request through RxSessionBeanResolver.resolvePatient.
        }

        return redirect;

    }

    @FormField
    private String providerNo = null;
    private String demographicNo = null;

    public String getProviderNo() {
        return (this.providerNo);
    }

    public void setProviderNo(String RHS) {
        this.providerNo = RHS;
    }

    public String getDemographicNo() {
        return (this.demographicNo);
    }

    /**
     * Not a Struts parameter: the patient is read from the request by
     * {@link RxSessionBeanResolver#requestedDemographicNo}. Binding it turned a repeated
     * demographicNo into one comma-joined string and the Rx page failed to open (#3908).
     */
    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }
}
