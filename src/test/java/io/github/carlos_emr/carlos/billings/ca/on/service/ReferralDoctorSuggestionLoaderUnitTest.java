/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.billings.ca.on.service.ReferralDoctorSuggestionLoader.Suggestion;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The referral doctors suggested while the user types")
class ReferralDoctorSuggestionLoaderUnitTest {

    private final ProfessionalSpecialistDao doctors = mock(ProfessionalSpecialistDao.class);
    private final ConsultationServiceDao specialties = mock(ConsultationServiceDao.class);
    private final ReferralDoctorSuggestionLoader suggestions = new ReferralDoctorSuggestionLoader(doctors, specialties);

    @BeforeEach
    void storeCardiology() {
        ConsultationServices cardiology = new ConsultationServices();
        cardiology.setServiceId(8);
        cardiology.setServiceDesc("Cardiology");
        when(specialties.findAll()).thenReturn(List.of(cardiology));
    }

    private static ProfessionalSpecialist doctor(String number, String lastName, String firstName, String specialty) {
        ProfessionalSpecialist doctor = new ProfessionalSpecialist();
        doctor.setReferralNo(number);
        doctor.setLastName(lastName);
        doctor.setFirstName(firstName);
        doctor.setSpecialtyType(specialty);
        doctor.setStreetAddress("100 FAKE St");
        doctor.setPhoneNumber("416-555-0100");
        return doctor;
    }

    @Test
    void shouldAskNobody_whenOneCharacterIsTyped() {
        assertThat(suggestions.find("a")).isEmpty();

        verifyNoInteractions(doctors, specialties);
    }

    @Test
    void shouldNameEachDoctorOnce_whenSeveralSearchesFindThem() {
        when(doctors.findByFullName("Smit", "")).thenReturn(List.of(
                doctor("1001", "FAKE-Smith", "John", "8"), doctor("1002", "FAKE-Smithers", "Jane", "9")));
        when(doctors.findByReferralNoPrefix("Smit")).thenReturn(List.of(doctor("1001", "FAKE-Smith", "John", "8")));
        when(doctors.findByPhoneContains("Smit", 20)).thenReturn(List.of(doctor("1003", "FAKE-Phone", "Jo", null)));

        assertThat(suggestions.find("Smit")).extracting(Suggestion::referralNo).containsExactly("1001", "1002", "1003");
    }

    @Test
    void shouldTellDoctorsWithoutANumberApart_byTheirNames() {
        when(doctors.findByFullName("Smit", "")).thenReturn(List.of(
                doctor(null, "FAKE-Smith", "John", "8"), doctor("", "FAKE-Smith", "Jane", "8")));
        when(doctors.findByFullName("", "Smit")).thenReturn(List.of(doctor(null, "FAKE-Smith", "John", "8")));

        assertThat(suggestions.find("Smit")).extracting(Suggestion::firstName).containsExactly("John", "Jane");
    }

    @Test
    void shouldNameTheSpecialty_whenItsCodeIsKnown() {
        when(doctors.findByFullName("Smit", "")).thenReturn(List.of(doctor("1001", "FAKE-Smith", "John", "8")));

        assertThat(suggestions.find("Smit")).containsExactly(new Suggestion("1001", "FAKE-Smith", "John", "Cardiology",
                "100 FAKE St", "416-555-0100", "1001"));
    }

    @Test
    void shouldShowTheCode_whenTheSpecialtyHasNoName() {
        when(doctors.findByFullName("Smit", "")).thenReturn(List.of(doctor("1001", "FAKE-Smith", "John", "99")));

        assertThat(suggestions.find("Smit").getFirst().specialtyType()).isEqualTo("99");
    }

    @Test
    void shouldStillNameTheDoctors_whenTheSpecialtiesCannotBeRead() {
        when(specialties.findAll()).thenThrow(new IllegalStateException("FAKE text of the database"));
        when(doctors.findByFullName("Smit", "")).thenReturn(List.of(doctor("1001", "FAKE-Smith", "John", "8")));

        try (LogCapture log = LogCapture.forLogger(ReferralDoctorSuggestionLoader.class)) {
            assertThat(suggestions.find("Smit").getFirst().specialtyType()).isEqualTo("8");

            assertThat(log.messages()).noneMatch(message -> message.contains("FAKE text of the database"));
        }
    }

    @Test
    void shouldNameTwentyDoctors_whenMoreAreFound() {
        when(doctors.findByFullName("Smit", "")).thenReturn(IntStream.range(0, 25)
                .mapToObj(number -> doctor(String.valueOf(2000 + number), "FAKE-Smith" + number, "X", "8")).toList());

        assertThat(suggestions.find("Smit")).hasSize(20);
    }

    @Test
    void shouldShowTheNewName_whenASpecialtyIsRenamed() {
        when(doctors.findByFullName("Smit", "")).thenReturn(List.of(doctor("1001", "FAKE-Smith", "John", "8")));
        suggestions.find("Smit");
        ConsultationServices renamed = new ConsultationServices();
        renamed.setServiceId(8);
        renamed.setServiceDesc("Heart clinic");
        when(specialties.findAll()).thenReturn(List.of(renamed));

        assertThat(suggestions.find("Smit").getFirst().specialtyType()).isEqualTo("Heart clinic");
    }
}
