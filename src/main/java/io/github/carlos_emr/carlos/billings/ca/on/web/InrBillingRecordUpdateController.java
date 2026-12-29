/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for updating or deleting an INR billing record.
 *
 * <p>Migrated from {@code billing/CA/ON/inr/dbUpdateINRbilling.jsp}. Accepts POST only,
 * enforces {@code _admin.billing} write privilege. Validates service_code and diag_code,
 * then branches on the {@code inraction} parameter to either update or soft-delete
 * the target {@link BillingInr} via {@link BillingInrDao}.
 *
 * @since 2026-04-05
 */
@PageController
public class InrBillingRecordUpdateController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final HttpServletRequest request = CurrentRequest.getRequest();
    private final HttpServletResponse response = CurrentRequest.getResponse();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient BillingInrDao billingInrDao;
    private final transient BillingServiceDao billingServiceDao;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public InrBillingRecordUpdateController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(BillingInrDao.class),
                SpringUtils.getBean(BillingServiceDao.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param billingInrDao BillingInrDao the injected collaborator
     * @param billingServiceDao BillingServiceDao the injected collaborator
     */
    public InrBillingRecordUpdateController(SecurityInfoManager securityInfoManager,
            BillingInrDao billingInrDao,
            BillingServiceDao billingServiceDao) {
        this.securityInfoManager = securityInfoManager;
        this.billingInrDao = billingInrDao;
        this.billingServiceDao = billingServiceDao;
    }

    /**
     * Validates input codes, then updates or deletes the specified INR billing record.
     *
     * @return {@link #SUCCESS} to forward to the view JSP, {@link #ERROR} for validation failures,
     *         or {@link #NONE} if the method is not POST
     * @throws Exception if an unexpected error occurs during persistence
     */
    @RequestMapping(path = "/billing/CA/ON/inr/DbUpdateINRbilling", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/inr/dbUpdateINRbilling.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/billing/CA/ON/inr/dbUpdateINRbilling.jsp")
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required security object: _admin.billing");
        }

        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        String billinginrNo = request.getParameter("billinginr_no") != null ? request.getParameter("billinginr_no").trim() : null;
        if (billinginrNo == null || billinginrNo.trim().isEmpty()) {
            addActionError("Missing billing INR number.");
            request.setAttribute("errorCode", "Missing billing INR number.");
            return ERROR;
        }
        try {
            Integer.parseInt(billinginrNo.trim());
        } catch (NumberFormatException e) {
            addActionError("Invalid billing INR number.");
            request.setAttribute("errorCode", "Invalid billing INR number.");
            return ERROR;
        }
        String serviceCodeParam = request.getParameter("service_code");
        String diagCodeParam = request.getParameter("diag_code");
        String serviceCode = serviceCodeParam != null ? serviceCodeParam.trim() : "";
        String diagCode = diagCodeParam != null ? diagCodeParam.trim() : "";
        String serviceDesc = "";
        String serviceAmount = "";
        String errorCode = "";

        // Validate and resolve service code
        if (serviceCode.isEmpty()) {
            errorCode += "Please input a service code.\n";
        } else {
            serviceCode = serviceCode.substring(0, Math.min(5, serviceCode.length()));
            Calendar cal = GregorianCalendar.getInstance();
            String yyyy = String.valueOf(cal.get(Calendar.YEAR));
            String mm = String.valueOf(cal.get(Calendar.MONTH) + 1);
            String dd = String.valueOf(cal.get(Calendar.DAY_OF_MONTH));

            List<BillingService> bsList = billingServiceDao.findGst(
                    serviceCode, ConversionUtils.fromDateString(yyyy + "-" + mm + "-" + dd));
            for (BillingService bs : bsList) {
                serviceDesc = bs.getDescription();
                serviceCode = bs.getServiceCode();
                serviceAmount = bs.getValue();
            }
            if (serviceAmount.isEmpty()) {
                errorCode += "Service code not found in current fee schedule.\n";
            }
        }

        // Validate diagnostic code — must be exactly 3 numeric digits
        if (diagCode.isEmpty()) {
            errorCode += "Please input a diagnostic code.\n";
        } else {
            diagCode = diagCode.substring(0, Math.min(3, diagCode.length()));
            StringBuilder numCode = new StringBuilder();
            for (int i = 0; i < diagCode.length(); i++) {
                char c = diagCode.charAt(i);
                if (c >= '0' && c <= '9') {
                    numCode.append(c);
                }
            }
            if (numCode.length() < 3) {
                diagCode = "000";
                errorCode += "Please input a diagnostic code.\n";
            }
        }

        String inraction = request.getParameter("inraction");

        if (errorCode.isEmpty()) {
            if ("update".equals(inraction)) {
                // Trim: forms rendered before the trailing-space fix still post "1234567890 " (#7154 A11).
                String demoHinParam = request.getParameter("demo_hin");
                String demoDobParam = request.getParameter("demo_dob");
                String demoHin = demoHinParam == null ? null : demoHinParam.trim();
                String demoDob = demoDobParam == null ? null : demoDobParam.trim();

                BillingInr b = billingInrDao.find(Integer.parseInt(billinginrNo));
                if (b == null) {
                    errorCode += "Billing INR record was not found.\n";
                } else if ("D".equals(b.getStatus())) {
                    errorCode += "Billing INR record has already been deleted.\n";
                } else {
                    b.setHin(demoHin);
                    b.setDob(demoDob);
                    b.setServiceCode(serviceCode);
                    b.setServiceDesc(serviceDesc);
                    b.setBillingAmount(serviceAmount);
                    b.setDiagnosticCode(diagCode);
                    billingInrDao.merge(b);
                }

            } else if ("delete".equals(inraction)) {
                BillingInr bi = billingInrDao.find(Integer.parseInt(billinginrNo));
                if (bi == null) {
                    errorCode += "Billing INR record was not found.\n";
                } else if ("D".equals(bi.getStatus())) {
                    errorCode += "Billing INR record has already been deleted.\n";
                } else {
                    bi.setStatus("D");
                    bi.setCreateDateTime(new Date());
                    billingInrDao.merge(bi);
                }

            } else {
                errorCode += "Unknown action: expected 'update' or 'delete'.\n";
            }
        }

        request.setAttribute("errorCode", errorCode);
        request.setAttribute("inraction", inraction);
        request.setAttribute("billinginr_no", billinginrNo);
        return SUCCESS;
    }
}
