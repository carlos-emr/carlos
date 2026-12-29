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

package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;



/**
 * @author Dennis Warren
 * Company Colcamex Resources
 * Date Jun 4, 2012
 * Revised Jun 6, 2012
 * Comment
 * One action here: save the collection of bills from the
 * session form bean.
 */
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingSessionBean;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingRequestGuards;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class QuickBillingBCSaveController extends PageSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    public QuickBillingBCSaveController() {
    }


    /**
     * Saves the bills the quick billing page collected in this session. POST only: the page's Save form posts, and a
     * GET or HEAD is refused with 405 before the session's bills are read or written.
     */
    @RequestMapping(path = "/saveQuickBillingBC", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "saved", forward = "/quickBillingBC")
    @Outcome(name = "error", view = "/WEB-INF/jsp/billing/CA/BC/quickBillingBC.jsp?saved=false")
    public String execute()
            throws ServletException, IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        // The route's "save" prefix is refused for GET by HttpMethodGuardFilter too; this is the action's own guard.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }
        if (request.getSession().getAttribute("user") == null) {
            return "Logout";
        }


        // Saves the bills the quick billing page collected in this session's form.
        QuickBillingBCHandler quickBillingHandler =
                new QuickBillingBCHandler(QuickBillingBCFormBean.fromSession(request.getSession()));

        if (quickBillingHandler.saveBills()) {

            request.setAttribute("saved", quickBillingHandler.getNumberSaved());
            return "saved";

        } else {

            request.setAttribute("saved", Boolean.FALSE);
            request.setAttribute("saveFailed", Boolean.TRUE);
            request.setAttribute("unsavedBills", quickBillingHandler.getUnsavedBills());
            return "error";

        }

    }
    private ArrayList<BillingSessionBean> billingData;
    @FormField
    private String billingProvider;
    @FormField
    private String billingProviderNo;
    @FormField
    private String serviceDate;
    @FormField
    private String visitLocation;
    private List<BillingFormData.BillingVisit> billingVisitTypes;
    private List<ProviderData> providerList;
    @FormField
    private Boolean isHeaderSet;
    @FormField
    private String creator;
    @FormField
    private String halfBilling;

    public String getHalfBilling() {
        return halfBilling;
    }

    public void setHalfBilling(String halfBilling) {
        this.halfBilling = halfBilling;
    }

    public String getCreator() {
        return creator;
    }

    public void setCreator(String creator) {
        this.creator = creator;
    }

    public void setIsHeaderSet(Boolean set) {
        this.isHeaderSet = set;
    }

    public Boolean getIsHeaderSet() {
        return isHeaderSet;
    }

    public List<ProviderData> getProviderList() {
        return providerList;
    }

    public void setProviderList(List<ProviderData> providerList) {
        this.providerList = providerList;
    }

    public String getBillingProviderNo() {
        return billingProviderNo;
    }

    public void setBillingProviderNo(String billingProviderNo) {
        this.billingProviderNo = billingProviderNo;
    }

    public List<BillingFormData.BillingVisit> getBillingVisitTypes() {
        return billingVisitTypes;
    }

    public void setBillingVisitTypes(List<BillingFormData.BillingVisit> billingVisitTypes) {
        this.billingVisitTypes = billingVisitTypes;
    }

    public String getBillingProvider() {
        return billingProvider;
    }

    public void setBillingProvider(String billingProvider) {
        this.billingProvider = billingProvider;
    }

    public String getServiceDate() {
        return serviceDate;
    }

    public void setServiceDate(String serviceDate) {
        this.serviceDate = serviceDate;
    }

    public String getVisitLocation() {
        return visitLocation;
    }

    public void setVisitLocation(String visitLocation) {
        this.visitLocation = visitLocation;
    }

    public ArrayList<BillingSessionBean> getBillingData() {
        return billingData;
    }

    public void setBillingData(ArrayList<BillingSessionBean> billingData) {
        this.billingData = billingData;
    }
}
