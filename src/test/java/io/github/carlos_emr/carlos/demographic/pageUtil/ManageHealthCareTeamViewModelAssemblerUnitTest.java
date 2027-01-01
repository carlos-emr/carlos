/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;

/**
 * Unit tests for {@link ManageHealthCareTeamViewModelAssembler} and {@link ManageHealthCareTeamViewModel}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("demographic")
class ManageHealthCareTeamViewModelAssemblerUnitTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "0", "-1", "abc", "0012"})
    void shouldReturnEmptyModel_whenDemographicNoBlankOrInvalid(String rawId) {
        ContactDirectoryService directory = mock(ContactDirectoryService.class);
        DemographicDao demographics = mock(DemographicDao.class);
        ProviderDao providers = mock(ProviderDao.class);
        ContactSpecialtyDao specialties = mock(ContactSpecialtyDao.class);
        ManageHealthCareTeamViewModelAssembler assembler =
                new ManageHealthCareTeamViewModelAssembler(directory, demographics, providers, specialties);

        ManageHealthCareTeamViewModel model = assembler.assemble(rawId);

        assertThat(model.members()).isEmpty();
        assertThat(model.providers()).isEmpty();
        assertThat(model.specialties()).isEmpty();
        assertThat(model.providerType()).isEqualTo(DemographicContact.TYPE_PROVIDER);
        assertThat(model.professionalContactType()).isEqualTo(DemographicContact.TYPE_CONTACT);
        verifyNoInteractions(directory, demographics, providers, specialties);
    }

    @Test
    void shouldReturnEmptyMembers_whenDemographicNotFound() {
        ContactDirectoryService directory = mock(ContactDirectoryService.class);
        DemographicDao demographics = mock(DemographicDao.class);
        ProviderDao providers = mock(ProviderDao.class);
        ContactSpecialtyDao specialties = mock(ContactSpecialtyDao.class);
        when(demographics.getClientByDemographicNo(1001)).thenReturn(null);
        when(providers.getActiveProviders()).thenReturn(List.of());
        when(specialties.findAll()).thenReturn(List.of());
        ManageHealthCareTeamViewModelAssembler assembler =
                new ManageHealthCareTeamViewModelAssembler(directory, demographics, providers, specialties);

        ManageHealthCareTeamViewModel model = assembler.assemble("1001");

        assertThat(model.demographicNo()).isEqualTo("1001");
        assertThat(model.patientLastName()).isEmpty();
        assertThat(model.members()).isEmpty();
        verifyNoInteractions(directory);
    }

    @Test
    void shouldMapMembersProvidersAndSpecialties_whenDemographicExists() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(1001);
        patient.setLastName("FAKE-Patient");
        patient.setFirstName("Pat");

        Contact internalDetails = new Contact();
        internalDetails.setWorkPhone("internal");
        internalDetails.setFax("555-0101");
        DemographicContact internalMember = new DemographicContact();
        ReflectionTestUtils.setField(internalMember, "id", 11);
        internalMember.setType(DemographicContact.TYPE_PROVIDER);
        internalMember.setContactId("999998");
        internalMember.setRole("MRP");
        internalMember.setContactName("FAKE-Internal");
        internalMember.setDetails(internalDetails);

        DemographicContact externalWithoutDetails = new DemographicContact();
        ReflectionTestUtils.setField(externalWithoutDetails, "id", 12);
        externalWithoutDetails.setType(DemographicContact.TYPE_CONTACT);
        externalWithoutDetails.setContactId("7002");
        externalWithoutDetails.setRole("Surgeon");
        externalWithoutDetails.setContactName("FAKE-External");

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setLastName("FAKE-Doc");
        provider.setFirstName("Alex");
        provider.setSpecialty("Family");

        ContactSpecialty known = new ContactSpecialty();
        ReflectionTestUtils.setField(known, "id", 1);
        known.setSpecialty("Cardiology");
        ContactSpecialty unknown = new ContactSpecialty();
        ReflectionTestUtils.setField(unknown, "id", 2);
        unknown.setSpecialty("UNKNOWN");

        ContactDirectoryService directory = mock(ContactDirectoryService.class);
        DemographicDao demographics = mock(DemographicDao.class);
        ProviderDao providers = mock(ProviderDao.class);
        ContactSpecialtyDao specialties = mock(ContactSpecialtyDao.class);
        when(demographics.getClientByDemographicNo(1001)).thenReturn(patient);
        when(directory.getDemographicContacts(patient, DemographicContact.CATEGORY_PROFESSIONAL))
                .thenReturn(List.of(internalMember, externalWithoutDetails));
        when(providers.getActiveProviders()).thenReturn(List.of(provider));
        when(specialties.findAll()).thenReturn(List.of(known, unknown));

        ManageHealthCareTeamViewModel model =
                new ManageHealthCareTeamViewModelAssembler(directory, demographics, providers, specialties)
                        .assemble("1001");

        assertThat(model.patientLastName()).isEqualTo("FAKE-Patient");
        assertThat(model.patientFirstName()).isEqualTo("Pat");
        assertThat(model.members()).hasSize(2);
        assertThat(model.members().get(0).internalPhone()).isTrue();
        assertThat(model.members().get(0).editable()).isFalse();
        assertThat(model.members().get(1).internalPhone()).isFalse();
        assertThat(model.members().get(1).editable()).isTrue();
        assertThat(model.members().get(1).workPhone()).isEmpty();
        assertThat(model.members().get(1).fax()).isEmpty();
        assertThat(model.providers()).singleElement()
                .satisfies(option -> {
                    assertThat(option.providerNo()).isEqualTo("999998");
                    assertThat(option.specialty()).isEqualTo("Family");
                });
        assertThat(model.specialties()).extracting(ManageHealthCareTeamViewModel.SpecialtyOption::selected)
                .containsExactly(false, true);
    }
}
