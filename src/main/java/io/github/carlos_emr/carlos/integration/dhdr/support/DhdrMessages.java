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

/**
 * The wording OntarioMD mandates, stored once and used verbatim on screen and in print. It stays
 * in English in every language because the province publishes no translation.
 *
 * @since 2026-12-08
 */
public final class DhdrMessages {

    /** Where the configured address goes in {@link #DISCLAIMER}. */
    public static final String DISCLAIMER_LINK_PLACEHOLDER = "[URL]";

    /** DHDR03.03: the disclaimer shown above every result. */
    public static final String DISCLAIMER =
            "Warning: Limited to Drug and Pharmacy Service Information available in the Digital Health Drug "
                    + "Repository (DHDR) EHR Service. To ensure a Best Possible Medication History, please review "
                    + "this information with the patient/family and use other available sources of medication "
                    + "information in addition to the DHDR EHR Service. For more details on the information "
                    + "available in the DHDR EHR Service, please click " + DISCLAIMER_LINK_PLACEHOLDER + ".";

    /** DHDR09.03: the patient has blocked access. */
    public static final String CONSENT_BLOCKED =
            "Access to Drug and Pharmacy Service information has been blocked by the patient.";

    /** DHDR09.05: the user refused the override. */
    public static final String CONSENT_REFUSED =
            "Access to Drug and Pharmacy Service Information has been refused.";

    /** DHDR09.05: the user cancelled the override. */
    public static final String CONSENT_CANCELLED =
            "Access to Drug and Pharmacy Service Information has been cancelled.";

    /** DHDR02.04: nothing was returned for the period. */
    public static final String NO_RECORDS = "No records found for the specified search date period.";

    private DhdrMessages() {
    }

    /**
     * @return String the disclaimer up to where the link goes
     */
    public static String disclaimerBeforeLink() {
        return DISCLAIMER.substring(0, DISCLAIMER.indexOf(DISCLAIMER_LINK_PLACEHOLDER));
    }

    /**
     * @return String the disclaimer after the link
     */
    public static String disclaimerAfterLink() {
        return DISCLAIMER.substring(
                DISCLAIMER.indexOf(DISCLAIMER_LINK_PLACEHOLDER) + DISCLAIMER_LINK_PLACEHOLDER.length());
    }
}
