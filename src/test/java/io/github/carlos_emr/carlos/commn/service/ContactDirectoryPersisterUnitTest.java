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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister;

/**
 * What is stored of an entry of the contact directory. People and professionals are saved by the same rules.
 *
 * @since 2026-12-31
 */
@DisplayName("Saving an entry of the contact directory")
@Tag("unit")
@Tag("demographic")
class ContactDirectoryPersisterUnitTest extends CarlosUnitTestBase {

    private static final int ENTRY = 37;

    private final ContactDao contacts = mock(ContactDao.class);
    private final ProfessionalContactDao professionals = mock(ProfessionalContactDao.class);
    private final ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
    private final PhoneOriginalDao archive = mock(PhoneOriginalDao.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final ContactDirectoryPersister persister = new ContactDirectoryPersister(contacts, professionals,
            specialists, mock(SpecialistContactEditPersister.class));

    @BeforeEach
    void setUp() {
        registerMock(PhoneOriginalDao.class, archive);
        registerMock(PlatformTransactionManager.class, new RecordingTransactionManager());
        SecurityInfoManager rights = createAndRegisterMock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        doAnswer(call -> number(call.getArgument(0))).when(contacts).persist(any(Contact.class));
        doAnswer(call -> number(call.getArgument(0))).when(professionals).persist(any(ProfessionalContact.class));
    }

    private static Object number(Contact row) {
        row.setId(ENTRY);
        return null;
    }

    private Contact save(boolean professional, Integer id) {
        Contact entered = professional ? new ProfessionalContact() : new Contact();
        entered.setId(id);
        entered.setLastName("FAKE-Entered");
        return professional ? persister.saveProfessional((ProfessionalContact) entered, request)
                : persister.savePerson(entered, request);
    }

    private void stored(boolean professional, Contact row) {
        row.setId(ENTRY);
        if (professional) when(contacts.findForUpdate(ProfessionalContact.class, ENTRY)).thenReturn((ProfessionalContact) row);
        else when(contacts.findForUpdate(Contact.class, ENTRY)).thenReturn(row);
    }

    @ParameterizedTest
    @CsvSource({",6045550100,+16045550100", "0,(604) 555-0100,+16045550100", "0,1-604-555-0100 x22,+16045550100;ext=22"})
    void shouldAddAPerson_withTheStoredFormOfEveryUsualStyle(Integer newId, String typed, String stored) {
        request.setParameter("cellPhone", typed);

        assertThat(save(false, newId).getId()).isEqualTo(ENTRY);

        ArgumentCaptor<Contact> written = ArgumentCaptor.forClass(Contact.class);
        verify(contacts).persist(written.capture());
        assertThat(ReflectionTestUtils.getField(written.getValue(), "cellPhone")).isEqualTo(stored);
    }

    @ParameterizedTest
    @ValueSource(strings = {"residencePhone", "cellPhone", "fax"})
    void shouldKeepWhatWasTyped_whenTheNumberOfANewPersonIsCorrected(String field) {
        request.setParameter(field, "604=555-0101");

        save(false, null);

        verify(archive).save(List.of(new PhoneOriginalRow(null, "form", "typo-fixed", "Contact", field, "37",
                "604=555-0101", "+16045550101", "A", null)), "37");
        verifyNoMoreInteractions(archive);
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void shouldKeepOnlyTheChangedNumber_whenAnotherOneIsOmittedOrSentUnchanged(boolean professional, boolean sent) {
        Contact row = spy(professional ? new ProfessionalContact() : new Contact());
        String legacyHome = "(604) 555-0100";
        ReflectionTestUtils.setField(row, "residencePhone", legacyHome);
        stored(professional, row);
        request.setParameter("workPhone", "604=555-0101");
        if (sent) request.setParameter("residencePhone", row.getResidencePhone());

        save(professional, ENTRY);

        assertThat(row.storedWorkPhone()).isEqualTo("+16045550101");
        assertThat(ReflectionTestUtils.getField(row, "residencePhone")).isEqualTo(legacyHome);
        verify(row, never()).setResidencePhone(any());
        verify(archive).save(List.of(new PhoneOriginalRow(null, "form", "typo-fixed", "Contact", "workPhone", "37",
                "604=555-0101", "+16045550101", "A", null)), "37");
        verifyNoMoreInteractions(archive);
    }

    @Test
    void shouldWriteNoNumber_whenNoneWasChanged() {
        Contact row = spy(new Contact());
        ReflectionTestUtils.setField(row, "workPhone", "legacy");
        stored(false, row);
        request.setParameter("workPhone", "legacy");
        request.setParameter("fax", "");

        save(false, ENTRY);

        assertThat(row.getLastName()).isEqualTo("FAKE-Entered");
        assertThat(ReflectionTestUtils.getField(row, "fax")).isNull();
        assertThat(row.getWorkPhone()).isEqualTo("legacy");
        verify(row, never()).setFax(any());
        verify(row, never()).setWorkPhone(any());
        verify(row, never()).setWorkPhoneExtension(any());
        verify(contacts).mergeActive(row);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldChangeNothing_whenANumberCannotBeStored(boolean professional) {
        Contact row = professional ? new ProfessionalContact() : new Contact();
        row.setLastName("Original");
        stored(professional, row);
        request.setParameter("fax", "604-555-0100 (mom)");

        assertThatThrownBy(() -> save(professional, ENTRY)).isInstanceOf(PhoneColumnForm.Refused.class);
        assertThatThrownBy(() -> save(professional, null)).isInstanceOf(PhoneColumnForm.Refused.class);

        assertThat(row.getLastName()).isEqualTo("Original");
        verify(contacts, never()).mergeActive(any());
        verify(contacts, never()).persist(any());
        verify(professionals, never()).persist(any());
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void shouldRefuseTheChange_whenTheEntryIsGone(boolean professional, boolean stillStored) {
        if (stillStored) {
            Contact row = professional ? new ProfessionalContact() : new Contact();
            row.setDeleted(true);
            stored(professional, row);
        }

        assertThatThrownBy(() -> save(professional, ENTRY)).isInstanceOf(OptimisticLockingFailureException.class);

        verify(contacts, never()).mergeActive(any());
        verify(contacts, never()).persist(any());
        verify(professionals, never()).persist(any());
    }

    @Test
    void shouldRefuseTheChange_whenTheEntryIsRemovedBetweenReadingAndWriting() {
        Contact row = new Contact();
        stored(false, row);
        doThrow(new OptimisticLockingFailureException("removed")).when(contacts).mergeActive(row);

        assertThatThrownBy(() -> save(false, ENTRY)).isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void shouldKeepTheNameAndTheSpecialty_whenOnlyTheWorkPhoneIsEditedAgain() {
        ProfessionalContact entered = professional();
        ProfessionalContact row = persister.saveProfessional(entered, request);
        when(contacts.findForUpdate(ProfessionalContact.class, ENTRY)).thenReturn(row);

        for (String workPhone : List.of("6045550101", "6045550102")) {
            ProfessionalContact again = professional();
            again.setId(ENTRY);
            request.setParameter("workPhone", workPhone);
            assertThat(persister.saveProfessional(again, request)).isSameAs(row);
            assertThat(row.storedWorkPhone()).isEqualTo("+1" + workPhone);
        }

        verify(contacts, times(2)).mergeActive(row);
        assertThat(row.getFirstName()).isEqualTo("FAKE-Given");
        assertThat(row.getLastName()).isEqualTo("FAKE-Family");
        assertThat(row.getSpecialty()).isEqualTo("Physiotherapy");
    }

    private static ProfessionalContact professional() {
        ProfessionalContact contact = new ProfessionalContact();
        contact.setFirstName("FAKE-Given");
        contact.setLastName("FAKE-Family");
        contact.setSpecialty("Physiotherapy");
        return contact;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldAddASpecialist_onlyWithAnUnusedReferralNumber(boolean used) {
        ProfessionalContact entered = professional();
        entered.setCpso(" 1009 ");
        when(specialists.getByReferralNo("1009")).thenReturn(used ? new ProfessionalSpecialist(21) : null);

        if (used) {
            LoggedInInfo user = new LoggedInInfo();
            assertThatThrownBy(() -> persister.saveSpecialist(user, entered, null, null, request))
                    .isInstanceOf(DuplicateKeyException.class);
            verify(specialists, never()).persist(any());
        } else {
            persister.saveSpecialist(new LoggedInInfo(), entered, null, null, request);
            ArgumentCaptor<ProfessionalSpecialist> written = ArgumentCaptor.forClass(ProfessionalSpecialist.class);
            verify(specialists).persist(written.capture());
            assertThat(written.getValue().getReferralNo().trim()).isEqualTo("1009");
            assertThat(written.getValue().getLastName()).isEqualTo("FAKE-Family");
        }
        verify(specialists, never()).find(anyInt());
        verifyNoInteractions(contacts, professionals);
    }

    @Test
    void shouldAddNoSpecialist_withAnExtensionAndNoNumber() {
        request.setParameter("workPhone", "");
        request.setParameter("workPhoneExtension", "22");

        LoggedInInfo user = new LoggedInInfo();
        var entered = professional();
        assertThatThrownBy(() -> persister.saveSpecialist(user, entered, null, null, request))
                .isInstanceOf(PhoneColumnForm.Refused.class);

        verify(specialists, never()).persist(any());
    }
}
