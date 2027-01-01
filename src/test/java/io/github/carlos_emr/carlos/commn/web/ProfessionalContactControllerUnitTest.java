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
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryPersister;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.commn.service.PatientContactService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneFormFailures;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister;
import io.github.carlos_emr.carlos.utility.SpecialistContactEditVersion;

/**
 * The search and the editor of the professionals in the contact directory, from the request to the page.
 *
 * @since 2026-12-31
 */
@DisplayName("Professionals in the contact directory")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class ProfessionalContactControllerUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 12345;
    private static final int MEMBER = 71;
    private static final int ENTRY = 37;
    private static final String CONTACT = Integer.toString(DemographicContact.TYPE_CONTACT);
    private static final String SPECIALIST = Integer.toString(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
    private static final String EDITOR = "/WEB-INF/jsp/demographic/addEditProfessionalContact.jsp";
    private static final String SAVE = "/demographic/ContactSaveProfessional";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ContactDao contacts = mock(ContactDao.class);
    private final ProfessionalContactDao professionals = mock(ProfessionalContactDao.class);
    private final ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
    private final ContactSpecialtyDao specialties = mock(ContactSpecialtyDao.class);
    private final DemographicContactDao links = mock(DemographicContactDao.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private SpecialistContactEditPersister specialistEdits = mock(SpecialistContactEditPersister.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ProfessionalContactController.class,
            this::controller, PhoneFormFailures.class);

    private MockHttpServletRequest request;

    private ProfessionalContactController controller() {
        DemographicDao patients = mock(DemographicDao.class);
        ProviderDao providers = mock(ProviderDao.class);
        return new ProfessionalContactController(
                new ContactDirectoryService(contacts, professionals, links, patients, providers, specialists, specialties),
                new ContactDirectoryPersister(contacts, professionals, specialists, specialistEdits, rights,
                        mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                        mock(org.springframework.transaction.PlatformTransactionManager.class)),
                new PatientContactService(links, patients, contacts, providers, specialists, rights),
                professionals, specialists, specialties);
    }

    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, rights);
        when(rights.hasPrivilege(any(), eq("_demographic"), any(), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_demographic"), any(), eq("" + PATIENT))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletResponse get(String address, Map<String, String> values) throws Exception {
        return send("GET", address, values);
    }

    /** Presses Save in the editor, which names entry 37 if the values name no other one. */
    private MockHttpServletResponse save(Map<String, String> values) throws Exception {
        Map<String, String> form = new LinkedHashMap<>(Map.of("id", "" + ENTRY, "lastName", "FAKE-Edited"));
        form.putAll(values);
        return send("POST", SAVE, form);
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> values) throws Exception {
        request = pages.signedIn(method, address);
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    private ProfessionalContact shown() {
        return (ProfessionalContact) request.getAttribute("contact");
    }

    private List<?> problems() {
        return (List<?>) request.getAttribute("actionErrors");
    }

    private List<String> refusedFields() {
        return ((Map<?, ?>) request.getAttribute("phoneFormErrors")).keySet().stream().map(String::valueOf).toList();
    }

    private DemographicContact member(int type, String contactId, String role) {
        DemographicContact member = new DemographicContact();
        ReflectionTestUtils.setField(member, "id", MEMBER);
        member.setDemographicNo(PATIENT);
        member.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        member.setType(type);
        member.setContactId(contactId);
        member.setRole(role);
        when(links.find(MEMBER)).thenReturn(member);
        return member;
    }

    private ProfessionalContact storedContact() {
        ProfessionalContact stored = new ProfessionalContact();
        stored.setId(ENTRY);
        stored.setLastName("FAKE-Before");
        when(professionals.find(ENTRY)).thenReturn(stored);
        when(contacts.findForUpdate(ProfessionalContact.class, ENTRY)).thenReturn(stored);
        return stored;
    }

    private void specialtyList(Object... idsAndNames) {
        List<ContactSpecialty> all = new ArrayList<>();
        for (int i = 0; i < idsAndNames.length; i += 2) {
            ContactSpecialty specialty = new ContactSpecialty();
            specialty.setId((Integer) idsAndNames[i]);
            specialty.setSpecialty((String) idsAndNames[i + 1]);
            all.add(specialty);
        }
        when(specialties.findAll()).thenReturn(all);
    }

    private void verifyDirectoryUnused() {
        verifyNoInteractions(contacts, professionals, specialists, specialties, links);
    }

    // The search and opening the editor

    @Test
    void shouldAnswerTheSearchAsJson_forANameInTheDirectory() throws Exception {
        ProfessionalContact found = new ProfessionalContact();
        found.setLastName("FAKE-Specialist");
        when(professionals.search("search_name", "c.lastName,c.firstName", "FAKE")).thenReturn(List.of(found));

        MockHttpServletResponse answer = get("/demographic/ContactSearchAll", Map.of("term", "FAKE"));

        assertThat(answer.getContentType()).startsWith("application/json");
        assertThat(answer.getContentAsString()).contains("FAKE-Specialist");
        verify(specialists).search("FAKE");
    }

    @Test
    void shouldStartWithTheNameThatWasNotFound_whenAContactIsAdded() throws Exception {
        assertThat(get("/demographic/ContactAddProfessional", Map.of("keyword", "FAKE-Family, Given",
                "contactRole", "14", "contactType", SPECIALIST)).getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(shown().getId()).isNull();
        assertThat(shown().getLastName()).isEqualTo("FAKE-Family");
        assertThat(shown().getFirstName()).isEqualTo("Given");
        assertThat(shown().getProvince()).isEqualTo(CarlosProperties.getInstance().getProperty("billregion"));
        assertThat(request.getAttribute("contactRole")).isEqualTo("14");
        assertThat(request.getAttribute("contactType")).isEqualTo(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        assertThat(request.getAttribute("demographicContactId")).isEqualTo(0);
    }

    @Test
    void shouldAddAnExternalContact_whenTheWindowNamesNoType() throws Exception {
        assertThat(get("/demographic/ContactAddProfessional", Map.of()).getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(request.getAttribute("contactType")).isEqualTo(DemographicContact.TYPE_CONTACT);
        assertThat(shown().getLastName()).isEmpty();
    }

    @Test
    void shouldShowTheStoredEntry_whenItIsEdited() throws Exception {
        ProfessionalContact stored = storedContact();
        stored.setSpecialty("14");

        assertThat(get("/demographic/ContactEditProfessional", Map.of("id", "37")).getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(shown()).isSameAs(stored);
        assertThat(get("/demographic/ContactEditProfessional", Map.of("id", "38")).getStatus()).isEqualTo(404);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldShowTheEntryOfTheMember_whenItsNumberHasLeadingZeros(boolean specialist) throws Exception {
        member(specialist ? DemographicContact.TYPE_PROFESSIONALSPECIALIST : DemographicContact.TYPE_CONTACT, "037", "14");
        ProfessionalSpecialist row = new ProfessionalSpecialist(ENTRY);
        if (specialist) when(specialists.find(ENTRY)).thenReturn(row);
        else storedContact();

        assertThat(get("/demographic/ContactEditTeamMember", Map.of("id", "71")).getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(shown().getId()).isEqualTo(ENTRY);
        assertThat(request.getAttribute("contactType")).isEqualTo(specialist
                ? DemographicContact.TYPE_PROFESSIONALSPECIALIST : DemographicContact.TYPE_CONTACT);
        assertThat(request.getAttribute("demographicContactId")).isEqualTo(MEMBER);
        assertThat(request.getAttribute("contactRole")).isEqualTo("14");
        assertThat(request.getAttribute("specialistEditVersion"))
                .isEqualTo(specialist ? SpecialistContactEditVersion.of(row) : null);
        verify(rights).isAllowedAccessToPatientRecord(any(), eq(PATIENT));
    }

    @Test
    void shouldSelectTheSpecialty_whenTheRoleIsItsName() throws Exception {
        member(DemographicContact.TYPE_CONTACT, "37", "Therapist");
        storedContact();
        specialtyList(14, " Therapist ");

        get("/demographic/ContactEditTeamMember", Map.of("id", "71"));

        assertThat(request.getAttribute("contactRole")).isEqualTo("14");
    }

    @Test
    void shouldFindNoEntry_whenTheMemberIsAProviderOfTheClinic() throws Exception {
        member(DemographicContact.TYPE_PROVIDER, "37", "Therapist");

        assertThat(get("/demographic/ContactEditTeamMember", Map.of("id", "71")).getStatus()).isEqualTo(404);

        verifyNoInteractions(professionals, specialists);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "personal", "lockedChart"})
    void shouldRefuseTheMember_whenTheUserMayNotChangeIt(String reason) throws Exception {
        refusedMember(reason);

        assertThat(get("/demographic/ContactEditTeamMember", Map.of("id", "71")).getStatus()).isEqualTo(403);

        verifyNoInteractions(contacts, professionals, specialists);
    }

    @ParameterizedTest
    @CsvSource({"GET, /demographic/ContactSearchAll, r", "GET, /demographic/ContactAddProfessional, w",
            "GET, /demographic/ContactEditProfessional, w", "GET, /demographic/ContactEditTeamMember, w",
            "POST, /demographic/ContactSaveProfessional, w"})
    void shouldReadAndWriteNothing_whenTheRightIsMissing(String method, String address, String right) throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq(right), isNull())).thenReturn(false);

        assertThat(send(method, address, Map.of("id", "71", "term", "FAKE")).getStatus()).isEqualTo(403);

        MockHttpServletRequest signedOut = pages.request(method, address);
        signedOut.setParameter("id", "71");
        assertThat(pages.send(signedOut).getStatus()).isEqualTo(403);
        verifyDirectoryUnused();
    }

    // Saving an entry

    @ParameterizedTest
    @ValueSource(strings = {"", "0"})
    void shouldChangeTheEntry_whenItIsNotEditedForAPatient(String member) throws Exception {
        ProfessionalContact stored = storedContact();

        assertThat(save(Map.of("demographicContactId", member, "contactType", "")).getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(stored.getLastName()).isEqualTo("FAKE-Edited");
        assertThat(shown()).isSameAs(stored);
        assertThat(request.getAttribute("saved")).isEqualTo(true);
        verify(contacts).mergeActive(stored);
        verifyNoInteractions(links);
    }

    @ParameterizedTest
    @ValueSource(strings = {"37", "037"})
    void shouldChangeOnlyTheEntry_whenTheContactIsOnATeam(String storedNumber) throws Exception {
        member(DemographicContact.TYPE_CONTACT, storedNumber, "14");
        ProfessionalContact stored = storedContact();

        // The type that is stored decides, not the one that is sent.
        assertThat(save(Map.of("demographicContactId", "71", "contactType", SPECIALIST)).getStatus()).isEqualTo(200);

        assertThat(stored.getLastName()).isEqualTo("FAKE-Edited");
        assertThat(request.getAttribute("contactType")).isEqualTo(DemographicContact.TYPE_CONTACT);
        verify(contacts).mergeActive(stored);
        verify(links).find(MEMBER);
        verifyNoMoreInteractions(links);
        verifyNoInteractions(specialists, specialistEdits);
    }

    @Test
    void shouldHandOverTheNewEntry_whenAContactWasAdded() throws Exception {
        doAnswer(call -> {
            call.getArgument(0, ProfessionalContact.class).setId(41);
            return null;
        }).when(professionals).persist(any(ProfessionalContact.class));

        save(Map.of("id", "", "firstName", "Given", "specialty", "Physiotherapy", "cpso", "1009", "contactType", CONTACT));

        assertThat(request.getAttribute("saved")).isEqualTo(true);
        assertThat(shown().getId()).isEqualTo(41);
        assertThat(shown()).extracting(ProfessionalContact::getLastName, ProfessionalContact::getFirstName,
                ProfessionalContact::getSpecialty, ProfessionalContact::getCpso)
                .containsExactly("FAKE-Edited", "Given", "Physiotherapy", "1009");
        assertThat(request.getAttribute("contactRole")).isEqualTo("Physiotherapy");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "changed", "personal", "lockedChart"})
    void shouldNotTouchTheEntry_whenTheMemberIsNotTheUsersToChange(String reason) throws Exception {
        refusedMember(reason);

        assertThat(save(Map.of("demographicContactId", "71", "contactType", CONTACT)).getStatus()).isEqualTo(403);

        verifyNoInteractions(contacts, professionals, specialists);
        verify(links, never()).merge(any());
    }

    private void refusedMember(String reason) {
        if ("missing".equals(reason)) return;
        DemographicContact member = member(DemographicContact.TYPE_CONTACT, "changed".equals(reason) ? "38" : "37", "14");
        if ("personal".equals(reason)) member.setCategory(DemographicContact.CATEGORY_PERSONAL);
        if ("lockedChart".equals(reason)) when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"member removed", "entry unknown", "entry deleted", "entry removed while it is saved"})
    void shouldShowWhatWasTyped_whenTheEntryIsGone(String reason) throws Exception {
        DemographicContact member = member(DemographicContact.TYPE_CONTACT, "37", "14");
        if ("member removed".equals(reason)) member.setDeleted(true);
        if (reason.startsWith("entry deleted")) storedContact().setDeleted(true);
        if (reason.startsWith("entry removed")) {
            ProfessionalContact entry = storedContact();
            doThrow(new OptimisticLockingFailureException("removed")).when(contacts).mergeActive(entry);
        }

        MockHttpServletResponse answer = save(Map.of("demographicContactId", "71", "contactType", CONTACT));

        assertThat(answer.getStatus()).isEqualTo(409);
        assertThat(answer.getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(shown().getLastName()).isEqualTo("FAKE-Edited");
        assertThat(request.getAttribute("demographicContactId")).isEqualTo(MEMBER);
        assertThat(request.getAttribute("saved")).isNull();
        assertThat(problems()).hasSize(1);
        verify(professionals, never()).persist(any());
        verify(links, never()).merge(any());
    }

    @Test
    void shouldSaveNothing_whenTheTypeIsNotInTheDirectory() throws Exception {
        assertThat(save(Map.of("contactType", "" + DemographicContact.TYPE_PROVIDER)).getStatus()).isEqualTo(400);

        verifyNoInteractions(links, contacts, professionals, specialists);
    }

    @ParameterizedTest
    @CsvSource({"2, 604-555-0100 (mom), '', workPhone", "3, '', 22, workPhoneExtension"})
    void shouldNameTheField_whenANumberCannotBeStored(String type, String number, String extension, String field)
            throws Exception {
        MockHttpServletResponse answer = save(Map.of("id", "", "contactType", type, "workPhone", number,
                "workPhoneExtension", extension, "fax", "604-555-0100"));

        assertThat(answer.getStatus()).isEqualTo(400);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/phoneFormError.jsp");
        assertThat(refusedFields()).containsExactly(field);
        verify(professionals, never()).persist(any());
        verify(specialists, never()).persist(any());
        verifyNoInteractions(contacts, links);
    }

    // Saving a specialist

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldAddASpecialistOnlyOnce_forOneReferralNumber(boolean used) throws Exception {
        when(specialists.getByReferralNo("99123")).thenReturn(used ? new ProfessionalSpecialist(21) : null);
        doAnswer(call -> {
            ReflectionTestUtils.setField(call.getArgument(0, ProfessionalSpecialist.class), "id", ENTRY);
            return null;
        }).when(specialists).persist(any(ProfessionalSpecialist.class));

        assertThat(save(Map.of("id", "", "contactType", SPECIALIST, "cpso", "99123")).getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(shown().getLastName()).isEqualTo("FAKE-Edited");
        if (used) {
            verify(specialists, never()).persist(any());
            assertThat(problems()).hasSize(1);
            assertThat(request.getAttribute("saved")).isNull();
        } else {
            ArgumentCaptor<ProfessionalSpecialist> written = ArgumentCaptor.forClass(ProfessionalSpecialist.class);
            verify(specialists).persist(written.capture());
            assertThat(written.getValue().getReferralNo()).isEqualTo("99123");
            assertThat(shown().getId()).isEqualTo(ENTRY);
            assertThat(request.getAttribute("saved")).isEqualTo(true);
            assertThat(request.getAttribute("specialistEditVersion"))
                    .isEqualTo(SpecialistContactEditVersion.of(written.getValue()));
        }
        verifyNoInteractions(links);
    }

    @Test
    void shouldShowTheNewVersion_whenASpecialistWasSaved() throws Exception {
        ProfessionalSpecialist saved = new ProfessionalSpecialist(ENTRY);
        when(specialistEdits.update(any(), any(), eq("original-version"), any(), isNull())).thenReturn(saved);

        save(Map.of("contactType", SPECIALIST, "specialistEditVersion", "original-version"));

        assertThat(request.getAttribute("saved")).isEqualTo(true);
        assertThat(request.getAttribute("specialistEditVersion")).isEqualTo(SpecialistContactEditVersion.of(saved));
        verifyNoInteractions(links);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepTheMemberAndTheDraft_whenTheChangeOfASpecialistIsRefused(boolean outdated) throws Exception {
        member(DemographicContact.TYPE_PROFESSIONALSPECIALIST, "37", "14");
        when(specialistEdits.update(any(), any(), eq("rendered-version"), any(), eq("14"))).thenThrow(outdated
                ? new ConcurrentModificationException("changed") : new IllegalArgumentException("invalid address"));

        MockHttpServletResponse answer = save(Map.of("demographicContactId", "71", "contactType", "",
                "specialistEditVersion", "rendered-version", "specialty", "64"));

        assertThat(answer.getStatus()).isEqualTo(outdated ? 409 : 400);
        assertThat(answer.getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute("demographicContactId")).isEqualTo(MEMBER);
        assertThat(request.getAttribute("contactType")).isEqualTo(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        assertThat(request.getAttribute("contactRole")).isEqualTo("64");
        assertThat(shown().getLastName()).isEqualTo("FAKE-Edited");
        assertThat(request.getAttribute("specialistEditVersion")).isEqualTo("rendered-version");
        assertThat(problems()).hasSize(1);
        verify(links, never()).merge(any());
        verify(links, never()).persist(any());
    }

    @ParameterizedTest(name = "role {0}, directory {1}, saved {2}")
    @CsvSource(nullValues = "-", value = {
            // Never shown in the window, so not the user's to change: a text, or the id of a consultation service.
            "Family Doctor, Cardiology, Family Doctor, Cardiology",
            "Family Doctor, 5, Family Doctor, 5",
            "64, Cardiology, 64, Cardiology",
            "64, 5, 12, 5",
            "FAKE Cardiology, FAKE Cardiology, 64, FAKE Cardiology",
            "Family Doctor, -, Family Doctor, -",
            "-, -, 12, -",
            // The value the window showed.
            "12, 12, 64, 64",
            "fake cardiology, 64, 12, 12",
            "Family Doctor, Family Doctor, 64, 64"})
    void shouldKeepTheDirectorysSpecialty_whenItIsNotTheRoleThatWasShown(
            String role, String directory, String posted, String expected) throws Exception {
        member(DemographicContact.TYPE_PROFESSIONALSPECIALIST, "37", role);

        assertThat(specialtyAfterSaving(directory, posted, "71")).isEqualTo(expected);

        // The role in the patient's team is the one the user chose.
        assertThat(request.getAttribute("contactRole")).isEqualTo(posted);
    }

    @Test
    void shouldChangeTheDirectorysSpecialty_whenTheSpecialistIsNotOnATeam() throws Exception {
        assertThat(specialtyAfterSaving("12", "64", "0")).isEqualTo("64");
    }

    @Test
    void shouldChangeNothing_whenANumberOfASpecialistCannotBeStored() throws Exception {
        ProfessionalSpecialist row = specialistRow("12");

        MockHttpServletResponse answer = save(Map.of("contactType", SPECIALIST, "fax", "604-555-0100 (mom)",
                "specialistEditVersion", SpecialistContactEditVersion.of(row)));

        assertThat(answer.getStatus()).isEqualTo(400);
        assertThat(refusedFields()).containsExactly("fax");
        assertThat(row.getLastName()).isNull();
        verify(entityManager, never()).flush();
    }

    /** Saves the editor of the specialist and returns the specialty that the directory then holds. */
    private String specialtyAfterSaving(String directory, String posted, String member) throws Exception {
        ProfessionalSpecialist row = specialistRow(directory);
        specialtyList(12, "FAKE Dermatology", 64, "FAKE Cardiology ");

        assertThat(save(Map.of("contactType", SPECIALIST, "demographicContactId", member, "specialty", posted,
                "specialistEditVersion", SpecialistContactEditVersion.of(row))).getStatus()).isEqualTo(200);

        assertThat(row.getLastName()).isEqualTo("FAKE-Edited");
        return row.getSpecialtyType();
    }

    /** From here on specialists are really changed, over a row that stands for the stored one. */
    private ProfessionalSpecialist specialistRow(String specialty) {
        ProfessionalSpecialist row = new ProfessionalSpecialist(ENTRY);
        row.setSpecialtyType(specialty);
        when(entityManager.find(eq(ProfessionalSpecialist.class), any(), eq(LockModeType.PESSIMISTIC_WRITE))).thenReturn(row);
        specialistEdits = new SpecialistContactEditPersister(rights, specialists,
                mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                mock(org.springframework.transaction.PlatformTransactionManager.class));
        ReflectionTestUtils.setField(specialistEdits, "entityManager", entityManager);
        return row;
    }
}
