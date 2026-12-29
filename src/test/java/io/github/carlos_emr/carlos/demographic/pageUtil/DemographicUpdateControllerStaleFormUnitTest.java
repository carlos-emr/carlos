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

import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import java.util.Set;
import org.assertj.core.groups.Tuple;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.test.util.ReflectionTestUtils;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.model.DemographicArchive;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicEditVersion.Difference;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.provider.model.PreventionManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.waitinglist.WaitingList;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import io.github.carlos_emr.carlos.waitinglist.util.WLWaitingListUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for the stale-form protection of {@link DemographicUpdateController} (issue #4225): a
 * Master Record form rendered before another user's save is refused with HTTP 409 and writes
 * nothing, a current form saves, and extension rows are matched to the patient's rows by key.
 *
 * @since 2026-10-15
 */
@Tag("unit")
@Tag("demographic")
@DisplayName("DemographicUpdateController stale forms")
class DemographicUpdateControllerStaleFormUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 123;

    private final DemographicMergeResolver merges = mock(DemographicMergeResolver.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicDao demographics = mock(DemographicDao.class);
    private final DemographicExtDao extensions = mock(DemographicExtDao.class);
    private final DemographicCustDao customs = mock(DemographicCustDao.class);
    private final DemographicArchiveDao archives = mock(DemographicArchiveDao.class);
    private final DemographicExtArchiveDao extensionArchives = mock(DemographicExtArchiveDao.class);
    private final PatientConsentManager consents = mock(PatientConsentManager.class);
    private final PreventionManager preventions = mock(PreventionManager.class);
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private MockedStatic<LoggedInInfo> sessions;
    private MockedStatic<OtherIdManager> otherIds;
    private MockedStatic<WaitingList> waitingLists;

    /** A no-op transaction manager that records how each transaction ended. */
    static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        int commits;
        int rollbacks;

        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { commits++; }
        @Override protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }

    @BeforeEach
    void setUpAction() {
        registerMock(SecurityInfoManager.class, security);
        registerMock(DemographicDao.class, demographics);
        registerMock(DemographicExtDao.class, extensions);
        registerMock(DemographicCustDao.class, customs);
        registerMock(DemographicArchiveDao.class, archives);
        registerMock(DemographicExtArchiveDao.class, extensionArchives);
        registerMock(DemographicMergeResolver.class, merges);
        when(merges.findHead(PATIENT)).thenReturn(PATIENT);
        when(merges.isMergedAway(any(Demographic.class))).thenCallRealMethod();
        registerMock(WaitingListDao.class, mock(WaitingListDao.class));
        registerMock(OscarAppointmentDao.class, mock(OscarAppointmentDao.class));
        registerMock(PatientConsentManager.class, consents);
        registerMock(PreventionManager.class, preventions);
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

        when(info.getLoggedInProviderNo()).thenReturn("999998");
        org.mockito.Mockito.lenient().when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(PATIENT))).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), nullable(String.class))).thenReturn(true);
        when(consents.getActiveConsentTypes()).thenReturn(List.of());
        when(archives.archiveRecord(any(Demographic.class))).thenReturn(5L);

        request.setMethod("POST");
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographic_no", String.valueOf(PATIENT));
        request.setParameter("last_name", "FAKE-PATIENT");
        request.setParameter("first_name", "Check");
        request.setParameter("city", "CITY-A");
        request.setParameter("phone", "");
        request.setParameter("demo_cell", "555-0100");
        // A form rendered before the extension rows existed, or a tampered one, names another id.
        request.setParameter("demo_cell_id", "999");
        request.setParameter("CSRF-TOKEN", "token-from-the-form");
    }

    @AfterEach
    void tearDownAction() {
        for (MockedStatic<?> mocked : new MockedStatic<?>[]{waitingLists, otherIds, sessions}) {
            if (mocked != null) mocked.close();
        }
    }

    /** The patient as the database holds it; each call returns a fresh copy, as a new read would. */
    private static Demographic stored(String phone) {
        Demographic demographic = new Demographic(PATIENT);
        demographic.setLastName("FAKE-PATIENT");
        demographic.setFirstName("Check");
        demographic.setCity("Toronto");
        demographic.setPhone(phone);
        demographic.setLastUpdateUser("999998");
        demographic.setLastUpdateDate(new Date(1_700_000_000_000L));
        return demographic;
    }

    @Test
    void partialEditPreservesExistingEmailConsentUntilExplicitlyCleared() {
        Demographic patient = stored("555-0100");
        patient.setConsentToUseEmailForCare(Boolean.FALSE);
        var action = newController(DemographicUpdateController.class);
        ReflectionTestUtils.invokeMethod(action, "applyForm", request, patient, "999998");
        assertThat(patient.getConsentToUseEmailForCare()).isFalse();
        request.setParameter("consentToUseEmailForCare", "unset");
        ReflectionTestUtils.invokeMethod(action, "applyForm", request, patient, "999998");
        assertThat(patient.getConsentToUseEmailForCare()).isNull();
    }

    private static Map<String, String> storedExtensions() {
        Map<String, String> rows = new HashMap<>();
        rows.put("demo_cell", "555-0100");
        rows.put("demo_cell_id", "77");
        return rows;
    }

    private static DemographicCust storedCust() {
        DemographicCust cust = new DemographicCust();
        cust.setId(PATIENT);
        cust.setAlert("");
        cust.setNotes("<unotes></unotes>");
        return cust;
    }

    /** The database now: session B saved the phone number after session A's form was rendered. */
    private void databaseAfterAnotherSave() {
        when(demographics.getDemographic(String.valueOf(PATIENT))).thenAnswer(inv -> stored("555-0187"));
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> stored("555-0187"));
        when(extensions.getAllValuesForDemo(PATIENT)).thenAnswer(inv -> storedExtensions());
        when(customs.find(PATIENT)).thenAnswer(inv -> storedCust());
        DemographicExt cell = new DemographicExt(77, "999998", PATIENT, "demo_cell", "555-0100");
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(new ArrayList<>(List.of(cell)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad", "2147483647"})
    void invalidOrMissingPatientDoesNotWriteOrRevealThePatientNumber(String number) throws Exception {
        if ("2147483647".equals(number)) {
            when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(Integer.MAX_VALUE))).thenReturn(true);
        }
        request.setParameter("demographic_no", number);
        var action = newController(DemographicUpdateController.class);
        PageMessages messages = PageRequests.messages();
        assertThat(action.execute(request, response, messages)).isEqualTo("error");
        assertThat(messages.errors()).hasSize(1).noneMatch(message -> message.contains(number));
        verify(demographics, never()).save(any(Demographic.class));
    }

    @Test
    void staleSubmissionWithoutHomePhoneStillRequiresReview() throws Exception {
        databaseAfterAnotherSave();
        request.removeParameter("phone");
        request.setParameter(DemographicEditVersion.PARAMETER, "a".repeat(64));
        assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("conflict");
        verify(demographics, never()).save(any(Demographic.class));
    }

    @Test
    void shouldRefuseAndWriteNothing_whenTheFormWasRenderedBeforeAnotherSave() throws Exception {
        String renderedVersion = DemographicEditVersion.of(stored(""), storedExtensions(), storedCust());
        databaseAfterAnotherSave();
        request.setParameter(DemographicEditVersion.PARAMETER, renderedVersion);

        String result = newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(result).isEqualTo("conflict");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(demographics, never()).save(any(Demographic.class));
        verify(extensions, never()).saveEntity(any(DemographicExt.class));
        verify(archives, never()).archiveRecord(any(Demographic.class));
        verify(customs, never()).merge(any(DemographicCust.class));
        verify(consents, never()).getActiveConsentTypes();
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
    }

    @Test
    void shouldCompareThePostedPhonePreference_beforeOfferingToReplayAStaleSave() throws Exception {
        databaseAfterAnotherSave();
        request.setParameter(DemographicEditVersion.PARAMETER, DemographicEditVersion.of(stored(""),
                Map.of("phone_preference", "home"), storedCust()));
        when(extensions.getAllValuesForDemo(PATIENT)).thenReturn(Map.of("phone_preference", "work"));
        request.setParameter("phone", "416-555-0100");
        request.setParameter("phone2", "416-555-0101");
        request.setParameter("phonePreferenceControls", "true");
        request.setParameter("homePreferred", "on");

        assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("conflict");
        @SuppressWarnings("unchecked")
        List<Difference> differences = (List<Difference>) request.getAttribute("conflictDifferences");
        assertThat(differences).extracting(Difference::name, Difference::yours, Difference::current)
                .contains(Tuple.tuple("phone_preference", "home", "work"));

        request.removeParameter("homePreferred");
        assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("conflict");
        @SuppressWarnings("unchecked")
        List<Difference> clearing = (List<Difference>) request.getAttribute("conflictDifferences");
        assertThat(clearing).extracting(Difference::name, Difference::yours, Difference::current)
                .contains(Tuple.tuple("phone_preference", "", "work"));
        verify(demographics, never()).save(any(Demographic.class));
    }

    @Test
    void shouldKeepTheRefusedEntriesAndTheCurrentValues_forTheConflictPage() throws Exception {
        String renderedVersion = DemographicEditVersion.of(stored(""), storedExtensions(), storedCust());
        databaseAfterAnotherSave();
        request.setParameter(DemographicEditVersion.PARAMETER, renderedVersion);

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        @SuppressWarnings("unchecked")
        List<Difference> differences = (List<Difference>) request.getAttribute("conflictDifferences");
        assertThat(differences).extracting(Difference::labelKey, Difference::yours, Difference::current)
                .contains(Tuple.tuple("demographic.demographiceditdemographic.formCity", "CITY-A", "Toronto"),
                        Tuple.tuple("demographic.demographiceditdemographic.formPhoneH", "", "555-0187"));
        assertThat(request.getAttribute("conflictVersion"))
                .isEqualTo(DemographicEditVersion.of(stored("555-0187"), storedExtensions(), storedCust()));
        @SuppressWarnings("unchecked")
        List<String[]> draft = (List<String[]>) request.getAttribute("conflictDraft");
        assertThat(draft).extracting(entry -> entry[0])
                .contains("city", "demo_cell", "demographic_no")
                .doesNotContain("CSRF-TOKEN", DemographicEditVersion.PARAMETER);
        assertThat(draft).anySatisfy(entry -> assertThat(entry).containsExactly("city", "CITY-A"));
    }

    @Test
    void shouldSaveUnderTheLock_whenTheFormIsCurrent() throws Exception {
        databaseAfterAnotherSave();
        request.setParameter("phone", "555-0187");
        request.setParameter(DemographicEditVersion.PARAMETER,
                DemographicEditVersion.of(stored("555-0187"), storedExtensions(), storedCust()));

        String result = newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(result).isNull();
        assertThat(response.getRedirectedUrl()).endsWith("/demographic/DemographicEdit?demographic_no=" + PATIENT);
        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        assertThat(saved.getValue().getCity()).isEqualTo("CITY-A");
        assertThat(saved.getValue().getPhone()).isEqualTo("555-0187");
        verify(demographics).findForUpdate(PATIENT);
        assertThat(transactions.commits).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldConfirmCommittedUpdateWithoutRedirect_whenChartCannotReopen(boolean unavailable) throws Exception {
        databaseAfterAnotherSave();
        if (unavailable) {
            when(merges.findHead(PATIENT)).thenThrow(new IllegalStateException("lookup unavailable"));
        } else {
            when(merges.findHead(PATIENT)).thenReturn(null);
        }

        String result = newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(result).isEqualTo("success");
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(request.getAttribute("demographicNo")).isEqualTo(Integer.toString(PATIENT));
        assertThat(transactions.commits).isEqualTo(1);
        verify(demographics).save(any(Demographic.class));
    }

    @Test
    void shouldKeepListConfirmationInsteadOfReopening_whenAWaitingListWasSelected() throws Exception {
        databaseAfterAnotherSave();
        var available = mock(WaitingListAvailabilityService.class);
        registerMock(WaitingListAvailabilityService.class, available);
        when(available.isSelectable(null, 12)).thenReturn(true);
        request.setParameter("list_id", "12");
        request.setParameter("waiting_list_note", "Follow up");
        request.setParameter("waiting_list_referral_date", "2026-01-02");

        try (var lists = mockStatic(WLWaitingListUtil.class)) {
            assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("success");
            lists.verify(() -> WLWaitingListUtil.updateWaitingListRecord("12", "Follow up",
                    Integer.toString(PATIENT), "2026-01-02"));
        }
        assertThat(request.getAttribute("addToWl")).isEqualTo(true);
        assertThat(request.getAttribute("wlNote")).isEqualTo("Follow up");
        assertThat(request.getAttribute("wlReferralDate")).isEqualTo("2026-01-02");
        assertThat(response.getRedirectedUrl()).isNull();
        verify(merges, never()).findHead(anyInt());
        assertThat(transactions.commits).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"05/02/2026", "02-05-2026", "2026-02-31"})
    void shouldRefuseBeforeAnyWrite_whenTheWaitingListDateIsNotACalendarDate(String date) throws Exception {
        databaseAfterAnotherSave();
        var available = mock(WaitingListAvailabilityService.class);
        registerMock(WaitingListAvailabilityService.class, available);
        when(available.isSelectable(null, 12)).thenReturn(true);
        request.setParameter("list_id", "12");
        request.setParameter("waiting_list_referral_date", date);

        assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("validationError");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("invalidWaitingListDate")).isEqualTo(true);
        verify(demographics, never()).save(any(Demographic.class));
        assertThat(transactions.commits).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"fixture", "deleteConsent_fixture", "duplicate"})
    void shouldRejectInvalidConsentBeforeAnyWrite(String field) throws Exception {
        databaseAfterAnotherSave();
        var first = new ConsentType();
        first.setId(1);
        first.setType("valid");
        var second = new ConsentType();
        second.setId(2);
        second.setType("fixture");
        when(consents.getActiveConsentTypes()).thenReturn(List.of(first, second));
        request.setParameter("valid", "1");
        if ("duplicate".equals(field)) {
            request.setParameter("fixture", new String[]{"0", "1"});
        } else {
            request.setParameter(field, "invalid");
        }
        var config = mock(CarlosProperties.class);
        when(config.getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")).thenReturn(true);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("validationError");
        }
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("invalidConsent")).isEqualTo(Boolean.TRUE);
        verify(demographics, never()).save(any(Demographic.class));
        verify(consents, never()).addEditConsentRecord(any(), anyInt(), anyInt(), anyBoolean(), anyBoolean());
        verify(consents, never()).deleteConsent(any(), anyInt(), anyInt());
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isOne();
    }

    @Test
    void shouldRollBackUpdate_whenConsentCannotBeRecorded() {
        databaseAfterAnotherSave();
        var type = new ConsentType();
        type.setId(1);
        type.setType("fixture");
        when(consents.getActiveConsentTypes()).thenReturn(List.of(type));
        when(consents.addEditConsentRecord(info, PATIENT, 1, true, true)).thenReturn(false);
        request.setParameter("fixture", "1");
        var config = mock(CarlosProperties.class);
        when(config.getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")).thenReturn(true);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            var update = newController(DemographicUpdateController.class);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> update.execute(request, response, PageRequests.messages()))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("Consent");
        }
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isOne();
        verify(demographics, never()).save(any(Demographic.class));
    }

    @Test
    void shouldRetainConsentProcessing_whenReopeningIsUnavailableAfterCommit() throws Exception {
        databaseAfterAnotherSave();
        var types = new ArrayList<ConsentType>();
        for (int id = 1; id <= 5; id++) {
            var type = new ConsentType();
            type.setId(id);
            type.setType("fixture" + id);
            types.add(type);
        }
        when(consents.getActiveConsentTypes()).thenReturn(types);
        when(consents.addEditConsentRecord(info, PATIENT, 1, true, false)).thenReturn(true);
        when(consents.addEditConsentRecord(info, PATIENT, 2, true, true)).thenReturn(true);
        when(merges.findHead(PATIENT)).thenReturn(null);
        request.setParameter("usSignedOrig", "0");
        request.setParameter("fixture1", "0");
        request.setParameter("fixture2", "1");
        request.setParameter("deleteConsent_fixture3", "1");
        request.setParameter("deleteConsent_fixture4", "0");
        request.setParameter("deleteConsent_fixture2", "1");
        var config = mock(CarlosProperties.class);
        when(config.getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")).thenReturn(true);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("success");
        }
        verify(consents).addEditConsentRecord(info, PATIENT, 1, true, false);
        verify(consents).addEditConsentRecord(info, PATIENT, 2, true, true);
        verify(consents).deleteConsent(info, PATIENT, 3);
        verify(consents, never()).deleteConsent(info, PATIENT, 4);
        verify(consents, never()).addEditConsentRecord(info, PATIENT, 5, true, false);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void omittedIdentityFieldsSurviveButAnExplicitBlankClearsTheValue() throws Exception {
        databaseAfterAnotherSave();
        request.setParameter("ethnicity", "");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<DemographicExt> saved = ArgumentCaptor.forClass(DemographicExt.class);
        verify(extensions, atLeastOnce()).saveEntity(saved.capture());
        assertThat(saved.getAllValues()).extracting(DemographicExt::getKey).doesNotContain("aboriginal");
        assertThat(saved.getAllValues()).filteredOn(row -> "ethnicity".equals(row.getKey()))
                .singleElement().extracting(DemographicExt::getValue).isEqualTo("");
    }

    @Test
    void shouldKeepStoredAnswers_whenPrimaryCareAndEmploymentSelectsAreNotShown() throws Exception {
        databaseAfterAnotherSave();
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(new ArrayList<>(List.of(
                new DemographicExt(77, "999998", PATIENT, "demo_cell", "555-0100"),
                new DemographicExt(81, "999998", PATIENT, "HasPrimaryCarePhysician", "Yes"),
                new DemographicExt(82, "999998", PATIENT, "EmploymentStatus", "FAKE-EMPLOYED"))));

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<DemographicExt> saved = ArgumentCaptor.forClass(DemographicExt.class);
        verify(extensions, atLeastOnce()).saveEntity(saved.capture());
        assertThat(saved.getAllValues()).extracting(DemographicExt::getKey)
                .doesNotContain("HasPrimaryCarePhysician", "EmploymentStatus");
        // The save's history records the kept answers, not a blank.
        ArgumentCaptor<DemographicExtArchive> archived = ArgumentCaptor.forClass(DemographicExtArchive.class);
        verify(extensionArchives, atLeastOnce()).saveEntity(archived.capture());
        assertThat(archived.getAllValues())
                .filteredOn(row -> Set.of("HasPrimaryCarePhysician", "EmploymentStatus").contains(row.getKey()))
                .extracting(DemographicExtArchive::getKey, DemographicExtArchive::getValue)
                .containsExactlyInAnyOrder(Tuple.tuple("HasPrimaryCarePhysician", "Yes"),
                        Tuple.tuple("EmploymentStatus", "FAKE-EMPLOYED"));
    }

    /** The public health unit, which a clinic can hide, and three values only an import or older data fills. */
    @Test
    void shouldKeepStoredValues_whenTheFormDoesNotShowThem() throws Exception {
        Map<String, String> unshown = Map.of("PHU", "2226", "area", "FAKE-AREA", "given_consent", "Y", "primaryEMR", "1");
        databaseAfterAnotherSave();
        List<DemographicExt> rows = new ArrayList<>(List.of(
                new DemographicExt(77, "999998", PATIENT, "demo_cell", "555-0100")));
        unshown.forEach((key, value) -> rows.add(new DemographicExt(90 + rows.size(), "999998", PATIENT, key, value)));
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(rows);

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<DemographicExt> saved = ArgumentCaptor.forClass(DemographicExt.class);
        verify(extensions, atLeastOnce()).saveEntity(saved.capture());
        assertThat(saved.getAllValues()).extracting(DemographicExt::getKey).doesNotContainAnyElementsOf(unshown.keySet());
        ArgumentCaptor<DemographicExtArchive> archived = ArgumentCaptor.forClass(DemographicExtArchive.class);
        verify(extensionArchives, atLeastOnce()).saveEntity(archived.capture());
        Map<String, String> history = new HashMap<>();
        archived.getAllValues().stream().filter(row -> unshown.containsKey(row.getKey()))
                .forEach(row -> history.put(row.getKey(), row.getValue()));
        assertThat(history).isEqualTo(unshown);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "2236"})
    void shouldSaveThePublicHealthUnit_whenItsListIsPosted(String chosen) throws Exception {
        databaseAfterAnotherSave();
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(new ArrayList<>(List.of(
                new DemographicExt(77, "999998", PATIENT, "demo_cell", "555-0100"),
                new DemographicExt(90, "999998", PATIENT, "PHU", "2226"))));
        request.setParameter("PHU", chosen);

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<DemographicExt> saved = ArgumentCaptor.forClass(DemographicExt.class);
        verify(extensions, atLeastOnce()).saveEntity(saved.capture());
        assertThat(saved.getAllValues()).filteredOn(row -> "PHU".equals(row.getKey())).singleElement()
                .extracting(DemographicExt::getId, DemographicExt::getValue).containsExactly(90, chosen);
    }

    @Test
    void shouldSaveTheChosenAnswers_whenPrimaryCareAndEmploymentSelectsAreShown() throws Exception {
        databaseAfterAnotherSave();
        request.setParameter("HasPrimaryCarePhysician", "Yes");
        request.setParameter("EmploymentStatus", "N/A");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<DemographicExt> saved = ArgumentCaptor.forClass(DemographicExt.class);
        verify(extensions, atLeastOnce()).saveEntity(saved.capture());
        assertThat(saved.getAllValues()).filteredOn(row -> "HasPrimaryCarePhysician".equals(row.getKey()))
                .singleElement().extracting(DemographicExt::getValue).isEqualTo("Yes");
        assertThat(saved.getAllValues()).filteredOn(row -> "EmploymentStatus".equals(row.getKey()))
                .singleElement().extracting(DemographicExt::getValue).isEqualTo("N/A");
    }

    @ParameterizedTest
    @ValueSource(strings = {"6045550123", "(604) 555-0123", "1-604-555-0123 x22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String phone) throws Exception {
        databaseAfterAnotherSave();
        request.setParameter("phone", phone);
        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        assertThat(ReflectionTestUtils.getField(saved.getValue(), "phone"))
                .isEqualTo("+16045550123" + (phone.endsWith("22") ? ";ext=22" : ""));
    }

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() throws Exception {
        databaseAfterAnotherSave();
        request.setParameter("demo_cell", "604-555-0123 (mom)");
        assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("phoneError");
        assertThat(request.getParameter("demo_cell")).isEqualTo("604-555-0123 (mom)");
        assertThat(request.getAttribute("phoneFormErrors")).isEqualTo(Map.of("demo_cell", "phone.error.noteBesideNumber"));
        verify(demographics).findForUpdate(PATIENT);
        verify(demographics, never()).save(any(Demographic.class));
        verify(extensions, never()).saveEntity(any());
        Mockito.verifyNoInteractions(archives, extensionArchives, consents);
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        databaseAfterAnotherSave();
        Demographic current = Mockito.spy(stored("Legacy desk"));
        ReflectionTestUtils.setField(current, "phone2", null);
        when(demographics.findForUpdate(PATIENT)).thenReturn(current);
        request.setParameter("phone", "Legacy desk");
        request.setParameter("phone2", "");
        request.setParameter("demo_cell", "");
        request.setParameter("hPhoneExt", "");
        request.setParameter("wPhoneExt", "");
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(List.of());
        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        verify(demographics).save(current);
        verify(current, never()).setPhone(any());
        verify(current, never()).setPhone2(any());
        assertThat(ReflectionTestUtils.getField(current, "phone2")).isNull();
        var contactKeys = Set.of("demo_cell", "hPhoneExt", "wPhoneExt");
        verify(extensions, never()).saveEntity(ArgumentMatchers.argThat(row ->
                contactKeys.contains(row.getKey())));
        verify(extensionArchives, never()).saveEntity(ArgumentMatchers.argThat(row ->
                contactKeys.contains(row.getKey())));
    }

    @Test
    void shouldPreserveTheDisabledHomeBox_whenItWasOmitted() throws Exception {
        databaseAfterAnotherSave();
        request.removeParameter("phone");
        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        assertThat(saved.getValue().getPhone()).isEqualTo("555-0187");
    }

    @Test
    void shouldRefuseThePreferenceWithoutTouchingTheChart_whenTheDatabaseFindsANonExactKey() throws Exception {
        databaseAfterAnotherSave();
        var legacy = new DemographicExt(79, "999998", PATIENT, "PHONE_PREFERENCE", "legacy data");
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(List.of(legacy));
        when(extensions.getLatestDemographicExt(PATIENT, "phone_preference")).thenReturn(legacy);
        request.setParameter("phone", "604-555-0123");
        request.removeParameter("demo_cell");
        request.setParameter("homePreferred", "on");
        request.setParameter("phonePreferenceControls", "true");

        assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("phoneError");
        assertThat(request.getAttribute("phoneFormErrors"))
                .isEqualTo(Map.of("phone_preference", "phone.error.preferenceKeyConflict"));
        assertThat(legacy.getKey()).isEqualTo("PHONE_PREFERENCE");
        assertThat(legacy.getValue()).isEqualTo("legacy data");
        verify(demographics, never()).save(any(Demographic.class));
        verify(extensions, never()).saveEntity(any());
    }

    @Test
    void shouldClearAnEditableWorkPreference_whenTheCellFieldIsDisabled() throws Exception {
        databaseAfterAnotherSave();
        var selected = new DemographicExt(79, "999998", PATIENT, "phone_preference", "work");
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(List.of(selected));
        request.setParameter("phonePreferenceControls", "true");
        request.setParameter("phone", "555-0187");
        request.setParameter("phone2", "");
        request.removeParameter("demo_cell");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(selected.getValue()).isEmpty();
        verify(extensions).saveEntity(selected);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldLeaveASelectedLegacyPlaceholderAlone_untilTheNumberIsExplicitlyCleared(boolean clear) throws Exception {
        databaseAfterAnotherSave();
        var selected = new DemographicExt(79, "999998", PATIENT, "phone_preference", "cell");
        var cell = new DemographicExt(80, "999998", PATIENT, "demo_cell", "old text");
        ReflectionTestUtils.setField(cell, "value", "none");
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(List.of(selected, cell));
        request.setParameter("phonePreferenceControls", "true");
        request.setParameter("cellPreferred", "on");
        request.setParameter("phone", "555-0187");
        request.setParameter("demo_cell", clear ? "" : "none");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        verify(extensions, org.mockito.Mockito.times(clear ? 1 : 0)).saveEntity(selected);
        assertThat(selected.getValue()).isEqualTo(clear ? "" : "cell");
    }

    @Test
    void shouldKeepAPreferredCell_whenItsNumberAndCheckboxWereDisabled() throws Exception {
        databaseAfterAnotherSave();
        var selected = new DemographicExt(79, "999998", PATIENT, "phone_preference", "cell");
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(List.of(selected));
        request.setParameter("phonePreferenceControls", "true");
        request.setParameter("phone", "555-0187");
        request.setParameter("phone2", "");
        request.removeParameter("demo_cell");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(selected.getValue()).isEqualTo("cell");
        verify(extensions, never()).saveEntity(selected);
    }

    @Test
    void shouldReportAnExactCellKeyConflict_beforeAttemptingAnyWrite() throws Exception {
        databaseAfterAnotherSave();
        var legacy = new DemographicExt(79, "999998", PATIENT, "DEMO_CELL", "legacy data");
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(List.of(legacy));
        when(extensions.getLatestDemographicExt(PATIENT, "demo_cell")).thenReturn(legacy);
        request.setParameter("phone", "555-0187");
        request.setParameter("demo_cell", "416-555-0100");

        assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("phoneError");
        assertThat(request.getAttribute("phoneFormErrors"))
                .isEqualTo(Map.of("demo_cell", "phone.error.contactKeyConflict"));
        verify(extensions, never()).saveEntity(any());
    }

    @Test
    void shouldArchiveEveryPhoneInFull_whenOnlyTheCityWasEdited() throws Exception {
        databaseAfterAnotherSave();
        Demographic locked = stored("6045550123 x1234567890");
        locked.setPhone2("+44 1632 960123");
        when(demographics.findForUpdate(PATIENT)).thenReturn(locked);
        DemographicExt ext = new DemographicExt(79, "999998", PATIENT, "hPhoneExt", "22");
        DemographicExt cell = new DemographicExt(77, "999998", PATIENT, "demo_cell", "legacy cell");
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(List.of(ext, cell));
        request.removeParameter("phone");
        request.setParameter("demo_cell", "legacy cell");
        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        ArgumentCaptor<Demographic> snapshot = ArgumentCaptor.forClass(Demographic.class);
        verify(archives).archiveRecord(snapshot.capture());
        var history = new DemographicArchive(snapshot.getValue());
        assertThat(history.getPhone()).isEqualTo("604-555-0123 ext. 1234567890");
        assertThat(history.getPhone2()).isEqualTo("+44 1632 960123");
        ArgumentCaptor<DemographicExtArchive> rows = ArgumentCaptor.forClass(DemographicExtArchive.class);
        verify(extensionArchives, atLeastOnce()).saveEntity(rows.capture());
        assertThat(rows.getAllValues()).extracting(DemographicExtArchive::getKey, DemographicExtArchive::getValue)
                .contains(Tuple.tuple("demo_cell", "legacy cell"),
                        Tuple.tuple("hPhoneExt", "22"));
    }

    @Test
    void shouldArchiveThePhysicalExtra_whenTheFormFixesACellNumber() throws Exception {
        databaseAfterAnotherSave();
        var originals = Mockito.mock(PhoneOriginalDao.class);
        registerMock(PhoneOriginalDao.class, originals);
        request.setParameter("demo_cell", "604=555-0123");
        Mockito.doAnswer(inv -> {
            assertThat(TransactionSynchronizationManager
                    .isActualTransactionActive()).isTrue();
            List<PhoneOriginalRow> fixes = inv.getArgument(0);
            assertThat(fixes).singleElement().satisfies(fix -> {
                assertThat(fix.field()).isEqualTo("demo_cell");
                assertThat(fix.rowKey()).isEqualTo("77");
                assertThat(fix.before()).isEqualTo("604=555-0123");
                assertThat(fix.after()).isEqualTo("+16045550123");
            });
            return null;
        }).when(originals).save(any(), ArgumentMatchers.eq("77"));
        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        verify(originals).save(any(), ArgumentMatchers.eq("77"));
    }

    @Test
    void shouldMatchExtensionRowsByKey_neverByThePostedId() throws Exception {
        databaseAfterAnotherSave();
        request.setParameter("demo_cell", "6045550199");
        request.setParameter("hPhoneExt", "33");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<DemographicExt> saved = ArgumentCaptor.forClass(DemographicExt.class);
        verify(extensions, atLeastOnce()).saveEntity(saved.capture());
        assertThat(saved.getAllValues()).filteredOn(extension -> "demo_cell".equals(extension.getKey()))
                .singleElement().satisfies(extension -> {
                    assertThat(extension.getId()).isEqualTo(77);
                    assertThat(extension.getDemographicNo()).isEqualTo(PATIENT);
                    assertThat(extension.getValue()).isEqualTo("604-555-0199");
                });
        // A key the patient has no row for yet is inserted once, as a new row.
        assertThat(saved.getAllValues()).filteredOn(extension -> "hPhoneExt".equals(extension.getKey()))
                .singleElement().satisfies(extension -> assertThat(extension.getId()).isNull());
    }

    /** The patient as stored, with values in the controls a clinic may lock (#6919). */
    private static Demographic storedWithLockableValues() {
        Demographic patient = stored("555-0187");
        patient.setLastName("FAKE-STORED");
        patient.setHin("FAKE1234");
        patient.setVer("AB");
        patient.setChartNo("FAKE-CHART");
        patient.setFamilyDoctor("<rdohip>123456</rdohip><rd>FAKE-REFERRER,Pat</rd>");
        patient.setEffDate(new Date(1_600_000_000_000L));
        patient.setHcRenewDate(new Date(1_650_000_000_000L));
        return patient;
    }

    /** A clinic configuration that locks the named Master Record controls. */
    private static CarlosProperties lockingConfiguration(String... controls) {
        CarlosProperties configuration = mock(CarlosProperties.class);
        for (String control : controls) {
            when(configuration.getProperty(eq("demographic.edit." + control), anyString())).thenReturn("disabled");
        }
        return configuration;
    }

    @Test
    void shouldKeepTheStoredValues_whenLockedControlsAreOmitted() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.getDemographic(String.valueOf(PATIENT))).thenAnswer(inv -> storedWithLockableValues());
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithLockableValues());
        when(customs.find(PATIENT)).thenAnswer(inv -> {
            DemographicCust cust = storedCust();
            cust.setNurse("999001");
            cust.setResident("999002");
            cust.setMidwife("999003");
            return cust;
        });
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(new ArrayList<>(List.of(
                new DemographicExt(77, "999998", PATIENT, "demo_cell", "555-0100"),
                new DemographicExt(80, "999998", PATIENT, "cytolNum", "FAKE-CYTOLOGY"))));
        // A browser never posts a disabled control: these arrive without any of the locked ones.
        request.removeParameter("last_name");
        request.setParameter("r_doctor_ohip", "654321");
        request.setParameter("eff_date_month", "01");
        request.setParameter("eff_date_date", "02");
        request.setParameter("resident", "");
        CarlosProperties configuration = lockingConfiguration("last_name", "hin", "ver", "chart_no", "r_doctor",
                "eff_date_year", "hc_renew_date_year", "hc_renew_date_month", "hc_renew_date_date",
                "nurse", "midwife", "cytolNum");

        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        }

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        Demographic patient = saved.getValue();
        assertThat(patient.getLastName()).isEqualTo("FAKE-STORED");
        assertThat(patient.getHin()).isEqualTo("FAKE1234");
        assertThat(patient.getVer()).isEqualTo("AB");
        assertThat(patient.getChartNo()).isEqualTo("FAKE-CHART");
        // The locked name part is kept; the editable number part takes the posted value.
        assertThat(patient.getFamilyDoctor()).isEqualTo("<rdohip>654321</rdohip><rd>FAKE-REFERRER,Pat</rd>");
        assertThat(patient.getEffDate()).isEqualTo(new Date(1_600_000_000_000L));
        assertThat(patient.getHcRenewDate()).isEqualTo(new Date(1_650_000_000_000L));
        // An unlocked control the form posted is applied as before.
        assertThat(patient.getCity()).isEqualTo("CITY-A");

        ArgumentCaptor<DemographicCust> cust = ArgumentCaptor.forClass(DemographicCust.class);
        verify(customs).merge(cust.capture());
        assertThat(cust.getValue().getNurse()).isEqualTo("999001");
        assertThat(cust.getValue().getMidwife()).isEqualTo("999003");
        assertThat(cust.getValue().getResident()).isEmpty();

        ArgumentCaptor<DemographicExt> written = ArgumentCaptor.forClass(DemographicExt.class);
        verify(extensions, atLeastOnce()).saveEntity(written.capture());
        assertThat(written.getAllValues()).extracting(DemographicExt::getKey).doesNotContain("cytolNum");
        ArgumentCaptor<DemographicExtArchive> archived = ArgumentCaptor.forClass(DemographicExtArchive.class);
        verify(extensionArchives, atLeastOnce()).saveEntity(archived.capture());
        assertThat(archived.getAllValues()).filteredOn(row -> "cytolNum".equals(row.getKey()))
                .singleElement().extracting(DemographicExtArchive::getValue).isEqualTo("FAKE-CYTOLOGY");
    }

    private static final Date ROSTERED = new Date(1_500_000_000_000L);
    private static final Date ROSTER_ENDED = new Date(1_550_000_000_000L);

    /** The stored patient, with a value behind every control of the clinic status and rostering sections. */
    private static Demographic storedWithSectionValues() {
        Demographic patient = storedWithLockableValues();
        patient.setProviderNo("999000");
        patient.setRosterStatus("TE");
        patient.setRosterEnrolledTo("999000");
        patient.setRosterDate(ROSTERED);
        patient.setRosterTerminationDate(ROSTER_ENDED);
        patient.setRosterTerminationReason("24");
        return patient;
    }

    private static DemographicCust storedCareTeam() {
        DemographicCust cust = storedCust();
        cust.setNurse("999001");
        cust.setResident("999002");
        cust.setMidwife("999003");
        return cust;
    }

    /**
     * A clinic can switch off the clinic status and the rostering section of the Master Record
     * ({@code DEMOGRAPHIC_PATIENT_CLINIC_STATUS}, {@code DEMOGRAPHIC_PATIENT_ROSTERING}); the form
     * then has none of their controls.
     */
    @Test
    void shouldKeepTheStoredValues_whenTheirSectionIsNotOnTheForm() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.getDemographic(String.valueOf(PATIENT))).thenAnswer(inv -> storedWithSectionValues());
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithSectionValues());
        when(customs.find(PATIENT)).thenAnswer(inv -> storedCareTeam());

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        Demographic patient = saved.getValue();
        assertThat(patient.getCity()).isEqualTo("CITY-A");
        assertThat(patient.getProviderNo()).isEqualTo("999000");
        assertThat(patient.getFamilyDoctor()).isEqualTo("<rdohip>123456</rdohip><rd>FAKE-REFERRER,Pat</rd>");
        assertThat(patient.getRosterStatus()).isEqualTo("TE");
        assertThat(patient.getRosterEnrolledTo()).isEqualTo("999000");
        assertThat(patient.getRosterDate()).isEqualTo(ROSTERED);
        assertThat(patient.getRosterTerminationDate()).isEqualTo(ROSTER_ENDED);
        assertThat(patient.getRosterTerminationReason()).isEqualTo("24");

        ArgumentCaptor<DemographicCust> cust = ArgumentCaptor.forClass(DemographicCust.class);
        verify(customs).merge(cust.capture());
        assertThat(cust.getValue().getNurse()).isEqualTo("999001");
        assertThat(cust.getValue().getResident()).isEqualTo("999002");
        assertThat(cust.getValue().getMidwife()).isEqualTo("999003");
    }

    @Test
    void shouldClearTheStoredValues_whenTheSectionIsShownAndEmptied() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.getDemographic(String.valueOf(PATIENT))).thenAnswer(inv -> storedWithSectionValues());
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithSectionValues());
        when(customs.find(PATIENT)).thenAnswer(inv -> storedCareTeam());
        for (String control : List.of("provider_no", "nurse", "midwife", "resident", "r_doctor", "r_doctor_ohip",
                "roster_status", "roster_enrolled_to", "roster_termination_reason",
                "roster_date_year", "roster_date_month", "roster_date_day", "roster_termination_date_year",
                "roster_termination_date_month", "roster_termination_date_day")) {
            request.setParameter(control, "");
        }

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        Demographic patient = saved.getValue();
        assertThat(patient.getProviderNo()).isNullOrEmpty();
        assertThat(patient.getFamilyDoctor()).isEqualTo("<rdohip></rdohip><rd></rd>");
        assertThat(patient.getRosterStatus()).isEmpty();
        assertThat(patient.getRosterEnrolledTo()).isNullOrEmpty();
        assertThat(patient.getRosterDate()).isNull();
        assertThat(patient.getRosterTerminationDate()).isNull();
        assertThat(patient.getRosterTerminationReason()).isNullOrEmpty();

        ArgumentCaptor<DemographicCust> cust = ArgumentCaptor.forClass(DemographicCust.class);
        verify(customs).merge(cust.capture());
        assertThat(cust.getValue().getNurse()).isEmpty();
        assertThat(cust.getValue().getResident()).isEmpty();
        assertThat(cust.getValue().getMidwife()).isEmpty();
    }

    @Test
    void shouldKeepTheWholeReferralDoctor_whenBothOfItsControlsAreLocked() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.getDemographic(String.valueOf(PATIENT))).thenAnswer(inv -> storedWithLockableValues());
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithLockableValues());

        CarlosProperties configuration = lockingConfiguration("r_doctor", "r_doctor_ohip");

        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        }

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        assertThat(saved.getValue().getFamilyDoctor()).isEqualTo("<rdohip>123456</rdohip><rd>FAKE-REFERRER,Pat</rd>");
    }

    @Test
    void shouldKeepTheStoredReferralNumber_whenOnlyItsControlIsLocked() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithLockableValues());
        request.setParameter("r_doctor", "FAKE-NEWREF,Sam");
        CarlosProperties configuration = lockingConfiguration("r_doctor_ohip");

        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        }

        // The locked number is kept; the editable name part takes the posted value.
        assertThat(savedFamilyDoctor()).isEqualTo("<rdohip>123456</rdohip><rd>FAKE-NEWREF,Sam</rd>");
    }

    @Test
    void shouldSaveThePostedDates_whenNoPartOfThemIsLocked() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithLockableValues());
        request.setParameter("eff_date_year", "2026");
        request.setParameter("eff_date_month", "03");
        request.setParameter("eff_date_date", "04");
        request.setParameter("hc_renew_date_year", "2027");
        request.setParameter("hc_renew_date_month", "05");
        request.setParameter("hc_renew_date_date", "06");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("yyyy-MM-dd");
        assertThat(day.format(saved.getValue().getEffDate())).isEqualTo("2026-03-04");
        assertThat(day.format(saved.getValue().getHcRenewDate())).isEqualTo("2027-05-06");
    }

    @ParameterizedTest
    @ValueSource(strings = {"eff_date_month", "eff_date_date", "hc_renew_date_month", "hc_renew_date_date"})
    void shouldKeepTheWholeStoredDate_whenOnePartOfItIsLocked(String lockedPart) throws Exception {
        databaseAfterAnotherSave();
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithLockableValues());
        // The browser posts the date's other two parts and leaves out the locked one.
        for (String part : List.of("eff_date_year", "eff_date_month", "eff_date_date",
                "hc_renew_date_year", "hc_renew_date_month", "hc_renew_date_date")) {
            if (!part.equals(lockedPart)) {
                request.setParameter(part, part.endsWith("year") ? "2030" : "01");
            }
        }
        CarlosProperties configuration = lockingConfiguration(lockedPart);

        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        }

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        Date stored = lockedPart.startsWith("eff_date") ? new Date(1_600_000_000_000L) : new Date(1_650_000_000_000L);
        Date written = lockedPart.startsWith("eff_date") ? saved.getValue().getEffDate() : saved.getValue().getHcRenewDate();
        assertThat(written).isEqualTo(stored);
        // The other date has no locked part and takes the posted one.
        Date other = lockedPart.startsWith("eff_date") ? saved.getValue().getHcRenewDate() : saved.getValue().getEffDate();
        assertThat(new java.text.SimpleDateFormat("yyyy-MM-dd").format(other)).isEqualTo("2030-01-01");
    }

    @ParameterizedTest
    @ValueSource(strings = {"eff_date_month", "eff_date_date", "hc_renew_date_month", "hc_renew_date_date"})
    void shouldClearTheDate_whenOnePartOfItIsPostedBlank(String blankPart) throws Exception {
        databaseAfterAnotherSave();
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithLockableValues());
        // Nothing is locked: a date the form posts incomplete is cleared, as it always was, not kept.
        for (String part : List.of("eff_date_year", "eff_date_month", "eff_date_date",
                "hc_renew_date_year", "hc_renew_date_month", "hc_renew_date_date")) {
            request.setParameter(part, part.equals(blankPart) ? " " : part.endsWith("year") ? "2030" : "01");
        }

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        Date written = blankPart.startsWith("eff_date") ? saved.getValue().getEffDate() : saved.getValue().getHcRenewDate();
        assertThat(written).isNull();
        Date other = blankPart.startsWith("eff_date") ? saved.getValue().getHcRenewDate() : saved.getValue().getEffDate();
        assertThat(new java.text.SimpleDateFormat("yyyy-MM-dd").format(other)).isEqualTo("2030-01-01");
    }

    @Test
    void shouldCreateTheCustomRow_whenThePatientHasNone() throws Exception {
        databaseAfterAnotherSave();
        when(customs.find(PATIENT)).thenReturn(null);
        request.setParameter("resident", "999002");
        request.setParameter("nurse", "999001");
        request.setParameter("midwife", "999003");
        request.setParameter("alert", "FAKE alert");
        request.setParameter("notes", "FAKE note");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<DemographicCust> created = ArgumentCaptor.forClass(DemographicCust.class);
        verify(customs).persist(created.capture());
        verify(customs, never()).merge(any(DemographicCust.class));
        DemographicCust cust = created.getValue();
        assertThat(cust.getId()).isEqualTo(PATIENT);
        assertThat(cust.getResident()).isEqualTo("999002");
        assertThat(cust.getNurse()).isEqualTo("999001");
        assertThat(cust.getMidwife()).isEqualTo("999003");
        assertThat(cust.getAlert()).isEqualTo("FAKE alert");
        assertThat(cust.getNotes()).isEqualTo("<unotes>FAKE note</unotes>");
    }

    /** The patient as stored, with a family doctor beside the referral doctor (an import wrote it): 73 characters. */
    private static Demographic storedWithFamilyDoctor() {
        Demographic patient = storedWithLockableValues();
        patient.setFamilyDoctor("<rdohip>123456</rdohip><rd>FAKE,Pat</rd><family_doc>FAKE,Doc</family_doc>");
        return patient;
    }

    /** The row read before the lock and the locked row are both {@link #storedWithFamilyDoctor()}. */
    private void storedFamilyDoctor() {
        databaseAfterAnotherSave();
        when(demographics.getDemographic(String.valueOf(PATIENT))).thenAnswer(inv -> storedWithFamilyDoctor());
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithFamilyDoctor());
    }

    private String savedFamilyDoctor() {
        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        return saved.getValue().getFamilyDoctor();
    }

    @Test
    void shouldKeepTheStoredFamilyDoctor_whenTheColumnStillHoldsItBesideTheReferralDoctor() throws Exception {
        storedFamilyDoctor();
        // The Master Record form posts the referral doctor and has no family doctor control. With this
        // name the column is exactly full.
        request.setParameter("r_doctor_ohip", "654321");
        request.setParameter("r_doctor", "FAKE-REFER,Pats");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        String column = savedFamilyDoctor();
        assertThat(column).isEqualTo("<rdohip>654321</rdohip><rd>FAKE-REFER,Pats</rd><family_doc>FAKE,Doc</family_doc>");
        assertThat(column).hasSize(Demographic.FAMILY_DOCTOR_MAX_LENGTH);
    }

    @Test
    void shouldLeaveOutTheStoredFamilyDoctor_whenItNoLongerFitsBesideTheReferralDoctor() throws Exception {
        storedFamilyDoctor();
        // One character more than the column holds with the stored family doctor: the save goes
        // ahead without it, as every save did before, rather than being refused as too long.
        request.setParameter("r_doctor_ohip", "654321");
        request.setParameter("r_doctor", "FAKE-REFER,Patsy");

        String result = newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(result).isNotEqualTo("validationError");
        assertThat(savedFamilyDoctor()).isEqualTo("<rdohip>654321</rdohip><rd>FAKE-REFER,Patsy</rd>");
    }

    @Test
    void shouldKeepTheStoredFamilyDoctor_whenOneReferralDoctorControlIsLocked() throws Exception {
        storedFamilyDoctor();
        request.setParameter("r_doctor_ohip", "654321");
        CarlosProperties configuration = lockingConfiguration("r_doctor");

        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        }

        assertThat(savedFamilyDoctor()).isEqualTo("<rdohip>654321</rdohip><rd>FAKE,Pat</rd><family_doc>FAKE,Doc</family_doc>");
    }

    @Test
    void shouldWriteThePostedFamilyDoctor_whenTheRequestHasOne() throws Exception {
        storedFamilyDoctor();
        request.setParameter("r_doctor_ohip", "123456");
        request.setParameter("r_doctor", "FAKE,Pat");
        request.setParameter("family_doc", "FAKE,New");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(savedFamilyDoctor()).isEqualTo("<rdohip>123456</rdohip><rd>FAKE,Pat</rd><family_doc>FAKE,New</family_doc>");
    }

    @Test
    void shouldWriteThePostedFamilyDoctor_whenBothReferralDoctorControlsAreLocked() throws Exception {
        storedFamilyDoctor();
        // Neither referral doctor control is posted (both are locked), but a family doctor is.
        request.setParameter("family_doc", "FAKE,New");
        CarlosProperties configuration = lockingConfiguration("r_doctor", "r_doctor_ohip");

        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        }

        // Both referral doctor parts keep their stored text; the posted family doctor replaces the stored one.
        assertThat(savedFamilyDoctor()).isEqualTo("<rdohip>123456</rdohip><rd>FAKE,Pat</rd><family_doc>FAKE,New</family_doc>");
    }

    @Test
    void shouldRefuseAndWriteNothing_whenTheLockedRowNoLongerFitsTheForm() throws Exception {
        databaseAfterAnotherSave();
        // Read before the lock: a short referral name, which fits beside the posted number.
        when(demographics.getDemographic(String.valueOf(PATIENT))).thenAnswer(inv -> storedWithLockableValues());
        // Saved by another user before the lock: a referral name that fills the column beside the
        // stored six-digit number (80 characters), and so no longer fits beside the posted one.
        String longName = "FAKE-REFERRER," + "P".repeat(34);
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> {
            Demographic patient = storedWithLockableValues();
            patient.setFamilyDoctor("<rdohip>123456</rdohip><rd>" + longName + "</rd>");
            return patient;
        });
        // A form without a version is not refused as stale, so the locked row is what it is applied to.
        request.setParameter("r_doctor_ohip", "6543210987");
        CarlosProperties configuration = lockingConfiguration("r_doctor");

        String result;
        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            result = newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        }

        assertThat(result).isEqualTo("validationError");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("fieldLengthValidationErrors"))
                .asInstanceOf(InstanceOfAssertFactories.LIST)
                .containsExactly("Referring doctor exceeds maximum length of 80 characters.");
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isEqualTo(1);
        verify(demographics, never()).save(any(Demographic.class));
        verify(archives, never()).archiveRecord(any(Demographic.class));
        verify(extensions, never()).saveEntity(any(DemographicExt.class));
        verify(customs, never()).merge(any(DemographicCust.class));
        verify(preventions, never()).removePrevention(anyString());
    }

    @Test
    void shouldWriteNoFamilyDoctor_whenNeitherTheRequestNorTheRecordHasOne() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithLockableValues());
        request.setParameter("r_doctor_ohip", "654321");
        request.setParameter("r_doctor", "FAKE-OTHER,Ref");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(savedFamilyDoctor()).isEqualTo("<rdohip>654321</rdohip><rd>FAKE-OTHER,Ref</rd>");
    }

    @Test
    void shouldApplyAPostedValue_whenItsControlIsLocked() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithLockableValues());
        request.setParameter("hin", "FAKE5678");

        CarlosProperties configuration = lockingConfiguration("hin");

        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        }

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        assertThat(saved.getValue().getHin()).isEqualTo("FAKE5678");
    }

    @Test
    void shouldStillClearAnOmittedField_whenItsControlIsNotLocked() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> storedWithLockableValues());

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        assertThat(saved.getValue().getHin()).isNull();
        // The entity stores an absent chart number as an empty one.
        assertThat(saved.getValue().getChartNo()).isEmpty();
    }

    /** Another patient of the clinic, holding {@code hin} with version code {@code ver}. */
    private static Demographic holder(int demographicNo, String hin, String ver) {
        Demographic holder = new Demographic(demographicNo);
        holder.setLastName("FAKE-HOLDER");
        holder.setHin(hin);
        holder.setVer(ver);
        return holder;
    }

    /** Answers the health number searches over {@code patients} as their queries do: by prefix or by the whole number. */
    private void healthNumbersOnFile(Demographic... patients) {
        databaseAfterAnotherSave();
        when(demographics.searchDemographicByHIN(anyString(), anyInt(), anyInt(), anyString(), anyBoolean()))
                .thenAnswer(inv -> java.util.Arrays.stream(patients)
                        .filter(patient -> patient.getHin().startsWith(inv.getArgument(0))).toList());
        when(demographics.searchByHealthCard(anyString())).thenAnswer(inv -> java.util.Arrays.stream(patients)
                .filter(patient -> patient.getHin().equals(inv.getArgument(0))).toList());
        for (Demographic patient : patients) {
            when(merges.findHead(patient.getDemographicNo())).thenReturn(patient.getDemographicNo());
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "AB")
    void shouldRefuseANumberAnotherPatientHolds_withAnyVersionCode(String storedVersion) throws Exception {
        Demographic holder = holder(456, "FAKE567890", storedVersion);
        healthNumbersOnFile(holder);
        request.setParameter("hin", "FAKE567890");
        request.setParameter("ver", "");

        assertThat(newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages())).isEqualTo("duplicate");

        assertThat(request.getAttribute("hinDuplicateDemo")).isSameAs(holder);
        verify(demographics, never()).save(any(Demographic.class));
    }

    @Test
    void shouldAcceptAHealthNumber_whenOnlyTheVersion66HolderSharesIt() throws Exception {
        healthNumbersOnFile(holder(PATIENT, "FAKE567890", "AB"), holder(456, "FAKE567890", "66"));
        request.setParameter("hin", "FAKE567890");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        verify(demographics).save(any(Demographic.class));
    }

    @Test
    void shouldAcceptAShorterHealthNumber_whenItOnlyBeginsAnotherPatientsNumber() throws Exception {
        healthNumbersOnFile(holder(456, "FAKE567890", "AB"));
        request.setParameter("hin", "FAKE5678");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        verify(demographics).save(any(Demographic.class));
    }

    @Test
    void shouldAcceptThePatientsOwnNumber_whenAChartMergedIntoThisOneKeepsIt() throws Exception {
        Demographic mergedByStatus = holder(457, "FAKE567890", null);
        mergedByStatus.setPatientStatus("MERGED");
        healthNumbersOnFile(holder(456, "FAKE567890", null), mergedByStatus);
        when(demographics.searchDemographicByHIN(anyString(), anyInt(), anyInt(), anyString(), anyBoolean()))
                .thenReturn(List.of()); // This search leaves merged charts out.
        when(merges.findHead(456)).thenReturn(PATIENT);
        request.setParameter("hin", "FAKE567890");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        verify(demographics).save(any(Demographic.class));
    }

    @Test
    void shouldKeepTheStoredPcnIndicator_whenTheFormHasNoControlForIt() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> {
            Demographic patient = stored("555-0187");
            patient.setPcnIndicator("Y");
            return patient;
        });

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        response.setCommitted(false);
        request.setParameter("pcn_indicator", "");
        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(Demographic::getPcnIndicator).containsExactly("Y", "");
    }

    /** The patient as stored, with values in the two sections a clinic can take off the form, and the care team. */
    private void storeSectionValuesAndCareTeam() {
        databaseAfterAnotherSave();
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> {
            Demographic patient = storedWithLockableValues();
            patient.setProviderNo("999004");
            patient.setRosterStatus("TE");
            patient.setRosterEnrolledTo("999005");
            patient.setRosterTerminationReason("44");
            patient.setRosterDate(new Date(1_600_000_000_000L));
            patient.setRosterTerminationDate(new Date(1_650_000_000_000L));
            return patient;
        });
        when(customs.find(PATIENT)).thenAnswer(inv -> {
            DemographicCust cust = storedCust();
            cust.setNurse("999001");
            cust.setResident("999002");
            cust.setMidwife("999003");
            return cust;
        });
    }

    private List<Object> savedSectionValues() {
        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        ArgumentCaptor<DemographicCust> cust = ArgumentCaptor.forClass(DemographicCust.class);
        verify(customs).merge(cust.capture());
        Demographic patient = saved.getValue();
        return java.util.Arrays.asList(patient.getRosterStatus(), patient.getRosterEnrolledTo(),
                patient.getRosterTerminationReason(), patient.getRosterDate(), patient.getRosterTerminationDate(),
                patient.getProviderNo(), patient.getFamilyDoctor(),
                cust.getValue().getNurse(), cust.getValue().getResident(), cust.getValue().getMidwife());
    }

    @Test
    void shouldKeepTheStoredValues_whenTheClinicTookTheirSectionOffTheForm() throws Exception {
        storeSectionValuesAndCareTeam();

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(savedSectionValues()).containsExactly("TE", "999005", "44",
                new Date(1_600_000_000_000L), new Date(1_650_000_000_000L),
                "999004", "<rdohip>123456</rdohip><rd>FAKE-REFERRER,Pat</rd>", "999001", "999002", "999003");
    }

    @Test
    void shouldClearTheStoredValues_whenTheirSectionIsPostedEmpty() throws Exception {
        storeSectionValuesAndCareTeam();
        for (String control : List.of("roster_status", "roster_enrolled_to", "roster_termination_reason",
                "roster_date_month", "roster_date_day", "roster_termination_date_year", "roster_termination_date_month",
                "roster_termination_date_day", "provider_no", "r_doctor", "r_doctor_ohip", "nurse", "resident", "midwife")) {
            request.setParameter(control, "");
        }
        request.setParameter("roster_date_year", "2020");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(savedSectionValues()).containsExactly("", "", "", null, null, "", "<rdohip></rdohip><rd></rd>", "", "", "");
    }

    /** The empty entry a list opens on for a patient without a value is no choice of the user's. */
    @Test
    void shouldLeaveANeverRecordedValueAlone_whenItsListIsPostedEmpty() throws Exception {
        databaseAfterAnotherSave();
        request.setParameter("hc_type", "");
        request.setParameter("official_lang", "");

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        response.setCommitted(false);
        when(demographics.findForUpdate(PATIENT)).thenAnswer(inv -> {
            Demographic patient = stored("555-0187");
            patient.setHcType("ON");
            patient.setOfficialLanguage("French");
            return patient;
        });
        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(Demographic::getHcType).containsExactly(null, "");
        assertThat(saved.getAllValues()).extracting(Demographic::getOfficialLanguage).containsExactly(null, "");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "Active")
    void shouldPreserveAnOmittedSelectAndSaveAnExplicitSelection(String posted) throws Exception {
        String key = "FAKE_status";
        CarlosProperties configuration = mock(CarlosProperties.class);
        when(configuration.getProperty("demographicExt")).thenReturn("FAKE status");
        when(configuration.getProperty("demographicExtForm")).thenReturn(
                "<SELECT name=FAKE_status><OPTION>Active</OPTION>"
                        + "<OPTGROUP disabled label=Retired><OPTION>Retired</OPTION></OPTGROUP></SELECT>");
        databaseAfterAnotherSave();
        request.removeParameter("demo_cell");
        DemographicExt stored = new DemographicExt(78, "999998", PATIENT, key, "Retired");
        when(extensions.getDemographicExtByDemographicNo(PATIENT)).thenReturn(
                List.of(stored, new DemographicExt(79, "999998", PATIENT, "cytolNum", "previous")));
        if (posted != null) {
            request.setParameter(key, posted);
        }

        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());
        }

        ArgumentCaptor<DemographicExt> saved = ArgumentCaptor.forClass(DemographicExt.class);
        verify(extensions, atLeastOnce()).saveEntity(saved.capture());
        var writes = saved.getAllValues().stream().filter(row -> key.equals(row.getKey())).toList();
        if (posted == null) {
            assertThat(writes).isEmpty();
        } else {
            assertThat(writes).singleElement().satisfies(row -> assertThat(row.getValue()).isEqualTo(posted));
        }
        ArgumentCaptor<DemographicExtArchive> archived = ArgumentCaptor.forClass(DemographicExtArchive.class);
        verify(extensionArchives, atLeastOnce()).saveEntity(archived.capture());
        assertThat(archived.getAllValues()).filteredOn(row -> key.equals(row.getKey())).singleElement()
                .satisfies(row -> assertThat(row.getValue()).isEqualTo(posted == null ? "Retired" : posted));
    }

    @Test
    void shouldWriteTheFormOntoTheLockedRow_keepingColumnsTheFormDoesNotWrite() throws Exception {
        databaseAfterAnotherSave();
        // Read before the lock, the copy still had the old value; the locked row has the newer one.
        when(demographics.getDemographic(String.valueOf(PATIENT))).thenAnswer(inv -> {
            Demographic before = stored("555-0187");
            before.setPatientType("OLD");
            return before;
        });
        Demographic locked = stored("555-0187");
        locked.setPatientType("NEWER");
        when(demographics.findForUpdate(PATIENT)).thenReturn(locked);

        newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).save(saved.capture());
        assertThat(saved.getValue()).isSameAs(locked);
        assertThat(saved.getValue().getPatientType()).isEqualTo("NEWER");
        assertThat(saved.getValue().getCity()).isEqualTo("CITY-A");
        verify(archives).archiveRecord(locked);
    }

    @Test
    void shouldRefuseBeforeReadingThePatient_whenTheUserIsKeptFromThisRecord() {
        databaseAfterAnotherSave();
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq(String.valueOf(PATIENT))))
                .thenReturn(false);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verify(demographics, never()).getDemographic(anyString());
        verify(demographics, never()).findForUpdate(any());
    }

    @Test
    void shouldSaveWithoutTheCheck_whenTheFormCarriesNoVersion() throws Exception {
        databaseAfterAnotherSave();

        String result = newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(result).isNull();
        verify(demographics).save(any(Demographic.class));
        verify(extensions, never()).getAllValuesForDemo(anyInt());
    }

    @Test
    void shouldWriteNothing_whenThePatientRowIsGoneAtTheLock() throws Exception {
        databaseAfterAnotherSave();
        when(demographics.findForUpdate(PATIENT)).thenReturn(null);

        String result = newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(result).isEqualTo("error");
        verify(demographics, never()).save(any(Demographic.class));
        verify(extensions, never()).saveEntity(any(DemographicExt.class));
        verify(preventions, never()).removePrevention(anyString());
    }

    @Test
    void shouldTrimHinBeforeDuplicateCheck_whenHinIsPaddedToMoreThanFiveChars() throws Exception {
        databaseAfterAnotherSave();
        request.setParameter("hin", "  12345  ");

        String result = newController(DemographicUpdateController.class).execute(request, response, PageRequests.messages());

        assertThat(result).isNull();
        verify(demographics, never()).searchByHealthCard(anyString());
        verify(demographics).save(any(Demographic.class));
    }
}
