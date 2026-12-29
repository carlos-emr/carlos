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


package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanSubmission;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Previews a Teleplan batch without changing billing or sequence state. */
@PageController
public class SimulateTeleplanFileController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final ProviderDataDao providerDataDao;
    private final BillingmasterDAO billingmasterDAO;
    private final DemographicManager demographicManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    public SimulateTeleplanFileController(SecurityInfoManager securityInfoManager, ProviderDataDao providerDataDao,
            @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDAO, DemographicManager demographicManager) {
        this.securityInfoManager = securityInfoManager;
        this.providerDataDao = providerDataDao;
        this.billingmasterDAO = billingmasterDAO;
        this.demographicManager = demographicManager;
    }


    @RequestMapping(path = {"/billing/CA/BC/SimulateTeleplanFile", "/billing/CA/BC/ViewBillingSim",
            "/billing/CA/BC/ViewGenSimulation"}, method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/TeleplanSimulation.jsp")
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)
                || !(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null))) {
            throw new SecurityException("Missing billing simulation privilege");
        }

        String provider = request.getParameter("providers");
        if (provider == null || provider.isBlank()) return SUCCESS;
        LocalDate from;
        LocalDate through;
        try {
            from = optionalDate(request.getParameter("xml_vdate"));
            through = optionalDate(request.getParameter("xml_appointment_date"));
            if (through == null) through = optionalDate(request.getParameter("curDate"));
            if (from != null && through != null && through.isBefore(from)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "The billing end date precedes the start date.");
                return NONE;
            }
        } catch (DateTimeParseException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid billing date.");
            return NONE;
        }
        String dataCenterId = CarlosProperties.getInstance().getProperty("dataCenterId");
        TeleplanSubmission submission = new TeleplanFileWriter(billingmasterDAO, demographicManager).preview(loggedInInfo,
                TeleplanSubmissionPage.selectedProviders(providerDataDao, provider), dataCenterId, from, through);
        request.setAttribute("TeleplanHtmlFile", submission.getHtmlFile());
        return SUCCESS;
    }

    private static LocalDate optionalDate(String value) {
        return value == null || value.isBlank() ? null : LocalDate.parse(value);
    }
}
