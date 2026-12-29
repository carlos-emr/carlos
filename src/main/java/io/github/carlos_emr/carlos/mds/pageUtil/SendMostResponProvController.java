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


/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.mds.pageUtil;

import java.io.IOException;
import java.util.ArrayList;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;

/**
 * @author jackson
 */
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class SendMostResponProvController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final DemographicManager demographicManager;
    private final SecurityInfoManager securityInfoManager;
    private final HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final ProviderDao providerDao;

    /** Struts builds this action with its no-arg constructor; the beans are resolved here once. */
    public SendMostResponProvController() {
        this(SpringUtils.getBean(DemographicManager.class), SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(HRMDocumentToDemographicDao.class), SpringUtils.getBean(ProviderDao.class));
    }

    SendMostResponProvController(DemographicManager demographicManager, SecurityInfoManager securityInfoManager,
                              HRMDocumentToDemographicDao hrmDocumentToDemographicDao, ProviderDao providerDao) {
        this.demographicManager = demographicManager;
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.providerDao = providerDao;
    }

    @RequestMapping(path = "/oscarMDS/SendMRP", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute()
            throws ServletException, IOException {

        // Routing a document or lab into a provider's inbox is a write; every caller posts.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        String demoId = request.getParameter("demoId");
        String docLabId = request.getParameter("docLabId");
        String docLabType = request.getParameter("docLabType");
        //MiscUtils.getLogger().info(demoId+"--"+docLabId+"--"+docLabType);
        ArrayList listFlaggedLabs = new ArrayList();
        if (demoId != null && docLabId != null && docLabType != null) {
            demoId = demoId.trim();
            Demographic demog;
            try {
                demog = demographicManager.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), Integer.parseInt(demoId));
            } catch (NumberFormatException e) {
                demog = null;
            }
            if (demog == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            String mrp = demog.getProviderNo();
            //MiscUtils.getLogger().info(mrp);
            // A hospital report is routed under the HRM viewer's rules, as in ReportReassignController.
            if (LabResultData.HRM.equals(docLabType)) {
                Integer report = HRMReportAccess.number(docLabId);
                if (report == null) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                HRMReportAccess.requireWrite(securityInfoManager, hrmDocumentToDemographicDao,
                        LoggedInInfo.getLoggedInInfoFromSession(request), report);
                // The request names the report and the patient separately, and the provider it
                // goes to is that patient's. A report is only sent to the MRP of a patient it is
                // filed to; a document's patient may still be the one typed on its page.
                if (!HRMReportAccess.isFiledTo(hrmDocumentToDemographicDao, report, demog.getDemographicNo())) {
                    response.sendError(HttpServletResponse.SC_CONFLICT);
                    return NONE;
                }
            }
            if (StringUtils.isBlank(mrp) || !providerDao.providerExists(mrp)) {
                // No MRP to send to, or a number on the patient record that names no provider
                // (imported or typed data). Routing anyway writes a row for no provider and takes
                // the item out of the unclaimed inbox, so it is then in nobody's. Forward refuses
                // such a recipient the same way (ReportReassignController). The page shows its
                // "could not send" marker for any answer that is not a success.
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return NONE;
            }
            String[] la = new String[]{docLabId, docLabType};
            listFlaggedLabs.add(la);
            // The signed-in user and the patient go with the selection: once a hospital report's
            // row is held, its access is decided again (a refusal there is this action's 403 as
            // above) and it must still be filed to this patient.
            try {
                if (!CommonLabResultData.sendToPatientMrp(listFlaggedLabs, mrp, demog.getDemographicNo(),
                        LoggedInInfo.getLoggedInInfoFromSession(request))) {
                    // Nothing was routed (the change is one transaction). Say so instead of success.
                    response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                }
            } catch (HRMReportAccess.NotFiledToPatientException | io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService.Changed relinked) {
                // The report was linked to another patient while this request waited for it, so
                // this patient's MRP is no longer its provider. Nothing was routed.
                response.sendError(HttpServletResponse.SC_CONFLICT);
            } catch (CommonLabResultData.RoutingNotConfirmedException unconfirmed) {
                // The commit failed after the writes: the item may have been sent. The page has
                // only its "could not send" marker; sending again is safe, as routing to a
                // provider who already has the item changes nothing.
                MiscUtils.getLogger().error("Send to MRP outcome is unconfirmed", unconfirmed);
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        } else {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        }
        return NONE;
    }
}
