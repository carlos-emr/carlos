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
 * Modifications by CARLOS Contributors, 2026: rewritten from SaveBillingPreferences2Action.java and
 * ViewBillingPreferences2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property.PROPERTY_KEY;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * What a provider in British Columbia finds chosen on a new bill and prints on private invoices.
 *
 * <p>Everything belongs to the signed-in user. A row without a provider would be a setting of the whole clinic.</p>
 *
 * @since 2026-12-31
 */
@Service
@Transactional(readOnly = true)
public class BillingPreferencesService {

    private static final String CLINIC_DEFAULT = Property.PROPERTY_VALUE.clinicdefault.name();
    private static final String CLINIC_DEFAULT_TEXT = "Clinic Default";
    private static final String NO_PAYEE = "NONE";
    /** The payee is what the provider wrote. */
    private static final String OWN_WORDS = "CUSTOM";
    /** "Neither" of the referral types. The bill form chooses none for a provider without a record. */
    private static final int NO_REFERRAL = 3;

    private final BillingPreferencesDAO preferences;
    private final PropertyDao properties;
    private final ProviderDao providers;
    private final CtlBillingServiceDao billingForms;
    private final BillingBCDao locations;

    public BillingPreferencesService(@Qualifier("billingPreferencesDAO") BillingPreferencesDAO preferences,
            PropertyDao properties, ProviderDao providers, CtlBillingServiceDao billingForms, BillingBCDao locations) {
        this.preferences = preferences;
        this.properties = properties;
        this.providers = providers;
        this.billingForms = billingForms;
        this.locations = locations;
    }

    /**
     * @param defaultBillingProvider {@code null} or empty leaves the stored one as it is
     * @param referral               1 refers to, 2 is referred by, 3 neither
     * @param autoPopulateRefer      has no effect while the clinic has it on for everybody
     * @param defaultServiceLocation {@code null} or empty leaves the stored one as it is
     * @param payeeProviderNo        the number of a provider, {@code CUSTOM} or {@code NONE}
     */
    public record Preferences(String defaultBillingProvider, int referral, boolean autoPopulateRefer,
                              String defaultBillingForm, String defaultServiceLocation, String payeeProviderNo,
                              String invoicePayeeInfo, boolean invoicePayeeDisplayClinicInfo) {
    }

    /**
     * The preferences of the user. What was never saved is the default of the clinic, no referral, no payee and the
     * name of the user, so that the first save stores no choice that nobody made.
     */
    public Preferences of(LoggedInInfo user) {
        String provider = user.getLoggedInProviderNo();
        BillingPreference stored = preferences.getUserBillingPreference(provider);
        String payee = stored == null ? null : stored.getDefaultPayeeNo();
        return new Preferences(value(PROPERTY_KEY.default_billing_provider, provider, CLINIC_DEFAULT),
                stored == null ? NO_REFERRAL : stored.getReferral(),
                Boolean.parseBoolean(value(PROPERTY_KEY.auto_populate_refer, provider, null)),
                value(PROPERTY_KEY.default_billing_form, provider, null),
                value(PROPERTY_KEY.bc_default_service_location, provider, CLINIC_DEFAULT),
                StringUtils.isEmpty(payee) ? NO_PAYEE : payee, payeeInfo(provider),
                Boolean.parseBoolean(value(PROPERTY_KEY.invoice_payee_display_clinic, provider, null)));
    }

    /**
     * Whom a patient pays, as it stands on the receipts of this provider: somebody of the clinic, the provider's own
     * words, or nobody.
     *
     * @return empty for nobody
     */
    public String payeeOfReceipts(String provider) {
        BillingPreference stored = preferences.getUserBillingPreference(provider);
        String payee = stored == null ? null : stored.getDefaultPayeeNo();
        if (StringUtils.isEmpty(payee) || NO_PAYEE.equals(payee)) return "";
        if (OWN_WORDS.equals(payee)) {
            return StringUtils.defaultString(value(PROPERTY_KEY.invoice_payee_info, provider, ""));
        }
        Provider named = providers.getProvider(payee);
        return named == null ? "" : named.getFormattedName();
    }

    private String payeeInfo(String provider) {
        String own = value(PROPERTY_KEY.invoice_payee_info, provider, null);
        if (own != null) return own;
        Provider named = providers.getProvider(provider);
        return named.getFirstName() + " " + named.getLastName();
    }

    private String value(PROPERTY_KEY key, String provider, String otherwise) {
        List<Property> stored = properties.findByNameAndProvider(key, provider);
        return stored.isEmpty() ? otherwise : stored.getFirst().getValue();
    }

    /** Saves all preferences of the user, or none of them. */
    @Transactional
    public void save(LoggedInInfo user, Preferences chosen) {
        String provider = user.getLoggedInProviderNo();
        store(PROPERTY_KEY.default_billing_form, provider, chosen.defaultBillingForm());
        if (StringUtils.isNotEmpty(chosen.defaultBillingProvider())) {
            store(PROPERTY_KEY.default_billing_provider, provider, chosen.defaultBillingProvider());
        }
        if (StringUtils.isNotEmpty(chosen.defaultServiceLocation())) {
            store(PROPERTY_KEY.bc_default_service_location, provider, chosen.defaultServiceLocation());
        }
        // The page sends nothing for a box that it had to lock. The own choice counts again once the clinic's is off.
        if (!isReferralFilledInForEverybody()) {
            store(PROPERTY_KEY.auto_populate_refer, provider, Boolean.toString(chosen.autoPopulateRefer()));
        }
        store(PROPERTY_KEY.invoice_payee_info, provider, chosen.invoicePayeeInfo());
        store(PROPERTY_KEY.invoice_payee_display_clinic, provider, Boolean.toString(chosen.invoicePayeeDisplayClinicInfo()));

        BillingPreference stored = preferences.getUserBillingPreference(provider);
        BillingPreference preference = stored == null ? new BillingPreference() : stored;
        preference.setProviderNo(provider);
        preference.setReferral(chosen.referral());
        preference.setDefaultPayeeNo(chosen.payeeProviderNo());
        if (stored == null) {
            preferences.persist(preference);
        } else {
            preferences.merge(preference);
        }
    }

    private void store(PROPERTY_KEY key, String provider, String value) {
        List<Property> stored = properties.findByNameAndProvider(key, provider);
        Property property = stored.isEmpty() ? new Property() : stored.getFirst();
        property.setValue(value);
        if (stored.isEmpty()) {
            property.setName(key.name());
            property.setProviderNo(provider);
            properties.persist(property);
        } else {
            properties.merge(property);
        }
    }

    private boolean isReferralFilledInForEverybody() {
        return properties.findGlobalByName(PROPERTY_KEY.auto_populate_refer).stream()
                .anyMatch(setting -> Boolean.parseBoolean(setting.getValue()));
    }

    /** Whom the user can bill for by default: another provider with a billing number, or as the clinic has it. */
    public List<Provider> billingProviders(LoggedInInfo user) {
        List<Provider> offered = new ArrayList<>(providers.getProvidersWithNonEmptyOhip(user));
        offered.add(new Provider(CLINIC_DEFAULT, "", null, null, null, CLINIC_DEFAULT_TEXT));
        return offered;
    }

    /** Who can be the payee of a private invoice, with a payee in the user's own words and none at the end. */
    public List<Provider> payees(LoggedInInfo user) {
        List<Provider> offered = new ArrayList<>(providers.getBillableProvidersInBC(user));
        offered.add(new Provider(OWN_WORDS, "", null, null, null, "Custom"));
        offered.add(new Provider(NO_PAYEE, "", null, null, null, ""));
        return offered;
    }

    public List<BillingFormData.BillingForm> billingForms() {
        List<BillingFormData.BillingForm> offered = new ArrayList<>();
        offered.add(new BillingFormData.BillingForm(CLINIC_DEFAULT_TEXT, CLINIC_DEFAULT));
        billingForms.getAllServiceTypes().forEach(form -> offered.add(new BillingFormData.BillingForm(form)));
        return offered;
    }

    public List<BillingFormData.BillingVisit> serviceLocations() {
        List<BillingFormData.BillingVisit> offered = new ArrayList<>();
        offered.add(new BillingFormData.BillingVisit(CLINIC_DEFAULT, CLINIC_DEFAULT_TEXT));
        locations.findBillingVisits(CarlosProperties.getInstance().getProperty("billregion", ""))
                .forEach(location -> offered.add(new BillingFormData.BillingVisit(location)));
        return offered;
    }
}
