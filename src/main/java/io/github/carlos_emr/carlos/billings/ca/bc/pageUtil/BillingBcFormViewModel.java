/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/billingBC.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * Immutable view model for {@code billing/CA/BC/billingBC.jsp}.
 *
 * @since 2027-01-01
 */
public record BillingBcFormViewModel(
        String patientNo,
        String patientLastName,
        String patientFirstName,
        String patientAge,
        String assignedProviderName,
        boolean canViewEChart,
        String encounterUrl,
        String invoiceListUrl,
        String billKey,
        String billRegion,
        String apptNo,
        String apptProviderNo,
        String billForm,
        String wcbQuery,
        boolean newWcbClaim,
        String feeDay,
        boolean privateBill,
        boolean showDxReference,
        List<FormOption> billForms,
        List<PhysicianOption> physicians,
        String billType,
        boolean carryBillType,
        List<LocationOption> locations,
        List<VisitOption> visits,
        List<PaymentMethodOption> paymentMethods,
        boolean icd10Available,
        boolean showMspDxSystem,
        List<String> codingSystems,
        String serviceDate,
        String dependent,
        String refer1,
        String referType1,
        String referType2,
        String other1,
        String other2,
        String dx1,
        String correspondenceCode,
        List<ReferralDoctor> recentReferralDoctors,
        String masterReferralDoctorNumber,
        String masterReferralDoctorName,
        String group1Header,
        String group2Header,
        String group3Header,
        List<ServiceCodeItem> group1Services,
        List<ServiceCodeItem> group2Services,
        List<ServiceCodeItem> group3Services,
        String jsAssocCodesJson,
        String trayAssocCodesJson) {

    public BillingBcFormViewModel {
        billForms = billForms == null ? List.of() : List.copyOf(billForms);
        physicians = physicians == null ? List.of() : List.copyOf(physicians);
        locations = locations == null ? List.of() : List.copyOf(locations);
        visits = visits == null ? List.of() : List.copyOf(visits);
        paymentMethods = paymentMethods == null ? List.of() : List.copyOf(paymentMethods);
        codingSystems = codingSystems == null ? List.of() : List.copyOf(codingSystems);
        recentReferralDoctors = recentReferralDoctors == null ? List.of() : List.copyOf(recentReferralDoctors);
        group1Services = group1Services == null ? List.of() : List.copyOf(group1Services);
        group2Services = group2Services == null ? List.of() : List.copyOf(group2Services);
        group3Services = group3Services == null ? List.of() : List.copyOf(group3Services);
        jsAssocCodesJson = jsAssocCodesJson == null ? "[]" : jsAssocCodesJson;
        trayAssocCodesJson = trayAssocCodesJson == null ? "[]" : trayAssocCodesJson;
    }

    /** Billing form dropdown option. */
    public record FormOption(String code, String description, boolean selected) {
    }

    /** Billing physician dropdown option. */
    public record PhysicianOption(String providerNo, String providerName, boolean selected) {
    }

    /** Clarification code (billing location) dropdown option. */
    public record LocationOption(String value, String description, boolean selected) {
    }

    /** Service location (visit type) dropdown option. */
    public record VisitOption(String visitType, String description, boolean selected) {
    }

    /** Payment method dropdown option. */
    public record PaymentMethodOption(String id, String label, boolean selected) {
    }

    /** Referral doctor shortcut row. */
    public record ReferralDoctor(String number, String name) {
    }

    /** Favourite service code entry in one of the three columns. */
    public record ServiceCodeItem(String code, String description, String price) {
    }
}
