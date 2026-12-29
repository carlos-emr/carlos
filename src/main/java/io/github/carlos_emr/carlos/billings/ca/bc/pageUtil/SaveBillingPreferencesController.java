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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingRequestGuards;

import java.util.List;


/**
 * Struts 2 action for saving British Columbia billing preferences for a provider.
 * <p>
 * This action persists multiple types of billing preferences including:
 * <ul>
 * <li>Default billing form preference</li>
 * <li>Default billing provider</li>
 * <li>Default Teleplan service location (visit type)</li>
 * <li>Referral settings</li>
 * <li>Payee provider number</li>
 * <li>Invoice payee information display settings</li>
 * <li>GST number preferences</li>
 * <li>Auto-populate referral setting</li>
 * </ul>
 * <p>
 * All properties are automatically populated by Struts 2 from request parameters
 * before the execute() method is called.
 *
 * @since 2006-04-20
 */
@PageController
public class SaveBillingPreferencesController
        extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private final BillingPreferencesDAO billingPreferencesDAO;
    private final PropertyDao propertyDao;

    public SaveBillingPreferencesController(SecurityInfoManager securityInfoManager,
            @Qualifier("billingPreferencesDAO") BillingPreferencesDAO billingPreferencesDAO, PropertyDao propertyDao) {
        this.securityInfoManager = securityInfoManager;
        this.billingPreferencesDAO = billingPreferencesDAO;
        this.propertyDao = propertyDao;
    }

    /**
     * Saves British Columbia billing preferences for the specified provider.
     * <p>
     * This method persists or updates the following preferences:
     * <ul>
     * <li>Default billing form - stored in Property table</li>
     * <li>Default billing provider - stored in Property table (if provided)</li>
     * <li>Default service location (Teleplan visit type) - stored in Property table (if provided)</li>
     * <li>Auto-populate referral flag - stored in Property table</li>
     * <li>Invoice payee information - stored in Property table</li>
     * <li>Invoice display clinic info flag - stored in Property table</li>
     * <li>Referral number and payee provider - stored in BillingPreference table</li>
     * </ul>
     * <p>
     * For each preference, the method checks if a record exists and either creates
     * a new one or updates the existing record, always for the signed-in provider. The providerNo is set as a
     * request attribute for use by the result page.
     *
     * @return String "success" to forward to the result page, or {@code NONE} after a 405 for a request that is not a POST
     */
    @RequestMapping(path = "/billing/CA/BC/saveBillingPreferencesAction",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(forward = "/billing/CA/BC/viewBillingPreferencesAction")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute SaveBillingPreferencesForm form) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        // The preferences page posts; a GET or HEAD is refused before any preference is read or written.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }
        // The preferences are the signed-in provider's own; a provider number posted with the form is not used. The
        // form never filled it, and an empty one stored the preferences as clinic-wide settings (issue #4936).
        form.setProviderNo(loggedInInfo.getLoggedInProviderNo());


        List<Property> defaultBillingFormPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.default_billing_form, form.getProviderNo());
        Property defaultBillingFormProperty = defaultBillingFormPropertyList.isEmpty() ? null : defaultBillingFormPropertyList.get(0);
        String selectedDefaultBillingForm = form.getDefaultBillingForm();
        if (defaultBillingFormProperty == null) {
            defaultBillingFormProperty = new Property();
            defaultBillingFormProperty.setValue(selectedDefaultBillingForm);
            defaultBillingFormProperty.setProviderNo(form.getProviderNo());
            defaultBillingFormProperty.setName(Property.PROPERTY_KEY.default_billing_form.name());
            propertyDao.persist(defaultBillingFormProperty);
        } else {
            defaultBillingFormProperty.setValue(selectedDefaultBillingForm);
            propertyDao.merge(defaultBillingFormProperty);
        }

        // Default Billing Provider
        String selectedDefaultBillingProvider = form.getDefaultBillingProvider();
        if (StringUtils.isNotEmpty(selectedDefaultBillingProvider)) {
            List<Property> defaultBillingProviderPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.default_billing_provider, form.getProviderNo());
            Property defaultBillingProviderProperty = defaultBillingProviderPropertyList.isEmpty() ? null : defaultBillingProviderPropertyList.get(0);
            if (defaultBillingProviderProperty == null) {
                defaultBillingProviderProperty = new Property();
                defaultBillingProviderProperty.setProviderNo(form.getProviderNo());
                defaultBillingProviderProperty.setValue(selectedDefaultBillingProvider);
                defaultBillingProviderProperty.setName(Property.PROPERTY_KEY.default_billing_provider.name());
                propertyDao.persist(defaultBillingProviderProperty);
            } else {
                defaultBillingProviderProperty.setValue(selectedDefaultBillingProvider);
                propertyDao.merge(defaultBillingProviderProperty);
            }
        }

        // Default Service Location
        String selectedDefaultServiceLocation = form.getDefaultServiceLocation();
        if (StringUtils.isNotEmpty(selectedDefaultServiceLocation)) {
            List<Property> defaultServiceLocationPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.bc_default_service_location, form.getProviderNo());
            Property defaultServiceLocationProperty = defaultServiceLocationPropertyList.isEmpty() ? null : defaultServiceLocationPropertyList.get(0);
            if (defaultServiceLocationProperty == null) {
                defaultServiceLocationProperty = new Property();
                defaultServiceLocationProperty.setProviderNo(form.getProviderNo());
                defaultServiceLocationProperty.setValue(selectedDefaultServiceLocation);
                defaultServiceLocationProperty.setName(Property.PROPERTY_KEY.bc_default_service_location.name());
                propertyDao.persist(defaultServiceLocationProperty);
            } else {
                defaultServiceLocationProperty.setValue(selectedDefaultServiceLocation);
                propertyDao.merge(defaultServiceLocationProperty);
            }
        }

        List<Property> propList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_info, form.getProviderNo());
        Property invoicePayeeInfo = propList.isEmpty() ? null : propList.get(0);
        propList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_display_clinic, form.getProviderNo());
        Property invoiceDisplayClinicInfo = propList.isEmpty() ? null : propList.get(0);


        propList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.auto_populate_refer, form.getProviderNo());
        Property autoPopulateRefer = propList.isEmpty() ? null : propList.get(0);
        // The page disables the box while the clinic-wide setting is on, so nothing is posted for it then: keep the
        // provider's own choice for when that setting is turned off.
        boolean autoPopulateReferPosted = !clinicWideAutoPopulateRefer(propertyDao);
        if (autoPopulateReferPosted && autoPopulateRefer == null) {
            autoPopulateRefer = new Property();
            autoPopulateRefer.setValue(Boolean.toString(form.isAutoPopulateRefer()));
            autoPopulateRefer.setProviderNo(form.getProviderNo());
            autoPopulateRefer.setName(Property.PROPERTY_KEY.auto_populate_refer.name());
            propertyDao.persist(autoPopulateRefer);
        } else if (autoPopulateReferPosted) {
            autoPopulateRefer.setValue(Boolean.toString(form.isAutoPopulateRefer()));
            propertyDao.merge(autoPopulateRefer);
        }

        if (invoicePayeeInfo == null) {
            invoicePayeeInfo = new Property();
            invoicePayeeInfo.setName(Property.PROPERTY_KEY.invoice_payee_info.name());
            invoicePayeeInfo.setProviderNo(form.getProviderNo());
            invoicePayeeInfo.setValue(form.getInvoicePayeeInfo());
            propertyDao.persist(invoicePayeeInfo);
        } else {
            invoicePayeeInfo.setValue(form.getInvoicePayeeInfo());
            propertyDao.merge(invoicePayeeInfo);
        }

        if (invoiceDisplayClinicInfo == null) {
            invoiceDisplayClinicInfo = new Property();
            invoiceDisplayClinicInfo.setName(Property.PROPERTY_KEY.invoice_payee_display_clinic.name());
            invoiceDisplayClinicInfo.setProviderNo(form.getProviderNo());
            invoiceDisplayClinicInfo.setValue("" + form.isInvoicePayeeDisplayClinicInfo());
            propertyDao.persist(invoiceDisplayClinicInfo);
        } else {
            invoiceDisplayClinicInfo.setValue("" + form.isInvoicePayeeDisplayClinicInfo());
            propertyDao.merge(invoiceDisplayClinicInfo);
        }

        BillingPreference pref = billingPreferencesDAO.getUserBillingPreference(form.getProviderNo());
        if (pref == null) {
            pref = new BillingPreference();
            pref.setProviderNo(form.getProviderNo());
            pref.setReferral(Integer.parseInt(form.getReferral()));
            pref.setDefaultPayeeNo(form.getPayeeProviderNo());
            billingPreferencesDAO.persist(pref);
        } else {
            pref.setReferral(Integer.parseInt(form.getReferral()));
            pref.setDefaultPayeeNo(form.getPayeeProviderNo());
            billingPreferencesDAO.merge(pref);
        }
        request.setAttribute("providerNo", form.getProviderNo());
        return SUCCESS;
    }

    /** Whether the clinic-wide auto-populate setting is on: as on the page, any clinic-wide row that is true. */
    private static boolean clinicWideAutoPopulateRefer(PropertyDao propertyDao) {
        return propertyDao.findGlobalByName(Property.PROPERTY_KEY.auto_populate_refer).stream()
                .anyMatch(property -> Boolean.parseBoolean(property.getValue()));
    }
}
