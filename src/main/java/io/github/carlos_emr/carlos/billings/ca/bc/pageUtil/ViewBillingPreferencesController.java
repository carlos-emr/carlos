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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.*;

/**
 * Forwards flow of control to Billing Preferences Screen
 *
 * @version 1.0
 */

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class ViewBillingPreferencesController
        extends PageSupport {
    /** The "Neither" choice of the default referral type. */
    private static final int REFERRAL_NEITHER = 3;

    HttpServletRequest servletRequest = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final SecurityInfoManager securityInfoManager;
    private final BillingPreferencesDAO dao;
    private final PropertyDao propertyDao;
    private final ProviderDao providerDao;

    public ViewBillingPreferencesController(SecurityInfoManager securityInfoManager,
            @Qualifier("billingPreferencesDAO") BillingPreferencesDAO dao, PropertyDao propertyDao,
            ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.dao = dao;
        this.propertyDao = propertyDao;
        this.providerDao = providerDao;
    }

    @RequestMapping(path = "/billing/CA/BC/viewBillingPreferencesAction",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingPreferences.jsp")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(servletRequest);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        // The page shows and saves the signed-in provider's own preferences, not those of a provider number taken from
        // the request (issue #4936).
        this.providerNo = loggedInInfo.getLoggedInProviderNo();
        List<Property> propList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_info, this.getProviderNo());
        Property invoicePayeeInfo = propList.isEmpty() ? null : propList.get(0);

        if (invoicePayeeInfo == null || invoicePayeeInfo.getValue() == null) {
            Provider provider = providerDao.getProvider(this.getProviderNo());
            this.setInvoicePayeeInfo(provider.getFirstName() + " " + provider.getLastName());
        } else {
            this.setInvoicePayeeInfo(invoicePayeeInfo.getValue());
        }
        //Default to true when nothing is set
        this.setInvoicePayeeDisplayClinicInfo(propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_display_clinic, this.getProviderNo()).isEmpty() || propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.invoice_payee_display_clinic, this.getProviderNo()));

        BillingPreference pref = dao.getUserBillingPreference(this.getProviderNo());
        // Only Save stores a record: the bill form takes its default referral type from it. Until then the page shows
        // what applies without one, which is no referral type.
        if (pref == null) {
            pref = new BillingPreference();
            pref.setReferral(REFERRAL_NEITHER);
        }
        BillingFormData billform = new BillingFormData();
        ArrayList billingFormList = new ArrayList<>();
        BillingFormData.BillingForm defaultBillingForm = billform.new BillingForm("Clinic Default", Property.PROPERTY_VALUE.clinicdefault.name());
        billingFormList.add(defaultBillingForm);
        billingFormList.addAll(Arrays.asList(billform.getFormList()));
        servletRequest.setAttribute("billingFormList", billingFormList);

        List<Property> defaultBillingFormPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.default_billing_form, this.getProviderNo());
        this.setDefaultBillingForm(defaultBillingFormPropertyList.isEmpty() ? null : defaultBillingFormPropertyList.get(0).getValue());

        List<Property> defaultBillingProviderPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.default_billing_provider, this.getProviderNo());
        // With nothing saved, the page shows "Clinic Default" rather than the first provider listed, so a first Save does
        // not store a billing-provider override nobody chose (issue #4936).
        this.setDefaultBillingProvider(defaultBillingProviderPropertyList.isEmpty() ? Property.PROPERTY_VALUE.clinicdefault.name()
                : defaultBillingProviderPropertyList.get(0).getValue());

        this.setReferral(String.valueOf(pref.getReferral()));
        // Likewise no payee ("NONE") rather than the first provider listed, when none is saved (a new record holds "").
        String savedPayeeNo = pref.getDefaultPayeeNo();
        this.setPayeeProviderNo(savedPayeeNo == null || savedPayeeNo.isEmpty() ? "NONE" : savedPayeeNo);

        List<Provider> providerList = providerDao.getBillableProvidersInBC(loggedInInfo);
        // add a selection to trigger a "custom" option
        Provider customProvider = new Provider("CUSTOM", "", null, null, null, "Custom");
        Provider blankProvider = new Provider("NONE", "", null, null, null, "");
        if (providerList == null) {
            providerList = Arrays.asList(customProvider, blankProvider);
        } else {
            providerList.add(customProvider);
            providerList.add(blankProvider);
        }
        servletRequest.setAttribute("providerList", providerList);

        providerList = providerDao.getProvidersWithNonEmptyOhip(loggedInInfo);
        // add the clinic default selection to the select list
        Provider defaultProvider = new Provider(Property.PROPERTY_VALUE.clinicdefault.name(), "", null, null, null, "Clinic Default");
        if (providerList == null) {
            providerList = Collections.singletonList(defaultProvider);
        } else {
            providerList.add(defaultProvider);
        }
        servletRequest.setAttribute("billingProviderList", providerList);

        // Check for a per-provider property and if none set it to CLINICDEFAULT
        List<Property> defaultServiceLocationPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.bc_default_service_location, this.getProviderNo());
        if (!defaultServiceLocationPropertyList.isEmpty()) {
            this.setDefaultServiceLocation(defaultServiceLocationPropertyList.get(0).getValue());
        } else {
            this.setDefaultServiceLocation(Property.PROPERTY_VALUE.clinicdefault.name());
        }

        // Prepare a formatted list of service locations
        String billRegion = CarlosProperties.getInstance().getProperty("billregion", "");
        BillingFormData billingFormData = new BillingFormData();
        ArrayList<BillingFormData.BillingVisit> billingVisits = new ArrayList<>();
        billingVisits.add(new BillingFormData.BillingVisit(Property.PROPERTY_VALUE.clinicdefault.name(), "Clinic Default"));
        billingVisits.addAll(billingFormData.getVisitType(billRegion));
        servletRequest.setAttribute("serviceLocationList", billingVisits);

        // Prepare a list of default yes/no/clinic values for use on the preferences page (eg. display dx2/3)
        Map<String, String> defaultYesNoList = new HashMap<>();
        defaultYesNoList.put(Property.PROPERTY_VALUE.clinicdefault.name(), "Clinic Default");
        defaultYesNoList.put("true", "Yes");
        defaultYesNoList.put("false", "No");
        servletRequest.setAttribute("defaultYesNoList", defaultYesNoList);

        return SUCCESS;
    }

    @FormField
    private String providerNo;
    @FormField
    private String referral;
    @FormField
    private String payeeProviderNo;
    @FormField
    private String gstNo;
    @FormField
    private boolean useClinicGstNo;
    @FormField
    private boolean autoPopulateRefer;

    //What to display for payee info when this providers gets referred to as a payee on an invoice
    @FormField
    private String invoicePayeeInfo;
    @FormField
    private boolean invoicePayeeDisplayClinicInfo;

    //Default billing form preference
    @FormField
    private String defaultBillingForm;
    @FormField
    private String formCode;
    @FormField
    private String description;

    //Default billing provider preference
    @FormField
    private String defaultBillingProvider;

    //Default Teleplan service location (visittype)
    @FormField
    private String defaultServiceLocation;

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    @PageAttribute
    public String getReferral() {
        return referral;
    }

    public void setReferral(String referral) {
        this.referral = referral;
    }

    @PageAttribute
    public String getPayeeProviderNo() {
        return payeeProviderNo;
    }

    public void setPayeeProviderNo(String payeeProviderNo) {
        this.payeeProviderNo = payeeProviderNo;
    }

    public String getGstNo() {
        return gstNo;
    }

    public void setGstNo(String gstNo) {
        this.gstNo = gstNo;
    }

    public boolean isUseClinicGstNo() {
        return useClinicGstNo;
    }

    public void setUseClinicGstNo(boolean useClinicGstNo) {
        this.useClinicGstNo = useClinicGstNo;
    }

    public boolean isAutoPopulateRefer() {
        return autoPopulateRefer;
    }

    public void setAutoPopulateRefer(boolean autoPopulateRefer) {
        this.autoPopulateRefer = autoPopulateRefer;
    }

    @PageAttribute
    public String getInvoicePayeeInfo() {
        return invoicePayeeInfo;
    }

    public void setInvoicePayeeInfo(String invoicePayeeInfo) {
        this.invoicePayeeInfo = invoicePayeeInfo;
    }

    public boolean isInvoicePayeeDisplayClinicInfo() {
        return invoicePayeeDisplayClinicInfo;
    }

    public void setInvoicePayeeDisplayClinicInfo(boolean invoicePayeeDisplayClinicInfo) {
        this.invoicePayeeDisplayClinicInfo = invoicePayeeDisplayClinicInfo;
    }

    @PageAttribute
    public String getDefaultBillingForm() {
        return defaultBillingForm;
    }

    public void setDefaultBillingForm(String defaultBillingForm) {
        this.defaultBillingForm = defaultBillingForm;
    }

    public String getFormCode() {
        return formCode;
    }

    public void setFormCode(String formCode) {
        this.formCode = formCode;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @PageAttribute
    public String getDefaultBillingProvider() {
        return defaultBillingProvider;
    }

    public void setDefaultBillingProvider(String defaultBillingProvider) {
        this.defaultBillingProvider = defaultBillingProvider;
    }

    @PageAttribute
    public String getDefaultServiceLocation() {
        return defaultServiceLocation;
    }

    public void setDefaultServiceLocation(String defaultServiceLocation) {
        this.defaultServiceLocation = defaultServiceLocation;
    }
}
