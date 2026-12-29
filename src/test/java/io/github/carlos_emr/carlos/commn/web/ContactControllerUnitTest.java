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
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormBinder;
import io.github.carlos_emr.carlos.app.mvc.form.FormShape;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.DemographicContactCreator;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;

import java.util.List;
import java.util.Locale;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.same;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;

/**
 * Security regression coverage for {@link ContactController}.
 *
 * @since 2026-05-21
 */
@DisplayName("ContactController Tests")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class ContactControllerUnitTest extends CarlosWebTestBase {

    private static final int DEMOGRAPHIC_NUMBER = 12345;
    private static final String DEMOGRAPHIC_NO = Integer.toString(DEMOGRAPHIC_NUMBER);

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveSpecialistAssociation_whenAnEditIsRejected(boolean stale) {
        registerContactActionBeans();
        addRequestParameter("demographicContactId", "71");
        addRequestParameter("contactType", "");
        addRequestParameter("specialistEditVersion", "rendered-version");
        var association = new DemographicContact();
        association.setDemographicNo(DEMOGRAPHIC_NUMBER);
        association.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        association.setContactId("37");
        association.setType(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        when(mockDemographicContactDao.findForUpdate(71)).thenReturn(association);
        var posted = new io.github.carlos_emr.carlos.commn.model.ProfessionalContact();
        posted.setId(37);
        posted.setFirstName("FAKE-Edited");
        posted.setSpecialty("Cardiology");
        var persister = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister.class);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister.class, persister);
        RuntimeException rejected = stale ? new java.util.ConcurrentModificationException("changed")
                : new IllegalArgumentException("invalid address");
        when(persister.update(any(), same(posted), eq("rendered-version"), same(mockRequest), any())).thenThrow(rejected);
        ContactSpecialtyDao previous = ContactController.contactSpecialtyDao;
        ContactController.contactSpecialtyDao = mockContactSpecialtyDao;
        try {
            withContactDao(() -> {
                ContactController action = new ContactController();
                action.setPcontact(posted);
                assertThat(action.saveProContact()).isEqualTo("pForm");
                assertThat(mockResponse.getStatus()).isEqualTo(stale ? 409 : 400);
                assertThat(mockRequest.getAttribute("demographicContactId")).isEqualTo("71");
                assertThat(mockRequest.getAttribute("contactType"))
                        .isEqualTo(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
                assertThat(mockRequest.getAttribute("pcontact")).isSameAs(posted);
                assertThat(mockRequest.getAttribute("specialistEditVersion")).isEqualTo("rendered-version");
                verify(mockDemographicContactDao, never()).merge(any());
                verify(mockDemographicContactDao, never()).persist(any());
            });
        } finally {
            ContactController.contactSpecialtyDao = previous;
        }
    }

    @ParameterizedTest
    @CsvSource({"'', '', 037", "true, '', 37", "'', true, 37", "true, true, 37"})
    @DisplayName("should keep a linked professional contact's SDM and EC flags when its details are edited")
    void shouldKeepStoredSdmAndEcFlags_whenEditingALinkedProfessionalContact(String storedSdm, String storedEc, String storedContactId) {
        registerContactActionBeans();
        prepareFacility();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("demographicContactId", "71");
        var association = new DemographicContact();
        ReflectionTestUtils.setField(association, "id", 71);
        association.setDemographicNo(DEMOGRAPHIC_NUMBER);
        association.setType(DemographicContact.TYPE_CONTACT);
        association.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        association.setContactId(storedContactId);
        // Stored flags are "true" when ticked and "" when not.
        association.setSdm(storedSdm);
        association.setEc(storedEc);
        when(mockDemographicContactDao.findForUpdate(71)).thenReturn(association);
        var stored = new io.github.carlos_emr.carlos.commn.model.ProfessionalContact();
        stored.setId(37);
        // saveProContact looks the contact up by its boxed id, the find(Object) overload.
        when(mockProfessionalContactDao.find((Object) 37)).thenReturn(stored);
        var posted = new io.github.carlos_emr.carlos.commn.model.ProfessionalContact();
        posted.setId(37);
        posted.setFirstName("FAKE-Edited");
        posted.setSpecialty("Physiotherapy");
        ContactSpecialtyDao previous = ContactController.contactSpecialtyDao;
        ContactController.contactSpecialtyDao = mockContactSpecialtyDao;
        try {
            withStaticWriteDependencies(() -> {
                ContactController action = new ContactController();
                action.setPcontact(posted);
                try (var logs = LogCapture.forLogger(ContactController.logger.getName())) {
                    assertThat(action.saveProContact()).isEqualTo("pForm");
                    assertThat(logs.messages()).anyMatch(message -> message.startsWith("Linked "))
                            .noneMatch(message -> message.contains(DEMOGRAPHIC_NO));
                }
                verify(mockContactDao).mergeActive(stored);
                verify(mockDemographicContactDao).updateTeamRole(71, DEMOGRAPHIC_NUMBER, storedContactId,
                        DemographicContact.TYPE_CONTACT, "Physiotherapy");
                assertThat(association.getSdm()).isEqualTo(storedSdm);
                assertThat(association.getEc()).isEqualTo(storedEc);
                assertThat(association.getContactId()).isEqualTo("37");
            });
        } finally {
            ContactController.contactSpecialtyDao = previous;
        }
    }

    @ParameterizedTest
    @CsvSource({"editHealthCareTeam, true", "editHealthCareTeam, false", "saveProContact, true", "saveProContact, false"})
    void shouldRefuseProfessionalContactForms_whenDirectoryWriteIsUnavailable(String method, boolean noSession) {
        registerContactActionBeans();
        addRequestParameter("method", method);
        if (noSession) mockSession.removeAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY");
        else when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), isNull()))
                .thenReturn(false);

        withStaticWriteDependencies(() -> {
            assertThatThrownBy(() -> new ContactController().execute()).isInstanceOf(SecurityException.class);
            verifyNoInteractions(mockDemographicContactDao, mockProfessionalContactDao, mockProfessionalSpecialistDao);
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldLoadTheAuthorizedAssociation_whenTheProfessionalContactIdHasLeadingZeros(boolean specialist) {
        registerContactActionBeans();
        addRequestParameter("contactId", "71");
        var association = personalContactRow();
        association.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        association.setType(specialist ? DemographicContact.TYPE_PROFESSIONALSPECIALIST : DemographicContact.TYPE_CONTACT);
        association.setContactId("037");
        when(mockDemographicContactDao.find(71)).thenReturn(association);
        if (specialist) {
            var contact = new ProfessionalSpecialist();
            ReflectionTestUtils.setField(contact, "id", 37);
            when(mockProfessionalSpecialistDao.find(37)).thenReturn(contact);
        } else {
            var contact = new ProfessionalContact();
            contact.setId(37);
            when(mockProfessionalContactDao.find(37)).thenReturn(contact);
        }

        withStaticWriteDependencies(() -> {
            assertThat(new ContactController().editHealthCareTeam()).isEqualTo("pForm");
            assertThat(mockRequest.getAttribute("pcontact")).isInstanceOfSatisfying(ProfessionalContact.class,
                    contact -> assertThat(contact.getId()).isEqualTo(37));
            if (specialist) assertThat(mockRequest.getAttribute("specialistEditVersion")).isInstanceOf(String.class);
            verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(DEMOGRAPHIC_NUMBER));
        });
    }

    @ParameterizedTest
    @CsvSource({"23456, 37", "12345, 38", "'', 38"})
    void shouldRefuseProfessionalChanges_whenTheSubmittedChartOrContactDiffers(String owner, int contactId) {
        registerContactActionBeans();
        addRequestParameter("demographic_no", owner);
        addRequestParameter("demographicContactId", "71");
        var association = personalContactRow();
        association.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        association.setContactId("037");
        association.setType(DemographicContact.TYPE_CONTACT);
        when(mockDemographicContactDao.findForUpdate(71)).thenReturn(association);
        var contact = new ProfessionalContact();
        contact.setId(contactId);

        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setPcontact(contact);
            assertThatThrownBy(action::saveProContact).isInstanceOf(SecurityException.class);
            verifyNoInteractions(mockProfessionalContactDao, mockProfessionalSpecialistDao);
            verify(mockDemographicContactDao, never()).merge(any());
        });
    }

    @Test
    void shouldRejectProfessionalSave_whenTheSubmittedContactTypeIsUnsupported() {
        registerContactActionBeans();
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_PROVIDER));
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setPcontact(new ProfessionalContact());
            assertThat(action.saveProContact()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockDemographicContactDao, mockProfessionalContactDao, mockProfessionalSpecialistDao);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0"})
    void shouldSaveDirectoryDetails_whenAProfessionalContactHasNoAssociation(String emptyId) {
        registerContactActionBeans();
        addRequestParameter("demographicContactId", emptyId);
        var stored = new ProfessionalContact();
        stored.setId(37);
        when(mockProfessionalContactDao.find((Object) 37)).thenReturn(stored);
        var submitted = new ProfessionalContact();
        submitted.setId(37);
        submitted.setLastName("Updated directory contact");

        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setPcontact(submitted);
            assertThat(action.saveProContact()).isEqualTo("pForm");
            assertThat(stored.getLastName()).isEqualTo(submitted.getLastName());
            verify(mockContactDao).mergeActive(stored);
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldRollBackAndShowFieldErrors_whenASpecialistEditHasAnInvalidPhone() {
        registerContactActionBeans();
        var transactions = new RecordingTransactionManager();
        replaceSpringUtilsBean(PlatformTransactionManager.class, transactions);
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_PROFESSIONALSPECIALIST));
        addRequestParameter("specialistEditVersion", "original-version");
        addRequestParameter("pcontact.fax", "604-555-0100 (mom)");
        var posted = new ProfessionalContact();
        posted.setId(37);
        var persister = mock(SpecialistContactEditPersister.class);
        replaceSpringUtilsBean(SpecialistContactEditPersister.class, persister);
        // The transactional specialist writer participates in the action's contact transaction.
        when(persister.update(any(), same(posted), eq("original-version"), same(mockRequest), any()))
                .thenAnswer(call -> new TransactionTemplate(transactions).execute(status -> {
                    var specialist = new ProfessionalSpecialist();
                    DemographicContactCreator.specialistPhones(mockRequest, specialist).requireValid();
                    return specialist;
                }));

        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setPcontact(posted);
            assertThat(action.saveProContact()).isEqualTo("phoneError");
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            assertThat(mockRequest.getAttribute("phoneFormErrors").toString()).contains("pcontact.fax");
            assertThat(transactions.rollbacks).isOne();
            assertThat(transactions.commits).isZero();
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldReturnTheNewVersion_whenASpecialistEditSucceeds() {
        registerContactActionBeans();
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_PROFESSIONALSPECIALIST));
        addRequestParameter("specialistEditVersion", "original-version");
        var contact = new ProfessionalContact();
        contact.setId(37);
        var specialist = new ProfessionalSpecialist();
        ReflectionTestUtils.setField(specialist, "id", 37);
        var persister = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister.class);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister.class, persister);
        when(persister.update(any(), same(contact), eq("original-version"), same(mockRequest), any())).thenReturn(specialist);

        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setPcontact(contact);
            assertThat(action.saveProContact()).isEqualTo("pForm");
            assertThat(mockRequest.getAttribute("specialistEditVersion"))
                    .isEqualTo(io.github.carlos_emr.carlos.utility.SpecialistContactEditVersion.of(specialist));
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"null result", "empty result", "existing specialist"})
    void shouldAvoidDuplicateSpecialists_whenAddingAProfessionalContact(String searchResult) {
        registerContactActionBeans();
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_PROFESSIONALSPECIALIST));
        var specialist = new ProfessionalSpecialist();
        specialist.setFirstName("Existing specialist");
        when(mockProfessionalSpecialistDao.findByReferralNo("1009")).thenReturn(switch (searchResult) {
            case "null result" -> null;
            case "empty result" -> List.of();
            default -> List.of(specialist);
        });
        var contact = new ProfessionalContact();
        contact.setCpso("1009");

        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setPcontact(contact);
            assertThat(action.saveProContact()).isEqualTo("pForm");
            if ("existing specialist".equals(searchResult)) {
                assertThat(mockRequest.getAttribute("existing_contact_found")).isInstanceOf(ProfessionalContact.class);
                verify(mockProfessionalSpecialistDao, never()).persist(any());
            } else {
                var saved = ArgumentCaptor.forClass(ProfessionalSpecialist.class);
                verify(mockProfessionalSpecialistDao).persist(saved.capture());
                assertThat(saved.getValue().getReferralNo()).isEqualTo("1009");
            }
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldRefuseDirectorySave_beforeAuthorizationIdentifiersOrDao(String method) {
        registerContactActionBeans(); mockRequest.setMethod(method);
        addRequestParameter("method", "saveContact"); addRequestParameter("contact.id", "invalid");
        ContactDao previous = ContactController.contactDao; ContactController.contactDao = mockContactDao;
        try {
            assertThat(new ContactController().execute()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(405);
            assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
            // The method guard runs first (release/2026.08, #4406): no authorization lookup on a refused verb.
            verifyNoInteractions(mockSecurityInfoManager, mockContactDao, mockDemographicContactDao, mockProfessionalContactDao);
        } finally { ContactController.contactDao = previous; }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseWellFormedDirectorySaveWithoutTouchingContactRows(String method) {
        registerContactActionBeans(); mockRequest.setMethod(method);
        addRequestParameter("method", "saveContact"); addRequestParameter("contact.id", "37");
        ContactDao previous = ContactController.contactDao; ContactController.contactDao = mockContactDao;
        try {
            ContactController action = new ContactController();
            action.setContact(new io.github.carlos_emr.carlos.commn.model.Contact());
            assertThat(action.execute()).isEqualTo("none"); assertThat(mockResponse.getStatus()).isEqualTo(405);
            verifyNoInteractions(mockContactDao);
        } finally { ContactController.contactDao = previous; }
    }

    @Test
    void shouldThrowSecurityException_whenDirectoryWriteIsDeniedOnPost() {
        registerContactActionBeans(); mockRequest.setMethod("POST");
        addRequestParameter("method", "saveContact"); addRequestParameter("contact.id", "invalid");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq(null))).thenReturn(false);
        assertThatThrownBy(() -> new ContactController().execute()).isInstanceOf(SecurityException.class);
        assertThat(mockResponse.getHeader("Allow")).isNull();
        verifyNoInteractions(mockContactDao, mockDemographicContactDao);
    }

    @Test
    void shouldKeepDraft_whenRemovalCommitsBetweenReadAndWrite() {
        registerContactActionBeans();
        addRequestParameter("method", "saveContact");
        addRequestParameter("contact.id", "37");
        Contact row = new Contact();
        row.setId(37);
        when(mockContactDao.find(37)).thenReturn(row);
        org.mockito.Mockito.doThrow(new org.springframework.dao.OptimisticLockingFailureException("removed"))
                .when(mockContactDao).mergeActive(row);
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            var draft = new Contact();
            draft.setLastName("FAKE-Draft");
            action.setContact(draft);
            assertThat(action.execute()).isEqualTo("cForm");
            assertThat(mockResponse.getStatus()).isEqualTo(409);
            assertThat(mockRequest.getAttribute("contactUnavailable")).isEqualTo(true);
            assertThat(mockRequest.getAttribute("contactId")).isNull();
            assertThat(draft.getLastName()).isEqualTo("FAKE-Draft");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "removed", "changed", "personal", "otherPatient"})
    void shouldRefuseUnavailableProfessionalAssociation_beforeUpdatingItsDirectoryRow(String reason) {
        registerContactActionBeans();
        addRequestParameter("method", "saveProContact");
        addRequestParameter("demographicContactId", "71");
        addRequestParameter("contactType", "2");
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        if (!"missing".equals(reason)) {
            var link = new DemographicContact();
            link.setDeleted("removed".equals(reason));
            link.setContactId("changed".equals(reason) ? "38" : "37");
            link.setCategory("personal".equals(reason)
                    ? DemographicContact.CATEGORY_PERSONAL : DemographicContact.CATEGORY_PROFESSIONAL);
            link.setDemographicNo("otherPatient".equals(reason) ? DEMOGRAPHIC_NUMBER + 1 : DEMOGRAPHIC_NUMBER);
            when(mockDemographicContactDao.findForUpdate(71)).thenReturn(link);
        }
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            var draft = new ProfessionalContact();
            draft.setId(37);
            action.setPcontact(draft);
            if ("missing".equals(reason) || "removed".equals(reason)) {
                assertThat(action.execute()).isEqualTo("pForm");
                assertThat(mockResponse.getStatus()).isEqualTo(409);
                assertThat(mockRequest.getAttribute("contactUnavailable")).isEqualTo(true);
                assertThat(mockRequest.getAttribute("demographicContactId")).isEqualTo("71");
            } else {
                assertThatThrownBy(action::saveProContact).isInstanceOf(SecurityException.class);
            }
            verifyNoInteractions(mockContactDao, mockProfessionalContactDao);
        });
    }

    @Test
    void shouldPreserveAuthorizedNativeDirectoryPostAndCopiedContactFields() {
        registerContactActionBeans(); addRequestParameter("method", "saveContact"); addRequestParameter("contact.id", "37");
        io.github.carlos_emr.carlos.commn.model.Contact saved = new io.github.carlos_emr.carlos.commn.model.Contact(); saved.setId(37);
        when(mockContactDao.find(37)).thenReturn(saved);
        ContactDao previous = ContactController.contactDao; ContactController.contactDao = mockContactDao;
        try {
            ContactController action = new ContactController();
            io.github.carlos_emr.carlos.commn.model.Contact posted = new io.github.carlos_emr.carlos.commn.model.Contact();
            posted.setFirstName("FAKE"); posted.setLastName("Updated"); action.setContact(posted);
            assertThat(action.execute()).isEqualTo("cForm");
            assertThat(mockResponse.getStatus()).isEqualTo(200);
            assertThat(saved.getLastName()).isEqualTo("Updated");
            verify(mockContactDao).find(37); verify(mockContactDao).mergeActive(saved); verifyNoMoreInteractions(mockContactDao);
        } finally { ContactController.contactDao = previous; }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0"})
    void shouldCreateDirectoryContactWithEmptyOrZeroId(String id) {
        registerContactActionBeans();
        addRequestParameter("method", "saveContact");
        addRequestParameter("contact.id", id);
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setContact(new Contact());
            assertThat(action.execute()).isEqualTo("cForm");
            verify(mockContactDao).persist(any(Contact.class));
        });
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void shouldRejectAnEditAfterDirectoryRemoval(boolean professional, boolean softDeleted) {
        registerContactActionBeans();
        addRequestParameter("method", professional ? "saveProContact" : "saveContact");
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_CONTACT));
        addRequestParameter("contact.id", "37");
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            if (professional) {
                var draft = new ProfessionalContact();
                draft.setId(37);
                action.setPcontact(draft);
                if (softDeleted) {
                    var removed = new ProfessionalContact();
                    removed.setDeleted(true);
                    when(mockProfessionalContactDao.find((Object) 37)).thenReturn(removed);
                }
            } else {
                action.setContact(new Contact());
                if (softDeleted) {
                    var removed = new Contact();
                    removed.setDeleted(true);
                    when(mockContactDao.find(37)).thenReturn(removed);
                }
            }
            if (softDeleted) {
                assertThat(action.execute()).isEqualTo(professional ? "pForm" : "cForm");
                assertThat(mockResponse.getStatus()).isEqualTo(409);
                assertThat(mockRequest.getAttribute("contactUnavailable")).isEqualTo(true);
            } else {
                assertThat(action.execute()).isEqualTo(PageSupport.NONE);
                assertThat(mockResponse.getStatus()).isEqualTo(404);
            }
            verify(mockContactDao, never()).mergeActive(any());
            assertThat(mockRequest.getAttribute("contactId")).isNull();
            verify(mockContactDao, never()).merge(any());
            verify(mockProfessionalContactDao, never()).merge(any());
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"workPhone", "residencePhone", "cellPhone", "fax", "lastName"})
    void shouldSelectTheMatchingDirectorySearch(String mode) {
        registerContactActionBeans();
        withStaticWriteDependencies(() -> {
            assertThat(ContactController.searchAllContacts(mode, "asc", "FAKE")).isEmpty();
            if ("lastName".equals(mode)) {
                verify(mockProfessionalSpecialistDao).search("FAKE");
            } else {
                verify(mockProfessionalSpecialistDao).findByContactNumber(mode, "FAKE");
            }
            verify(mockProfessionalContactDao).search(mode, "asc", "FAKE");
        });
    }

    @Test
    void shouldRejectAnInvalidPhoneWhenEditingAProfessionalDirectoryContact() {
        registerContactActionBeans();
        addRequestParameter("method", "saveProContact");
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_CONTACT));
        addRequestParameter("pcontact.workPhone", "555-0100");
        when(mockProfessionalContactDao.find((Object) 37)).thenReturn(new ProfessionalContact());
        withStaticWriteDependencies(() -> {
            var input = new ProfessionalContact();
            input.setId(37);
            var action = new ContactController();
            action.setPcontact(input);
            action.execute();
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            verify(mockProfessionalContactDao, never()).merge(any());
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "empty", "existing"})
    void shouldOnlyCreateASpecialistForAnUnusedReferralNumber(String match) {
        registerContactActionBeans();
        addRequestParameter("method", "saveProContact");
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_PROFESSIONALSPECIALIST));
        List<ProfessionalSpecialist> found = switch (match) {
            case "absent" -> null;
            case "empty" -> List.of();
            default -> List.of(new ProfessionalSpecialist(21));
        };
        when(mockProfessionalSpecialistDao.findByReferralNo("99123")).thenReturn(found);
        withStaticWriteDependencies(() -> {
            var input = new ProfessionalContact();
            input.setCpso("99123");
            input.setFirstName("FAKE");
            input.setLastName("Specialist");
            input.setSpecialty("2");
            var action = new ContactController();
            action.setPcontact(input);
            if (!"existing".equals(match)) {
                doAnswer(call -> {
                    ReflectionTestUtils.setField(call.getArgument(0, ProfessionalSpecialist.class), "id", 37);
                    return null;
                }).when(mockProfessionalSpecialistDao).persist(any(ProfessionalSpecialist.class));
            }
            assertThat(action.execute()).isEqualTo("pForm");
            if ("existing".equals(match)) {
                verify(mockProfessionalSpecialistDao, never()).persist(any());
                assertThat(mockRequest.getAttribute("existing_contact_found")).isNotNull();
                assertThat(mockRequest.getAttribute("contactId")).isNull();
            } else {
                assertThat(input.getId()).isEqualTo(37);
                assertThat(mockRequest.getAttribute("specialistEditVersion")).isNotNull();
                assertThat(mockRequest.getAttribute("contactId")).isEqualTo(37);
            }
        });
    }

    @ParameterizedTest
    @CsvSource({",6045550100,+16045550100", "'',(604) 555-0100,+16045550100", "0,1-604-555-0100 x22,+16045550100;ext=22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String newId, String typed, String stored) {
        registerContactActionBeans();
        addRequestParameter("method", "saveContact");
        if (newId != null) addRequestParameter("contact.id", newId);
        addRequestParameter("contact.cellPhone", typed);
        withStaticWriteDependencies(() -> {
            doAnswer(call -> {
                call.getArgument(0, Contact.class).setId(41);
                return null;
            }).when(mockContactDao).persist(any(Contact.class));
            var action = new ContactController();
            action.setContact(new Contact());
            assertThat(action.execute()).isEqualTo("cForm");
            assertThat(action.getContact().getId()).isEqualTo(41);
            assertThat(mockRequest.getAttribute("contactId")).isEqualTo("41");
            var written = ArgumentCaptor.forClass(Contact.class);
            verify(mockContactDao).persist(written.capture());
            assertThat(ReflectionTestUtils.getField(written.getValue(), "cellPhone")).isEqualTo(stored);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"residencePhone", "cellPhone", "fax"})
    void shouldArchiveTheCorrectionUnderTheReturnedId_whenCreatingADirectoryContact(String field) {
        registerContactActionBeans();
        var archive = mock(PhoneOriginalDao.class);
        replaceSpringUtilsBean(PhoneOriginalDao.class, archive);
        replaceSpringUtilsBean(PlatformTransactionManager.class, mock(PlatformTransactionManager.class));
        addRequestParameter("method", "saveContact");
        addRequestParameter("contact." + field, "604=555-0101");
        withStaticWriteDependencies(() -> {
            doAnswer(call -> {
                call.getArgument(0, Contact.class).setId(41);
                return null;
            }).when(mockContactDao).persist(any(Contact.class));
            var action = new ContactController();
            action.setContact(new Contact());
            assertThat(action.execute()).isEqualTo("cForm");
            assertThat(action.getContact().getId()).isEqualTo(41);
            verify(archive).save(List.of(new PhoneOriginalRow(null, "form", "typo-fixed", "Contact",
                    field, "41", "604=555-0101", "+16045550101", "A", null)), "41");
            verifyNoMoreInteractions(archive);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"contact", "pcontact"})
    void shouldReportNoSave_whenTheDirectoryRowNoLongerExists(String prefix) {
        registerContactActionBeans();
        boolean professional = "pcontact".equals(prefix);
        addRequestParameter("method", professional ? "saveProContact" : "saveContact");
        addRequestParameter(prefix + ".id", "37");
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_CONTACT));
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            if (professional) {
                var posted = new ProfessionalContact();
                posted.setId(37);
                action.setPcontact(posted);
            } else {
                var posted = new Contact();
                posted.setId(37);
                action.setContact(posted);
            }
            assertThat(action.execute()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(404);
            assertThat(mockResponse.getErrorMessage()).contains("not saved");
            assertThat(mockRequest.getAttribute("contactId")).isNull();
            if (professional) verify(mockProfessionalContactDao).find((Object) 37);
            else verify(mockContactDao).find(37);
            verifyNoMoreInteractions(mockContactDao, mockProfessionalContactDao, mockDemographicContactDao);
        });
    }

    @Test
    void shouldPropagateTheWriteFailure_whenTheMissingContactResponseCannotBeSent() throws java.io.IOException {
        registerContactActionBeans();
        addRequestParameter("method", "saveContact");
        addRequestParameter("contact.id", "37");
        var response = mock(jakarta.servlet.http.HttpServletResponse.class);
        var failure = new java.io.IOException("Response closed");
        org.mockito.Mockito.doThrow(failure).when(response).sendError(eq(404), any());
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.response = response;
            assertThatThrownBy(action::execute).isInstanceOf(java.io.UncheckedIOException.class).hasCause(failure);
            assertThat(mockRequest.getAttribute("contactId")).isNull();
        });
    }

    @Test
    void shouldPreserveTheSavedContact_whenAnEditedPhoneNumberIsRefused() {
        registerContactActionBeans();
        addRequestParameter("method", "saveProContact");
        addRequestParameter("pcontact.workPhone", "604-555-0100 (mom)");
        var stored = new ProfessionalContact();
        stored.setId(37);
        stored.setLastName("Original");
        when(mockProfessionalContactDao.find((Object) 37)).thenReturn(stored);
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            var posted = new ProfessionalContact();
            posted.setId(37);
            posted.setLastName("Changed");
            action.setPcontact(posted);
            assertThat(action.execute()).isEqualTo("phoneError");
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            assertThat(mockRequest.getAttribute("contactId")).isNull();
            assertThat(stored.getLastName()).isEqualTo("Original");
            assertThat(posted.getId()).isEqualTo(37);
            verify(mockProfessionalContactDao).find((Object) 37);
            verifyNoMoreInteractions(mockProfessionalContactDao, mockDemographicContactDao);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"contact", "pcontact"})
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber(String prefix) {
        registerContactActionBeans();
        addRequestParameter("method", prefix.equals("contact") ? "saveContact" : "saveProContact");
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_CONTACT));
        addRequestParameter(prefix + ".fax", "604-555-0100 (mom)");
        addRequestParameter(prefix + ".lastName", "FAKE-Posted");
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            var bound = new io.github.carlos_emr.carlos.commn.model.ProfessionalContact();
            bound.setLastName("FAKE-Posted");
            action.setContact(bound);
            action.setPcontact(bound);
            assertThat(action.execute()).isEqualTo("phoneError");
            assertThat(mockRequest.getAttribute("phoneFormErrors").toString()).contains(prefix + ".fax");
            assertThat(mockRequest.getParameter(prefix + ".lastName")).isEqualTo("FAKE-Posted");
            verifyNoInteractions(mockContactDao, mockProfessionalContactDao, mockProfessionalSpecialistDao, mockDemographicContactDao);
        });
    }

    @Test
    void shouldKeepControlsAndRefuseNewSpecialist_whenOnlyWorkExtensionIsEntered() {
        registerContactActionBeans();
        addRequestParameter("method", "saveProContact");
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_PROFESSIONALSPECIALIST));
        addRequestParameter("pcontact.workPhone", "");
        addRequestParameter("pcontact.workPhoneExtension", "22");
        addRequestParameter("pcontact.lastName", "FAKE-Posted");
        addRequestParameter("pcontact.fax", "604-555-0100");
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setPcontact(new io.github.carlos_emr.carlos.commn.model.ProfessionalContact());
            assertThat(action.execute()).isEqualTo("phoneError");
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            assertThat(mockRequest.getAttribute("phoneFormErrors"))
                    .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                    .containsEntry("pcontact.workPhoneExtension", "phone.error.extensionNeedsNumber");
            assertThat(mockRequest.getParameter("pcontact.workPhone")).isEmpty();
            assertThat(mockRequest.getParameter("pcontact.workPhoneExtension")).isEqualTo("22");
            assertThat(mockRequest.getParameter("pcontact.lastName")).isEqualTo("FAKE-Posted");
            assertThat(mockRequest.getParameter("pcontact.fax")).isEqualTo("604-555-0100");
            verifyNoInteractions(mockContactDao, mockProfessionalContactDao, mockProfessionalSpecialistDao, mockDemographicContactDao);
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldConfirmOnlyTheSavedSpecialist_whenTheTeamMemberStillMatches(boolean removed) {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("demographicContactId", "41");
        addRequestParameter("contactType", "3");
        addRequestParameter("specialistEditVersion", "original");
        var link = existingAssociation(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        link.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        var posted = new ProfessionalContact();
        posted.setId(67890);
        posted.setSpecialty("12");
        var saved = new ProfessionalSpecialist(67890);
        var persister = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister.class);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister.class, persister);
        when(persister.update(any(), same(posted), eq("original"), same(mockRequest), any())).thenReturn(saved);
        if (removed) {
            org.mockito.Mockito.doThrow(new org.springframework.dao.OptimisticLockingFailureException("removed"))
                    .when(mockDemographicContactDao).updateTeamRole(41, DEMOGRAPHIC_NUMBER, "67890", 3, "12");
        }
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setPcontact(posted);
            assertThat(action.saveProContact()).isEqualTo("pForm");
            assertThat(mockResponse.getStatus()).isEqualTo(removed ? 409 : 200);
            assertThat(mockRequest.getAttribute("specialistEditVersion"))
                    .isEqualTo(io.github.carlos_emr.carlos.utility.SpecialistContactEditVersion.of(saved));
            assertThat(mockRequest.getAttribute("contactId")).isEqualTo(removed ? null : 67890);
            verify(mockDemographicContactDao, never()).persist(any());
        });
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
            String role, String directory, String posted, String expected) {
        addRequestParameter("demographicContactId", "41");
        var link = existingAssociation(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        link.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        link.setRole(role);

        assertThat(directorySpecialtyAfterSaving(directory, posted)).isEqualTo(expected);
        // The role in the patient's team is the one the user chose.
        assertThat(mockRequest.getAttribute("contactRole")).isEqualTo(posted);
    }

    @Test
    void shouldChangeTheDirectorysSpecialty_whenTheSpecialistIsNotYetOnATeam() {
        addRequestParameter("demographicContactId", "0");

        assertThat(directorySpecialtyAfterSaving("12", "64")).isEqualTo("64");
    }

    /** Saves the editor window of directory specialist 67890 and returns the specialty its row then holds. */
    private String directorySpecialtyAfterSaving(String directory, String posted) {
        registerContactActionBeans();
        var row = new ProfessionalSpecialist(67890);
        row.setSpecialtyType(directory);
        var entityManager = mock(jakarta.persistence.EntityManager.class);
        when(entityManager.find(ProfessionalSpecialist.class, 67890, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(row);
        var persister = new SpecialistContactEditPersister(mockSecurityInfoManager);
        ReflectionTestUtils.setField(persister, "entityManager", entityManager);
        replaceSpringUtilsBean(SpecialistContactEditPersister.class, persister);
        when(mockContactSpecialtyDao.findAll()).thenReturn(List.of(
                specialty(12, "FAKE Dermatology"), specialty(64, "FAKE Cardiology ")));
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_PROFESSIONALSPECIALIST));
        addRequestParameter("specialistEditVersion",
                io.github.carlos_emr.carlos.utility.SpecialistContactEditVersion.of(row));
        var contact = new ProfessionalContact();
        contact.setId(67890);
        contact.setLastName("FAKE-Specialist");
        contact.setSpecialty(posted);
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setPcontact(contact);
            assertThat(action.saveProContact()).isEqualTo("pForm");
        });
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(row.getLastName()).isEqualTo("FAKE-Specialist");
        return row.getSpecialtyType();
    }

    private static io.github.carlos_emr.carlos.commn.model.ContactSpecialty specialty(int id, String name) {
        var specialty = new io.github.carlos_emr.carlos.commn.model.ContactSpecialty();
        specialty.setId(id);
        specialty.setSpecialty(name);
        return specialty;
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
            String role, String directory, String shown) {
        registerContactActionBeans();
        var specialist = new ProfessionalSpecialist(4);
        specialist.setSpecialtyType(directory);
        when(mockProfessionalSpecialistDao.find(4)).thenReturn(specialist);
        var known = List.of(specialty(1, "UNKNOWN"), specialty(12, "FAKE Dermatology"), specialty(64, "FAKE Cardiology"));
        known.forEach(entry -> org.mockito.Mockito.lenient().when(mockContactSpecialtyDao.find(entry.getId().intValue()))
                .thenReturn(entry));
        var member = contactRow(DemographicContact.TYPE_PROFESSIONALSPECIALIST, "4", role);

        withStaticWriteDependencies(() -> ContactController.fillContactNames(List.of(member)));

        assertThat(member.getRole()).isEqualTo(shown);
    }

    @Test
    void shouldLinkAnUnassignedProfessional_whenThePatientIsSupplied() {
        registerContactActionBeans();
        prepareFacility();
        addRequestParameter("method", "saveProContact");
        addRequestParameter("contactType", "2");
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("demographicContactId", "0");
        withStaticWriteDependencies(() -> {
            var directory = new ProfessionalContact();
            directory.setId(37);
            when(mockProfessionalContactDao.find((Object) 37)).thenReturn(directory);
            doAnswer(call -> {
                ReflectionTestUtils.setField(call.getArgument(0, DemographicContact.class), "id", 71);
                return null;
            }).when(mockDemographicContactDao).persist(any(DemographicContact.class));
            var input = new ProfessionalContact();
            input.setId(37);
            input.setSpecialty("Physiotherapy");
            var action = new ContactController();
            action.setPcontact(input);
            assertThat(action.execute()).isEqualTo("pForm");
            assertThat(mockRequest.getAttribute("demographicContactId")).isEqualTo("71");
            var link = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(link.capture());
            assertThat(link.getValue().getContactId()).isEqualTo("37");
            assertThat(link.getValue().getDemographicNo()).isEqualTo(DEMOGRAPHIC_NUMBER);
        });
    }

    @Test
    void shouldKeepProfessionalNameParts_whenCreatingAndEditingWorkPhoneTwice() {
        registerContactActionBeans();
        addRequestParameter("method", "saveProContact");
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_CONTACT));
        withStaticWriteDependencies(() -> {
            var posted = new ProfessionalContact();
            posted.setFirstName("FAKE-Given");
            posted.setLastName("FAKE-Family");
            posted.setSpecialty("Physiotherapy");
            doAnswer(call -> {
                call.getArgument(0, ProfessionalContact.class).setId(37);
                return null;
            }).when(mockProfessionalContactDao).persist(any(ProfessionalContact.class));
            var create = new ContactController();
            create.setPcontact(posted);
            doAnswer(call -> {
                call.getArgument(0, ProfessionalContact.class).setId(37);
                return null;
            }).when(mockProfessionalContactDao).persist(any(ProfessionalContact.class));
            assertThat(create.execute()).isEqualTo("pForm");
            assertThat(posted.getId()).isEqualTo(37);
            var inserted = ArgumentCaptor.forClass(ProfessionalContact.class);
            verify(mockProfessionalContactDao).persist(inserted.capture());
            var row = inserted.getValue();
            assertThat(create.getPcontact().getId()).isEqualTo(37);
            assertThat(mockRequest.getAttribute("contactId")).isEqualTo(37);
            when(mockProfessionalContactDao.find((Object) 37)).thenReturn(row);

            addRequestParameter("demographicContactId", "0");
            for (String workPhone : List.of("6045550101", "6045550102")) {
                var edit = new ContactController();
                var rebound = new ProfessionalContact();
                rebound.setId(create.getPcontact().getId());
                rebound.setFirstName(row.getFirstName());
                rebound.setLastName(row.getLastName());
                rebound.setSpecialty(row.getSpecialty());
                rebound.setWorkPhone(workPhone);
                edit.setPcontact(rebound);
                addRequestParameter("pcontact.workPhone", workPhone);
                assertThat(edit.execute()).isEqualTo("pForm");
                assertThat(row.storedWorkPhone()).isEqualTo("+1" + workPhone);
            }
            verify(mockContactDao, times(2)).mergeActive(row);
            assertThat(row.getFirstName()).isEqualTo("FAKE-Given");
            assertThat(row.getLastName()).isEqualTo("FAKE-Family");
            assertThat(row.getSpecialty()).isEqualTo("Physiotherapy");
        });
    }

    @ParameterizedTest
    @CsvSource({"contact,false", "contact,true", "pcontact,false", "pcontact,true"})
    void shouldArchiveOnlyTheChangedWorkPhone_whenResidenceIsOmittedOrResubmitted(String prefix, boolean submitHome) {
        registerContactActionBeans();
        var archive = mock(PhoneOriginalDao.class);
        replaceSpringUtilsBean(PhoneOriginalDao.class, archive);
        replaceSpringUtilsBean(PlatformTransactionManager.class, mock(PlatformTransactionManager.class));
        boolean professional = "pcontact".equals(prefix);
        Contact row = spy(professional ? new ProfessionalContact() : new Contact());
        row.setId(37);
        String legacyHome = "(604) 555-0100";
        ReflectionTestUtils.setField(row, "residencePhone", legacyHome);
        addRequestParameter("method", professional ? "saveProContact" : "saveContact");
        addRequestParameter("contactType", Integer.toString(DemographicContact.TYPE_CONTACT));
        addRequestParameter(prefix + ".id", "37");
        String typedWork = "604=555-0101";
        addRequestParameter(prefix + ".workPhone", typedWork);
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            Contact posted;
            if (professional) {
                when(mockProfessionalContactDao.find((Object) 37)).thenReturn((ProfessionalContact) row);
                var bound = new ProfessionalContact();
                action.setPcontact(bound);
                posted = bound;
            } else {
                when(mockContactDao.find(37)).thenReturn(row);
                posted = new Contact();
                action.setContact(posted);
            }
            posted.setId(37);
            posted.setWorkPhone(typedWork);
            if (submitHome) {
                addRequestParameter(prefix + ".residencePhone", row.getResidencePhone());
                posted.setResidencePhone(row.getResidencePhone());
            }
            assertThat(action.execute()).isEqualTo(professional ? "pForm" : "cForm");
            assertThat(row.storedWorkPhone()).isEqualTo("+16045550101");
            verify(archive).save(List.of(new PhoneOriginalRow(null, "form", "typo-fixed", "Contact",
                    "workPhone", "37", typedWork, "+16045550101", "A", null)), "37");
            verifyNoMoreInteractions(archive);
            assertThat(ReflectionTestUtils.getField(row, "residencePhone")).isEqualTo(legacyHome);
            verify(row, never()).setResidencePhone(any());
        });
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() {
        registerContactActionBeans();
        addRequestParameter("method", "saveContact");
        addRequestParameter("contact.id", "37");
        addRequestParameter("contact.workPhone", "legacy");
        addRequestParameter("contact.fax", "");
        var existing = org.mockito.Mockito.spy(new io.github.carlos_emr.carlos.commn.model.Contact());
        ReflectionTestUtils.setField(existing, "workPhone", "legacy");
        when(mockContactDao.find(37)).thenReturn(existing);
        withStaticWriteDependencies(() -> {
            var action = new ContactController();
            action.setContact(new io.github.carlos_emr.carlos.commn.model.Contact());
            assertThat(action.execute()).isEqualTo("cForm");
            assertThat(ReflectionTestUtils.getField(existing, "fax")).isNull();
            assertThat(existing.getWorkPhone()).isEqualTo("legacy");
            verify(existing, never()).setFax(any());
            verify(existing, never()).setWorkPhone(any());
            verify(existing, never()).setWorkPhoneExtension(any());
        });
    }

    @Mock private ContactDao mockContactDao;
    @Mock private ProfessionalContactDao mockProfessionalContactDao;
    @Mock private DemographicContactDao mockDemographicContactDao;
    @Mock private DemographicDao mockDemographicDao;
    @Mock private DemographicManager mockDemographicManager;
    @Mock private ProviderDao mockProviderDao;
    @Mock private ProfessionalSpecialistDao mockProfessionalSpecialistDao;
    @Mock private ContactSpecialtyDao mockContactSpecialtyDao;
    @Mock private CtlRelationshipsDao mockCtlRelationshipsDao;

    @Test
    @DisplayName("should reject ajax remove when patient record ACL denies write")
    void shouldRejectAjaxRemove_whenPatientRecordAclDeniesWrite() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("postMethod", "ajax");
        when(mockSecurityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq(DEMOGRAPHIC_NO)))
                .thenReturn(false);
        ContactController action = new ContactController();

        assertThatThrownBy(action::removeContact)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_demographic)");

        verify(mockSecurityInfoManager).hasPrivilege(
                any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq(DEMOGRAPHIC_NO));
        verifyNoInteractions(mockDemographicContactDao);
    }

    private void registerContactActionBeans() {
        mockRequest.setMethod("POST");
        org.mockito.Mockito.lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(
                any(LoggedInInfo.class), anyInt())).thenReturn(true);
        replaceSpringUtilsBean(PlatformTransactionManager.class, new RecordingTransactionManager());
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        replaceSpringUtilsBean(ContactDao.class, mockContactDao);
        replaceSpringUtilsBean(ProfessionalContactDao.class, mockProfessionalContactDao);
        replaceSpringUtilsBean(DemographicContactDao.class, mockDemographicContactDao);
        replaceSpringUtilsBean(DemographicDao.class, mockDemographicDao);
        replaceSpringUtilsBean(DemographicManager.class, mockDemographicManager);
        replaceSpringUtilsBean(ProviderDao.class, mockProviderDao);
        replaceSpringUtilsBean(ProfessionalSpecialistDao.class, mockProfessionalSpecialistDao);
        replaceSpringUtilsBean(ContactSpecialtyDao.class, mockContactSpecialtyDao);
        replaceSpringUtilsBean(CtlRelationshipsDao.class, mockCtlRelationshipsDao);
    }

    @Test
    void shouldIgnoreUnsavedRows_whenBothContactCategoriesAreRemoved() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("contact.delete", "0");
        addRequestParameter("procontact.delete", "0");
        withContactDao(() -> {
            new ContactController().removeContact();
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldDeletePersistedRows_whenBothContactCategoriesAreSubmitted() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("contact.delete", "41");
        addRequestParameter("procontact.delete", "42");
        DemographicContact personal = new DemographicContact();
        DemographicContact professional = new DemographicContact();
        personal.setDemographicNo(DEMOGRAPHIC_NUMBER);
        professional.setDemographicNo(DEMOGRAPHIC_NUMBER);
        when(mockDemographicContactDao.findForUpdate(41)).thenReturn(personal);
        when(mockDemographicContactDao.findForUpdate(42)).thenReturn(professional);
        withContactDao(() -> {
            new ContactController().removeContact();
            assertThat(personal.isDeleted()).isTrue();
            assertThat(professional.isDeleted()).isTrue();
            verify(mockDemographicContactDao).findForUpdate(41);
            verify(mockDemographicContactDao).findForUpdate(42);
            verify(mockDemographicContactDao).merge(same(personal));
            verify(mockDemographicContactDao).merge(same(professional));
            verifyNoMoreInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldPreserveAjaxResponse_whenRemovingAnUnsavedRow() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("postMethod", "ajax");
        addRequestParameter("contactId", "0");
        withContactDao(() -> {
            assertThat(new ContactController().removeContact()).isEqualTo("ajax");
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldNormalizeMixedCaseAjaxResult_whenRemovingContact() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("postMethod", "AJAX");
        addRequestParameter("contactId", "0");
        withContactDao(() -> {
            assertThat(new ContactController().removeContact()).isEqualTo("ajax");
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldRejectUnsupportedMethods_whenRemovingOrSavingContacts(String method) {
        registerContactActionBeans();
        mockRequest.setMethod(method);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThat(action.removeContact()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(405);
            assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
            mockResponse.setStatus(200);
            assertThat(action.saveManage()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(405);
            verifyNoInteractions(mockDemographicContactDao, mockSecurityInfoManager);
        });
    }

    /**
     * The directory writes the action dispatches are POST-only too. The
     * installed get-reject-contact-directory check showed a GET replay of
     * {@code method=saveContact} renaming a directory contact (issue #3682).
     * Dispatch goes through {@code execute()}, the route a replayed URL
     * actually takes.
     */
    @ParameterizedTest(name = "{1} {0}")
    @CsvSource({
            "saveContact, GET", "saveContact, HEAD",
            "saveProContact, GET", "saveProContact, HEAD"
    })
    void shouldRejectGetAndHead_beforeAnyDirectoryWrite(String method, String httpMethod) {
        registerContactActionBeans();
        mockRequest.setMethod(httpMethod);
        addRequestParameter("method", method);
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("contactId", "7");
        addRequestParameter("contact.id", "7");
        addRequestParameter("contact.lastName", "Renamed");
        withStaticWriteDependencies(() -> {
            assertThat(new ContactController().execute()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(405);
            assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(mockContactDao, mockProfessionalContactDao, mockProfessionalSpecialistDao,
                    mockDemographicContactDao, mockDemographicManager, mockSecurityInfoManager);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveContact", "saveProContact"})
    void shouldReachPrivilegeCheck_whenDirectoryContactSaveIsPosted(String method) {
        registerContactActionBeans();
        addRequestParameter("method", method);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), any()))
                .thenReturn(false);
        withStaticWriteDependencies(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
            assertThat(mockResponse.getStatus()).isEqualTo(200);
            verifyNoInteractions(mockContactDao, mockProfessionalContactDao, mockProfessionalSpecialistDao,
                    mockDemographicContactDao);
        });
    }

    /**
     * The flag and pharmacy targets had no UI caller and were removed (issues
     * #3509 and #4402). A request that still names one, posted by a script or
     * replayed as a link, must reach only the read-only manage view: one
     * patient read check, no write check, and no DAO or manager write.
     */
    @ParameterizedTest(name = "{1} {0}")
    @CsvSource({
            "setEmergencyContact, POST", "setEmergencyContact, GET",
            "setDNC, POST", "setDNC, GET",
            "setMRP, POST", "setMRP, GET",
            "addPharmacy, POST", "addPharmacy, GET",
            "removePharmacy, POST", "removePharmacy, GET",
            "addPharmacyInfo, POST", "addPharmacyInfo, GET",
            "editPharmacyInfo, POST", "editPharmacyInfo, GET",
            "savePharmacyInfo, POST", "savePharmacyInfo, GET"
    })
    void shouldRenderReadOnlyManageView_whenRemovedTargetIsRequested(String method, String httpMethod) {
        registerContactActionBeans();
        mockRequest.setMethod(httpMethod);
        addRequestParameter("method", method);
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        // The parameters the removed targets read, so a restored branch would act on them.
        addRequestParameter("contactId", "7");
        addRequestParameter("contactGroup", "pharmacy");
        addRequestParameter("dnc", "true");
        addRequestParameter("setting", "true");
        addRequestParameter("preferredOrder", "1");
        addRequestParameter("pharmacyInfo.name", "Replayed Pharmacy");
        withStaticWriteDependencies(() -> {
            assertThat(new ContactController().execute()).isEqualTo("manage");
            assertThat(mockResponse.getStatus()).isEqualTo(200);
            verify(mockSecurityInfoManager).hasPrivilege(
                    any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq(DEMOGRAPHIC_NO));
            verify(mockSecurityInfoManager, never()).hasPrivilege(
                    any(LoggedInInfo.class), anyString(), eq("w"), any());
            verify(mockDemographicContactDao, never()).merge(any());
            verify(mockDemographicContactDao, never()).persist(any());
            verifyNoInteractions(mockContactDao, mockProfessionalContactDao, mockProfessionalSpecialistDao,
                    mockDemographicManager);
        });
    }

    /**
     * A request fills only the two contact forms. The removed {@code savePharmacyInfo} was the only
     * reader of the {@code pharmacyInfo.*} binding, so that entity binding stays gone.
     */
    @Test
    void shouldBindOnlyContactForms_forRequestParameters() {
        registerContactActionBeans();
        ContactController action = new ContactController();
        addRequestParameter("contact.lastName", "FAKE-Relative");
        addRequestParameter("pcontact.lastName", "FAKE-Specialist");
        addRequestParameter("pharmacyInfo.name", "Replayed Pharmacy");
        addRequestParameter("demographicContactDao", "replaced");

        assertThat(FormBinder.bind(action, mockRequest, Locale.CANADA)).isEmpty();

        assertThat(action.getContact().getLastName()).isEqualTo("FAKE-Relative");
        assertThat(action.getPcontact().getLastName()).isEqualTo("FAKE-Specialist");
        assertThat(FormShape.of(ContactController.class).names().keySet()).isNotEmpty()
                .allMatch(name -> name.matches("p?contact\\.\\w+"));
    }

    /**
     * Sets the parameters each directory view, form and search target reads, so a target that
     * reached its lookup would act on them.
     */
    private void directoryTarget(String method) {
        registerContactActionBeans();
        mockRequest.setMethod("GET");
        addRequestParameter("method", method);
        addRequestParameter("contact.id", "37");
        addRequestParameter("pcontact.id", "38");
        addRequestParameter("searchMode", "search_name");
        addRequestParameter("orderBy", "c.lastName");
        addRequestParameter("term", "FAKE");
    }

    /** Runs a directory scenario with every static directory DAO pointed at this test's mocks. */
    private void withDirectoryDependencies(Runnable scenario) {
        ContactSpecialtyDao previous = ContactController.contactSpecialtyDao;
        ContactController.contactSpecialtyDao = mockContactSpecialtyDao;
        try {
            withStaticWriteDependencies(scenario);
        } finally {
            ContactController.contactSpecialtyDao = previous;
        }
    }

    private void verifyNoDirectoryRead() {
        verifyNoInteractions(mockContactDao, mockProfessionalContactDao, mockProfessionalSpecialistDao,
                mockContactSpecialtyDao, mockCtlRelationshipsDao, mockDemographicContactDao, mockDemographicManager);
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
    }

    /**
     * The directory views, forms and search answer only a signed-in caller: the views and search
     * need patient-directory read, the add/edit forms the write their save requires. An anonymous
     * request is refused before any directory row is read, even though a signed-in caller would be
     * granted (the default fixture grants every right to a non-null session).
     */
    @ParameterizedTest(name = "{0} without a session")
    @ValueSource(strings = {"viewContact", "searchAllContacts", "addContact", "addProContact", "editContact",
            "editProContact"})
    void shouldRefuseDirectoryTarget_whenThereIsNoSession(String method) {
        directoryTarget(method);
        mockSession.removeAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY");
        withDirectoryDependencies(() -> {
            assertThatThrownBy(() -> new ContactController().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
            // A null identity never reaches the rights manager, which would log it as an unexpected error.
            verifyNoInteractions(mockSecurityInfoManager);
            verifyNoDirectoryRead();
        });
    }

    @ParameterizedTest(name = "{0} without _demographic {1}")
    @CsvSource({"viewContact, r", "searchAllContacts, r", "addContact, w", "addProContact, w",
            "editContact, w", "editProContact, w"})
    void shouldRefuseDirectoryTarget_whenTheRightIsDenied(String method, String right) {
        directoryTarget(method);
        denyPrivilege("_demographic", right);
        withDirectoryDependencies(() -> {
            assertThatThrownBy(() -> new ContactController().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq(right), isNull());
            verifyNoDirectoryRead();
        });
    }

    @ParameterizedTest(name = "{0} with _demographic {1}")
    @CsvSource({"viewContact, r, view", "addContact, w, cForm", "addProContact, w, pForm",
            "editContact, w, cForm", "editProContact, w, pForm"})
    void shouldRenderDirectoryTarget_whenTheRightIsGranted(String method, String right, String result) {
        directoryTarget(method);
        io.github.carlos_emr.carlos.commn.model.Contact contact = new io.github.carlos_emr.carlos.commn.model.Contact();
        contact.setLastName("FAKE-Directory");
        when(mockContactDao.find(37)).thenReturn(contact);
        io.github.carlos_emr.carlos.commn.model.ProfessionalContact professional =
                new io.github.carlos_emr.carlos.commn.model.ProfessionalContact();
        when(mockProfessionalContactDao.find(38)).thenReturn(professional);
        withDirectoryDependencies(() -> {
            assertThat(new ContactController().execute()).isEqualTo(result);
            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq(right), isNull());
            if (method.equals("viewContact") || method.equals("editContact")) {
                assertThat(mockRequest.getAttribute("contact")).isSameAs(contact);
            } else if (method.equals("editProContact")) {
                assertThat(mockRequest.getAttribute("pcontact")).isSameAs(professional);
            }
        });
    }

    /** A personal contact row of patient {@value #DEMOGRAPHIC_NO}, as the contact table holds it. */
    private DemographicContact personalContactRow() {
        DemographicContact association = new DemographicContact();
        ReflectionTestUtils.setField(association, "id", 71); // the entity has no id setter
        association.setDemographicNo(DEMOGRAPHIC_NUMBER);
        association.setCategory(DemographicContact.CATEGORY_PERSONAL);
        return association;
    }

    /**
     * The edit form of a patient's personal contact shows that patient's contact row and leads only to
     * {@code saveContact}, which needs write on the patient. The general directory write is not enough: a
     * patient-specific refusal must stop the form before the row's details are read.
     */
    @Test
    void shouldRefuseContactEdit_whenPatientWriteIsDenied() {
        directoryTarget("editContact");
        addRequestParameter("demographicContactId", "71");
        when(mockDemographicContactDao.find(71)).thenReturn(personalContactRow());
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"),
                eq(DEMOGRAPHIC_NO))).thenReturn(false);
        withDirectoryDependencies(() -> {
            assertThatThrownBy(() -> new ContactController().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"),
                    eq(DEMOGRAPHIC_NO));
            verifyNoInteractions(mockDemographicManager);
            assertThat(mockRequest.getAttribute("contact")).isNull();
        });
    }

    /** A row that does not exist is refused exactly like a row on a patient the caller may not change. */
    @Test
    void shouldRefuseContactEdit_whenContactRowDoesNotExist() {
        directoryTarget("editContact");
        addRequestParameter("demographicContactId", "71");
        withDirectoryDependencies(() -> {
            assertThatThrownBy(() -> new ContactController().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
            verifyNoInteractions(mockDemographicManager);
            assertThat(mockRequest.getAttribute("contact")).isNull();
        });
    }

    @Test
    void shouldRefuseContactEdit_whenTheStoredOwnerIsInvalid() {
        directoryTarget("editContact");
        addRequestParameter("demographicContactId", "71");
        var invalid = new DemographicContact();
        when(mockDemographicContactDao.find(71)).thenReturn(invalid);

        withDirectoryDependencies(() -> {
            assertThatThrownBy(() -> new ContactController().execute()).isInstanceOf(SecurityException.class);
            verifyNoInteractions(mockDemographicManager);
        });
    }

    @Test
    void shouldRefuseContactEdit_whenTheLinkedChartIsLocked() {
        directoryTarget("editContact");
        addRequestParameter("demographicContactId", "71");
        var association = personalContactRow();
        association.setType(DemographicContact.TYPE_DEMOGRAPHIC);
        association.setContactId("67890");
        when(mockDemographicContactDao.find(71)).thenReturn(association);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(67890))).thenReturn(false);

        withDirectoryDependencies(() -> {
            assertThatThrownBy(() -> new ContactController().execute()).isInstanceOf(SecurityException.class);
            verifyNoInteractions(mockDemographicManager);
        });
    }

    /** A contact id that is not a number is refused like a missing row, not answered with a server error. */
    @ParameterizedTest
    @ValueSource(strings = {"abc", "71x", "2147483648"})
    void shouldRefuseContactEdit_whenContactIdIsNotANumber(String contactId) {
        directoryTarget("editContact");
        addRequestParameter("demographicContactId", contactId);
        withDirectoryDependencies(() -> {
            assertThatThrownBy(() -> new ContactController().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
            verifyNoInteractions(mockDemographicContactDao, mockDemographicManager);
            assertThat(mockRequest.getAttribute("contact")).isNull();
        });
    }

    @Test
    void shouldRenderContactEdit_whenPatientWriteIsGranted() {
        directoryTarget("editContact");
        addRequestParameter("demographicContactId", "71");
        when(mockDemographicContactDao.find(71)).thenReturn(personalContactRow());
        io.github.carlos_emr.carlos.commn.model.Contact details = new io.github.carlos_emr.carlos.commn.model.Contact();
        details.setLastName("FAKE-Contact");
        DemographicContact detailed = personalContactRow();
        detailed.setRole("Mother");
        detailed.setDetails(details);
        when(mockDemographicManager.getPersonalEmergencyContactById(any(LoggedInInfo.class), eq(71))).thenReturn(detailed);
        withDirectoryDependencies(() -> {
            assertThat(new ContactController().execute()).isEqualTo("cForm");
            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"),
                    eq(DEMOGRAPHIC_NO));
            assertThat(mockRequest.getAttribute("contact")).isSameAs(details);
            assertThat(mockRequest.getAttribute("ecRelationship")).isEqualTo("Mother");
            assertThat(mockRequest.getAttribute("demographicContactId")).isEqualTo(71);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"workPhone", "residencePhone", "cellPhone", "fax"})
    void shouldSearchBothDirectoriesByNumber_whenAPhoneFieldIsSelected(String mode) {
        registerContactActionBeans();
        withStaticWriteDependencies(() -> {
            String number = "604-555-0100";
            var saved = new ProfessionalContact();
            saved.setId(37);
            saved.setLastName("FAKE-Directory");
            when(mockProfessionalContactDao.search(mode, "c.lastName", number)).thenReturn(List.of(saved));
            assertThat(ContactController.searchAllContacts(mode, "c.lastName", number)).containsExactly(saved);
            verify(mockProfessionalSpecialistDao).findByContactNumber(mode, number);
            verify(mockProfessionalSpecialistDao, never()).search(any());
        });
    }

    @Test
    void shouldReturnDirectorySearchJson_whenDirectoryReadIsGranted() throws Exception {
        directoryTarget("searchAllContacts");
        io.github.carlos_emr.carlos.commn.model.ProfessionalContact professional =
                new io.github.carlos_emr.carlos.commn.model.ProfessionalContact();
        professional.setLastName("FAKE-Specialist");
        when(mockProfessionalContactDao.search("search_name", "c.lastName", "FAKE")).thenReturn(java.util.List.of(professional));
        withDirectoryDependencies(() -> {
            assertThat(new ContactController().execute()).isNull();
            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull());
            assertThat(mockResponse.getContentType()).startsWith("application/json");
            try {
                assertThat(mockResponse.getContentAsString()).contains("FAKE-Specialist");
            } catch (java.io.UnsupportedEncodingException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private void withStaticWriteDependencies(Runnable scenario) {
        // The legacy action caches these beans in static fields on first load, so
        // point them at this test's mocks for the scenario and put them back after.
        String[] fields = {"contactDao", "proContactDao", "professionalSpecialistDao", "demographicManager", "contactSpecialtyDao"};
        Object[] mocks = {mockContactDao, mockProfessionalContactDao, mockProfessionalSpecialistDao,
                mockDemographicManager, mockContactSpecialtyDao};
        Object[] previous = new Object[fields.length];
        for (int i = 0; i < fields.length; i++) {
            previous[i] = ReflectionTestUtils.getField(ContactController.class, fields[i]);
            ReflectionTestUtils.setField(ContactController.class, fields[i], mocks[i]);
        }
        try {
            withContactDao(scenario);
        } finally {
            for (int i = 0; i < fields.length; i++) {
                ReflectionTestUtils.setField(ContactController.class, fields[i], previous[i]);
            }
        }
    }

    @Test
    void shouldRejectRemoval_whenPatientContextIsMissing() {
        registerContactActionBeans();
        addRequestParameter("contactId", "41");
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::removeContact).isInstanceOf(SecurityException.class);
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldRejectRemoval_whenTheSessionHasEnded() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        mockSession.removeAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY");

        withContactDao(() -> {
            assertThatThrownBy(() -> new ContactController().removeContact()).isInstanceOf(SecurityException.class);
            verifyNoInteractions(mockSecurityInfoManager, mockDemographicContactDao);
        });
    }

    @Test
    void shouldArchiveTheOwnedAssociation_whenTheAuthorizedChartNumberHasLeadingZeros() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", "0" + DEMOGRAPHIC_NO);
        addRequestParameter("contactId", "41");
        var association = existingAssociation(DemographicContact.TYPE_CONTACT);

        withContactDao(() -> {
            new ContactController().removeContact();
            verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(DEMOGRAPHIC_NUMBER));
            assertThat(association.isDeleted()).isTrue();
        });
    }

    @Test
    void shouldRejectRemoval_whenAssociationBelongsToAnotherPatient() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("contactId", "41");
        DemographicContact otherPatient = new DemographicContact();
        otherPatient.setDemographicNo(67890);
        when(mockDemographicContactDao.findForUpdate(41)).thenReturn(otherPatient);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::removeContact).isInstanceOf(SecurityException.class);
            assertThat(otherPatient.isDeleted()).isFalse();
            verify(mockDemographicContactDao).findForUpdate(41);
            verifyNoMoreInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldRejectRemoval_whenAssociationDoesNotExist() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("contactId", "41");
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::removeContact).isInstanceOf(SecurityException.class);
            verify(mockDemographicContactDao).findForUpdate(41);
            verifyNoMoreInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldLeaveAllRowsUnchanged_whenSelectionContainsAnotherPatientsAssociation() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        // Professional IDs are read first; validate the entire batch before any merge.
        addRequestParameter("procontact.delete", "41");
        addRequestParameter("contact.delete", "42");
        DemographicContact ownPatient = new DemographicContact();
        ownPatient.setDemographicNo(DEMOGRAPHIC_NUMBER);
        DemographicContact otherPatient = new DemographicContact();
        otherPatient.setDemographicNo(67890);
        when(mockDemographicContactDao.findForUpdate(41)).thenReturn(ownPatient);
        when(mockDemographicContactDao.findForUpdate(42)).thenReturn(otherPatient);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::removeContact).isInstanceOf(SecurityException.class);
            assertThat(ownPatient.isDeleted()).isFalse();
            assertThat(otherPatient.isDeleted()).isFalse();
            verify(mockDemographicContactDao).findForUpdate(41);
            verify(mockDemographicContactDao).findForUpdate(42);
            verifyNoMoreInteractions(mockDemographicContactDao);
        });
    }

    private void prepareSave(String personalCount, String professionalCount) {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        addRequestParameter("contact_num", personalCount);
        addRequestParameter("procontact_num", professionalCount);
    }

    private void prepareFacility() {
        // Facility was retired; ClinicFacilityFallback supplies the default facility id.
    }

    private void addSaveRow(String prefix, String id, String contactId, String type) {
        addRequestParameter(prefix + ".id", id);
        addRequestParameter(prefix + ".contactId", contactId);
        addRequestParameter(prefix + ".type", type);
        addRequestParameter(prefix + ".role", "Parent");
    }

    @Test
    void shouldReuseCommittedProfessionalLink_whenAjaxResponseWasLost() {
        prepareSave("0", "1");
        addRequestParameter("postMethod", "ajax");
        addSaveRow("procontact_1", "0", "67890", "3");
        var link = new DemographicContact();
        link.setType(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        link.setContactId("67890");
        link.setRole("Parent");
        link.setConsentToContact(false);
        when(mockDemographicContactDao.findByDemographicNoAndCategory(DEMOGRAPHIC_NUMBER,
                DemographicContact.CATEGORY_PROFESSIONAL)).thenReturn(java.util.List.of(link));
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("ajax");
            verify(mockDemographicDao).findForUpdate(DEMOGRAPHIC_NUMBER);
            verify(mockDemographicContactDao, never()).persist(any());
            verify(mockDemographicContactDao, never()).merge(any());
            assertThat(link.getConsentToContact()).isFalse();
        });
    }

    @Test
    void shouldAddSecondRole_whenSameProfessionalHasDifferentRole() {
        prepareSave("0", "1");
        prepareFacility();
        addRequestParameter("postMethod", "ajax");
        addSaveRow("procontact_1", "0", "67890", "3");
        addRequestParameter("procontact_1.role", "15");
        var existing = new DemographicContact();
        existing.setType(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        existing.setContactId("67890");
        existing.setRole("14");
        existing.setActive(true);
        when(mockDemographicContactDao.findByDemographicNoAndCategory(DEMOGRAPHIC_NUMBER,
                DemographicContact.CATEGORY_PROFESSIONAL)).thenReturn(java.util.List.of(existing));
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("ajax");
            verify(mockDemographicDao).findForUpdate(DEMOGRAPHIC_NUMBER);
            var persisted = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(persisted.capture());
            assertThat(persisted.getValue().getContactId()).isEqualTo("67890");
            assertThat(persisted.getValue().getRole()).isEqualTo("15");
            assertThat(persisted.getValue().isActive()).isTrue();
        });
    }

    @Test
    void shouldNotSkipSoftDeletedContact_whenResubmittingMatchingFields() {
        prepareSave("0", "1");
        prepareFacility();
        addRequestParameter("postMethod", "ajax");
        addSaveRow("procontact_1", "71", "67890", "3");
        var existing = new DemographicContact();
        ReflectionTestUtils.setField(existing, "id", 71);
        existing.setDemographicNo(DEMOGRAPHIC_NUMBER);
        existing.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        existing.setType(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        existing.setContactId("67890");
        existing.setRole("Parent");
        existing.setActive(true);
        existing.setConsentToContact(true);
        existing.setDeleted(true);
        when(mockDemographicContactDao.findForUpdate(71)).thenReturn(existing);
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("ajax");
            verify(mockDemographicContactDao).updateTeamRole(71, DEMOGRAPHIC_NUMBER, "67890",
                    DemographicContact.TYPE_PROFESSIONALSPECIALIST, "Parent");
        });
    }

    @Test
    void shouldAddActiveLink_whenExistingTeamLinkIsInactive() {
        prepareSave("0", "1");
        prepareFacility();
        addRequestParameter("postMethod", "ajax");
        addSaveRow("procontact_1", "0", "67890", "3");
        addRequestParameter("procontact_1.role", "14");
        var inactive = new DemographicContact();
        inactive.setType(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        inactive.setContactId("67890");
        inactive.setRole("14");
        inactive.setActive(false);
        when(mockDemographicContactDao.findByDemographicNoAndCategory(DEMOGRAPHIC_NUMBER,
                DemographicContact.CATEGORY_PROFESSIONAL)).thenReturn(java.util.List.of(inactive));
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("ajax");
            verify(mockDemographicDao).findForUpdate(DEMOGRAPHIC_NUMBER);
            var persisted = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(persisted.capture());
            assertThat(persisted.getValue().getContactId()).isEqualTo("67890");
            assertThat(persisted.getValue().getRole()).isEqualTo("14");
            assertThat(persisted.getValue().isActive()).isTrue();
            assertThat(inactive.isActive()).isFalse();
        });
    }

    @Test
    void shouldReuseCommittedProfessionalLink_whenAjaxRetryMatchesCanonicalIdAndRole() {
        prepareSave("0", "1");
        addRequestParameter("postMethod", "AJAX");
        addSaveRow("procontact_1", "0", "67890", "3");
        addRequestParameter("procontact_1.role", "CARDIOLOGY");
        var existing = new DemographicContact();
        existing.setType(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        existing.setContactId("067890");
        existing.setRole(" cardiology ");
        existing.setActive(true);
        when(mockDemographicContactDao.findByDemographicNoAndCategory(DEMOGRAPHIC_NUMBER,
                DemographicContact.CATEGORY_PROFESSIONAL)).thenReturn(java.util.List.of(existing));
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("ajax");
            verify(mockDemographicDao).findForUpdate(DEMOGRAPHIC_NUMBER);
            verify(mockDemographicContactDao, never()).persist(any());
            verify(mockDemographicContactDao, never()).merge(any());
        });
    }

    @Test
    void shouldPreserveUneditedTeamFields_whenPostMethodIsUppercaseAjax() {
        prepareSave("0", "1");
        addRequestParameter("postMethod", "AJAX");
        addSaveRow("procontact_1", "41", "67890", "3");
        addRequestParameter("procontact_1.role", "15");
        var member = existingAssociation(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        member.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        member.setSdm("true");
        member.setEc("true");
        member.setNote("Keep this note");
        member.setConsentToContact(false);
        member.setActive(true);
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("ajax");
            verify(mockDemographicContactDao).updateTeamRole(41, DEMOGRAPHIC_NUMBER, "67890",
                    DemographicContact.TYPE_PROFESSIONALSPECIALIST, "15");
            verify(mockDemographicContactDao, never()).merge(any());
            assertThat(member.getSdm()).isEqualTo("true");
            assertThat(member.getEc()).isEqualTo("true");
            assertThat(member.getNote()).isEqualTo("Keep this note");
            assertThat(member.getConsentToContact()).isFalse();
        });
    }

    @ParameterizedTest
    @CsvSource({"2,067890,200", "3,067890,200", "3,067891,409", "0,067890,409", "0,67890,200"})
    void shouldOnlyReconcilePaddedDirectoryIds_whenRefreshingTeam(int type, String storedId, int status) {
        prepareSave("0", "1");
        addRequestParameter("postMethod", "ajax");
        addSaveRow("procontact_1", "41", "67890", Integer.toString(type));
        var member = existingAssociation(type);
        member.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        member.setContactId(storedId);
        withContactDao(() -> {
            String result = new ContactController().saveManage();
            assertThat(mockResponse.getStatus()).isEqualTo(status);
            if (status == 200) {
                assertThat(result).isEqualTo("ajax");
                assertThat(member.getContactId()).isEqualTo("67890");
                verify(mockDemographicContactDao).updateTeamRole(41, DEMOGRAPHIC_NUMBER, storedId, type, "Parent");
            } else {
                assertThat(result).isEqualTo(ContactController.NONE);
                assertThat(member.getContactId()).isEqualTo(storedId);
                verify(mockDemographicContactDao, never()).updateTeamRole(anyInt(), anyInt(), any(), anyInt(), any());
            }
            verify(mockDemographicContactDao, never()).merge(any());
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSaveOnlyTheRole_whenTeamEditorPostsOldDefaults(boolean removed) {
        prepareSave("0", "1");
        addRequestParameter("postMethod", "ajax");
        addSaveRow("procontact_1", "41", "67890", "2");
        addRequestParameter("procontact_1.consentToContact", "1");
        addRequestParameter("procontact_1.active", "1");
        var member = existingAssociation(DemographicContact.TYPE_CONTACT);
        member.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        member.setConsentToContact(false);
        member.setActive(false);
        if (removed) {
            org.mockito.Mockito.doThrow(new org.springframework.dao.OptimisticLockingFailureException("changed"))
                    .when(mockDemographicContactDao).updateTeamRole(41, DEMOGRAPHIC_NUMBER, "67890", 2, "Parent");
        }
        withContactDao(() -> {
            String result = new ContactController().saveManage();
            assertThat(result).isEqualTo(removed ? ContactController.NONE : "ajax");
            assertThat(mockResponse.getStatus()).isEqualTo(removed ? 409 : 200);
            verify(mockDemographicContactDao).updateTeamRole(41, DEMOGRAPHIC_NUMBER, "67890", 2, "Parent");
            verify(mockDemographicContactDao, never()).merge(any());
            assertThat(member.getConsentToContact()).isFalse();
            assertThat(member.isActive()).isFalse();
        });
    }

    @Test
    void shouldSkipIncompleteEditorRows_whenTheyHaveNoSelectedContact() {
        prepareSave("3", "0");
        addSaveRow("contact_2", "0", "0", "2");
        addSaveRow("contact_3", "0", "", "2");

        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldRefuseBulkSave_whenTheOwningChartIsLocked() {
        prepareSave("0", "0");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(DEMOGRAPHIC_NUMBER)))
                .thenReturn(false);

        withContactDao(() -> {
            assertThatThrownBy(() -> new ContactController().saveManage())
                    .isInstanceOf(SecurityException.class).hasMessage("Patient record access denied");
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldRejectBulkSave_whenAnAssociationIdIsNegative() {
        prepareSave("1", "0");
        addSaveRow("contact_1", "-1", "45", "2");

        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldSaveANewDirectoryContact_whenNoRoleWasSelected() {
        prepareSave("1", "0");
        prepareFacility();
        addSaveRow("contact_1", "0", "45", "2");
        mockRequest.removeParameter("contact_1.role");

        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            var saved = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(saved.capture());
            assertThat(saved.getValue().getRole()).isNull();
        });
    }

    @Test
    void shouldEditALegacyProfessionalPatientAssociation_withoutCreatingAPersonalReciprocal() {
        prepareSave("0", "1");
        prepareFacility();
        var association = existingAssociation(DemographicContact.TYPE_DEMOGRAPHIC);
        association.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        addSaveRow("procontact_1", "41", "67890", "1");

        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            verify(mockSecurityInfoManager, atLeastOnce()).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("67890"));
            assertThat(association.getRole()).isEqualTo("Parent");
            verify(mockDemographicContactDao).merge(association);
            verify(mockDemographicContactDao, never()).persist(any());
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"accessible", "restricted", "missing"})
    void shouldDisplayLinkedNames_onlyWhenTheRelatedChartCanBeRead(String state) {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        var association = personalContactRow();
        association.setType(DemographicContact.TYPE_DEMOGRAPHIC);
        association.setContactId("67890");
        when(mockDemographicContactDao.findByDemographicNoAndCategory(DEMOGRAPHIC_NUMBER, DemographicContact.CATEGORY_PERSONAL))
                .thenReturn(List.of(association));
        if ("restricted".equals(state)) {
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(67890))).thenReturn(false);
        } else if ("accessible".equals(state)) {
            var related = new Demographic();
            related.setFirstName("Available");
            related.setLastName("Contact");
            when(mockDemographicDao.getClientByDemographicNo(67890)).thenReturn(related);
        }

        withContactDao(() -> {
            assertThat(new ContactController().manage()).isEqualTo("manage");
            if ("accessible".equals(state)) assertThat(association.getContactName()).contains("Available");
            else assertThat(association.getContactName()).isEmpty();
            if ("restricted".equals(state)) verifyNoInteractions(mockDemographicDao);
        });
    }

    @Test
    void shouldSaveOtherChanges_whenAnUnchangedLinkedChartIsLocked() {
        prepareSave("2", "0");
        prepareFacility();
        addSaveRow("contact_1", "41", "67890", "1");
        mockRequest.removeParameter("contact_1.role");
        addRequestParameter("contact_1.note", "Leave unchanged\r\nSecond line");
        addRequestParameter("contact_1.sdm", "on");
        addRequestParameter("contact_1.ec", "on");
        addRequestParameter("contact_1.consentToContact", "1");
        addSaveRow("contact_2", "0", "45", "2");
        addRequestParameter("contact_2.ec", "on");
        addRequestParameter("contact.delete", "42");
        var retained = existingAssociation(DemographicContact.TYPE_DEMOGRAPHIC);
        retained.setRole("Historical role");
        retained.setNote("Leave unchanged\nSecond line");
        retained.setSdm("true");
        retained.setEc("true");
        var archived = personalContactRow();
        ReflectionTestUtils.setField(archived, "id", 42);
        when(mockDemographicContactDao.findForUpdate(42)).thenReturn(archived);
        org.mockito.Mockito.lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(67890)))
                .thenReturn(false);

        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            assertThat(retained.getRole()).isEqualTo("Historical role");
            assertThat(retained.getNote()).isEqualTo("Leave unchanged\nSecond line");
            verify(mockDemographicContactDao, never()).merge(retained);
            verify(mockSecurityInfoManager, never()).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(67890));
            verify(mockDemographicContactDao).merge(archived);
            assertThat(archived.isDeleted()).isTrue();
            var saved = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(saved.capture());
            assertThat(saved.getValue().getEc()).isEqualTo("true");
        });
    }

    @ParameterizedTest
    @CsvSource({"sdm, on", "ec, on", "note, changed", "role, Partner", "active, 0", "consentToContact, 0", "contactId, 67891"})
    void shouldRefuseLinkedChartChanges_whenTheOriginalChartIsLocked(String field, String value) {
        prepareSave("1", "0");
        addSaveRow("contact_1", "41", "67890", "1");
        var association = existingAssociation(DemographicContact.TYPE_DEMOGRAPHIC);
        association.setRole("Parent");
        association.setConsentToContact((Boolean) null);
        mockRequest.setParameter("contact_1." + field, value);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(67890))).thenReturn(false);

        withContactDao(() -> {
            assertThatThrownBy(() -> new ContactController().saveManage()).isInstanceOf(SecurityException.class);
            verify(mockDemographicContactDao, never()).merge(any());
            verify(mockDemographicContactDao, never()).persist(any());
        });
    }

    @Test
    void shouldRefuseManagedContactSaveBeforeWriting_whenThereIsNoSession() {
        prepareSave("1", "0");
        addSaveRow("contact_1", "0", "45", "2");
        mockSession.removeAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY");

        withContactDao(() -> {
            assertThatThrownBy(() -> new ContactController().saveManage())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
            verifyNoInteractions(mockSecurityInfoManager, mockContactDao, mockDemographicContactDao);
        });
    }

    @Test
    void shouldPersistProfessionalFlags_whenPersonalFieldsHaveOppositeValues() {
        prepareSave("0", "1");
        prepareFacility();
        addSaveRow("procontact_1", "0", "999998", "3");
        addRequestParameter("contact_1.consentToContact", "1");
        addRequestParameter("contact_1.active", "1");
        addRequestParameter("procontact_1.consentToContact", "0");
        addRequestParameter("procontact_1.active", "0");
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            ArgumentCaptor<DemographicContact> saved = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(saved.capture());
            assertThat(saved.getValue().isConsentToContact()).isFalse();
            assertThat(saved.getValue().isActive()).isFalse();
            assertThat(saved.getValue().getCategory()).isEqualTo(DemographicContact.CATEGORY_PROFESSIONAL);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"contact_1", "procontact_1"})
    void shouldRejectForeignSaveBeforeAnyWrite_whenEitherCategoryContainsAnotherPatientsAssociation(String prefix) {
        prepareSave("1", "1");
        addSaveRow("contact_1", "0", "45", "2");
        addSaveRow(prefix, "41", "46", "2");
        DemographicContact foreign = new DemographicContact();
        foreign.setDemographicNo(67890);
        when(mockDemographicContactDao.findForUpdate(41)).thenReturn(foreign);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::saveManage).isInstanceOf(SecurityException.class);
            assertThat(foreign.getDemographicNo()).isEqualTo(67890);
            verify(mockDemographicContactDao).findForUpdate(41);
            verifyNoMoreInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldRejectMissingAssociation_whenSavingAnExistingRow() {
        prepareSave("1", "0");
        addSaveRow("contact_1", "41", "45", "2");
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::saveManage).isInstanceOf(SecurityException.class);
            verify(mockDemographicContactDao).findForUpdate(41);
            verifyNoMoreInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldRejectWholeSave_whenRemovalContainsAnotherPatientsAssociation() {
        prepareSave("1", "0");
        addSaveRow("contact_1", "0", "45", "2");
        addRequestParameter("procontact.delete", "41");
        DemographicContact foreign = new DemographicContact();
        foreign.setDemographicNo(67890);
        when(mockDemographicContactDao.findForUpdate(41)).thenReturn(foreign);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::saveManage).isInstanceOf(SecurityException.class);
            assertThat(foreign.isDeleted()).isFalse();
            verify(mockDemographicContactDao).findForUpdate(41);
            verifyNoMoreInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldRejectWholeSave_whenReciprocalPatientWriteIsDenied() {
        prepareSave("2", "0");
        addSaveRow("contact_1", "0", "45", "2");
        addSaveRow("contact_2", "0", "67890", "1");
        prepareReverseRole();
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("67890")))
                .thenReturn(false);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::saveManage).isInstanceOf(SecurityException.class);
            verify(mockDemographicContactDao, never()).persist(any(DemographicContact.class));
            verify(mockDemographicContactDao, never()).merge(any(DemographicContact.class));
        });
    }

    @Test
    void shouldRefusePatientContact_whenRelatedChartIsLockedEvenWithoutAReciprocalRole() {
        prepareSave("1", "0");
        addSaveRow("contact_1", "0", "67890", "1");
        addRequestParameter("contact_1.sdm", "yes");
        addRequestParameter("contact_1.ec", "yes");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(67890)))
                .thenReturn(false);
        withContactDao(() -> {
            assertThatThrownBy(() -> new ContactController().saveManage()).isInstanceOf(SecurityException.class);
            verify(mockDemographicContactDao, never()).persist(any());
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldArchiveOnlyTheOwnedAssociation_whenTheLinkedChartCannotBeRead(boolean managed) {
        if (managed) {
            prepareSave("0", "0");
            addRequestParameter("contact.delete", "41");
        } else {
            registerContactActionBeans();
            addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
            addRequestParameter("contactId", "41");
        }
        DemographicContact association = existingAssociation(DemographicContact.TYPE_DEMOGRAPHIC);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(67890)))
                .thenReturn(false);
        withContactDao(() -> {
            ContactController action = new ContactController();
            if (managed) action.saveManage();
            else action.removeContact();
            assertThat(association.isDeleted()).isTrue();
            verify(mockDemographicContactDao).merge(association);
            verify(mockDemographicContactDao, never()).persist(any(DemographicContact.class));
            verify(mockSecurityInfoManager, never()).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(67890));
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldCreateSeparateReciprocalRow_whenEditingAnInternalContactWithoutAReverseLink(boolean omitType) {
        prepareSave("1", "0");
        prepareFacility();
        addSaveRow("contact_1", "41", "67890", "1");
        DemographicContact own = new DemographicContact();
        ReflectionTestUtils.setField(own, "id", 41);
        own.setDemographicNo(DEMOGRAPHIC_NUMBER);
        own.setContactId("67890");
        own.setType(DemographicContact.TYPE_DEMOGRAPHIC);
        own.setCategory(DemographicContact.CATEGORY_PERSONAL);
        if (omitType) mockRequest.removeParameter("contact_1.type");
        when(mockDemographicContactDao.findForUpdate(41)).thenReturn(own);
        prepareReverseRole();
        withContactDao(() -> {
            new ContactController().saveManage();
            assertThat(own.getDemographicNo()).isEqualTo(DEMOGRAPHIC_NUMBER);
            verify(mockDemographicContactDao).merge(same(own));
            ArgumentCaptor<DemographicContact> reverse = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(reverse.capture());
            assertThat(reverse.getValue().getDemographicNo()).isEqualTo(67890);
            assertThat(reverse.getValue().getContactId()).isEqualTo(DEMOGRAPHIC_NO);
            assertThat(reverse.getValue().getRole()).isEqualTo("Son");
            assertThat(reverse.getValue().getType()).isEqualTo(DemographicContact.TYPE_DEMOGRAPHIC);
            assertThat(reverse.getValue().getSdm()).isEmpty();
            assertThat(reverse.getValue().getEc()).isEmpty();
        });
    }

    @ParameterizedTest
    @CsvSource({"Sister,Brother", "Husband,Wife", ","})
    void shouldCreateOnlyMappedReciprocalRoles(String role, String reverse) {
        prepareSave("1", "0");
        prepareFacility();
        prepareReverseRole();
        addSaveRow("contact_1", "0", "67890", "1");
        if (role == null) mockRequest.removeParameter("contact_1.role");
        else mockRequest.setParameter("contact_1.role", role);
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            var rows = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao, times(reverse == null ? 1 : 2)).persist(rows.capture());
            if (reverse != null) {
                assertThat(rows.getValue().getRole()).isEqualTo(reverse);
                assertThat(rows.getValue().getDemographicNo()).isEqualTo(67890);
            }
        });
    }

    @Test
    void shouldNotDuplicateAReciprocalLinkCreatedDuringSave() {
        prepareSave("1", "0");
        prepareFacility();
        prepareReverseRole();
        addSaveRow("contact_1", "0", "67890", "1");
        when(mockDemographicContactDao.findPersonalPatientLinks(67890, DEMOGRAPHIC_NUMBER))
                .thenReturn(List.of()).thenReturn(List.of(new DemographicContact()));
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            var rows = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(rows.capture());
            assertThat(rows.getValue().getDemographicNo()).isEqualTo(DEMOGRAPHIC_NUMBER);
        });
    }

    @Test
    void shouldUseAnOpaqueProviderNumberWhenNoTypeIsSupplied() {
        prepareSave("0", "1");
        prepareFacility();
        addSaveRow("procontact_1", "0", "T099", "0");
        mockRequest.removeParameter("procontact_1.type");
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            var row = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(row.capture());
            assertThat(row.getValue().getType()).isEqualTo(DemographicContact.TYPE_PROVIDER);
            assertThat(row.getValue().getContactId()).isEqualTo("T099");
        });
    }

    @Test
    void shouldResolveANamedTeamRoleForAnInternalProvider() {
        registerContactActionBeans();
        addRequestParameter("contactId", "71");
        var association = personalContactRow();
        association.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        association.setType(DemographicContact.TYPE_PROVIDER);
        association.setRole("Therapist");
        when(mockDemographicContactDao.find(71)).thenReturn(association);
        var specialty = new io.github.carlos_emr.carlos.commn.model.ContactSpecialty();
        specialty.setId(14);
        specialty.setSpecialty(" Therapist ");
        when(mockContactSpecialtyDao.findAll()).thenReturn(List.of(specialty));
        withDirectoryDependencies(() -> {
            assertThat(new ContactController().editHealthCareTeam()).isEqualTo("pForm");
            assertThat(mockRequest.getAttribute("contactRole")).isEqualTo("14");
            assertThat(mockRequest.getAttribute("contactType")).isEqualTo(DemographicContact.TYPE_PROVIDER);
        });
    }

    @Test
    void shouldSetContactTypeAttribute_whenEditingHealthCareTeamSpecialist() {
        registerContactActionBeans();
        addRequestParameter("contactId", "72");
        var association = personalContactRow();
        association.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        association.setType(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        association.setContactId("39");
        association.setRole("14");
        when(mockDemographicContactDao.find(72)).thenReturn(association);
        var specialist = new ProfessionalSpecialist(39);
        specialist.setLastName("FAKE-Spec");
        when(mockProfessionalSpecialistDao.find(39)).thenReturn(specialist);
        when(mockContactSpecialtyDao.findAll()).thenReturn(List.of());
        withDirectoryDependencies(() -> {
            assertThat(new ContactController().editHealthCareTeam()).isEqualTo("pForm");
            assertThat(mockRequest.getAttribute("contactType"))
                    .isEqualTo(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
            assertThat(mockRequest.getAttribute("demographicContactId")).isEqualTo("72");
        });
    }

    @Test
    void shouldDisplayABlankDirectoryEditorWithoutAnId() {
        directoryTarget("editContact");
        mockRequest.removeParameter("contact.id");
        withDirectoryDependencies(() -> {
            assertThat(new ContactController().execute()).isEqualTo("cForm");
            assertThat(mockRequest.getAttribute("contact")).isNull();
            verifyNoInteractions(mockContactDao);
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldOnlySelectAnExistingProfessionalSpecialty(boolean found) {
        directoryTarget("editProContact");
        if (found) {
            var row = new ProfessionalContact();
            row.setSpecialty("14");
            when(mockProfessionalContactDao.find(38)).thenReturn(row);
        }
        withDirectoryDependencies(() -> {
            assertThat(new ContactController().execute()).isEqualTo("pForm");
            assertThat(mockRequest.getAttribute("contactRole")).isEqualTo(found ? "14" : null);
        });
    }

    @Test
    void shouldKeepTheDraftOnProfessionalDirectoryConflict() {
        registerContactActionBeans();
        addRequestParameter("contactType", "2");
        var stored = new ProfessionalContact();
        stored.setId(37);
        when(mockProfessionalContactDao.find((Object) 37)).thenReturn(stored);
        org.mockito.Mockito.doThrow(new org.springframework.dao.OptimisticLockingFailureException("removed"))
                .when(mockContactDao).mergeActive(stored);
        withDirectoryDependencies(() -> {
            var action = new ContactController();
            var draft = new ProfessionalContact();
            draft.setId(37);
            draft.setLastName("FAKE-Draft");
            action.setPcontact(draft);
            assertThat(action.saveProContact()).isEqualTo("pForm");
            assertThat(mockResponse.getStatus()).isEqualTo(409);
            assertThat(mockRequest.getAttribute("contactUnavailable")).isEqualTo(true);
            assertThat(mockRequest.getAttribute("contactId")).isNull();
            assertThat(draft.getLastName()).isEqualTo("FAKE-Draft");
        });
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldPreserveSpecialistIdentityInLegacyTeamLists() {
        registerContactActionBeans();
        var specialist = new ProfessionalSpecialist(37);
        specialist.setLastName("FAKE-Specialist");
        withStaticWriteDependencies(() ->
                assertThat(ContactController.buildContact(List.of(specialist))).singleElement().satisfies(contact -> {
                    assertThat(contact.getId()).isEqualTo(37);
                    assertThat(contact.getLastName()).isEqualTo("FAKE-Specialist");
                }));
    }

    private void prepareReverseRole() {
        Demographic patient = new Demographic();
        patient.setSex("M");
        when(mockDemographicDao.getDemographicById(DEMOGRAPHIC_NUMBER)).thenReturn(patient);
    }

    private DemographicContact existingAssociation(int type) {
        DemographicContact association = new DemographicContact();
        ReflectionTestUtils.setField(association, "id", 41);
        association.setDemographicNo(DEMOGRAPHIC_NUMBER);
        association.setType(type);
        association.setCategory(DemographicContact.CATEGORY_PERSONAL);
        association.setContactId("67890");
        when(mockDemographicContactDao.findForUpdate(41)).thenReturn(association);
        return association;
    }

    @Test
    void shouldRejectWholeSave_whenSubmittedExternalTypeWouldHideAnInternalReciprocalWrite() {
        prepareSave("1", "0");
        prepareFacility();
        prepareReverseRole();
        addSaveRow("contact_1", "41", "67890", "2");
        DemographicContact own = existingAssociation(DemographicContact.TYPE_DEMOGRAPHIC);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("67890")))
                .thenReturn(false);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::saveManage).isInstanceOf(SecurityException.class);
            assertThat(own.getType()).isEqualTo(DemographicContact.TYPE_DEMOGRAPHIC);
            verify(mockDemographicContactDao, never()).persist(any(DemographicContact.class));
            verify(mockDemographicContactDao, never()).merge(any(DemographicContact.class));
        });
    }

    @Test
    void shouldPreserveInternalTypeAndCreateReverse_whenExistingTypeIsTamperedWith() {
        prepareSave("1", "0");
        prepareFacility();
        prepareReverseRole();
        addSaveRow("contact_1", "41", "67890", "2");
        DemographicContact own = existingAssociation(DemographicContact.TYPE_DEMOGRAPHIC);
        withContactDao(() -> {
            new ContactController().saveManage();
            assertThat(own.getType()).isEqualTo(DemographicContact.TYPE_DEMOGRAPHIC);
            verify(mockDemographicContactDao).merge(same(own));
            ArgumentCaptor<DemographicContact> reverse = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(reverse.capture());
            assertThat(reverse.getValue().getType()).isEqualTo(DemographicContact.TYPE_DEMOGRAPHIC);
            assertThat(reverse.getValue().getDemographicNo()).isEqualTo(67890);
            assertThat(reverse.getValue().getContactId()).isEqualTo(DEMOGRAPHIC_NO);
        });
    }

    @Test
    void shouldPreserveExternalTypeWithoutReverseWrite_whenInternalTypeIsSubmitted() {
        prepareSave("1", "0");
        prepareFacility();
        prepareReverseRole();
        addSaveRow("contact_1", "41", "67890", "1");
        DemographicContact own = existingAssociation(DemographicContact.TYPE_CONTACT);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("67890")))
                .thenReturn(false);
        withContactDao(() -> {
            new ContactController().saveManage();
            assertThat(own.getType()).isEqualTo(DemographicContact.TYPE_CONTACT);
            verify(mockDemographicContactDao).merge(same(own));
            verify(mockDemographicContactDao, never()).persist(any(DemographicContact.class));
            verify(mockDemographicDao, never()).getDemographicById(67890);
            verify(mockSecurityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("67890"));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "invalid"})
    void shouldPreserveProfessionalType_whenExistingTypeIsSubmitted(String submittedType) {
        prepareSave("0", "1");
        prepareFacility();
        addSaveRow("procontact_1", "41", "67890", submittedType);
        DemographicContact own = existingAssociation(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        own.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        withContactDao(() -> {
            new ContactController().saveManage();
            assertThat(own.getType()).isEqualTo(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
            verify(mockDemographicContactDao).merge(same(own));
            verify(mockDemographicContactDao, never()).persist(any(DemographicContact.class));
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRejectBeforeAnyWrite_whenExistingInternalTypeIsOmittedOrPadded(boolean omitType) {
        prepareSave("2", "0");
        prepareFacility();
        prepareReverseRole();
        addSaveRow("contact_1", "0", "45", "2");
        addSaveRow("contact_2", "41", "67890", "01");
        if (omitType) mockRequest.removeParameter("contact_2.type");
        DemographicContact own = new DemographicContact();
        ReflectionTestUtils.setField(own, "id", 41);
        own.setDemographicNo(DEMOGRAPHIC_NUMBER);
        own.setType(DemographicContact.TYPE_DEMOGRAPHIC);
        own.setCategory(DemographicContact.CATEGORY_PERSONAL);
        own.setContactId("45678");
        when(mockDemographicContactDao.findForUpdate(41)).thenReturn(own);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("67890")))
                .thenReturn(false);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::saveManage).isInstanceOf(SecurityException.class);
            assertThat(own.getContactId()).isEqualTo("45678");
            verify(mockDemographicContactDao, never()).persist(any(DemographicContact.class));
            verify(mockDemographicContactDao, never()).merge(any(DemographicContact.class));
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSaveWithoutTargetWriteAccess_whenReverseAssociationAlreadyExists(boolean omitType) {
        prepareSave("1", "1");
        prepareFacility();
        addSaveRow("contact_1", "41", "67890", "1");
        if (omitType) mockRequest.removeParameter("contact_1.type");
        addRequestParameter("contact_1.note", "Updated note");
        addSaveRow("procontact_1", "0", "999998", "3");
        DemographicContact own = new DemographicContact();
        ReflectionTestUtils.setField(own, "id", 41);
        own.setDemographicNo(DEMOGRAPHIC_NUMBER);
        own.setContactId("67890");
        own.setType(DemographicContact.TYPE_DEMOGRAPHIC);
        own.setCategory(DemographicContact.CATEGORY_PERSONAL);
        when(mockDemographicContactDao.findForUpdate(41)).thenReturn(own);
        DemographicContact inactiveReverse = new DemographicContact();
        inactiveReverse.setActive(false);
        when(mockDemographicContactDao.findPersonalPatientLinks(67890, DEMOGRAPHIC_NUMBER))
                .thenReturn(java.util.List.of(inactiveReverse));
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("67890")))
                .thenReturn(false);
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            assertThat(own.getNote()).isEqualTo("Updated note");
            verify(mockDemographicContactDao).merge(same(own));
            ArgumentCaptor<DemographicContact> saved = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(saved.capture());
            assertThat(saved.getValue().getCategory()).isEqualTo(DemographicContact.CATEGORY_PROFESSIONAL);
            verify(mockSecurityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("67890"));
        });
    }

    @Test
    void shouldSaveWithoutTargetWriteAccess_whenRoleHasNoReverseMapping() {
        prepareSave("1", "0");
        prepareFacility();
        prepareReverseRole();
        addSaveRow("contact_1", "0", "67890", "1");
        mockRequest.setParameter("contact_1.role", "Friend");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("67890")))
                .thenReturn(false);
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            ArgumentCaptor<DemographicContact> saved = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(saved.capture());
            assertThat(saved.getValue().getDemographicNo()).isEqualTo(DEMOGRAPHIC_NUMBER);
            verify(mockSecurityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("67890"));
        });
    }

    @Test
    void shouldResolveEachRoleAndNameIndependently_whenSomeContactTargetsAreMissing() {
        registerContactActionBeans();
        var previousProviders = ContactController.providerDao;
        var previousSpecialties = ContactController.contactSpecialtyDao;
        var previousSpecialists = ContactController.professionalSpecialistDao;
        var previousContacts = ContactController.contactDao;
        try {
            ContactController.providerDao = mockProviderDao;
            ContactController.contactSpecialtyDao = mockContactSpecialtyDao;
            ContactController.professionalSpecialistDao = mockProfessionalSpecialistDao;
            ContactController.contactDao = mockContactDao;
            var provider = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.model.Provider.class);
            when(provider.getFormattedName()).thenReturn("First Provider");
            when(mockProviderDao.getProvider("A")).thenReturn(provider);
            var specialty = new io.github.carlos_emr.carlos.commn.model.ContactSpecialty();
            specialty.setSpecialty("First Role");
            when(mockContactSpecialtyDao.find(1)).thenReturn(specialty);
            var first = contactRow(DemographicContact.TYPE_PROVIDER, "A", "1");
            var second = contactRow(DemographicContact.TYPE_PROVIDER, "B", "2");
            var third = contactRow(DemographicContact.TYPE_CONTACT, "3", "friend");
            var fourth = contactRow(DemographicContact.TYPE_PROFESSIONALSPECIALIST, "4", "4");
            var fifth = contactRow(DemographicContact.TYPE_DEMOGRAPHIC, "5", null);
            var rows = List.of(first, second, third, fourth, fifth);
            withContactDao(() -> ContactController.fillContactNames(rows));
            assertThat(first.getContactName()).isEqualTo("First Provider");
            assertThat(first.getRole()).isEqualTo("First Role");
            assertThat(second.getRole()).isEqualTo("UNKNOWN");
            assertThat(rows.subList(1, rows.size())).extracting(DemographicContact::getContactName)
                    .containsOnly("Error: Contact Support");

            Contact contact = new Contact();
            contact.setFirstName("Local");
            contact.setLastName("Contact");
            var specialist = new ProfessionalSpecialist();
            specialist.setFirstName("Current");
            specialist.setLastName("Specialist");
            specialist.setSpecialtyType("1");
            when(mockContactDao.find(3)).thenReturn(contact);
            when(mockProfessionalSpecialistDao.find(4)).thenReturn(specialist);
            when(mockDemographicDao.getClientByDemographicNo(5)).thenReturn(new Demographic(5, "Client", "Test"));
            var invalid = contactRow(DemographicContact.TYPE_CONTACT, "99999999999999999", "unknown");
            fourth.setRole("4");
            withContactDao(() -> ContactController.fillContactNames(List.of(third, fourth, fifth, invalid)));
            assertThat(third.getContactName()).isEqualTo(contact.getFormattedName());
            assertThat(third.getDetails()).isSameAs(contact);
            assertThat(fourth.getContactName()).isEqualTo(specialist.getFormattedName());
            assertThat(fourth.getRole()).isEqualTo("First Role");
            assertThat(fifth.getContactName()).isEqualTo("Test, Client");
            assertThat(invalid.getContactName()).isEqualTo("Error: Contact Support");
        } finally {
            ContactController.providerDao = previousProviders;
            ContactController.contactSpecialtyDao = previousSpecialties;
            ContactController.professionalSpecialistDao = previousSpecialists;
            ContactController.contactDao = previousContacts;
        }
    }

    private DemographicContact contactRow(int type, String id, String role) {
        DemographicContact contact = new DemographicContact();
        contact.setType(type);
        contact.setContactId(id);
        contact.setRole(role);
        return contact;
    }

    private void withContactDao(Runnable scenario) {
        // The legacy action caches this bean statically. Isolate each scenario
        // without leaving a different DAO behind for other tests.
        DemographicContactDao previous = ContactController.demographicContactDao;
        DemographicDao previousDemographicDao = ContactController.demographicDao;
        ContactController.demographicDao = mockDemographicDao;
        ContactController.demographicContactDao = mockDemographicContactDao;
        try {
            scenario.run();
        } finally {
            ContactController.demographicContactDao = previous;
            ContactController.demographicDao = previousDemographicDao;
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"bad", "-1", "2147483648", "1001"})
    void shouldRejectMalformedCounts_beforeAnyWrite(String count) {
        prepareSave(count, "0");
        assertThat(new ContactController().saveManage()).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verifyNoInteractions(mockDemographicContactDao);
    }

    @Test
    void shouldReturnControlledResponse_forMalformedPatientIdentifier() {
        prepareSave("0", "0");
        addRequestParameter("demographic_no", "invalid");
        assertThat(new ContactController().saveManage()).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verifyNoInteractions(mockDemographicContactDao);
    }

    @Test
    void shouldRejectMalformedProfessionalType_beforeSavingPersonalContact() {
        prepareSave("1", "1");
        addSaveRow("contact_1", "0", "45", "2");
        addSaveRow("procontact_1", "0", "46", "bad");
        assertThat(new ContactController().saveManage()).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(mockDemographicContactDao, never()).persist(any());
        verify(mockDemographicContactDao, never()).merge(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRejectReclassification_throughOtherCategoryList(boolean professional) {
        prepareSave(professional ? "0" : "1", professional ? "1" : "0");
        DemographicContact existing = existingAssociation(DemographicContact.TYPE_CONTACT);
        String originalCategory = professional ? DemographicContact.CATEGORY_PERSONAL : DemographicContact.CATEGORY_PROFESSIONAL;
        existing.setCategory(originalCategory);
        addSaveRow(professional ? "procontact_1" : "contact_1", "41", "67890", "2");
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::saveManage).isInstanceOf(SecurityException.class);
        });
        assertThat(existing.getCategory()).isEqualTo(originalCategory);
        verify(mockDemographicContactDao, never()).merge(any());
        verify(mockDemographicContactDao, never()).persist(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveAlphanumericProviderId_whenCreatingOrResaving(boolean existing) {
        prepareSave("0", "1");
        prepareFacility();
        DemographicContact row = existingAssociation(DemographicContact.TYPE_PROVIDER);
        row.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        addSaveRow("procontact_1", existing ? "41" : "0", "T099", "0");
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            ArgumentCaptor<DemographicContact> saved = ArgumentCaptor.forClass(DemographicContact.class);
            if (existing) verify(mockDemographicContactDao).merge(saved.capture());
            else verify(mockDemographicContactDao).persist(saved.capture());
            assertThat(saved.getValue().getContactId()).isEqualTo("T099");
            assertThat(saved.getValue().getType()).isEqualTo(DemographicContact.TYPE_PROVIDER);
        });
    }

    @Test
    void shouldDenyUnauthorizedRequest_beforeParsingMalformedPatient() {
        prepareSave("0", "0");
        addRequestParameter("demographic_no", "invalid");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("invalid")))
                .thenReturn(false);
        ContactController action = new ContactController();
        assertThatThrownBy(action::saveManage).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockDemographicContactDao);
    }

    @Test
    void shouldDenyCanonicalPatientAcl_whenSubmittedIdentifierIsPadded() {
        prepareSave("0", "0");
        addRequestParameter("demographic_no", "0" + DEMOGRAPHIC_NO);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("0" + DEMOGRAPHIC_NO)))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq(DEMOGRAPHIC_NO)))
                .thenReturn(false);
        ContactController action = new ContactController();
        assertThatThrownBy(action::saveManage).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockDemographicContactDao);
    }

    @ParameterizedTest
    @CsvSource({"contact_2,0", "contact_2,3", "procontact_1,1"})
    void shouldRejectUnsupportedNewType_beforeSavingEitherCategory(String field, String type) {
        boolean personal = field.startsWith("contact_");
        prepareSave(personal ? "2" : "1", personal ? "0" : "1");
        addSaveRow("contact_1", "0", "45", "2");
        addSaveRow(field, "0", "46", type);
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            verify(mockDemographicContactDao, never()).persist(any());
            verify(mockDemographicContactDao, never()).merge(any());
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldAllowDirectoryContact_inEitherCategory(boolean professional) {
        prepareSave(professional ? "0" : "1", professional ? "1" : "0");
        prepareFacility();
        addSaveRow(professional ? "procontact_1" : "contact_1", "0", "45", "2");
        withContactDao(() -> {
            assertThat(new ContactController().saveManage()).isEqualTo("windowClose");
            ArgumentCaptor<DemographicContact> saved = ArgumentCaptor.forClass(DemographicContact.class);
            verify(mockDemographicContactDao).persist(saved.capture());
            assertThat(saved.getValue().getType()).isEqualTo(DemographicContact.TYPE_CONTACT);
            assertThat(saved.getValue().getCategory()).isEqualTo(professional
                    ? DemographicContact.CATEGORY_PROFESSIONAL : DemographicContact.CATEGORY_PERSONAL);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"067890", "+67890"})
    void shouldDenyReciprocalWrite_whenCanonicalTargetAclDeniesAlias(String target) {
        prepareSave("2", "0");
        addSaveRow("contact_1", "0", "45", "2");
        addSaveRow("contact_2", "0", target, "1");
        prepareReverseRole();
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq(target)))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("67890")))
                .thenReturn(false);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::saveManage).isInstanceOf(SecurityException.class);
            verify(mockDemographicContactDao, never()).persist(any());
            verify(mockDemographicContactDao, never()).merge(any());
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"012345", "+12345"})
    void shouldDenyRemoval_whenCanonicalPatientAclDeniesAlias(String patient) {
        registerContactActionBeans();
        addRequestParameter("demographic_no", patient);
        addRequestParameter("contactId", "41");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq(patient)))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq(DEMOGRAPHIC_NO)))
                .thenReturn(false);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::removeContact).isInstanceOf(SecurityException.class);
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldReturnBadRequest_whenRemovalPatientIdentifierIsMalformed() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", "invalid");
        withContactDao(() -> {
            assertThat(new ContactController().removeContact()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldRejectWholeRemoval_whenLaterAssociationIdentifierIsMalformed() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        mockRequest.setParameter("contact.delete", "41", "invalid");
        DemographicContact own = new DemographicContact();
        own.setDemographicNo(DEMOGRAPHIC_NUMBER);
        when(mockDemographicContactDao.findForUpdate(41)).thenReturn(own);
        withContactDao(() -> {
            assertThat(new ContactController().removeContact()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            assertThat(own.isDeleted()).isFalse();
            verify(mockDemographicContactDao, never()).merge(any());
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"012345", "+12345", " 12345", "12345,_demographic", "0", "-1"})
    void shouldDenyManage_whenDemographicNoIsNonCanonicalAlias(String patient) {
        registerContactActionBeans();
        addRequestParameter("demographic_no", patient);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::manage).isInstanceOf(SecurityException.class);
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

    @Test
    void shouldDenyManage_whenPatientRecordAccessIsLockedOut() {
        registerContactActionBeans();
        addRequestParameter("demographic_no", DEMOGRAPHIC_NO);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq(DEMOGRAPHIC_NO)))
                .thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(DEMOGRAPHIC_NUMBER)))
                .thenReturn(false);
        withContactDao(() -> {
            ContactController action = new ContactController();
            assertThatThrownBy(action::manage)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Patient record access denied");
            verifyNoInteractions(mockDemographicContactDao);
        });
    }

}
