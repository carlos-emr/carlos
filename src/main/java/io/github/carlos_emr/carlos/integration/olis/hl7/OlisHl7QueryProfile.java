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
 * Supported Ontario Health OLIS Interface Specification ({@code R01.32}) HL7 v2.5.1
 * {@code QBP^Q11} query profiles.
 *
 * @since 2026-12-20
 */
public enum OlisHl7QueryProfile {

    /** Patient Lab Results Query by HIN/MRN, DOB, sex, and date range. */
    Z01("Z01", "Retrieve Laboratory Information", "QBP_Z01"),

    /** Patient Lab Results Query by Placer Group Number (ORC-4) and patient identity. */
    Z02("Z02", "Retrieve Laboratory Information for Order ID", "QBP_Z02"),

    /** Practitioner scheduled/manual polling query by requesting/ordering license. */
    Z04("Z04", "Retrieve Laboratory Information Updates for Practitioner", "QBP_Z04"),

    /** Destination Laboratory query by laboratory license and time window. */
    Z05("Z05", "Retrieve Laboratory Information for Destination Laboratory", "QBP_Z05"),

    /** Facility/Clinic scheduled polling query by HIC/facility identifier. */
    Z06("Z06", "Retrieve Laboratory Information Updates for Facility", "QBP_Z06"),

    /** Specimen / Test Request query by specimen or collection center. */
    Z07("Z07", "Retrieve Laboratory Information for Specimen", "QBP_Z07"),

    /** Special / Public Health query. */
    Z08("Z08", "Retrieve Laboratory Information for Special Public Health", "QBP_Z08"),

    /** Patient Identity / Demographics lookup query. */
    Z50("Z50", "Identify Patient", "QBP_Z50");

    private final String code;
    private final String description;
    private final String messageProfileId;

    OlisHl7QueryProfile(String code, String description, String messageProfileId) {
        this.code = code;
        this.description = description;
        this.messageProfileId = messageProfileId;
    }

    /**
     * Returns the HL7 {@code MSH-9.2} trigger event / {@code QPD-1.1} query code.
     *
     * @return String profile code ({@code Z01}..{@code Z50})
     */
    public String getCode() {
        return code;
    }

    /**
     * Returns the HL7 {@code QPD-1.2} query description.
     *
     * @return String query description
     */
    public String getDescription() {
        return description;
    }

    /**
     * Returns the HL7 {@code MSH-21} message profile identifier.
     *
     * @return String profile identifier
     */
    public String getMessageProfileId() {
        return messageProfileId;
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
