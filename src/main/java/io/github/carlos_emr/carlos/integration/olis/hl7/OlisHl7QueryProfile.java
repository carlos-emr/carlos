/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.hl7;

/**
 * The query types of the OLIS Interface Specification R01.33 (section 10.2.4.2) that CARLOS can ask, each with the
 * stored procedure it names in {@code SPR-3}.
 *
 * @since 2026-12-20
 */
public enum OlisHl7QueryProfile {

    /** Results of one patient, by health number or medical record number, date of birth and period. */
    Z01("Z01", "Retrieve Laboratory Information for Patient", "Z_QryLabInfoForPatientID"),

    /** One order of a patient, by its placer group number. */
    Z02("Z02", "Retrieve Laboratory Information for Order ID", "Z_QryLabInfoForOrderID"),

    /** New results for a practitioner. */
    Z04("Z04", "Retrieve Laboratory Information Updates for Practitioner", "Z_QryLabInfoUpdatesForPractitionerID"),

    /** New orders for a destination laboratory. */
    Z05("Z05", "Retrieve Laboratory Information Updates for Destination Laboratory",
            "Z_QryLabInfoUpdatesForLaboratoryID"),

    /** New results for an ordering facility. */
    Z06("Z06", "Retrieve Laboratory Information Updates for Ordering Facility", "Z_QryLabInfoUpdatesForHCFID"),

    /** Results that are reportable to Public Health. */
    Z07("Z07", "Retrieve Laboratory Information Reportable to Public Health", "Z_QryLabInfoByPHBReportFlag"),

    /** Results that are reportable to Cancer Care Ontario. */
    Z08("Z08", "Retrieve Laboratory Information Reportable to Cancer Care Ontario", "Z_QryLabInfoByCCOReportFlag"),

    /** Identifiers of a patient, by name, sex and date of birth. */
    Z50("Z50", "Identify Patient by Name, Sex, and Date of Birth", "Z_IDPatientByNameSexDoB");

    private final String code;
    private final String description;
    private final String storedProcedure;

    OlisHl7QueryProfile(String code, String description, String storedProcedure) {
        this.code = code;
        this.description = description;
        this.storedProcedure = storedProcedure;
    }

    /**
     * Returns the trigger event of {@code MSH-9.2}.
     *
     * @return String profile code ({@code Z01}..{@code Z50})
     */
    public String getCode() {
        return code;
    }

    /**
     * Returns the published name of the query.
     *
     * @return String query description
     */
    public String getDescription() {
        return description;
    }

    /**
     * Returns the stored procedure that OLIS runs for the query ({@code SPR-3.1}).
     *
     * @return String published procedure name
     */
    public String getStoredProcedure() {
        return storedProcedure;
    }

    /**
     * Returns the format of the answer ({@code SPR-2}).
     *
     * @return String {@code T} (a table) for {@link #Z50}, otherwise {@code R} (segments)
     */
    public String getResponseFormat() {
        return this == Z50 ? "T" : "R";
    }

    /**
     * Returns whether this query profile supports HL7-native inline consent override assertions.
     *
     * @return boolean {@code true} for {@code Z01} and {@code Z02}
     */
    public boolean supportsInlineConsentOverride() {
        return this == Z01 || this == Z02;
    }
}
