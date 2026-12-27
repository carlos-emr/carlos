/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.support;

import java.util.Locale;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * The code systems, naming systems, extension addresses and codes the DHDR search and its results
 * use, each as Ontario Health publishes it. Results are matched by the last part of an address
 * wherever the published profiles and examples spell the first part in more than one way.
 *
 * @since 2026-12-08
 */
public final class DhdrFhirSystems {

    /** The Ontario health card number, as a patient identifier system. */
    public static final String HEALTH_CARD_NUMBER = "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn";

    /** Last part of the health card number system, for matching what DHDR returns. */
    public static final String HEALTH_CARD_NUMBER_SUFFIX = "ca-on-patient-hcn";

    /** LOINC, the system of the document type. */
    public static final String LOINC = "http://loinc.org";

    /** The LOINC code of a medication dispense document. */
    public static final String MEDICATION_DISPENSE_DOCUMENT = "29550-1";

    /** Health Canada Drug Identification Number. */
    public static final String DIN = "http://hl7.org/fhir/NamingSystem/ca-hc-din";

    /** Last part of the Ontario provincial Product Identification Number system. */
    public static final String PROVINCIAL_PIN_SUFFIX = "ca-on-provincial-pin";

    /** Last part of the Ontario local Product Identification Number system. */
    public static final String LOCAL_PIN_SUFFIX = "ca-on-local-pin";

    /** Last part of the generic drug name system. */
    public static final String GENERIC_NAME_SUFFIX = "ca-drug-gen-name";

    /** Last part of the Canadian Clinical Drug Data Set system, whose text describes the product. */
    public static final String PRODUCT_DESCRIPTION_SUFFIX = "hc-ccdd";

    /**
     * Last part of the older name of that system. Ontario's examples give a product's brand name
     * under it, with no strength or form, so it names the product and does not describe it.
     */
    public static final String PRODUCT_DESCRIPTION_LEGACY_SUFFIX = "canadianclinicaldrugdataset";

    /** Last part of the strength description extension on a Medication. */
    public static final String STRENGTH_DESCRIPTION_SUFFIX = "ext-medication-strength-description";

    /** Last part of the older strength extension on a Medication. */
    public static final String STRENGTH_SUFFIX = "ca-on-medications-ext-medication-strength";

    /** Last part of the refills-remaining extension on a MedicationDispense. */
    public static final String REFILLS_REMAINING_SUFFIX = "ca-on-medications-ext-refills-remaining";

    /** Last part of the older refills-remaining extension. */
    public static final String REFILLS_REMAINING_LEGACY_SUFFIX = "medicationdispense-refillsremaining";

    /** Last part of the quantity-remaining extension on a MedicationDispense. */
    public static final String QUANTITY_REMAINING_SUFFIX = "ca-on-medications-ext-quantity-remaining";

    /** Last part of the older quantity-remaining extension. */
    public static final String QUANTITY_REMAINING_LEGACY_SUFFIX = "medicationdispense-quantityremaining";

    /** The dispense category code of a pharmacy service. */
    public static final String CATEGORY_SERVICE = "service";

    /** The dispense category code of a drug. */
    public static final String CATEGORY_DRUG = "drug";

    /** FHIR issue type of an outcome that says information was withheld. */
    public static final String ISSUE_SUPPRESSED = "suppressed";

    /** DHDR's detail code of a consent block. */
    public static final String CONSENT_EXISTS = "CONSENT_EXISTS";

    /** DHDR's detail code of a temporary consent unblock in effect. */
    public static final String CONSENT_TEMP_UNBLOCK = "CONSENT_TEMP_UNBLOCK";

    private DhdrFhirSystems() {
    }

    /**
     * @param address String a system or extension address as returned, or {@code null}
     * @param suffix  String the lower-case last part to look for
     * @return boolean whether the address ends with that part, whatever the letter case
     */
    public static boolean endsWith(String address, String suffix) {
        return address != null && address.trim().toLowerCase(Locale.ROOT).endsWith(suffix);
    }

    /**
     * @param system String a coding's system as returned, or {@code null}
     * @return boolean whether it is the Drug Identification Number system
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static boolean isDin(String system) {
        return system != null && DIN.equalsIgnoreCase(system.trim());
    }

    /**
     * @param system String a coding's system as returned, or {@code null}
     * @return boolean whether it is a provincial or local Product Identification Number system
     */
    public static boolean isPin(String system) {
        return endsWith(system, PROVINCIAL_PIN_SUFFIX) || endsWith(system, LOCAL_PIN_SUFFIX);
    }
}
