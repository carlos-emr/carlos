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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.service.PatientContactService;
import io.github.carlos_emr.carlos.demographic.pageUtil.ManageHealthCareTeamViewModel;
import io.github.carlos_emr.carlos.demographic.pageUtil.HealthCareTeamDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.ManageHealthCareTeamViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.ProContactRowViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The contacts of a patient, from the request to what is stored: the window with both lists, and the panel of the health
 * care team in the master record.
 *
 * @since 2026-12-31
 */
@DisplayName("Contacts of a patient")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class PatientContactsControllerUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 12345;
    /** The patient whom a contact leads to. */
    private static final int RELATED = 67890;
    private static final int LINK = 41;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DemographicContactDao links = mock(DemographicContactDao.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final ContactDao contacts = mock(ContactDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
    private final ManageHealthCareTeamViewModelAssembler teamEditor = mock(ManageHealthCareTeamViewModelAssembler.class);
    private final HealthCareTeamDisplayViewModelAssembler teamDisplay = mock(HealthCareTeamDisplayViewModelAssembler.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, PatientContactsController.class,
            () -> new PatientContactsController(
                    new PatientContactService(links, patients, contacts, providers, specialists, rights), rights,
                    teamEditor, teamDisplay, mock(io.github.carlos_emr.carlos.demographic.pageUtil.ManageContactsViewModelAssembler.class)));

    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        for (int patient : new int[] {PATIENT, RELATED}) {
            when(rights.hasPrivilege(any(), eq("_demographic"), any(), eq("" + patient))).thenReturn(true);
            when(rights.isAllowedAccessToPatientRecord(any(), eq(patient))).thenReturn(true);
        }
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private void open(String method, String address) {
        request = pages.signedIn(method, address);
        request.setParameter("demographic_no", "" + PATIENT);
    }

    private MockHttpServletResponse send() throws Exception {
        return pages.send(request);
    }

    private void lock(int patient) {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(patient))).thenReturn(false);
    }

    private void denyWriting(int patient) {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), eq("" + patient))).thenReturn(false);
    }

    /** A stored link of the patient. */
    private DemographicContact stored(int id, String category, int type, String contactId) {
        DemographicContact link = new DemographicContact();
        ReflectionTestUtils.setField(link, "id", id);
        link.setDemographicNo(PATIENT);
        link.setCategory(category);
        link.setType(type);
        link.setContactId(contactId);
        when(links.findForUpdate(id)).thenReturn(link);
        return link;
    }

    private DemographicContact storedPerson(int type) {
        return stored(LINK, DemographicContact.CATEGORY_PERSONAL, type, "" + RELATED);
    }

    private DemographicContact storedMember(int type) {
        return stored(LINK, DemographicContact.CATEGORY_PROFESSIONAL, type, "" + RELATED);
    }

    private DemographicContact added() {
        ArgumentCaptor<DemographicContact> added = ArgumentCaptor.forClass(DemographicContact.class);
        verify(links).persist(added.capture());
        return added.getValue();
    }

    private void verifyNothingWritten() {
        verify(links, never()).persist(any());
        verify(links, never()).merge(any());
        verify(links, never()).updateTeamRole(anyInt(), anyInt(), any(), anyInt(), any());
    }

    @Nested
    @DisplayName("The window")
    class Window {

        @ParameterizedTest
        @CsvSource({"/demographic/ViewContact, contact", "/demographic/ViewProContact, procontact"})
        void shouldGiveTheScriptAnEmptyRow_toWhoeverMayReadPatients(String address, String page) throws Exception {
            open("GET", address);
            assertThat(send().getStatus()).isEqualTo(403);

            when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
            assertThat(send().getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/" + page + ".jsp");
        }

        @Test
        void shouldPopulateProContactRowModel_whenAddingProfessionalRow() throws Exception {
            when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
            open("GET", "/demographic/ViewProContact");
            request.setParameter("id", "3");
            request.setParameter("search", "Search");

            assertThat(send().getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/procontact.jsp");
            ProContactRowViewModel model = (ProContactRowViewModel) request.getAttribute("page");
            assertThat(model.id()).isEqualTo("3");
            assertThat(model.searchLabel()).isEqualTo("Search");
            assertThat(model.providerType()).isEqualTo(DemographicContact.TYPE_PROVIDER);
            assertThat(model.contactType()).isEqualTo(DemographicContact.TYPE_CONTACT);
            assertThat(model.specialistType()).isEqualTo(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        }

        @Test
        void shouldPopulateTeamEditorModel_whenEditingTeam() throws Exception {
            ManageHealthCareTeamViewModel viewModel = new ManageHealthCareTeamViewModel(
                    String.valueOf(PATIENT), "FAKE-Last", "FAKE-First", "30",
                    List.of(), List.of(), List.of(),
                    DemographicContact.TYPE_PROVIDER, DemographicContact.TYPE_CONTACT);
            when(teamEditor.assemble(String.valueOf(PATIENT))).thenReturn(viewModel);
            request = pages.signedIn("GET", "/demographic/ViewManageHealthCareTeam");
            request.setParameter("demographicNo", String.valueOf(PATIENT));

            assertThat(send().getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/manageHealthCareTeam.jsp");
            assertThat(request.getAttribute("teamEditor")).isSameAs(viewModel);
        }

        private DemographicContact shown(int type, String contactId) {
            DemographicContact link = new DemographicContact();
            link.setType(type);
            link.setContactId(contactId);
            when(links.findByDemographicNoAndCategory(PATIENT, DemographicContact.CATEGORY_PERSONAL)).thenReturn(List.of(link));
            return link;
        }

        @ParameterizedTest
        @ValueSource(strings = {"accessible", "restricted", "missing"})
        void shouldNameAnotherPatient_onlyWhenThatChartCanBeRead(String state) throws Exception {
            DemographicContact link = shown(DemographicContact.TYPE_DEMOGRAPHIC, "" + RELATED);
            if ("restricted".equals(state)) lock(RELATED);
            if ("accessible".equals(state)) {
                Demographic related = new Demographic();
                related.setFirstName("Available");
                related.setLastName("Contact");
                when(patients.getClientByDemographicNo(RELATED)).thenReturn(related);
            }
            open("GET", "/demographic/Contact");

            assertThat(send().getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/ManageContacts.jsp");

            assertThat(request.getAttribute("contacts")).isEqualTo(List.of(link));
            assertThat(request.getAttribute("procontacts")).isEqualTo(List.of());
            assertThat(request.getAttribute("demographic_no")).isEqualTo(PATIENT);
            if ("accessible".equals(state)) assertThat(link.getContactName()).contains("Available");
            else assertThat(link.getContactName()).isEmpty();
            if ("restricted".equals(state)) verifyNoInteractions(patients);
        }

        @ParameterizedTest
        @CsvSource({"0, T099, FAKE Provider", "2, 0045, FAKE Person", "3, 45, FAKE Specialist", "2, 46, Unknown",
                "3, x, Unknown", "0, 1, Unknown", "9, 45, Unknown"})
        void shouldNameEveryKindOfContact_orSayThatItIsUnknown(int type, String contactId, String name) throws Exception {
            Provider provider = mock(Provider.class);
            when(provider.getFormattedName()).thenReturn("FAKE Provider");
            when(providers.getProvider("T099")).thenReturn(provider);
            Contact person = mock(Contact.class);
            when(person.getFormattedName()).thenReturn("FAKE Person");
            when(contacts.find(45)).thenReturn(person);
            ProfessionalSpecialist specialist = mock(ProfessionalSpecialist.class);
            when(specialist.getFormattedName()).thenReturn("FAKE Specialist");
            when(specialists.find(45)).thenReturn(specialist);
            DemographicContact link = shown(type, contactId);
            open("GET", "/demographic/Contact");

            send();

            assertThat(link.getContactName()).isEqualTo(name);
        }

        @ParameterizedTest
        @ValueSource(strings = {"right", "record", "session"})
        void shouldShowNothing_whenTheChartCannotBeRead(String missing) throws Exception {
            open("GET", "/demographic/Contact");
            if ("right".equals(missing)) {
                when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("" + PATIENT))).thenReturn(false);
            }
            if ("record".equals(missing)) lock(PATIENT);
            if ("session".equals(missing)) request.setSession(pages.request("GET", "/").getSession());

            assertThat(send().getStatus()).isEqualTo(403);

            verifyNoInteractions(links);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "x", "0", "-1", "12345,_demographic"})
        void shouldShowNothing_withoutAPatientNumber(String patient) throws Exception {
            open("GET", "/demographic/Contact");
            request.setParameter("demographic_no", patient);

            assertThat(send().getStatus()).isEqualTo(400);

            verifyNoInteractions(links);
        }

        @ParameterizedTest
        @ValueSource(strings = {"method=addContact", "method=addProContact", "method=editContact",
                "method=editHealthCareTeam", "method=editProContact", "method=removeContact", "method=saveContact",
                "method=saveManage", "method=saveProContact", "method=searchAllContacts", "method=viewContact",
                "postMethod=ajax"})
        void shouldRefuseTheAddress_whenItNamesAnotherOperation(String operation) throws Exception {
            open("GET", "/demographic/Contact");
            request.setParameter(operation.split("=")[0], operation.split("=")[1]);

            assertThat(send().getStatus()).isEqualTo(400);

            verifyNoInteractions(links);
        }

        @ParameterizedTest
        @ValueSource(strings = {"setEmergencyContact", "setDNC", "setMRP", "addPharmacy", "removePharmacy",
                "addPharmacyInfo", "editPharmacyInfo", "savePharmacyInfo"})
        void shouldOnlyShowTheWindow_whenAnUnknownOperationIsNamed(String operation) throws Exception {
            open("GET", "/demographic/Contact");
            request.setParameter("method", operation);
            // What such an operation would need.
            request.setParameter("contactId", "7");
            request.setParameter("dnc", "true");

            assertThat(send().getStatus()).isEqualTo(200);

            verify(rights, never()).hasPrivilege(any(), any(), eq("w"), (String) any());
            verifyNothingWritten();
        }

        @ParameterizedTest
        @ValueSource(strings = {"/demographic/ContactSaveList", "/demographic/ContactSaveTeamMember",
                "/demographic/ContactRemove"})
        void shouldWriteNothing_forAReadingMethod(String address) throws Exception {
            open("GET", address);

            assertThat(send().getStatus()).isEqualTo(405);

            verifyNoInteractions(links, rights);
        }
    }

    @Nested
    @DisplayName("Saving both lists")
    class Lists {

        @BeforeEach
        void setUp() {
            open("POST", "/demographic/ContactSaveList");
            count("contact", 0);
            count("procontact", 0);
        }

        private void count(String list, int rows) {
            request.setParameter(list + "_num", "" + rows);
        }

        /** Row 1 of a list if it is sent without another one. */
        private void row(String row, int id, String contactId, String type) {
            String list = row.substring(0, row.indexOf('_'));
            int number = Integer.parseInt(row.substring(row.indexOf('_') + 1));
            count(list, Math.max(number, Integer.parseInt(request.getParameter(list + "_num"))));
            field(row + ".id", "" + id);
            field(row + ".contactId", contactId);
            field(row + ".type", type);
            field(row + ".role", "Parent");
        }

        private void field(String name, String value) {
            request.setParameter(name, value);
        }

        private void assertSaved() throws Exception {
            MockHttpServletResponse answer = send();
            assertThat(answer.getStatus()).isEqualTo(200);
            assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/close.jsp");
        }

        private void assertRefused(int status) throws Exception {
            assertThat(send().getStatus()).isEqualTo(status);
            verifyNothingWritten();
        }

        private void sexOfPatient(String sex) {
            Demographic patient = new Demographic();
            patient.setSex(sex);
            when(patients.getDemographicById(PATIENT)).thenReturn(patient);
        }

        private DemographicContact storedForAnotherPatient(int id) {
            DemographicContact link = stored(id, DemographicContact.CATEGORY_PERSONAL, DemographicContact.TYPE_CONTACT, "46");
            link.setDemographicNo(RELATED);
            return link;
        }

        // Who may save

        @ParameterizedTest
        @ValueSource(strings = {"right", "record", "session"})
        void shouldRefuse_whenTheChartCannotBeChanged(String missing) throws Exception {
            row("contact_1", 0, "45", "2");
            if ("right".equals(missing)) denyWriting(PATIENT);
            if ("record".equals(missing)) lock(PATIENT);
            if ("session".equals(missing)) request.setSession(pages.request("POST", "/").getSession());

            assertRefused(403);

            verifyNoInteractions(links);
        }

        @Test
        void shouldAskForTheRightToThePatient_whenTheNumberIsPadded() throws Exception {
            field("demographic_no", "0" + PATIENT);
            when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), eq("0" + PATIENT))).thenReturn(true);
            denyWriting(PATIENT);

            assertRefused(403);

            verifyNoInteractions(links);
        }

        @ParameterizedTest
        @CsvSource({"demographic_no, invalid", "contact_num, bad", "contact_num, -1", "contact_num, 2147483648",
                "contact_num, 1001", "procontact_num, bad"})
        void shouldRefuse_whenANumberCannotBeRead(String field, String value) throws Exception {
            field(field, value);

            assertRefused(400);

            verifyNoInteractions(links);
        }

        /** Such a number is a mistake in the request; it says nothing about the rights of the user. */
        @ParameterizedTest
        @CsvSource({"contact_1,-1", "procontact_1,-71"})
        void shouldRefuseTheWholeForm_whenTheNumberOfALinkIsNegative(String row, int id) throws Exception {
            row("contact_2", 0, "46", "2");
            row(row, id, "45", "2");

            assertRefused(400);

            verifyNoInteractions(links);
        }

        // Adding

        @Test
        void shouldSkipRows_forWhichNoContactWasChosen() throws Exception {
            row("contact_2", 0, "0", "2");
            row("contact_3", 0, "", "2");

            assertSaved();

            verifyNoInteractions(links);
        }

        @ParameterizedTest
        @CsvSource({"contact_1, personal", "procontact_1, professional"})
        void shouldAddAnEntryOfTheDirectory_toEitherList(String row, String category) throws Exception {
            row(row, 0, "45", "2");
            request.removeParameter(row + ".role");

            assertSaved();

            DemographicContact link = added();
            assertThat(link.getDemographicNo()).isEqualTo(PATIENT);
            assertThat(link.getType()).isEqualTo(DemographicContact.TYPE_CONTACT);
            assertThat(link.getContactId()).isEqualTo("45");
            assertThat(link.getCategory()).isEqualTo(category);
            assertThat(link.getRole()).isNull();
            assertThat(link.getCreator()).isEqualTo("999998");
        }

        @Test
        void shouldReadTheFlagsOfTheRow_whenTheOtherListHasOppositeOnes() throws Exception {
            row("procontact_1", 0, "999998", "3");
            field("contact_1.consentToContact", "1");
            field("contact_1.active", "1");
            field("procontact_1.consentToContact", "0");
            field("procontact_1.active", "0");

            assertSaved();

            DemographicContact link = added();
            assertThat(link.isConsentToContact()).isFalse();
            assertThat(link.isActive()).isFalse();
            assertThat(link.getCategory()).isEqualTo(DemographicContact.CATEGORY_PROFESSIONAL);
        }

        @ParameterizedTest
        @CsvSource({"contact_2, 0, 46, 0", "contact_2, 0, 46, 3", "procontact_1, 0, 46, 1", "procontact_1, 0, 46, bad",
                "procontact_1, 0, x, 3", "contact_2, 0, -5, 2"})
        void shouldAddNothing_whenOneContactDoesNotFitItsList(String row, int id, String contactId, String type)
                throws Exception {
            row("contact_1", 0, "45", "2");
            row(row, id, contactId, type);

            assertRefused(400);
        }

        // Another patient as a contact gets a link back

        @ParameterizedTest
        @CsvSource({"Parent, M, Son", "Parent, F, Daughter", "Sister, M, Brother", "Husband, M, Wife", "Son, F, Mother",
                "Friend, M,", "Parent, X,", ", M,"})
        void shouldAddTheLinkBack_onlyForARoleThatHasOne(String role, String sex, String roleOfPatient) throws Exception {
            sexOfPatient(sex);
            row("contact_1", 0, "" + RELATED, "1");
            if (role == null) request.removeParameter("contact_1.role");
            else field("contact_1.role", role);
            field("contact_1.sdm", "on");
            field("contact_1.ec", "on");

            assertSaved();

            ArgumentCaptor<DemographicContact> added = ArgumentCaptor.forClass(DemographicContact.class);
            verify(links, times(roleOfPatient == null ? 1 : 2)).persist(added.capture());
            DemographicContact link = added.getAllValues().getFirst();
            assertThat(link.getDemographicNo()).isEqualTo(PATIENT);
            assertThat(link.getSdm()).isEqualTo("true");
            if (roleOfPatient != null) assertLinkBack(added.getAllValues().getLast(), roleOfPatient);
        }

        private void assertLinkBack(DemographicContact back, String role) {
            assertThat(back.getDemographicNo()).isEqualTo(RELATED);
            assertThat(back.getContactId()).isEqualTo("" + PATIENT);
            assertThat(back.getType()).isEqualTo(DemographicContact.TYPE_DEMOGRAPHIC);
            assertThat(back.getRole()).isEqualTo(role);
            assertThat(back.getSdm()).isEmpty();
            assertThat(back.getEc()).isEmpty();
        }

        @Test
        void shouldAddOneLinkBack_whenAnotherSaveAddsItMeanwhile() throws Exception {
            sexOfPatient("M");
            row("contact_1", 0, "" + RELATED, "1");
            when(links.findPersonalPatientLinks(RELATED, PATIENT)).thenReturn(List.of())
                    .thenReturn(List.of(new DemographicContact()));

            assertSaved();

            assertThat(added().getDemographicNo()).isEqualTo(PATIENT);
        }

        @ParameterizedTest
        @ValueSource(strings = {"67890", "067890", "+67890"})
        void shouldAddNothing_whenTheLinkBackMayNotBeWritten(String contactId) throws Exception {
            sexOfPatient("M");
            row("contact_1", 0, "45", "2");
            row("contact_2", 0, contactId, "1");
            when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), eq(contactId))).thenReturn(true);
            denyWriting(RELATED);

            assertRefused(403);
        }

        @Test
        void shouldNotAskToWriteTheOtherChart_whenTheRoleHasNoLinkBack() throws Exception {
            sexOfPatient("M");
            denyWriting(RELATED);
            row("contact_1", 0, "" + RELATED, "1");
            field("contact_1.role", "Friend");

            assertSaved();

            assertThat(added().getDemographicNo()).isEqualTo(PATIENT);
            verify(rights, never()).hasPrivilege(any(), eq("_demographic"), eq("w"), eq("" + RELATED));
        }

        @Test
        void shouldRefuseALockedChartAsAContact_evenWithoutALinkBack() throws Exception {
            lock(RELATED);
            row("contact_1", 0, "" + RELATED, "1");
            field("contact_1.sdm", "yes");

            assertRefused(403);
        }

        // Changing

        @Test
        void shouldSaveTheOtherRows_whenAnUnchangedOneNamesALockedChart() throws Exception {
            DemographicContact retained = storedPerson(DemographicContact.TYPE_DEMOGRAPHIC);
            retained.setRole("Historical role");
            retained.setNote("Leave unchanged\nSecond line");
            retained.setSdm("true");
            retained.setEc("true");
            DemographicContact removed = stored(42, DemographicContact.CATEGORY_PERSONAL, DemographicContact.TYPE_CONTACT, "46");
            lock(RELATED);
            row("contact_1", LINK, "" + RELATED, "1");
            request.removeParameter("contact_1.role");
            field("contact_1.note", "Leave unchanged\r\nSecond line");
            field("contact_1.sdm", "on");
            field("contact_1.ec", "on");
            field("contact_1.consentToContact", "1");
            row("contact_2", 0, "45", "2");
            field("contact_2.ec", "on");
            field("contact.delete", "42");

            assertSaved();

            assertThat(retained.getRole()).isEqualTo("Historical role");
            assertThat(retained.getNote()).isEqualTo("Leave unchanged\nSecond line");
            verify(links, never()).merge(retained);
            verify(rights, never()).isAllowedAccessToPatientRecord(any(), eq(RELATED));
            verify(links).merge(removed);
            assertThat(removed.isDeleted()).isTrue();
            assertThat(added().getEc()).isEqualTo("true");
        }

        @ParameterizedTest
        @CsvSource({"sdm, on", "ec, on", "note, changed", "role, Partner", "active, 0", "consentToContact, 0",
                "contactId, 67891"})
        void shouldRefuseAnyChange_whenTheStoredContactIsALockedChart(String field, String value) throws Exception {
            DemographicContact link = storedPerson(DemographicContact.TYPE_DEMOGRAPHIC);
            link.setRole("Parent");
            link.setConsentToContact((Boolean) null);
            row("contact_1", LINK, "" + RELATED, "1");
            field("contact_1." + field, value);
            lock(RELATED);

            assertRefused(403);
        }

        @ParameterizedTest
        @CsvSource({"true, 1", "false, 1", "false, 2", "false, 01"})
        void shouldAddTheMissingLinkBack_whateverTypeIsSentOfAStoredPatient(boolean omitType, String sentType)
                throws Exception {
            sexOfPatient("M");
            DemographicContact own = storedPerson(DemographicContact.TYPE_DEMOGRAPHIC);
            row("contact_1", LINK, "" + RELATED, sentType);
            if (omitType) request.removeParameter("contact_1.type");

            assertSaved();

            assertThat(own.getDemographicNo()).isEqualTo(PATIENT);
            assertThat(own.getType()).isEqualTo(DemographicContact.TYPE_DEMOGRAPHIC);
            verify(links).merge(own);
            assertLinkBack(added(), "Son");
        }

        @ParameterizedTest
        @CsvSource({"true, 1", "false, 01", "false, 2"})
        void shouldWriteNothing_whenTheLinkBackOfAStoredPatientMayNotBeWritten(boolean omitType, String sentType)
                throws Exception {
            sexOfPatient("M");
            denyWriting(RELATED);
            DemographicContact own = storedPerson(DemographicContact.TYPE_DEMOGRAPHIC);
            own.setContactId("45678");
            when(rights.hasPrivilege(any(), eq("_demographic"), any(), eq("45678"))).thenReturn(true);
            when(rights.isAllowedAccessToPatientRecord(any(), eq(45678))).thenReturn(true);
            row("contact_1", 0, "45", "2");
            row("contact_2", LINK, "" + RELATED, sentType);
            if (omitType) request.removeParameter("contact_2.type");

            assertRefused(403);

            assertThat(own.getContactId()).isEqualTo("45678");
            assertThat(own.getType()).isEqualTo(DemographicContact.TYPE_DEMOGRAPHIC);
        }

        @Test
        void shouldNotAskToWriteTheOtherChart_whenItsLinkBackExists() throws Exception {
            denyWriting(RELATED);
            DemographicContact inactive = new DemographicContact();
            inactive.setActive(false);
            when(links.findPersonalPatientLinks(RELATED, PATIENT)).thenReturn(List.of(inactive));
            DemographicContact own = storedPerson(DemographicContact.TYPE_DEMOGRAPHIC);
            row("contact_1", LINK, "" + RELATED, "1");
            field("contact_1.note", "Updated note");
            row("procontact_1", 0, "999998", "3");

            assertSaved();

            assertThat(own.getNote()).isEqualTo("Updated note");
            verify(links).merge(own);
            assertThat(added().getCategory()).isEqualTo(DemographicContact.CATEGORY_PROFESSIONAL);
            verify(rights, never()).hasPrivilege(any(), eq("_demographic"), eq("w"), eq("" + RELATED));
        }

        @Test
        void shouldKeepAnEntryOfTheDirectory_whenThePatientTypeIsSent() throws Exception {
            sexOfPatient("M");
            denyWriting(RELATED);
            DemographicContact own = storedPerson(DemographicContact.TYPE_CONTACT);
            row("contact_1", LINK, "" + RELATED, "1");

            assertSaved();

            assertThat(own.getType()).isEqualTo(DemographicContact.TYPE_CONTACT);
            verify(links).merge(own);
            verify(links, never()).persist(any());
            verify(patients).lockForMerge(PATIENT);
            verifyNoMoreInteractions(patients);
            verify(rights, never()).hasPrivilege(any(), eq("_demographic"), any(), eq("" + RELATED));
        }

        @ParameterizedTest
        @ValueSource(strings = {"2", "invalid"})
        void shouldKeepTheTypeOfAMember_whateverIsSent(String sentType) throws Exception {
            DemographicContact own = storedMember(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
            row("procontact_1", LINK, "" + RELATED, sentType);

            assertSaved();

            assertThat(own.getType()).isEqualTo(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
            verify(links).merge(own);
            verify(links, never()).persist(any());
        }

        @Test
        void shouldAddNoLinkBack_forAPatientInTheProfessionalList() throws Exception {
            DemographicContact own = storedMember(DemographicContact.TYPE_DEMOGRAPHIC);
            row("procontact_1", LINK, "" + RELATED, "1");

            assertSaved();

            assertThat(own.getRole()).isEqualTo("Parent");
            verify(rights, atLeastOnce()).hasPrivilege(any(), eq("_demographic"), eq("r"), eq("" + RELATED));
            verify(links).merge(own);
            verify(links, never()).persist(any());
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void shouldKeepTheTextNumberOfAProvider_whenAddedOrChanged(boolean change) throws Exception {
            DemographicContact own = storedMember(DemographicContact.TYPE_PROVIDER);
            row("procontact_1", change ? LINK : 0, "T099", "0");

            assertSaved();

            if (change) verify(links).merge(own);
            DemographicContact link = change ? own : added();
            assertThat(link.getContactId()).isEqualTo("T099");
            assertThat(link.getType()).isEqualTo(DemographicContact.TYPE_PROVIDER);
        }

        @ParameterizedTest
        @ValueSource(strings = {"contact", "procontact"})
        void shouldRefuseALink_fromTheOtherList(String list) throws Exception {
            String category = "contact".equals(list) ? DemographicContact.CATEGORY_PROFESSIONAL
                    : DemographicContact.CATEGORY_PERSONAL;
            DemographicContact own = stored(LINK, category, DemographicContact.TYPE_CONTACT, "" + RELATED);
            row(list + "_1", LINK, "" + RELATED, "2");

            assertRefused(403);

            assertThat(own.getCategory()).isEqualTo(category);
        }

        // Rows and removals that are not of this patient

        @ParameterizedTest
        @CsvSource({"contact_2, true", "procontact_1, true", "contact_2, false"})
        void shouldAddNothing_whenARowIsNotOfThisPatient(String row, boolean exists) throws Exception {
            if (exists) storedForAnotherPatient(LINK);
            row("contact_1", 0, "45", "2");
            row(row, LINK, "46", "2");

            assertRefused(403);

            verify(links).findForUpdate(LINK);
            verifyNoMoreInteractions(links);
        }

        @Test
        void shouldSkipRemovals_ofRowsThatWereNeverSaved() throws Exception {
            field("contact.delete", "0");
            field("procontact.delete", "0");

            assertSaved();

            verifyNoInteractions(links);
        }

        @Test
        void shouldRemove_fromBothLists() throws Exception {
            DemographicContact person = storedPerson(DemographicContact.TYPE_DEMOGRAPHIC);
            DemographicContact member = stored(42, DemographicContact.CATEGORY_PROFESSIONAL,
                    DemographicContact.TYPE_PROFESSIONALSPECIALIST, "46");
            // The chart of the person does not matter for a removal.
            lock(RELATED);
            field("contact.delete", "" + LINK);
            field("procontact.delete", "42");

            assertSaved();

            assertThat(person.isDeleted()).isTrue();
            assertThat(member.isDeleted()).isTrue();
            verify(links).merge(person);
            verify(links).merge(member);
            verify(links, never()).persist(any());
            verify(rights, never()).isAllowedAccessToPatientRecord(any(), eq(RELATED));
        }

        @ParameterizedTest
        @CsvSource({"43, 403", "invalid, 400"})
        void shouldRemoveAndSaveNothing_whenOneRemovalIsRefused(String other, int status) throws Exception {
            DemographicContact own = storedPerson(DemographicContact.TYPE_CONTACT);
            DemographicContact foreign = storedForAnotherPatient(43);
            row("contact_1", 0, "45", "2");
            request.setParameter("contact.delete", "" + LINK, other);

            assertRefused(status);

            assertThat(own.isDeleted()).isFalse();
            assertThat(foreign.isDeleted()).isFalse();
        }
    }

    @Nested
    @DisplayName("The panel of the health care team")
    class Team {

        private static final String MASTER_RECORD = "/demographic/DemographicEdit";

        private void member(int id, String contactId, int type, String role) {
            open("POST", "/demographic/ContactSaveTeamMember");
            request.setParameter("id", "" + id);
            request.setParameter("contactId", contactId);
            request.setParameter("type", "" + type);
            request.setParameter("role", role);
        }

        private void onTheTeam(DemographicContact member) {
            when(links.findByDemographicNoAndCategory(PATIENT, DemographicContact.CATEGORY_PROFESSIONAL))
                    .thenReturn(List.of(member));
        }

        private DemographicContact specialist(String contactId, String role, boolean active) {
            DemographicContact member = new DemographicContact();
            member.setType(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
            member.setContactId(contactId);
            member.setRole(role);
            member.setActive(active);
            return member;
        }

        @ParameterizedTest
        @CsvSource({"67890, Parent, Parent", "067890, ' cardiology ', CARDIOLOGY"})
        void shouldAddNobodyTwice_whenTheAnswerWasLost(String storedId, String storedRole, String role) throws Exception {
            DemographicContact present = specialist(storedId, storedRole, true);
            present.setConsentToContact(false);
            onTheTeam(present);
            member(0, "67890", DemographicContact.TYPE_PROFESSIONALSPECIALIST, role);

            assertThat(send().getForwardedUrl()).isEqualTo(MASTER_RECORD);

            verify(patients).lockForMerge(PATIENT);
            verifyNothingWritten();
            assertThat(present.getConsentToContact()).isFalse();
        }

        @ParameterizedTest
        @CsvSource({"14, true, 15", "14, false, 14"})
        void shouldAddTheMember_whenTheRoleIsAnotherOrTheLinkIsInactive(String storedRole, boolean active, String role)
                throws Exception {
            DemographicContact present = specialist("67890", storedRole, active);
            onTheTeam(present);
            member(0, "67890", DemographicContact.TYPE_PROFESSIONALSPECIALIST, role);

            assertThat(send().getForwardedUrl()).isEqualTo(MASTER_RECORD);

            verify(patients).lockForMerge(PATIENT);
            DemographicContact added = added();
            assertThat(added.getDemographicNo()).isEqualTo(PATIENT);
            assertThat(added.getContactId()).isEqualTo("67890");
            assertThat(added.getRole()).isEqualTo(role);
            assertThat(added.isActive()).isTrue();
            assertThat(added.getConsentToContact()).isTrue();
            assertThat(present.isActive()).isEqualTo(active);
        }

        @ParameterizedTest
        @CsvSource({"1, 67890", "9, 67890", "3, x", "2, 0"})
        void shouldAddNobody_whoCannotBeOnATeam(int type, String contactId) throws Exception {
            member(0, contactId, type, "14");

            assertThat(send().getStatus()).isEqualTo(400);

            verifyNothingWritten();
        }

        @ParameterizedTest
        @CsvSource({"2, 067890, 200", "3, 067890, 200", "3, 067891, 409", "0, 067890, 409", "0, 67890, 200"})
        void shouldChangeOnlyTheRole_ofTheContactThatThePanelShows(int type, String storedId, int status) throws Exception {
            DemographicContact stored = storedMember(type);
            stored.setContactId(storedId);
            stored.setSdm("true");
            stored.setEc("true");
            stored.setNote("Keep this note");
            stored.setConsentToContact(false);
            stored.setActive(false);
            member(LINK, "67890", type, "15");

            assertThat(send().getStatus()).isEqualTo(status);

            verify(links, times(status == 200 ? 1 : 0)).updateTeamRole(LINK, PATIENT, storedId, type, "15");
            verify(links, never()).merge(any());
            assertThat(stored.getContactId()).isEqualTo(status == 200 ? "67890" : storedId);
            assertThat(stored).extracting(DemographicContact::getSdm, DemographicContact::getEc,
                    DemographicContact::getNote, DemographicContact::getConsentToContact, DemographicContact::isActive)
                    .containsExactly("true", "true", "Keep this note", false, false);
        }

        @Test
        void shouldSayThatThePanelIsOutdated_whenTheMemberWasRemoved() throws Exception {
            storedMember(DemographicContact.TYPE_PROFESSIONALSPECIALIST).setDeleted(true);
            doThrow(new OptimisticLockingFailureException("changed")).when(links).updateTeamRole(LINK, PATIENT, "67890",
                    DemographicContact.TYPE_PROFESSIONALSPECIALIST, "15");
            member(LINK, "67890", DemographicContact.TYPE_PROFESSIONALSPECIALIST, "15");

            assertThat(send().getStatus()).isEqualTo(409);

            verify(links, never()).merge(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"unknown", "personal"})
        void shouldChangeNothing_whenTheIdIsNotOfAMember(String reason) throws Exception {
            if ("personal".equals(reason)) storedPerson(DemographicContact.TYPE_CONTACT);
            member(LINK, "67890", DemographicContact.TYPE_CONTACT, "15");

            assertThat(send().getStatus()).isEqualTo(403);

            verifyNothingWritten();
        }

        // Removing

        private void remove(int id) {
            open("POST", "/demographic/ContactRemove");
            request.setParameter("id", "" + id);
        }

        @ParameterizedTest
        @ValueSource(strings = {"12345", "012345"})
        void shouldRemoveTheContact_withoutARightToTheChartItLeadsTo(String patient) throws Exception {
            DemographicContact own = storedPerson(DemographicContact.TYPE_DEMOGRAPHIC);
            lock(RELATED);
            remove(LINK);
            request.setParameter("demographic_no", patient);

            assertThat(send().getForwardedUrl()).isEqualTo(MASTER_RECORD);

            assertThat(own.isDeleted()).isTrue();
            verify(links).merge(own);
            verify(links, never()).persist(any());
            verify(rights).isAllowedAccessToPatientRecord(any(), eq(PATIENT));
            verify(rights, never()).isAllowedAccessToPatientRecord(any(), eq(RELATED));
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void shouldRemoveNothing_whenTheContactIsNotOfThisPatient(boolean exists) throws Exception {
            DemographicContact foreign = storedPerson(DemographicContact.TYPE_CONTACT);
            foreign.setDemographicNo(RELATED);
            if (!exists) when(links.findForUpdate(LINK)).thenReturn(null);
            remove(LINK);

            assertThat(send().getStatus()).isEqualTo(403);

            assertThat(foreign.isDeleted()).isFalse();
            verify(links).findForUpdate(LINK);
            verifyNoMoreInteractions(links);
        }

        @ParameterizedTest
        @CsvSource({"12345, 403", "012345, 403", "+12345, 403", "invalid, 400", "'', 400"})
        void shouldRemoveNothing_withoutTheRightToThePatient(String patient, int status) throws Exception {
            denyWriting(PATIENT);
            remove(LINK);
            request.setParameter("demographic_no", patient);

            assertThat(send().getStatus()).isEqualTo(status);

            verifyNoInteractions(links);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/demographic/ContactRemove", "/demographic/ContactSaveTeamMember"})
        void shouldAnswerNobody_withoutASession(String address) throws Exception {
            open("POST", address);
            request.setSession(pages.request("POST", "/").getSession());
            request.setParameter("id", "" + LINK);
            request.setParameter("type", "3");
            request.setParameter("contactId", "67890");

            assertThat(send().getStatus()).isEqualTo(403);

            verifyNoInteractions(links, rights);
        }
    }
}
