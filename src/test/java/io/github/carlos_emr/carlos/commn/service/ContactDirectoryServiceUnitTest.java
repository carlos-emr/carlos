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
 * Modifications by CARLOS Contributors, 2026: rewritten from Contact2ActionUnitTest.java.
 */

package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.DemographicContactCreator;

/**
 * Searches of the contact directory, and the names and roles that a list of contacts shows.
 *
 * @since 2026-12-31
 */
@DisplayName("Contact directory")
@Tag("unit")
@Tag("demographic")
class ContactDirectoryServiceUnitTest {

    private final ContactDao contacts = mock(ContactDao.class);
    private final ProfessionalContactDao professionals = mock(ProfessionalContactDao.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
    private final ContactSpecialtyDao specialties = mock(ContactSpecialtyDao.class);
    private final ContactDirectoryService directory = new ContactDirectoryService(contacts, professionals,
            mock(DemographicContactDao.class), patients, providers, specialists, specialties);

    @ParameterizedTest
    @ValueSource(strings = {"workPhone", "residencePhone", "cellPhone", "fax"})
    void shouldSearchBothDirectoriesByNumber_whenAPhoneFieldIsSelected(String mode) {
        ProfessionalContact saved = new ProfessionalContact();
        saved.setId(37);
        saved.setLastName("FAKE-Directory");
        when(professionals.search(mode, "c.lastName", "604-555-0100")).thenReturn(List.of(saved));

        assertThat(directory.searchAllContacts(mode, "c.lastName", "604-555-0100")).containsExactly(saved);

        verify(specialists).findByContactNumber(mode, "604-555-0100");
        verify(specialists, never()).search(any());
    }

    @Test
    void shouldSearchBothDirectoriesByName_whenNoPhoneFieldIsSelected() {
        assertThat(directory.searchAllContacts("lastName", "asc", "FAKE")).isEmpty();

        verify(specialists).search("FAKE");
        verify(professionals).search("lastName", "asc", "FAKE");
    }

    @ParameterizedTest(name = "role {0}, directory {1}")
    @CsvSource(nullValues = "-", value = {
            "64, 12, FAKE Cardiology",
            "64, Dermatology, FAKE Cardiology",
            // Only a role that names no specialty is read from the directory.
            "999, 12, FAKE Dermatology",
            "1, 12, FAKE Dermatology",
            "1, 999, UNKNOWN",
            "1, -, UNKNOWN",
            "Family Doctor, 12, Family Doctor"})
    void shouldShowTheRoleChosenForThePatient_whenTheDirectoryRecordsAnotherSpecialty(
            String role, String recorded, String shown) {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist(4);
        specialist.setSpecialtyType(recorded);
        when(specialists.find(4)).thenReturn(specialist);
        specialty(1, "UNKNOWN");
        specialty(12, "FAKE Dermatology");
        specialty(64, "FAKE Cardiology");
        DemographicContact member = contact(DemographicContact.TYPE_PROFESSIONALSPECIALIST, "4", role);

        directory.fillContactNames(List.of(member));

        assertThat(member.getRole()).isEqualTo(shown);
    }

    @Test
    void shouldResolveEachRoleAndNameIndependently_whenSomeContactsAreMissing() {
        Provider provider = mock(Provider.class);
        when(provider.getFormattedName()).thenReturn("First Provider");
        when(providers.getProvider("A")).thenReturn(provider);
        specialty(1, "First Role");
        DemographicContact first = contact(DemographicContact.TYPE_PROVIDER, "A", "1");
        DemographicContact second = contact(DemographicContact.TYPE_PROVIDER, "B", "2");
        DemographicContact third = contact(DemographicContact.TYPE_CONTACT, "3", "friend");
        DemographicContact fourth = contact(DemographicContact.TYPE_PROFESSIONALSPECIALIST, "4", "4");
        DemographicContact fifth = contact(DemographicContact.TYPE_DEMOGRAPHIC, "5", null);

        directory.fillContactNames(List.of(first, second, third, fourth, fifth));

        assertThat(first.getContactName()).isEqualTo("First Provider");
        assertThat(first.getRole()).isEqualTo("First Role");
        assertThat(second.getRole()).isEqualTo("UNKNOWN");
        assertThat(List.of(second, third, fourth, fifth)).extracting(DemographicContact::getContactName)
                .containsOnly("Error: Contact Support");
    }

    @Test
    void shouldShowTheNameOfEveryKind_whenTheContactsAreFound() {
        specialty(1, "First Role");
        Contact person = new Contact();
        person.setFirstName("Local");
        person.setLastName("Contact");
        when(contacts.find(3)).thenReturn(person);
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        specialist.setFirstName("Current");
        specialist.setLastName("Specialist");
        specialist.setSpecialtyType("1");
        when(specialists.find(4)).thenReturn(specialist);
        when(patients.getClientByDemographicNo(5)).thenReturn(new Demographic(5, "Client", "Test"));
        DemographicContact third = contact(DemographicContact.TYPE_CONTACT, "3", "friend");
        DemographicContact fourth = contact(DemographicContact.TYPE_PROFESSIONALSPECIALIST, "4", "4");
        DemographicContact fifth = contact(DemographicContact.TYPE_DEMOGRAPHIC, "5", null);
        DemographicContact invalid = contact(DemographicContact.TYPE_CONTACT, "99999999999999999", "unknown");

        directory.fillContactNames(List.of(third, fourth, fifth, invalid));

        assertThat(third.getContactName()).isEqualTo(person.getFormattedName());
        assertThat(third.getDetails()).isSameAs(person);
        assertThat(fourth.getContactName()).isEqualTo(specialist.getFormattedName());
        assertThat(fourth.getRole()).isEqualTo("First Role");
        assertThat(fifth.getContactName()).isEqualTo("Test, Client");
        assertThat(invalid.getContactName()).isEqualTo("Error: Contact Support");
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldKeepTheIdentityOfASpecialist_inTheListsOfTheTeam() {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist(37);
        specialist.setLastName("FAKE-Specialist");

        assertThat(DemographicContactCreator.buildContact(List.of(specialist))).singleElement().satisfies(contact -> {
            assertThat(contact.getId()).isEqualTo(37);
            assertThat(contact.getLastName()).isEqualTo("FAKE-Specialist");
        });
    }

    private void specialty(int id, String name) {
        ContactSpecialty specialty = new ContactSpecialty();
        specialty.setId(id);
        specialty.setSpecialty(name);
        when(specialties.find(id)).thenReturn(specialty);
    }

    private static DemographicContact contact(int type, String id, String role) {
        DemographicContact contact = new DemographicContact();
        contact.setType(type);
        contact.setContactId(id);
        contact.setRole(role);
        return contact;
    }
}
