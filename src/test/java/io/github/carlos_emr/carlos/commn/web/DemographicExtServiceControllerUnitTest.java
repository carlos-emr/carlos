/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.log.LogAction;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class DemographicExtServiceControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private SecurityInfoManager security;
    private DemographicExtDao dao;
    private DemographicDao demographics;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(info.getLoggedInProviderNo()).thenReturn(PROVIDER);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        dao = createAndRegisterMock(DemographicExtDao.class);
        var transactions = createAndRegisterMock(org.springframework.transaction.PlatformTransactionManager.class);
        org.mockito.Mockito.lenient().when(transactions.getTransaction(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(call -> new org.springframework.transaction.support.SimpleTransactionStatus());
        demographics = createAndRegisterMock(DemographicDao.class);
        org.mockito.Mockito.lenient().when(demographics.findForUpdate(42))
                .thenReturn(new io.github.carlos_emr.carlos.commn.model.Demographic());
        when(security.hasPrivilege(info, "_demographic", "w", null)).thenReturn(true);
        when(security.hasPrivilege(info, "_demographic", "w", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(info, 42)).thenReturn(true);
        request.addParameter("demographicNo", "42");
        request.addParameter("key", "test-key");
        request.addParameter("value", "test-value");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseWrite_whenRequestIsNotPost(String verb) throws Exception {
        request.setMethod(verb);

        DeclaredMethods.refuse(newController(DemographicExtServiceController.class), "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(dao);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"phoneComment", "clinic_custom"})
    void shouldSaveExtension_whenPostedByAuthorizedProvider(String key) throws Exception {
        request.setMethod("POST");
        request.setParameter("key", key);
        doAnswer(call -> {
            DemographicExt value = call.getArgument(0);
            assertThat(value.getDemographicNo()).isEqualTo(42);
            assertThat(value.getKey()).isEqualTo(key);
            assertThat(value.getValue()).isEqualTo("test-value");
            assertThat(value.getProviderNo()).isEqualTo(PROVIDER);
            value.setId(7);
            return null;
        }).when(dao).persist(any(DemographicExt.class));

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("value").asText())
                .isEqualTo("7");
        verify(dao).persist(any(DemographicExt.class));
        logActionMock.verify(() -> LogAction.addLog(PROVIDER, "write", "7", "demographicExt.value"));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldUpdateExistingExtension_whenPostedByAuthorizedProvider() throws Exception {
        request.setMethod("POST");
        DemographicExt existing = new DemographicExt();
        existing.setId(7);
        existing.setValue("old-value");
        when(dao.getDemographicExt(42, "test-key")).thenReturn(existing);

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(existing.getValue()).isEqualTo("test-value");
        verify(dao).merge(existing);
        logActionMock.verify(() -> LogAction.addLog(PROVIDER, "write", "7", "demographicExt.value"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"demo_cell", "DEMO_CELL"})
    void shouldKeepExistingContactExtra_whenItsValueIsOmitted(String requestedKey) throws Exception {
        request.setMethod("POST");
        request.setParameter("key", requestedKey);
        request.removeParameter("value");
        DemographicExt existing = new DemographicExt(7, PROVIDER, 42, "demo_cell", "(604) 555-0129");
        when(dao.getDemographicExt(42, requestedKey)).thenReturn(existing);

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(existing.getValue()).isEqualTo("604-555-0129");
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("value").asText()).isEqualTo("7");
        verify(dao, never()).merge(any());
        verify(dao, never()).persist(any());
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void shouldLeaveAbsentContactExtraAbsent_whenNothingIsEntered(String blank) throws Exception {
        request.setMethod("POST");
        request.setParameter("key", "hPhoneExt");
        request.removeParameter("value");
        if (blank != null) {
            request.addParameter("value", blank);
        }

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        verify(dao, never()).persist(any());
        logActionMock.verifyNoInteractions();
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("value").asText()).isEmpty();
    }

    @Test
    void shouldClearAnExistingContactExtra_whenAnEmptyValueIsSupplied() throws Exception {
        request.setMethod("POST");
        request.setParameter("key", "hPhoneExt");
        request.setParameter("value", "");
        DemographicExt existing = new DemographicExt(7, PROVIDER, 42, "hPhoneExt", "22");
        when(dao.getDemographicExt(42, "hPhoneExt")).thenReturn(existing);

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(existing.getValue()).isEmpty();
        verify(dao).merge(existing);
        logActionMock.verify(() -> LogAction.addLog(PROVIDER, "write", "7", "hPhoneExt"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"yes", "no", "other"})
    void shouldAuditOnlyTheEstablishedConsentChoices_whenSavingConsent(String typed) throws Exception {
        request.setMethod("POST");
        request.setParameter("key", "informedConsent");
        request.setParameter("value", typed);
        DemographicExt existing = new DemographicExt(7, PROVIDER, 42, "informedConsent", "");
        when(dao.getDemographicExt(42, "informedConsent")).thenReturn(existing);

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(existing.getValue()).isEqualTo(typed);
        verify(dao).merge(existing);
        String expected = typed.equals("other") ? "demographicExt.value" : typed;
        logActionMock.verify(() -> LogAction.addLog(PROVIDER, "write", "7", expected));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldSkipExtensionLookup_whenPatientNoLongerExists() throws Exception {
        request.setMethod("POST");
        when(demographics.findForUpdate(42)).thenReturn(null);

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        verifyNoInteractions(dao);
        logActionMock.verifyNoInteractions();
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("value").asText()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"demo_cell", "DEMO_CELL", "démo_cell", "demo_cell "})
    void shouldAuditOnlyTheRegisteredField_whenSavingAPhone(String requestedKey) throws Exception {
        request.setMethod("POST");
        request.setParameter("key", requestedKey);
        request.setParameter("value", "(604) 555-0129");
        DemographicExt existing = new DemographicExt(7, PROVIDER, 42, "demo_cell", "");
        when(dao.getDemographicExt(42, requestedKey)).thenReturn(existing);

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(existing.getValue()).isEqualTo("604-555-0129");
        var order = org.mockito.Mockito.inOrder(demographics, dao);
        order.verify(demographics).findForUpdate(42);
        order.verify(dao).getDemographicExt(42, requestedKey);
        order.verify(dao).merge(existing);
        logActionMock.verify(() -> LogAction.addLog(PROVIDER, "write", "7", "demo_cell"));
        logActionMock.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @CsvSource({"INFORMEDCONSENT,informedConsent,yes", "informedConsent,INFORMEDCONSENT,demographicExt.value"})
    void shouldUseTheStoredConsentKey_whenClassifyingAuditData(String requestedKey, String storedKey,
                                                               String expectedDetail) throws Exception {
        request.setMethod("POST");
        request.setParameter("key", requestedKey);
        request.setParameter("value", "yes");
        DemographicExt existing = new DemographicExt(7, PROVIDER, 42, storedKey, "no");
        when(dao.getDemographicExt(42, requestedKey)).thenReturn(existing);

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        verify(dao).merge(existing);
        logActionMock.verify(() -> LogAction.addLog(PROVIDER, "write", "7", expectedDetail));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldConsumeAMarkedCell_andClearItsPreferenceBeforeAnUnmarkedReplacement() throws Exception {
        request.setMethod("POST");
        request.setParameter("key", "demo_cell");
        request.setParameter("value", "416-555-0101*");
        var archive = createAndRegisterMock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class);
        var cell = new java.util.concurrent.atomic.AtomicReference<DemographicExt>();
        doAnswer(call -> {
            DemographicExt submitted = call.getArgument(0);
            submitted.setId(7);
            cell.set(submitted);
            return null;
        }).when(dao).persist(any(DemographicExt.class));

        newController(DemographicExtServiceController.class).execute(request, response);
        assertThat(cell.get().storedValue()).isEqualTo("+14165550101");
        var captured = org.mockito.ArgumentCaptor.forClass(DemographicExt.class);
        verify(dao).saveEntity(captured.capture());
        var preference = captured.getValue();
        assertThat(preference.getKey()).isEqualTo("phone_preference");
        assertThat(preference.getValue()).isEqualTo("cell");
        verify(archive).save(org.mockito.ArgumentMatchers.argThat(originals ->
                originals.size() == 1 && "416-555-0101*".equals(originals.getFirst().before())),
                org.mockito.ArgumentMatchers.eq("7"));

        when(dao.getDemographicExt(42, "demo_cell")).thenReturn(cell.get());
        when(dao.getLatestDemographicExt(42, "phone_preference")).thenReturn(preference);
        request.setParameter("value", "");
        newController(DemographicExtServiceController.class).execute(request, response);
        assertThat(cell.get().storedValue()).isEmpty();
        assertThat(preference.getValue()).isEmpty();

        request.setParameter("value", "416-555-0102");
        newController(DemographicExtServiceController.class).execute(request, response);
        assertThat(cell.get().storedValue()).isEqualTo("+14165550102");
        assertThat(preference.getValue()).isEmpty();
        verify(dao, org.mockito.Mockito.times(2)).saveEntity(any(DemographicExt.class));
    }

    @Test
    void shouldRejectACollidingPreferenceKey_whenSavingAMarkedCell() {
        postCell("416-555-0101*");
        var other = new DemographicExt(8, PROVIDER, 42, "PHONE_PREFERENCE", "custom");
        when(dao.getLatestDemographicExt(42, "phone_preference")).thenReturn(other);

        assertThatThrownBy(() -> newController(DemographicExtServiceController.class).execute(request, response))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("collides");
        assertThat(other.getValue()).isEqualTo("custom");
        verify(dao, never()).saveEntity(any(DemographicExt.class));
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "home"})
    void shouldLeaveOtherPreferencesAlone_whenClearingCell(String preferred) throws Exception {
        var cell = postCell("");
        var other = preferred.isEmpty() ? null : new DemographicExt(8, PROVIDER, 42, "phone_preference", preferred);
        when(dao.getLatestDemographicExt(42, "phone_preference")).thenReturn(other);

        newController(DemographicExtServiceController.class).execute(request, response);
        assertThat(cell.storedValue()).isEmpty();
        verify(dao, never()).saveEntity(any(DemographicExt.class));
        if (other != null) assertThat(other.getValue()).isEqualTo("home");
    }

    @Test
    void shouldUpdateTheExistingPreference_whenSwitchingToCell() throws Exception {
        var cell = postCell("416-555-0101*");
        var preference = new DemographicExt(8, PROVIDER, 42, "phone_preference", "home");
        when(dao.getLatestDemographicExt(42, "phone_preference")).thenReturn(preference);
        createAndRegisterMock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class);

        newController(DemographicExtServiceController.class).execute(request, response);
        assertThat(cell.storedValue()).isEqualTo("+14165550101");
        assertThat(preference.getValue()).isEqualTo("cell");
        verify(dao).saveEntity(preference);
    }

    @Test
    void shouldRecordTheOriginalAndFix_whenCorrectingACellTypo() throws Exception {
        var cell = postCell("604=555-0123");
        var archive = createAndRegisterMock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class);

        newController(DemographicExtServiceController.class).execute(request, response);
        assertThat(cell.storedValue()).isEqualTo("+16045550123");
        verify(archive).save(org.mockito.ArgumentMatchers.argThat(rows -> rows.size() == 1
                && "604=555-0123".equals(rows.getFirst().before())
                && "+16045550123".equals(rows.getFirst().after())
                && "typo-fixed".equals(rows.getFirst().kind()) && "A".equals(rows.getFirst().fix())),
                org.mockito.ArgumentMatchers.eq("7"));
    }

    @Test
    void shouldMoveUnparsedCellTextToTheCommentAndArchiveBothPhysicalRows() throws Exception {
        var cell = postCell("contact via office");
        var archive = createAndRegisterMock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class);
        var note = new DemographicExt(12, PROVIDER, 42, "phoneComment", "Existing");
        when(dao.getLatestDemographicExt(42, "phoneComment")).thenReturn(note);
        newController(DemographicExtServiceController.class).execute(request, response);
        assertThat(cell.storedValue()).isEmpty();
        assertThat(note.getValue()).isEqualTo("Existing\nCell phone: contact via office");
        verify(dao).saveEntity(note);
        verify(archive).save(org.mockito.ArgumentMatchers.argThat(rows -> rows.size() == 2
                && "7".equals(rows.getFirst().rowKey()) && "12".equals(rows.getLast().rowKey())),
                org.mockito.ArgumentMatchers.eq("7"));
    }

    private DemographicExt postCell(String typed) {
        request.setMethod("POST");
        request.setParameter("key", "demo_cell");
        request.setParameter("value", typed);
        var cell = new DemographicExt(7, PROVIDER, 42, "demo_cell", "+16045550129");
        when(dao.getDemographicExt(42, "demo_cell")).thenReturn(cell);
        return cell;
    }

    @Test
    void shouldSkipTheWriteAndAudit_whenTheSameCellIsPostedInAnotherFormat() throws Exception {
        request.setMethod("POST");
        request.setParameter("key", "demo_cell");
        request.setParameter("value", "604.555.0129");
        DemographicExt existing = new DemographicExt(7, PROVIDER, 42, "demo_cell", "(604) 555-0129");
        when(dao.getDemographicExt(42, "demo_cell")).thenReturn(existing);

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        verify(dao, never()).merge(any());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldKeepAnExistingNull_whenAnEmptyValueIsPosted() throws Exception {
        request.setMethod("POST");
        request.setParameter("key", "demo_cell");
        request.setParameter("value", "");
        DemographicExt existing = new DemographicExt(7, PROVIDER, 42, "demo_cell", null);
        when(dao.getDemographicExt(42, "demo_cell")).thenReturn(existing);

        assertThat(newController(DemographicExtServiceController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(existing.getValue()).isNull();
        verify(dao, never()).merge(any());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseWrite_withoutDemographicWrite() {
        request.setMethod("POST");
        when(security.hasPrivilege(info, "_demographic", "w", null)).thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(newController(DemographicExtServiceController.class), "execute", security, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(dao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseWrite_whenLoggedInInfoIsMissing() {
        request.setMethod("POST");
        request.getSession().invalidate();

        assertThatThrownBy(() -> DeclaredRights.check(newController(DemographicExtServiceController.class), "execute", security, request))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_demographic");
        verifyNoInteractions(dao);
        logActionMock.verifyNoInteractions();
    }


    @Test
    void shouldRefuseExtensionWrite_whenAccessIsRestricted() {
        request.setMethod("POST");
        when(security.isAllowedAccessToPatientRecord(info, 42)).thenReturn(false);
        assertThatThrownBy(() -> newController(DemographicExtServiceController.class).execute(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(dao, demographics);
    }
}
