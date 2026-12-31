/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.SearchRefDocViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.web.ReferralDoctorSearchForm;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The window with the referral doctors")
@Tag("unit")
@Tag("billing")
class SearchRefDocViewModelAssemblerUnitTest {

    private final ProfessionalSpecialistDao doctors = mock(ProfessionalSpecialistDao.class);
    private final SearchRefDocViewModelAssembler assembler = new SearchRefDocViewModelAssembler(doctors);

    private SearchRefDocViewModel search(String keyword, String mode) {
        return assembler.assemble(new ReferralDoctorSearchForm(null, null, null, null, null, null, keyword, mode));
    }

    private static ProfessionalSpecialist doctor() {
        ProfessionalSpecialist doctor = new ProfessionalSpecialist();
        doctor.setReferralNo("123456");
        doctor.setLastName("FAKE-O'Neil");
        doctor.setFirstName("FAKE-Ann");
        doctor.setSpecialtyType("8");
        doctor.setStreetAddress("1 FAKE St");
        doctor.setPhoneNumber("416-555-0100");
        doctor.setFaxNumber("416-555-0101");
        return doctor;
    }

    private static String call(String function, String separator, String... values) {
        return Stream.of(values).map(value -> "'" + SafeEncode.forJavaScript(value) + "'")
                .collect(Collectors.joining(separator, function + "(", ")"));
    }

    @Test
    void shouldFindNobody_whenNoDoctorMatches() {
        when(doctors.findByLastName("NoSuchSpecialist")).thenReturn(List.of());

        assertThat(search("NoSuchSpecialist", "search_name").getSpecialists()).isEmpty();

        verify(doctors, never()).findAll();
    }

    @Test
    void shouldFindNobody_whenTheSearchAnswersNull() {
        when(doctors.findByLastName("NoSuchSpecialist")).thenReturn(null);

        assertThat(search("NoSuchSpecialist", "search_name").getSpecialists()).isEmpty();

        verify(doctors, never()).findAll();
    }

    @Test
    void shouldKeepTheCommasOfTheFirstName_whenTheNameIsDivided() {
        search("Smith, John, Jr", "search_name");

        verify(doctors).findByFullName("Smith", "John, Jr");
        verify(doctors, never()).findAll();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "search_name")
    void shouldSearchTheLastName_whenNoOtherSearchIsChosen(String mode) {
        when(doctors.findByLastName("FAKE-O")).thenReturn(List.of(doctor()));

        assertThat(search("FAKE-O", mode).getSpecialists()).hasSize(1);
    }

    @Test
    void shouldSearchTheSpecialtyOrTheNumber_whenThatIsChosen() {
        search("8", "specialty");
        search("1234", "referral_no");

        verify(doctors).findBySpecialty("8");
        verify(doctors).findByReferralNo("1234");
    }

    @Test
    void shouldFindNobody_whenTheSearchIsUnknown() {
        assertThat(search("8", "address").getSpecialists()).isEmpty();

        verifyNoInteractions(doctors);
    }

    @Test
    void shouldListAllDoctors_whenNothingIsLookedFor() {
        when(doctors.findAll()).thenReturn(List.of(doctor()));

        SearchRefDocViewModel window = search(null, null);

        assertThat(window.getKeyword()).isEmpty();
        assertThat(window.getSpecialists()).singleElement().satisfies(found -> {
            assertThat(found.referralNo()).isEqualTo("123456");
            assertThat(found.onClickHandler()).isEqualTo(call("typeInData3", ", ", "123456", "Dr. FAKE-Ann FAKE-O'Neil",
                    "1 FAKE St", "416-555-0100", "416-555-0101")).doesNotContain("O'Neil");
        });
    }

    @Test
    void shouldFillTheFieldsOfTheCallingPage_whenItNamesThem() {
        when(doctors.findAll()).thenReturn(List.of(doctor()));

        SearchRefDocViewModel window = assembler.assemble(new ReferralDoctorSearchForm(
                "document.forms[1].elements['pref.default_dx_code'].value", "document.forms[1].elements['rdName'].value",
                "document.forms[0].elements['t_name2'].value", "document.forms[0].elements['t_address1'].value",
                "document.forms[0].elements['t_phone'].value", "document.forms[0].elements['t_fax'].value", null, null));

        assertThat(window.getFld1().formIdx()).isEqualTo("1");
        assertThat(window.getFld1().fieldId()).isEqualTo("pref.default_dx_code");
        assertThat(List.of(window.getFld2().fieldId(), window.getFld3().fieldId(), window.getFld4().fieldId(),
                window.getFld5().fieldId(), window.getFld6().fieldId()))
                .containsExactly("rdName", "t_name2", "t_address1", "t_phone", "t_fax");
        assertThat(window.getSpecialists().getFirst().onClickHandler())
                .isEqualTo(call("typeInData2", ",", "123456", "FAKE-O'Neil,FAKE-Ann")).doesNotContain("O'Neil");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "opener.location", "document.forms[0].elements['a'].value;alert(1)",
            "document.forms[x].elements['a'].value"})
    void shouldFillNoField_whenTheValueNamesNone(String place) {
        SearchRefDocViewModel window = assembler.assemble(
                new ReferralDoctorSearchForm(place, null, null, null, null, null, null, null));

        assertThat(window.getFld1().fieldId()).isNull();
        verify(doctors, never()).findByFullName(any(), any());
    }
}
