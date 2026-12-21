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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Who a patient is, in the five items DHDR03.02 compares: the EMR's record of the patient, or the
 * Patient resource DHDR returned.
 *
 * <p>For the EMR, {@code healthCardNumber} holds a value only for an Ontario card of ten digits,
 * because that is the only card DHDR is searched with; any other card counts as none. For DHDR
 * it holds the identifier as returned.</p>
 *
 * <p>The record's {@code toString} names no value: an identity must never reach a log.</p>
 *
 * @param givenNames       List&lt;String&gt; the given names; the EMR has one entry, its first name
 * @param familyName       String the family name, or {@code null}
 * @param healthCardNumber String the health card number without a version code, or {@code null}
 * @param gender           String the FHIR administrative gender code ({@code male}, {@code female},
 *                         {@code other}, {@code unknown}), or {@code null} when none is recorded
 * @param birthDate        LocalDate the date of birth, or {@code null}
 * @since 2026-12-08
 */
public record DhdrPatientIdentity(
        List<String> givenNames,
        String familyName,
        String healthCardNumber,
        String gender,
        LocalDate birthDate) {

    /** One of the items an identity is made of, named when it is missing or does not match. */
    public enum Item {
        /** The first or given name. */
        FIRST_NAME,
        /** The last or family name. */
        LAST_NAME,
        /** The Ontario health card number. */
        HEALTH_CARD_NUMBER,
        /** The gender. */
        GENDER,
        /** The date of birth. */
        BIRTH_DATE
    }

    private static final Pattern ONTARIO_HEALTH_CARD = Pattern.compile("^(\\d{10})[A-Za-z]{0,2}$");

    /** Drops blank given names and copies the list. */
    public DhdrPatientIdentity {
        List<String> names = new ArrayList<>();
        if (givenNames != null) {
            for (String name : givenNames) {
                if (name != null && !name.isBlank()) {
                    names.add(name.trim());
                }
            }
        }
        givenNames = List.copyOf(names);
        familyName = blankToNull(familyName);
        healthCardNumber = blankToNull(healthCardNumber);
        gender = blankToNull(gender);
    }

    /**
     * Reads the ten digits of an Ontario health card number, with or without its version code
     * and with any spaces or hyphens between the digits.
     *
     * @param raw String a health card number as stored or returned
     * @return String the ten digits, or {@code null} when the text is not such a number
     */
    public static String ontarioHealthCardDigits(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher matcher = ONTARIO_HEALTH_CARD.matcher(raw.replaceAll("[\\s-]", ""));
        return matcher.matches() ? matcher.group(1) : null;
    }

    /**
     * @return String the given names joined by a space, or {@code null} when there is none
     */
    public String givenNamesJoined() {
        return givenNames.isEmpty() ? null : String.join(" ", givenNames);
    }

    /**
     * What a search cannot be sent without: the Ontario health card number and the date of birth.
     *
     * @return List&lt;Item&gt; the missing items, empty when a search can be sent
     */
    public List<Item> missingForSearch() {
        List<Item> missing = new ArrayList<>();
        if (healthCardNumber == null) {
            missing.add(Item.HEALTH_CARD_NUMBER);
        }
        if (birthDate == null) {
            missing.add(Item.BIRTH_DATE);
        }
        return List.copyOf(missing);
    }

    /**
     * What the patient context of a consent override cannot be sent without: both names, the
     * gender, the date of birth and the Ontario health card number.
     *
     * @return List&lt;Item&gt; the missing items, empty when the context can be sent
     */
    public List<Item> missingForConsentContext() {
        List<Item> missing = new ArrayList<>();
        if (givenNames.isEmpty()) {
            missing.add(Item.FIRST_NAME);
        }
        if (familyName == null) {
            missing.add(Item.LAST_NAME);
        }
        if (healthCardNumber == null) {
            missing.add(Item.HEALTH_CARD_NUMBER);
        }
        if (gender == null) {
            missing.add(Item.GENDER);
        }
        if (birthDate == null) {
            missing.add(Item.BIRTH_DATE);
        }
        return List.copyOf(missing);
    }

    @Override
    public String toString() {
        return "DhdrPatientIdentity[redacted]";
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
