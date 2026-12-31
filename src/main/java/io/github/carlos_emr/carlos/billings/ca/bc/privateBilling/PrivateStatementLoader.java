/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Reads the private bills that are not paid yet and puts them together as statements of account.
 *
 * @since 2026-12-31
 */
@Component
public class PrivateStatementLoader {

    private final SecurityInfoManager rights;
    private final BcPrivateBillingStatementRepository bills;
    private final ProviderDao providers;
    private final DemographicManager patients;
    private final BillingPreferencesDAO preferences;
    private final BcPayeeAndClinicDisplayResolver display;

    public PrivateStatementLoader(SecurityInfoManager rights, BcPrivateBillingStatementRepository bills, ProviderDao providers,
                                  DemographicManager patients,
                                  @Qualifier("BillingPreferencesDAO") BillingPreferencesDAO preferences,
                                  BcPayeeAndClinicDisplayResolver display) {
        this.rights = rights;
        this.bills = bills;
        this.providers = providers;
        this.patients = patients;
        this.preferences = preferences;
        this.display = display;
    }

    public List<Provider> practitioners() {
        return Objects.requireNonNullElse(providers.getActiveProviders(), List.of());
    }

    /** What the patients owe, without those whose record the user may not open. */
    List<BcPrivateBillingSummary> unpaid(LoggedInInfo user, String practitioner) {
        Map<String, String> names = new HashMap<>();
        return bills.findUnpaidSummaries(practitioner).stream()
                .filter(summary -> rights.isAllowedAccessToPatientRecord(user, summary.demographicNo()))
                .map(summary -> summary.withProviderName(practitionerName(summary.providerNo(), names)))
                .toList();
    }

    /**
     * The statements to print. What a patient owes to several payees goes on a statement for each of them.
     *
     * @param billToClinic one statement for each choice, which asks for the money in the name of the clinic
     * @throws SecurityException when the user may not open the record of one of the patients
     */
    List<BcPrivateBillingPreview> printable(LoggedInInfo user, List<BcPrivateBillingBillRef> chosen, String practitioner,
                                            boolean billToClinic) {
        var clinic = display.resolveClinicDisplay(clinic());
        Map<String, String> names = new HashMap<>();
        Map<String, Payee> payees = new HashMap<>();
        List<BcPrivateBillingPreview> statements = new ArrayList<>();
        for (BcPrivateBillingBillRef choice : chosen) {
            if (!rights.isAllowedAccessToPatientRecord(user, choice.demographicNumber())) {
                throw new SecurityException("missing required patient record access");
            }
            Demographic stored = patients.getDemographic(user, choice.demographicNumber());
            Demographic patient = stored == null ? new Demographic() : stored;
            BcPrivateBillingRecipient recipient = recipient(choice, patient);
            List<BcPrivateBillingLineItem> items = bills
                    .findUnpaidLineItems(choice.demographicNumber(), choice.recipientId(), practitioner).stream()
                    .map(item -> item.withPractitionerName(practitionerName(item.providerNo(), names))).toList();
            Map<Payee, List<BcPrivateBillingLineItem>> byPayee = billToClinic ? Map.of(new Payee("", true), items)
                    : byPayee(items, user.getLoggedInProviderNo(), payees);
            byPayee.forEach((payee, owed) -> statements.add(new BcPrivateBillingPreview(choice.demographicNumber(),
                    patientName(patient), Objects.toString(patient.getAddress(), ""), Objects.toString(patient.getCity(), ""),
                    province(patient), Objects.toString(patient.getPostal(), ""),
                    stored == null ? "" : Objects.toString(patient.getFormattedDob(), ""), recipient, clinic,
                    payee.info(), payee.clinicShown(), owed, BcPrivateBillingTotals.fromLineItems(owed))));
        }
        return List.copyOf(statements);
    }

    /** The clinic of the installation; a test puts another one in its place. */
    protected ClinicData clinic() {
        return new ClinicData();
    }

    /** What a statement prints under "Please Make Cheque Payable To". */
    private record Payee(String info, boolean clinicShown) {
    }

    /**
     * Splits a patient's items by the payee of the provider who billed them, in the order of the items, so that no
     * statement asks for money that is owed to somebody else. Providers with the same payee share a statement. An item
     * without a provider goes with the first that has one. Without any, the payee is that of the user who prints.
     */
    private Map<Payee, List<BcPrivateBillingLineItem>> byPayee(List<BcPrivateBillingLineItem> items, String printedBy,
                                                               Map<String, Payee> payees) {
        String standIn = items.stream().map(BcPrivateBillingLineItem::providerNo).filter(StringUtils::isNotBlank)
                .findFirst().orElse(printedBy);
        if (items.isEmpty()) {
            return Map.of(payee(standIn), items);
        }
        return items.stream().collect(Collectors.groupingBy(
                item -> payees.computeIfAbsent(StringUtils.defaultIfBlank(item.providerNo(), standIn), this::payee),
                LinkedHashMap::new, Collectors.toList()));
    }

    private Payee payee(String provider) {
        var preference = StringUtils.isBlank(provider) ? null : preferences.getUserBillingPreference(provider);
        return new Payee(display.resolvePayeeInfo(preference, provider, true), display.shouldDisplayClinicInfo(provider));
    }

    /** Who pays; a bill without a recipient goes to the patient. */
    private BcPrivateBillingRecipient recipient(BcPrivateBillingBillRef choice, Demographic patient) {
        return choice.recipient().flatMap(id -> bills.findRecipientById(id, choice.demographicNumber()))
                .orElseGet(() -> new BcPrivateBillingRecipient("", patientName(patient),
                        Objects.toString(patient.getAddress(), ""), Objects.toString(patient.getCity(), ""), province(patient),
                        Objects.toString(patient.getPostal(), "")));
    }

    private static String province(Demographic patient) {
        return Objects.toString(ISO36612.forAddress(patient.getProvince()), "");
    }

    private String practitionerName(String provider, Map<String, String> known) {
        return StringUtils.isBlank(provider) ? "" : known.computeIfAbsent(provider, number -> {
            Provider found = providers.getProvider(number);
            return found == null ? number : StringUtils.defaultIfBlank(found.getFullName(), name(found.getFirstName(), found.getLastName()));
        });
    }

    private static String patientName(Demographic patient) {
        return name(patient.getFirstName(), patient.getLastName());
    }

    private static String name(String first, String last) {
        return (Objects.toString(first, "").trim() + " " + Objects.toString(last, "").trim()).trim();
    }
}
