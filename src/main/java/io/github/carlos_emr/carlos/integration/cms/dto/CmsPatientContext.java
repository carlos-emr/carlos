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
package io.github.carlos_emr.carlos.integration.cms.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The patient a {@code Patient-open} puts in context and the matching {@code Patient-close} takes
 * out of it (CM02.03). The CMS Patient profile requires the name, gender and date of birth, and
 * CMS accepts exactly one Ontario health card number.
 *
 * <p>The record's {@code toString} names no value: a patient's identity must never reach a log.</p>
 *
 * @param resourceId       String the Patient resource's id: the same for the open and the close
 *                         of one consent session, and not a CARLOS record number
 * @param healthCardNumber String the ten digits of the Ontario health card number, or {@code null}
 * @param givenNames       List&lt;String&gt; the given names
 * @param familyName       String the family name, or {@code null}
 * @param gender           String the FHIR administrative gender, or {@code null} when none is recorded
 * @param birthDate        LocalDate the date of birth, or {@code null}
 * @since 2026-12-08
 */
public record CmsPatientContext(
        String resourceId,
        String healthCardNumber,
        List<String> givenNames,
        String familyName,
        String gender,
        LocalDate birthDate) {

    /** A FHIR id: letters, digits, hyphens and dots, at most 64. */
    private static final Pattern FHIR_ID = Pattern.compile("^[A-Za-z0-9.-]{1,64}$");

    private static final Pattern TEN_DIGITS = Pattern.compile("^\\d{10}$");

    /** An item a patient event cannot be sent without (CM08.01). */
    public enum Item {
        /** The Ontario health card number. */
        HEALTH_CARD_NUMBER,
        /** The first name. */
        GIVEN_NAME,
        /** The last name. */
        FAMILY_NAME,
        /** The gender. */
        GENDER,
        /** The date of birth. */
        BIRTH_DATE
    }

    /** Requires a valid resource id, keeps only a ten-digit card number and drops blank names. */
    public CmsPatientContext {
        Objects.requireNonNull(resourceId, "resourceId");
        if (!FHIR_ID.matcher(resourceId).matches()) {
            throw new IllegalArgumentException("resourceId must be a FHIR id");
        }
        List<String> names = new ArrayList<>();
        if (givenNames != null) {
            for (String name : givenNames) {
                if (name != null && !name.isBlank()) {
                    names.add(name.trim());
                }
            }
        }
        givenNames = List.copyOf(names);
        healthCardNumber = healthCardNumber != null && TEN_DIGITS.matcher(healthCardNumber).matches()
                ? healthCardNumber : null;
        familyName = familyName == null || familyName.isBlank() ? null : familyName.trim();
        gender = gender == null || gender.isBlank() ? null : gender.trim();
    }

    /**
     * @return List&lt;Item&gt; what is missing, empty when the patient can be sent
     */
    public List<Item> missingItems() {
        List<Item> missing = new ArrayList<>();
        if (healthCardNumber == null) {
            missing.add(Item.HEALTH_CARD_NUMBER);
        }
        if (givenNames.isEmpty()) {
            missing.add(Item.GIVEN_NAME);
        }
        if (familyName == null) {
            missing.add(Item.FAMILY_NAME);
        }
        if (gender == null) {
            missing.add(Item.GENDER);
        }
        if (birthDate == null) {
            missing.add(Item.BIRTH_DATE);
        }
        return missing;
    }

    @Override
    public String toString() {
        return "CmsPatientContext[missing=" + missingItems() + "]";
    }
}
