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

package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneFormFailures;
import io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister;

/**
 * The editor of a person in the contact directory, from the request to the page.
 *
 * @since 2026-12-31
 */
@DisplayName("People in the contact directory")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class PersonalContactControllerUnitTest {

    private static final String EDITOR = "/WEB-INF/jsp/demographic/addEditContact.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ContactDao contacts = mock(ContactDao.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, PersonalContactController.class,
            () -> new PersonalContactController(contacts, new ContactDirectoryPersister(contacts,
                    mock(ProfessionalContactDao.class), mock(ProfessionalSpecialistDao.class),
                    mock(SpecialistContactEditPersister.class), rights,
                    mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                    mock(org.springframework.transaction.PlatformTransactionManager.class))), PhoneFormFailures.class);

    @AfterEach
    void close() {
        pages.close();
    }

    private void grant(String right) {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq(right), isNull())).thenReturn(true);
    }

    private static Contact person(String lastName) {
        Contact person = new Contact();
        person.setId(37);
        person.setLastName(lastName);
        return person;
    }

    private MockHttpServletRequest request(String method, String address, Map<String, String> values) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        values.forEach(request::setParameter);
        return request;
    }

    @Test
    void shouldStartWithTheProvinceOfTheClinic_whenAPersonIsAdded() throws Exception {
        grant("w");
        MockHttpServletRequest request = request("GET", "/demographic/ContactAdd", Map.of());

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(request.getAttribute("contact")).isInstanceOfSatisfying(Contact.class, person -> {
            assertThat(person.getId()).isNull();
            assertThat(person.getProvince()).isEqualTo(CarlosProperties.getInstance().getProperty("billregion"));
        });
        verifyNoInteractions(contacts);
    }

    @ParameterizedTest
    @CsvSource({"/demographic/ContactEdit, w, addEditContact", "/demographic/ContactView, r, viewContact"})
    void shouldShowThePerson_whenTheRightIsGranted(String address, String right, String page) throws Exception {
        grant(right);
        Contact person = person("FAKE-Directory");
        when(contacts.find(37)).thenReturn(person);
        MockHttpServletRequest request = request("GET", address, Map.of("id", "37"));

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/" + page + ".jsp");

        assertThat(request.getAttribute("contact")).isSameAs(person);
    }

    @ParameterizedTest
    @CsvSource({"/demographic/ContactEdit, 38, 404", "/demographic/ContactView, 38, 404", "/demographic/ContactView, x, 400"})
    void shouldShowNobody_whenThePersonIsUnknown(String address, String id, int status) throws Exception {
        grant("r");
        grant("w");

        assertThat(pages.send(request("GET", address, Map.of("id", id))).getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource({"GET, /demographic/ContactAdd, r", "GET, /demographic/ContactEdit, r", "GET, /demographic/ContactView, w",
            "POST, /demographic/ContactSave, r"})
    void shouldReadAndWriteNothing_whenTheRightIsMissing(String method, String address, String otherRight) throws Exception {
        grant(otherRight);

        assertThat(pages.send(request(method, address, Map.of("id", "37"))).getStatus()).isEqualTo(403);

        verifyNoInteractions(contacts);
    }

    @ParameterizedTest
    @CsvSource({"GET, /demographic/ContactAdd", "GET, /demographic/ContactEdit", "GET, /demographic/ContactView",
            "POST, /demographic/ContactSave"})
    void shouldAnswerNobody_withoutASession(String method, String address) throws Exception {
        MockHttpServletRequest request = pages.request(method, address);
        request.setParameter("id", "37");

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        verifyNoInteractions(contacts);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "0")
    void shouldOpenTheNewEntryAgain_whenAPersonWasAdded(String id) throws Exception {
        grant("w");
        doAnswer(call -> {
            call.getArgument(0, Contact.class).setId(41);
            return null;
        }).when(contacts).persist(any(Contact.class));
        MockHttpServletRequest request = request("POST", "/demographic/ContactSave",
                Map.of("lastName", "FAKE-New", "firstName", "Person", "note", "FAKE note", "province", "BC"));
        if (id != null) request.setParameter("id", id);

        assertThat(pages.send(request).getRedirectedUrl()).isEqualTo("/carlos/demographic/ContactEdit?id=41");

        ArgumentCaptor<Contact> written = ArgumentCaptor.forClass(Contact.class);
        verify(contacts).persist(written.capture());
        assertThat(written.getValue()).extracting(Contact::getLastName, Contact::getFirstName, Contact::getNote,
                Contact::getProvince).containsExactly("FAKE-New", "Person", "FAKE note", "BC");
    }

    @Test
    void shouldChangeTheStoredPerson_whenAnEntryIsSaved() throws Exception {
        grant("w");
        Contact stored = person("FAKE-Before");
        when(contacts.findForUpdate(Contact.class, 37)).thenReturn(stored);

        assertThat(pages.send(request("POST", "/demographic/ContactSave", Map.of("id", "37", "lastName", "Updated",
                "firstName", "Person"))).getRedirectedUrl()).isEqualTo("/carlos/demographic/ContactEdit?id=37");

        assertThat(stored.getLastName()).isEqualTo("Updated");
        verify(contacts).mergeActive(stored);
        verify(contacts, never()).persist(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "deleted", "removed while it is saved"})
    void shouldShowWhatWasTyped_whenThePersonIsGone(String reason) throws Exception {
        grant("w");
        if (!"unknown".equals(reason)) {
            Contact stored = person("FAKE-Before");
            when(contacts.findForUpdate(Contact.class, 37)).thenReturn(stored);
            if ("deleted".equals(reason)) stored.setDeleted(true);
            else doThrow(new OptimisticLockingFailureException("removed")).when(contacts).mergeActive(stored);
        }
        MockHttpServletRequest request = request("POST", "/demographic/ContactSave",
                Map.of("id", "37", "lastName", "FAKE-Draft", "firstName", "Person"));

        MockHttpServletResponse answer = pages.send(request);

        assertThat(answer.getStatus()).isEqualTo(409);
        assertThat(answer.getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute("contact")).isInstanceOfSatisfying(Contact.class,
                draft -> assertThat(draft.getLastName()).isEqualTo("FAKE-Draft"));
        assertThat((List<?>) request.getAttribute("actionErrors")).hasSize(1);
        verify(contacts, never()).persist(any());
    }

    @ParameterizedTest
    @CsvSource({"'', FAKE-Person, Last Name", "FAKE-Person, ' ', First Name"})
    void shouldShowWhatWasTyped_whenANameIsMissing(String lastName, String firstName, String field) throws Exception {
        grant("w");
        MockHttpServletRequest request = request("POST", "/demographic/ContactSave",
                Map.of("lastName", lastName, "firstName", firstName, "city", "Faketown"));

        MockHttpServletResponse answer = pages.send(request);

        assertThat(answer.getStatus()).isEqualTo(400);
        assertThat(answer.getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute("contact")).extracting("city").isEqualTo("Faketown");
        assertThat(request.getAttribute("actionErrors").toString()).contains(field);
        verifyNoInteractions(contacts);
    }

    @Test
    void shouldNameTheField_whenANumberCannotBeStored() throws Exception {
        grant("w");
        MockHttpServletRequest request = request("POST", "/demographic/ContactSave",
                Map.of("lastName", "FAKE-Posted", "firstName", "Given", "fax", "604-555-0100 (mom)"));

        MockHttpServletResponse answer = pages.send(request);

        assertThat(answer.getStatus()).isEqualTo(400);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/phoneFormError.jsp");
        assertThat(request.getAttribute("phoneFormErrors").toString()).contains("fax");
        verifyNoInteractions(contacts);
    }
}
