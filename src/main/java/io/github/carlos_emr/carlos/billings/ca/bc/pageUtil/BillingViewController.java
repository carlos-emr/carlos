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


package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillRecipient;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBillingManager.BillingItem;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;

import io.github.carlos_emr.carlos.utility.LogSafe;
@PageController
public final class BillingViewController
        extends PageSupport {

    /** Request attribute: the billing numbers (digits) of every bill the rendered receipt combines. */
    static final String RECEIPT_BILLING_NOS = "receiptBillingNos";

    /**
     * Request attribute: this action, from which the receipt page fills the "Billing To" fields
     * and the billing note. Without it those fields rendered empty, and "Update Invoice" saved
     * the empty values over the stored recipient and note (issue #6938, W2B-D14-01).
     */
    static final String RECEIPT_FORM = "billingViewForm";

    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static Logger log = MiscUtils.getLogger();
    private final BillingPreferencesDAO billingPreferencesDAO;
    private final PropertyDao propertyDao;
    private final ProviderDao providerDao;

    public BillingViewController(SecurityInfoManager securityInfoManager,
            @Qualifier("billingPreferencesDAO") BillingPreferencesDAO billingPreferencesDAO, PropertyDao propertyDao,
            ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.billingPreferencesDAO = billingPreferencesDAO;
        this.propertyDao = propertyDao;
        this.providerDao = providerDao;
    }

    @RequestMapping(path = "/billing/CA/BC/billingView", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingView.jsp")
    @Outcome(name = "private", view = "/WEB-INF/jsp/billing/CA/BC/billReceipt.jsp")
    public String execute() throws IOException,
            ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        // ON callers no longer enter this BC action — they hit
        // billing/CA/ON/ViewBillingOB2 (BillingOB2ViewController) directly.
        // The historic "if billregion==ON, redirect" crossover has been
        // dropped along with the corresponding name="ON" result mapping.
        BillingViewBean bean = new BillingViewBean();
        String billingNoParam = request.getParameter("billing_no");
        if (billingNoParam == null || !billingNoParam.matches("\\d{1,9}")) {
            log.warn("Invalid billing_no rejected");
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        bean.loadBilling(billingNoParam);
        BillingBillingManager bmanager = new BillingBillingManager();
        ArrayList<BillingItem> billItem = new ArrayList<BillingItem>();
        String[] billingN = request.getParameterValues("billing_no");
        if (billingN == null) {
            log.warn("Missing billing_no parameter values");
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        for (String bn : billingN) {
            if (bn == null || !bn.matches("\\d{1,9}")) {
                log.warn("Invalid billing_no in parameter values");
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }

        for (int i = 0; i < billingN.length; i++) {
            log.debug("billn " + i + " " + billingN[i]);
            ArrayList<BillingItem> tempBillItem = bmanager.getBillView(billingN[i]);
            billItem.addAll(tempBillItem);
        }

        log.debug("Calling getGrandTotal");
        bean.setBillItem(billItem);

        bean.calculateSubtotal();
        log.debug("GrandTotal" + bmanager.getGrandTotal(billItem));
        bean.setGrandtotal(bmanager.getGrandTotal(billItem));
        DemographicData demoData = new DemographicData();
        log.debug("Calling Demo");

        Demographic demo = demoData.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), bean.getPatientNo());
        if (demo == null) {
            log.warn("BillingViewController: demographic not found for patientNo={}",
                    LogSafe.sanitize(bean.getPatientNo()));
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        bean.setPatientLastName(demo.getLastName());
        bean.setPatientFirstName(demo.getFirstName());
        bean.setPatientDoB(demo.getDateOfBirth());
        bean.setPatientAddress1(demo.getAddress());
        bean.setPatientAddress2(demo.getCity());
        bean.setPatientPostal(demo.getPostal());
        bean.setPatientSex(demo.getSex());
        bean.setPatientPHN(Objects.toString(demo.getHin(), "") + Objects.toString(demo.getVer(), ""));
        bean.setPatientHCType(demo.getHcType());
        bean.setPatientAge(demo.getAge());
        this.setBillingNo(bean.getBillingNo());
        log.debug("End Demo Call billing No{}", LogSafe.sanitize(request.getParameter("billing_no")));
        //Loading bill Recipient Data
        List<BillRecipient> billRecipList = bean.getBillRecipient(request.getParameter("billing_no"));
        if (!billRecipList.isEmpty()) {
            log.debug("Filling recep with last details");
            BillRecipient rec = billRecipList.get(0);
            this.setRecipientAddress(rec.getAddress());
            this.setRecipientCity(rec.getCity());
            this.setRecipientName(rec.getName());
            this.setRecipientPostal(rec.getPostal());
            this.setRecipientProvince(ISO36612.forAddress(rec.getProvince()));
            this.setBillPatient("0");
        } else {
            log.debug("Filling recep with demo details");
            this.setRecipientName(demo.getFirstName() + " " + demo.getLastName());
            this.setRecipientCity(demo.getCity());
            this.setRecipientAddress(demo.getAddress());
            this.setRecipientPostal(demo.getPostal());
            this.setRecipientProvince(ISO36612.forAddress(demo.getProvince()));
            this.setBillPatient("1");
        }
        this.setMessageNotes(bean.getMessageNotes());
        this.setBillStatus(bean.getBillingType());
        this.setPaymentMethod(bean.getPaymentMethod());
        // This window's invoice, for the page this request renders. In the session it was the
        // invoice viewed last in any window, which the receipt shown after "Update Invoice" then
        // displayed and printed in place of the one updated (issue #4673).
        request.setAttribute("billingViewBean", bean);
        request.setAttribute(RECEIPT_FORM, this);
        // Every bill this receipt combines (a private bill is saved one row per service line), so
        // "Update Invoice" can show the same receipt again rather than its first line alone.
        request.setAttribute(RECEIPT_BILLING_NOS, List.of(billingN));
        String receipt = request.getParameter("receipt");
        if (receipt != null && receipt.equals("yes")) {

            BillingPreference pref = billingPreferencesDAO.getUserBillingPreference(bean.getBillingProvider());

            if (pref == null || "NONE".equals(pref.getDefaultPayeeNo())) {
                bean.setDefaultPayeeInfo("");
            } else if ("CUSTOM".equals(pref.getDefaultPayeeNo())) {
                List<Property> propList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_info, bean.getBillingProvider());
                bean.setDefaultPayeeInfo(!propList.isEmpty() ? propList.get(0).getValue() : "");
            } else {
                Provider p = providerDao.getProvider(pref.getDefaultPayeeNo());
                bean.setDefaultPayeeInfo(p != null ? p.getFormattedName() : "");
            }
            return "private";
        }

        return SUCCESS;
    }

    @FormField
    private String amountReceived;
    @FormField
    private String messageNotes;
    @FormField
    private String recipientAddress;
    @FormField
    private String recipientCity;
    @FormField
    private String recipientName;
    @FormField
    private String recipientPostal;
    @FormField
    private String recipientProvince;
    @FormField
    String requestId;
    @FormField
    private String billStatus;
    @FormField
    private String billingNo;
    @FormField
    private String paymentMethod;
    @FormField
    private String billPatient;

    public String getRequestId() {
        return requestId;
    }

    public String getAmountReceived() {
        return amountReceived;
    }

    public String getRecipientProvince() {
        return recipientProvince;
    }

    public String getRecipientPostal() {
        return recipientPostal;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public String getRecipientCity() {
        return recipientCity;
    }

    public String getRecipientAddress() {
        return recipientAddress;
    }

    public String getMessageNotes() {
        return messageNotes;
    }

    public String getBillStatus() {
        return billStatus;
    }

    public String getBillingNo() {
        return billingNo;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public String getBillPatient() {
        return billPatient;
    }

    public void setRequestId(String id) {
        this.requestId = id;
    }

    public void setAmountReceived(String amountReceived) {
        this.amountReceived = amountReceived;
    }

    public void setMessageNotes(String messageNotes) {
        this.messageNotes = messageNotes;
    }

    public void setRecipientAddress(String recipientAddress) {
        this.recipientAddress = recipientAddress;
    }

    public void setRecipientCity(String recipientCity) {
        this.recipientCity = recipientCity;
    }

    public void setRecipientName(String recipientName) {
        this.recipientName = recipientName;
    }

    public void setRecipientPostal(String recipientPostal) {
        this.recipientPostal = recipientPostal;
    }

    public void setRecipientProvince(String recipientProvince) {
        this.recipientProvince = recipientProvince;
    }

    public void setBillStatus(String billStatus) {
        this.billStatus = billStatus;
    }

    public void setBillingNo(String billingNo) {
        this.billingNo = billingNo;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public void setBillPatient(String billPatient) {
        this.billPatient = billPatient;
    }
}
