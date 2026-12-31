/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import org.mockito.Mockito;
import java.util.HashMap;
import java.util.Map;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.test.util.ReflectionTestUtils;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import java.util.List;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.waitinglist.WaitingList;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ServiceTransactions.withTransactions;

/**
 * Unit tests for the one-patient-per-rendering guard of {@link DemographicAddRecordController}
 * (issue #4225): reloading the Add Record result page, or submitting the form twice, registers
 * one patient (a patient with no HIN has no other duplicate protection) and shows the first
 * registration's result page again.
 *
 * @since 2026-10-15
 */
@Tag("unit")
@Tag("demographic")
@DisplayName("DemographicAddRecordController repeated submissions")
class DemographicAddRecordControllerSubmissionUnitTest extends CarlosUnitTestBase {

    private static final String REGISTERED = "demographic/demographicaddarecord";
    private static final String FORM_AGAIN = "forward:/demographic/DemographicAdd";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicDao demographics = mock(DemographicDao.class);
    private final DemographicMergeResolver mergeResolver = mock(DemographicMergeResolver.class);
    private final WaitingListAvailabilityService waitingListAvailability = mock(WaitingListAvailabilityService.class);
    private final PatientConsentManager consents = mock(PatientConsentManager.class);
    private final ProgramDao programs = mock(ProgramDao.class);
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private final MockHttpSession session = new MockHttpSession();
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();

    /** A no-op transaction manager that records how each transaction ended. */
    static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        int commits;
        int rollbacks;

        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { commits++; }
        @Override protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }

    private final Map<String, String> fields = new HashMap<>();
    private final DemographicExtDao extras = mock(DemographicExtDao.class);
    private MockHttpServletRequest request;
    /** The Name Used the next {@link #submit} sends; none when null. */
    private String nameUsed;
    /** The waiting list the next {@link #submit} picks; none when null. */
    private String waitingListId;
    private String consentChoice;
    private MockHttpServletResponse response;
    private MockedStatic<LoggedInInfo> sessions;
    private MockedStatic<OtherIdManager> otherIds;
    private MockedStatic<WaitingList> waitingLists;

    @BeforeEach
    void setUpAction() {
        registerMock(SecurityInfoManager.class, security);
        registerMock(DemographicDao.class, demographics);
        registerMock(DemographicMergeResolver.class, mergeResolver);
        registerMock(WaitingListAvailabilityService.class, waitingListAvailability);
        registerMock(DemographicCustDao.class, mock(DemographicCustDao.class));
        registerMock(DemographicExtDao.class, extras);
        registerMock(DemographicArchiveDao.class, mock(DemographicArchiveDao.class));
        registerMock(DemographicExtArchiveDao.class, mock(DemographicExtArchiveDao.class));
        registerMock(WaitingListDao.class, mock(WaitingListDao.class));
        registerMock(WaitingListNameDao.class, mock(WaitingListNameDao.class));
        registerMock(PatientConsentManager.class, consents);
        registerMock(ProgramDao.class, programs);
        registerMock(AdmissionDao.class, mock(AdmissionDao.class));
        registerMock(PlatformTransactionManager.class, transactions);

        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(info);
        // OtherIdManager resolves its DAO when the class is first loaded.
        registerMock(OtherIdDAO.class, mock(OtherIdDAO.class));
        otherIds = mockStatic(OtherIdManager.class);
        WaitingList noWaitingList = mock(WaitingList.class);
        when(noWaitingList.getFound()).thenReturn(false);
        waitingLists = mockStatic(WaitingList.class);
        waitingLists.when(WaitingList::getInstance).thenReturn(noWaitingList);

        when(mergeResolver.findHead(anyInt())).thenAnswer(inv -> inv.getArgument(0, Integer.class));
        when(mergeResolver.isMergedAway(any(Demographic.class))).thenCallRealMethod();
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), isNull())).thenReturn(true);
        when(consents.getActiveConsentTypes()).thenReturn(List.of());
        doAnswer(inv -> {
            inv.<Demographic>getArgument(0).setDemographicNo(321);
            return null;
        }).when(demographics).save(any(Demographic.class));
        session.setAttribute("user", "999998");
    }

    @AfterEach
    void tearDownAction() {
        for (MockedStatic<?> mocked : new MockedStatic<?>[]{waitingLists, otherIds, sessions}) {
            if (mocked != null) mocked.close();
        }
    }

    /** One POST of the Add Demographic form, as the browser sends it (or replays it on reload). */
    private String submit(String token, String lastName) {
        request = new MockHttpServletRequest();
        request.setSession(session);
        request.setMethod("POST");
        request.setParameter("last_name", lastName);
        request.setParameter("first_name", "Check");
        request.setParameter("sex", "F");
        request.setParameter("year_of_birth", "1990");
        request.setParameter("month_of_birth", "01");
        request.setParameter("date_of_birth", "15");
        request.setParameter("postal", "M5W 1E6");
        if (consentChoice != null) {
            request.setParameter("fixture", consentChoice);
        }
        if (nameUsed != null) {
            request.setParameter("nameUsed", nameUsed);
        }
        if (waitingListId != null) {
            request.setParameter("list_id", waitingListId);
            request.setParameter("waiting_list_note", "FAKE note");
        }
        if (token != null) {
            request.setParameter(FormSubmissionGuard.PARAMETER, token);
        }
        fields.forEach(request::setParameter);
        return postRegistration();
    }

    private String postRegistration() {
        response = new MockHttpServletResponse();
        // The service has its transaction, as from Spring.
        PatientRegistrationService registrations = withTransactions(newController(PatientRegistrationService.class), transactions);
        try {
            return PageRequests.call(newController(DemographicAddRecordController.class, registrations), "register", request,
                    response);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String rendering() {
        return FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.DEMOGRAPHIC_ADD, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"6045550123", "(604) 555-0123", "1-604-555-0123 x22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String phone) {
        fields.put("phone", phone);
        assertThat(submit(rendering(), "FAKE")).isEqualTo(REGISTERED);
        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        assertThat(ReflectionTestUtils.getField(saved.getValue(), "phone"))
                .isEqualTo("+16045550123" + (phone.endsWith("22") ? ";ext=22" : ""));
    }

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() {
        String token = rendering();
        fields.put("phone", "6045550123");
        fields.put("demo_cell", "604-555-0124 (mom)");
        assertThat(submit(token, "FAKE")).isEqualTo(FORM_AGAIN);
        assertThat(request.getParameter("demo_cell")).isEqualTo(fields.get("demo_cell"));
        assertThat(request.getAttribute("phoneFormErrors")).isEqualTo(Map.of("demo_cell", "phone.error.noteBesideNumber"));
        Mockito.verifyNoInteractions(demographics, extras, consents);
        fields.put("demo_cell", "");
        assertThat(submit(token, "FAKE")).isEqualTo(REGISTERED);
    }

    @Test
    void shouldRefuseAnEmptyRegistration_evenWithoutAFormClaim() {
        request = new MockHttpServletRequest();
        request.setSession(session);
        request.setMethod("POST");

        assertThat(postRegistration()).isEqualTo(FORM_AGAIN);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("missingRegistrationName")).isEqualTo(true);
        assertThat(request.getAttribute("missingRegistrationSex")).isEqualTo(true);
        assertShowsTheFormAgain();
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"last_name", "first_name", "sex"})
    void shouldPreserveTheFormAndAllowCorrection_whenARequiredFieldIsBlank(String field) {
        String token = rendering();
        fields.put(field, " ");

        assertThat(submit(token, "FAKE")).isEqualTo(FORM_AGAIN);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("missingRegistrationName")).isEqualTo(!field.equals("sex"));
        assertThat(request.getAttribute("missingRegistrationSex")).isEqualTo(field.equals("sex"));
        assertShowsTheFormAgain();
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isZero();

        fields.remove(field);
        assertThat(submit(token, "FAKE")).isEqualTo(REGISTERED);
        verify(demographics).save(any(Demographic.class));
    }

    @Test
    void shouldBringTheFormBackWithItsClaim_whenTheHealthNumberIsAlreadyUsed() {
        when(demographics.searchByHealthCard("9876543225")).thenReturn(List.of(new Demographic(77)));
        String token = rendering();
        fields.put("hin", "9876543225");
        assertThat(submit(token, "FAKE")).isEqualTo(FORM_AGAIN);
        assertShowsTheFormAgain();
        fields.put("hin", "");
        assertThat(submit(token, "FAKE")).isEqualTo(REGISTERED);
        assertThat(request.getAttribute("phoneMessagesByInput")).isNull();
    }

    @Test
    void shouldBringTheFormBackWithItsClaim_whenAFieldIsTooLong() {
        String token = rendering();
        fields.put("address", "F".repeat(500));
        assertThat(submit(token, "FAKE")).isEqualTo(FORM_AGAIN);
        assertShowsTheFormAgain();
        fields.put("address", "1 FAKE Street");
        assertThat(submit(token, "FAKE")).isEqualTo(REGISTERED);
    }

    /** What makes DemographicAddController restore the entries, as after a refused phone number. */
    private void assertShowsTheFormAgain() {
        assertThat(request.getAttribute("phoneMessagesByInput")).isEqualTo(Map.of());
        verify(demographics, never()).save(any(Demographic.class));
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() {
        fields.put("phone", "905-");
        fields.put("hPhoneExt", "");
        fields.put("wPhoneExt", "");
        fields.put("demo_cell", "");
        assertThat(submit(rendering(), "FAKE")).isEqualTo(REGISTERED);
        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        assertThat(saved.getValue().getPhone()).isEmpty();
        verify(extras, never()).saveEntity(any());
    }

    @Test
    void shouldRefuseTheLabPrefix_whenItWouldBeEmptyAsAClinicDefault() {
        fields.put("homePhoneBinding", "lab");
        fields.put("phone", "604");
        String token = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.DEMOGRAPHIC_ADD, "lab");
        assertThat(submit(token, "FAKE")).isEqualTo(FORM_AGAIN);
        Mockito.verifyNoInteractions(demographics, extras, consents);
        fields.put("phone", "6045550123");
        assertThat(submit(token, "FAKE")).isEqualTo(REGISTERED);
    }

    @Test
    void shouldClearTheRenderedClinicPrefix_whenItDiffersFromCurrentSettings() {
        fields.put("homePhoneBinding", "clinic:604");
        fields.put("phone", "604");
        String token = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.DEMOGRAPHIC_ADD, "clinic:604");
        assertThat(submit(token, "FAKE")).isEqualTo(REGISTERED);
        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        assertThat(saved.getValue().getPhone()).isEmpty();
    }

    @Test
    void shouldReleaseTheRegistrationClaim_whenAPhoneOriginalRollsBack() {
        var originals = mock(PhoneOriginalDao.class);
        registerMock(PhoneOriginalDao.class, originals);
        doAnswer(inv -> {
            assertThat(TransactionSynchronizationManager
                    .isActualTransactionActive()).isTrue();
            throw new IllegalStateException("archive unavailable");
        }).doNothing().when(originals).save(any(), eq("321"));
        String token = rendering();
        fields.put("phone", "604=555-0123");
        assertThatThrownBy(() -> submit(token, "FAKE")).isInstanceOf(IllegalStateException.class);
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(submit(token, "FAKE")).isEqualTo(REGISTERED);
        verify(originals, times(2)).save(any(), eq("321"));
    }

    @Test
    void shouldAllowCorrectionBeforeRegistering_whenConsentIsInvalid() {
        var type = new ConsentType();
        type.setId(1);
        type.setType("fixture");
        when(consents.getActiveConsentTypes()).thenReturn(List.of(type));
        when(consents.addEditConsentRecord(info, 321, 1, true, true)).thenReturn(true);
        when(consents.addEditConsentRecord(info, 321, 1, true, false)).thenReturn(true);
        var config = mock(CarlosProperties.class);
        when(config.getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")).thenReturn(true);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            String token = rendering();
            consentChoice = "2";
            assertThat(submit(token, "FAKE-CONSENT")).isEqualTo(FORM_AGAIN);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(request.getAttribute("invalidConsent")).isEqualTo(Boolean.TRUE);
            assertShowsTheFormAgain();
            assertThat(transactions.commits).isZero();

            consentChoice = "1";
            assertThat(submit(token, "FAKE-CONSENT")).isEqualTo(REGISTERED);
            verify(consents).addEditConsentRecord(info, 321, 1, true, true);
            consentChoice = "0";
            assertThat(submit(rendering(), "FAKE-OPTIN")).isEqualTo(REGISTERED);
            verify(consents).addEditConsentRecord(info, 321, 1, true, false);
        }
    }

    @Test
    void shouldRollBackRegistrationAndAllowRetry_whenConsentCannotBeRecorded() {
        var type = new ConsentType();
        type.setId(1);
        type.setType("fixture");
        when(consents.getActiveConsentTypes()).thenReturn(List.of(type));
        when(consents.addEditConsentRecord(info, 321, 1, true, true)).thenReturn(false, true);
        var config = mock(CarlosProperties.class);
        when(config.getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")).thenReturn(true);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            String token = rendering();
            consentChoice = "1";
            assertThatThrownBy(() -> submit(token, "FAKE-ROLLBACK"))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("Consent");
            assertThat(transactions.commits).isZero();
            assertThat(transactions.rollbacks).isOne();
            assertThat(submit(token, "FAKE-ROLLBACK")).isEqualTo(REGISTERED);
            assertThat(transactions.commits).isOne();
        }
    }

    @Test
    void shouldIgnoreConsentFields_whenModuleIsDisabled() {
        var config = mock(CarlosProperties.class);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            consentChoice = "invalid";
            assertThat(submit(rendering(), "FAKE-NO-CONSENT")).isEqualTo(REGISTERED);
        }
        verify(consents, never()).getActiveConsentTypes();
    }

    @Test
    void configuredFieldsDoNotOverwriteValidatedPhonesOrRepeatACommittedRegistration() {
        var config = mock(CarlosProperties.class);
        when(config.getProperty("demographicExt")).thenReturn("demo_cell|FAKE status");
        when(config.getProperty("demographicExt", "")).thenReturn("demo_cell|FAKE status");
        fields.put("FAKE_status", "Active");
        fields.put("demo_cell", "613-555-0142");
        fields.put("rps", "unavailable");
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            String token = rendering();
            assertThat(submit(token, "FAKE-CUSTOM")).isEqualTo(REGISTERED);
            assertThat(submit(token, "FAKE-CUSTOM")).isEqualTo(REGISTERED);
            assertThat(request.getAttribute("demographicNo")).isEqualTo("321");
        }
        verify(extras).addKey(any(), eq(321), eq("FAKE_status"), eq("Active"), eq(""));
        verify(extras, never()).addKey(any(), eq(321), eq("demo_cell"), eq("613-555-0142"), any());
    }

    @Test
    void shouldRegisterOnce_whenTheResultPageIsReloaded() {
        String token = rendering();

        String first = submit(token, "FAKE-PW-RP");
        String reload = submit(token, "FAKE-PW-RP");

        assertThat(first).isEqualTo(REGISTERED);
        assertThat(reload).isEqualTo(REGISTERED);
        assertThat(request.getAttribute("demographicNo")).isEqualTo("321");
        assertThat(request.getAttribute("bufName")).isEqualTo("FAKE-PW-RP,Check");
        verify(demographics, times(1)).save(any(Demographic.class));
    }

    @Test
    void shouldRollBackAndAllowRetry_whenTheCustomRowFails() {
        DemographicCustDao custs = mock(DemographicCustDao.class);
        registerMock(DemographicCustDao.class, custs);
        doThrow(new IllegalStateException("custom row failed")).doNothing().when(custs).persist(any(DemographicCust.class));
        String token = rendering();

        assertThatThrownBy(() -> submit(token, "FAKE-PW-TAIL")).isInstanceOf(IllegalStateException.class);
        assertThat(transactions.rollbacks).isOne();
        assertThat(transactions.commits).isZero();
        assertThat(submit(token, "FAKE-PW-TAIL")).isEqualTo(REGISTERED);
        assertThat(transactions.commits).isOne();
        verify(demographics, times(2)).save(any(Demographic.class));
    }

    @Test
    void shouldRollBackRegistration_whenWaitingListInsertionFails() {
        WaitingListDao rows = mock(WaitingListDao.class);
        registerMock(WaitingListDao.class, rows);
        when(waitingListAvailability.isSelectable(isNull(), eq(12))).thenReturn(true);
        waitingListId = "12";
        doThrow(new IllegalStateException()).when(rows).persist(any());
        String token = rendering();
        assertThatThrownBy(() -> submit(token, "FAKE-WL")).isInstanceOf(IllegalStateException.class);
        assertThat(transactions.rollbacks).isOne();
        assertThat(transactions.commits).isZero();
    }

    @Test
    void shouldShowTheSavedPatient_whenARepeatCarriesEditedEntries() {
        String token = rendering();
        submit(token, "FAKE-PW-SAVED");
        Demographic saved = new Demographic(321);
        saved.setLastName("FAKE-PW-SAVED");
        saved.setFirstName("Check");
        when(demographics.getDemographic("321")).thenReturn(saved);

        String repeat = submit(token, "FAKE-PW-EDITED");

        assertThat(repeat).isEqualTo(REGISTERED);
        assertThat(request.getAttribute("bufName")).isEqualTo("FAKE-PW-SAVED,Check");
        verify(demographics, times(1)).save(any(Demographic.class));
    }

    @Test
    void shouldLeaveTheFormSubmittable_whenThePatientSaveRolledBack() {
        String token = rendering();
        doAnswer(inv -> {
            throw new IllegalStateException("database unavailable");
        }).doAnswer(inv -> {
            inv.<Demographic>getArgument(0).setDemographicNo(322);
            return null;
        }).when(demographics).save(any(Demographic.class));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> submit(token, "FAKE-PW-RETRY"))
                .isInstanceOf(IllegalStateException.class);
        String retry = submit(token, "FAKE-PW-RETRY");

        assertThat(retry).isEqualTo(REGISTERED);
        assertThat(request.getAttribute("demographicNo")).isEqualTo("322");
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldRegisterAgain_forANewRenderingOfTheForm() {
        submit(rendering(), "FAKE-PW-A");
        submit(rendering(), "FAKE-PW-B");

        verify(demographics, times(2)).save(any(Demographic.class));
    }

    @Test
    void shouldKeepTheFormSubmittable_whenValidationRefusedIt() {
        String token = rendering();

        String refused = submit(token, "X".repeat(Demographic.LAST_NAME_MAX_LENGTH + 1));
        String corrected = submit(token, "FAKE-PW-FIXED");

        assertThat(refused).isEqualTo(FORM_AGAIN);
        assertThat(corrected).isEqualTo(REGISTERED);
        verify(demographics, times(1)).save(any(Demographic.class));
    }

    @Test
    void shouldRefuseWithoutRegistering_forATokenThisSessionDidNotIssue() {
        String foreign = FormSubmissionGuard.issue(new MockHttpSession(), FormSubmissionGuard.Scope.DEMOGRAPHIC_ADD, null);

        String result = submit(foreign, "FAKE-PW-X");

        assertThat(result).isEqualTo("common/formSubmissionRefused");
        assertThat(response.getStatus()).isEqualTo(409);
        verify(demographics, never()).save(any(Demographic.class));
        verify(demographics, never()).searchByHealthCard(anyString());
    }

    @Test
    void shouldRegisterAsBefore_whenThePostCarriesNoToken() {
        submit(null, "FAKE-PW-1");
        submit(null, "FAKE-PW-1");

        verify(demographics, times(2)).save(any(Demographic.class));
    }

    /** A malformed waiting-list id is not selectable and refuses registration with 409 before saving. */
    @Test
    void shouldRefuseRegistrationWithConflict_whenTheListIdIsNotSelectable() {
        WaitingListDao waitingListRows = mock(WaitingListDao.class);
        registerMock(WaitingListDao.class, waitingListRows);
        waitingListId = "FAKE-LIST";

        assertThat(submit(rendering(), "FAKE-WL-ID")).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        verify(waitingListAvailability).isSelectable(isNull(), eq(-1));
        verify(demographics, never()).save(any(Demographic.class));
        verifyNoInteractions(waitingListRows);
    }

    @Test
    void shouldPutTheNewPatientOnTheList_whenTheListIsOffered() {
        WaitingListDao waitingListRows = mock(WaitingListDao.class);
        registerMock(WaitingListDao.class, waitingListRows);
        when(waitingListAvailability.isSelectable(isNull(), eq(12))).thenReturn(true);
        waitingListId = "12";
        fields.put("waiting_list_referral_date", "2026-03-15");

        assertThat(submit(rendering(), "FAKE-WL-OK")).isEqualTo(REGISTERED);
        verify(demographics).save(any(Demographic.class));
        ArgumentCaptor<io.github.carlos_emr.carlos.commn.model.WaitingList> persisted =
                ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.WaitingList.class);
        verify(waitingListRows).persist(persisted.capture());
        assertThat(persisted.getValue().getListId()).isEqualTo(12);
        assertThat(persisted.getValue().getDemographicNo()).isEqualTo(321);
        assertThat(persisted.getValue().getOnListSince()).isEqualTo("2026-03-15");
        verify(waitingListRows).findByWaitingListIdForUpdate(12);
    }

    @Test
    void shouldSkipDuplicateLookup_whenTrimmedHinIsFiveOrFewerChars() {
        fields.put("hin", "  12345  ");

        assertThat(submit(rendering(), "FAKE-HIN-SHORT")).isEqualTo(REGISTERED);
        verify(demographics, never()).searchByHealthCard(anyString());
        verify(demographics).save(any(Demographic.class));
    }

    @Test
    void shouldIgnoreVersion66AndMergedHolders_whenCheckingDuplicateHin() {
        Demographic newborn = new Demographic(71);
        newborn.setVer("66");
        Demographic merged = new Demographic(72);
        merged.setPatientStatus("MERGED");
        Demographic mergedViaResolver = new Demographic(73);
        when(mergeResolver.findHead(73)).thenReturn(99);
        when(demographics.searchByHealthCard("9876543225"))
                .thenReturn(List.of(newborn, merged, mergedViaResolver));
        fields.put("hin", "  9876543225  ");

        assertThat(submit(rendering(), "FAKE-HIN-SKIP")).isEqualTo(REGISTERED);
        verify(demographics).searchByHealthCard("9876543225");
        verify(demographics).save(any(Demographic.class));
    }

    /** Issue #5128: the saved patient keeps Name Used whole in the alias; pref_name holds what fits. */
    private Demographic savedWithNameUsed(String value) {
        nameUsed = value;
        assertThat(submit(rendering(), "FAKE-NAMEUSED")).isEqualTo(REGISTERED);
        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        return saved.getValue();
    }

    // getPrefName() answers the alias first, so read the value pref_name is written from.
    private static String storedPrefName(Demographic demographic) {
        try {
            java.lang.reflect.Field field = Demographic.class.getDeclaredField("prefName");
            field.setAccessible(true);
            return (String) field.get(demographic);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void shouldKeepNameUsedWholeInAlias_whenItIsThirtyOneCharacters() {
        String value = "A".repeat(30) + "B";

        Demographic saved = savedWithNameUsed(value);

        assertThat(saved.getAlias()).isEqualTo(value);
        assertThat(storedPrefName(saved)).isEqualTo("A".repeat(30));
    }

    @Test
    void shouldKeepNameUsedWholeInAlias_whenItIsSeventyCharacters() {
        String value = "C".repeat(Demographic.ALIAS_MAX_LENGTH);

        Demographic saved = savedWithNameUsed(value);

        assertThat(saved.getAlias()).isEqualTo(value);
        assertThat(storedPrefName(saved)).isEqualTo("C".repeat(Demographic.PREF_NAME_MAX_LENGTH));
    }

    @Test
    void shouldStoreEmptyPrefName_whenNoNameUsedIsSent() {
        Demographic saved = savedWithNameUsed(null);

        assertThat(storedPrefName(saved)).isEmpty();
    }

    @Test
    void shouldAskAgain_whenTheDateOfTheStatusIsNoDay() {
        fields.put("patient_status_date", "2026-02-31");

        assertThat(submit(rendering(), "FAKE")).isEqualTo(FORM_AGAIN);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("fieldLengthValidationErrors"))
                .isEqualTo(List.of("Patient Status Date is not a valid calendar date."));
        verify(demographics, never()).save(any(Demographic.class));
    }
}
