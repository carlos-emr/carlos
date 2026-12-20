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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrGenders;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Reads who a patient is from the EMR's own record, in the five items DHDR works with
 * (DHDR03.02): first name, last name, Ontario health card number, gender and date of birth.
 *
 * <p>Only an Ontario card is a health card number here: the record's card type must be
 * {@code ON} and the number ten digits, with or without its version code. Any other card
 * counts as none, so a search is never sent with another province's number. A date of birth
 * the record holds in parts that do not make a real date also counts as none.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
@Transactional(readOnly = true)
public class DhdrPatientIdentityLoader {

    private static final String ONTARIO_CARD_TYPE = "ON";

    private final DemographicDao demographicDao;

    /**
     * @param demographicDao DemographicDao the patient record's DAO
     */
    public DhdrPatientIdentityLoader(DemographicDao demographicDao) {
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
    }

    /**
     * @param demographicNo int the patient
     * @return Optional&lt;DhdrPatientIdentity&gt; the patient's identity, or empty when there is
     *         no such patient
     */
    public Optional<DhdrPatientIdentity> load(int demographicNo) {
        Demographic demographic = demographicDao.getDemographicById(demographicNo);
        return demographic == null ? Optional.empty() : Optional.of(toIdentity(demographic));
    }

    /**
     * @param demographic Demographic the patient record
     * @return DhdrPatientIdentity the five items, each {@code null} or empty when the record lacks it
     */
    static DhdrPatientIdentity toIdentity(Demographic demographic) {
        List<String> givenNames = new ArrayList<>();
        if (demographic.getFirstName() != null) {
            givenNames.add(demographic.getFirstName());
        }
        return new DhdrPatientIdentity(
                givenNames,
                demographic.getLastName(),
                ontarioHealthCardNumber(demographic),
                DhdrGenders.fhirCode(demographic.getSex()),
                birthDate(demographic));
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String ontarioHealthCardNumber(Demographic demographic) {
        String cardType = demographic.getHcType();
        if (cardType == null || !ONTARIO_CARD_TYPE.equalsIgnoreCase(cardType.trim())) {
            return null;
        }
        return DhdrPatientIdentity.ontarioHealthCardDigits(demographic.getHin());
    }

    /** The record keeps the date in three text columns; any of them can be empty or unusable. */
    private static LocalDate birthDate(Demographic demographic) {
        Integer year = wholeNumber(demographic.getYearOfBirth());
        Integer month = wholeNumber(demographic.getMonthOfBirth());
        Integer day = wholeNumber(demographic.getDateOfBirth());
        if (year == null || month == null || day == null || year < 1) {
            return null;
        }
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException notADate) {
            return null;
        }
    }

    private static Integer wholeNumber(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty() || trimmed.length() > 4) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        return Integer.valueOf(trimmed);
    }
}
