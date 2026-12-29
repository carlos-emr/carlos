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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData.BillingVisit;

/**
 * @author Dennis Warren
 * Company Colcamex Resources
 * Date Jun 4, 2012
 * Revised Jun 6, 2012
 * Comment
 * three actions here
 * 1. get display
 * 2. add entry to bean
 * 3. remove entry from bean
 */
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBillingManager.UnreadablePriceException;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingSessionBean;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class QuickBillingBCController extends PageSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private ObjectNode billingEntry;
    private QuickBillingBCHandler quickBillingHandler;

    public QuickBillingBCController() {
    }

    
    /** Request parameter that removes the bill at the given row. */
    private static final String REMOVE_PARAM = "remove";

    /** Request attribute set when an add named no patient; the page then shows that the bill was not added. */
    static final String PATIENT_NOT_FOUND = "patientNotFound";

    /** Request attribute naming the service code that kept a bill from being added, because its price is not an amount. */
    static final String CODE_WITHOUT_PRICE = "codeWithoutPrice";

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @RequestMapping(path = "/quickBillingBC", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/quickBillingBC.jsp")
    public String execute() throws ServletException, IOException {
        String creator = (String) request.getSession().getAttribute("user");
        if (creator == null) {
            return "Logout";
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        // Add (data) and remove change the bill list; they accept only POST, as the page sends them.
        // HTTP method names are case-sensitive (RFC 9110), so only an exact POST is accepted.
        boolean changesBills = request.getParameter("data") != null || request.getParameter(REMOVE_PARAM) != null;
        if (changesBills && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        // The header and the bills added so far must survive between requests: the page adds or
        // removes one bill per request and the save action reads them all.
        QuickBillingBCFormBean quickBillingBCFormBean = QuickBillingBCFormBean.fromSession(request.getSession());
        quickBillingHandler = new QuickBillingBCHandler(quickBillingBCFormBean);

        if (request.getParameter("data") != null) {

            billingEntry = (ObjectNode) objectMapper.readTree(request.getParameter("data"));
            billingEntry.put("creator", creator);

            // check if the main header items are set.
            // if not then set them otherwise go on to get the other input.
            if (!Boolean.TRUE.equals(quickBillingBCFormBean.getIsHeaderSet())) {

                quickBillingHandler.setHeader(billingEntry);
                quickBillingBCFormBean.setIsHeaderSet(true);
            }

            // add data to the quick billing session form bean; an add whose patient number matches no
            // patient adds nothing, and the page says so
            try {
                if (!quickBillingHandler.addBill(LoggedInInfo.getLoggedInInfoFromSession(request), this.billingEntry)) {
                    request.setAttribute(PATIENT_NOT_FOUND, Boolean.TRUE);
                }
            } catch (UnreadablePriceException noPrice) {
                request.setAttribute(CODE_WITHOUT_PRICE, noPrice.getServiceCode());
            }

            return SUCCESS;

            // if request is to remove an entry.
        } else if (request.getParameter(REMOVE_PARAM) != null) {

            if (quickBillingHandler.removeBill(request.getParameter(REMOVE_PARAM))) {

                return SUCCESS;

            }

            // Opening or refreshing the page retains queued invoices, including a failed save.
        } else {

            // add some needed form elements to the bean
            BillingFormData billingFormData = new BillingFormData();
            List<BillingVisit> billingVisit = billingFormData.getVisitType(QuickBillingBCHandler.BILLING_PROV);

            List<ProviderData> activeProviders = quickBillingHandler.getProviderDao().findAll(false);

            quickBillingBCFormBean.setProviderList(activeProviders);
            quickBillingBCFormBean.setBillingVisitTypes(billingVisit);
        }

        return SUCCESS;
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
    private List<BillingVisit> billingVisitTypes;
    private List<ProviderData> providerList;
    private Boolean isHeaderSet;
    @FormField
    private String creator;
    @FormField
    private String halfBilling;

    public ArrayList<BillingSessionBean> getBillingData() {
        return billingData;
    }

    public void setBillingData(ArrayList<BillingSessionBean> billingData) {
        this.billingData = billingData;
    }

    public String getBillingProvider() {
        return billingProvider;
    }

    public void setBillingProvider(String billingProvider) {
        this.billingProvider = billingProvider;
    }

    public String getBillingProviderNo() {
        return billingProviderNo;
    }

    public void setBillingProviderNo(String billingProviderNo) {
        this.billingProviderNo = billingProviderNo;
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

    public List<BillingVisit> getBillingVisitTypes() {
        return billingVisitTypes;
    }

    public void setBillingVisitTypes(List<BillingVisit> billingVisitTypes) {
        this.billingVisitTypes = billingVisitTypes;
    }

    public List<ProviderData> getProviderList() {
        return providerList;
    }

    public void setProviderList(List<ProviderData> providerList) {
        this.providerList = providerList;
    }

    public Boolean getHeaderSet() {
        return isHeaderSet;
    }

    public void setHeaderSet(@FormField Boolean headerSet) {
        isHeaderSet = headerSet;
    }

    public String getCreator() {
        return creator;
    }

    public void setCreator(String creator) {
        this.creator = creator;
    }

    public String getHalfBilling() {
        return halfBilling;
    }

    public void setHalfBilling(String halfBilling) {
        this.halfBilling = halfBilling;
    }
}
