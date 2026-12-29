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
package io.github.carlos_emr.carlos.integration.cms.support;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsHealthCardAuthority;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Ontario health card number of a patient, as Ontario Health's services take it. Their
 * messages label the number as an Ontario one, so a number from another province, or one whose
 * card type is not recorded, must not be sent in its place: the ten digits alone do not tell
 * where a card comes from.
 *
 * @since 2026-12-25
 */
public final class OntarioHealthCards {

    private static final String ONTARIO_CARD_TYPE = "ON";

    private static final Pattern NUMBER = Pattern.compile("^(\\d{10})[A-Za-z]{0,2}$");

    private OntarioHealthCards() {
    }

    /**
     * @param patient Demographic the patient's record
     * @return String the ten digits, or {@code null} when the record holds no Ontario card with a
     *         usable number
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static String numberOf(Demographic patient) {
        String cardType = patient.getHcType();
        if (cardType == null || !ONTARIO_CARD_TYPE.equalsIgnoreCase(cardType.trim())) {
            return null;
        }
        return digits(patient.getHin());
    }

    /**
     * Whether the record names another province or an American state as the issuer of the card. This is less
     * than {@link #numberOf} asks for: old charts hold many Ontario numbers without a card type, or with
     * "OT" (other), and a search for the patient's own results may still use those.
     *
     * @param patient Demographic the patient's record
     * @return boolean {@code false} also when the card type is blank or names no known issuer
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static boolean isIssuedElsewhere(Demographic patient) {
        String cardType = patient.getHcType() == null ? "" : patient.getHcType().trim().toUpperCase(Locale.ROOT);
        // Older charts can hold "NF", the former code of Newfoundland and Labrador.
        String issuer = CdsHealthCardAuthority.known("NF".equals(cardType) ? "NL" : cardType);
        return issuer != null && !ONTARIO_CARD_TYPE.equals(issuer);
    }

    /**
     * Reads the ten digits of an Ontario health card number, with or without its version code
     * and with any spaces or hyphens between the digits.
     *
     * @param raw String a health card number as stored or returned
     * @return String the ten digits, or {@code null} when the text is not such a number
     */
    public static String digits(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher matcher = NUMBER.matcher(raw.replaceAll("[\\s-]", ""));
        return matcher.matches() ? matcher.group(1) : null;
    }
}
