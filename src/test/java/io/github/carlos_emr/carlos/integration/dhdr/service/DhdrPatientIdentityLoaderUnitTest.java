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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The patient's identity as a DHDR search sends and compares it: the Ontario card only, the
 * FHIR gender and a whole date of birth. The patient is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrPatientIdentityLoaderUnitTest {

    private static Demographic patient() {
        Demographic demographic = new Demographic();
        demographic.setFirstName("FAKE-Ada");
        demographic.setLastName("FAKE-Tester");
        demographic.setHcType("ON");
        demographic.setHin("9999 999 999");
        demographic.setSex("F");
        demographic.setYearOfBirth("1980");
        demographic.setMonthOfBirth("02");
        demographic.setDateOfBirth("29");
        return demographic;
    }

    @Test
    @DisplayName("should read the five items DHDR compares")
    void shouldReadIdentity_forOntarioPatient() {
        DemographicDao dao = mock(DemographicDao.class);
        when(dao.getDemographicById(42)).thenReturn(patient());

        DhdrPatientIdentity identity = new DhdrPatientIdentityLoader(dao).load(42).orElseThrow();

        assertThat(identity.givenNames()).containsExactly("FAKE-Ada");
        assertThat(identity.familyName()).isEqualTo("FAKE-Tester");
        assertThat(identity.healthCardNumber()).isEqualTo("9999999999");
        assertThat(identity.gender()).isEqualTo("female");
        assertThat(identity.birthDate()).isEqualTo(LocalDate.of(1980, 2, 29));
        assertThat(identity.missingForSearch()).isEmpty();
    }

    @Test
    @DisplayName("should count a card from another province or an impossible birth date as none")
    void shouldTreatAsMissing_forOtherCardOrBadDate() {
        Demographic other = patient();
        other.setHcType("BC");
        other.setDateOfBirth("30");

        DhdrPatientIdentity identity = DhdrPatientIdentityLoader.toIdentity(other);

        assertThat(identity.healthCardNumber()).isNull();
        assertThat(identity.birthDate()).isNull();
        assertThat(identity.missingForSearch()).containsExactlyInAnyOrder(
                DhdrPatientIdentity.Item.HEALTH_CARD_NUMBER, DhdrPatientIdentity.Item.BIRTH_DATE);
    }

    @Test
    @DisplayName("should keep a ten-digit card with its version code but refuse anything else")
    void shouldReadCardDigits_withVersionCode() {
        Demographic versioned = patient();
        versioned.setHin("9999999999AB");
        Demographic shortCard = patient();
        shortCard.setHin("12345");

        assertThat(DhdrPatientIdentityLoader.toIdentity(versioned).healthCardNumber()).isEqualTo("9999999999");
        assertThat(DhdrPatientIdentityLoader.toIdentity(shortCard).healthCardNumber()).isNull();
    }

    @Test
    @DisplayName("should answer empty for a patient that does not exist")
    void shouldReturnEmpty_whenPatientMissing() {
        DemographicDao dao = mock(DemographicDao.class);

        assertThat(new DhdrPatientIdentityLoader(dao).load(7)).isEqualTo(Optional.empty());
    }
}
