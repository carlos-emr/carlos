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
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
import java.util.*;

/**
 * Forwards flow of control to Billing Preferences Screen
 *
 * @version 1.0
 */

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class ViewBillingPreferencesController
        extends PageSupport {
    /** The "Neither" choice of the default referral type. */
    private static final int REFERRAL_NEITHER = 3;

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
    public String execute(HttpServletRequest servletRequest, Model model) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(servletRequest);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        // The page shows and saves the signed-in provider's own preferences, not those of a provider number taken from
        // the request (issue #4936).
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        List<Property> propList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_info, providerNo);
        Property invoicePayeeInfo = propList.isEmpty() ? null : propList.get(0);

        if (invoicePayeeInfo == null || invoicePayeeInfo.getValue() == null) {
            Provider provider = providerDao.getProvider(providerNo);
            model.addAttribute("invoicePayeeInfo", provider.getFirstName() + " " + provider.getLastName());
        } else {
            model.addAttribute("invoicePayeeInfo", invoicePayeeInfo.getValue());
        }

        BillingPreference pref = dao.getUserBillingPreference(providerNo);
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

        List<Property> defaultBillingFormPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.default_billing_form, providerNo);
        model.addAttribute("defaultBillingForm", defaultBillingFormPropertyList.isEmpty() ? null : defaultBillingFormPropertyList.get(0).getValue());

        List<Property> defaultBillingProviderPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.default_billing_provider, providerNo);
        // With nothing saved, the page shows "Clinic Default" rather than the first provider listed, so a first Save does
        // not store a billing-provider override nobody chose (issue #4936).
        model.addAttribute("defaultBillingProvider", defaultBillingProviderPropertyList.isEmpty() ? Property.PROPERTY_VALUE.clinicdefault.name()
                : defaultBillingProviderPropertyList.get(0).getValue());

        model.addAttribute("referral", String.valueOf(pref.getReferral()));
        // Likewise no payee ("NONE") rather than the first provider listed, when none is saved (a new record holds "").
        String savedPayeeNo = pref.getDefaultPayeeNo();
        model.addAttribute("payeeProviderNo", savedPayeeNo == null || savedPayeeNo.isEmpty() ? "NONE" : savedPayeeNo);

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
        List<Property> defaultServiceLocationPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.bc_default_service_location, providerNo);
        if (!defaultServiceLocationPropertyList.isEmpty()) {
            model.addAttribute("defaultServiceLocation", defaultServiceLocationPropertyList.get(0).getValue());
        } else {
            model.addAttribute("defaultServiceLocation", Property.PROPERTY_VALUE.clinicdefault.name());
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
}
