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
package io.github.carlos_emr.carlos.fax.admin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.core.FaxPreviewService;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClient;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClientFactory;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The page "Manage Faxes": who may use which operation, what is taken back, sent again and recorded, and what the provider
 * is asked. The table itself is in {@link FaxStatusTypeJspIntegrationTest}.
 */
@DisplayName("ManageFaxesController unit tests")
@Tag("unit")
@Tag("fax")
class ManageFaxesControllerUnitTest extends CarlosUnitTestBase {

    private static final String CANCEL = "/admin/ManageFaxesCancel";
    private static final String CANCEL_LOCALLY = "/admin/ManageFaxesCancelLocally";
    private static final String RESEND = "/admin/ManageFaxesResend";
    private static final String RESOLVE = "/admin/ManageFaxesResolve";
    private static final String VERIFY = "/admin/ManageFaxesVerifyDelivery";
    private static final String SEARCH = "/admin/ManageFaxesSearch";
    private static final String VIEW = "/admin/ManageFaxesView";
    private static final String PAGE_COUNT = "/admin/ManageFaxesPageCount";
    private static final String LINE = "4165550100";

    @TempDir
    private Path directory;

    private SecurityInfoManager rights;
    private FaxManager faxManager;
    private FaxProviderClientFactory providers;
    private FaxProviderClient provider;
    private FaxJobDao faxJobDao;
    private FaxConfigDao faxConfigDao;
    private FaxClientLogDao faxClientLogDao;

    @BeforeEach
    void registerCollaborators() throws Exception {
        rights = registered(SecurityInfoManager.class);
        faxManager = registered(FaxManager.class);
        providers = registered(FaxProviderClientFactory.class);
        provider = mock(FaxProviderClient.class);
        when(providers.getClient(any())).thenReturn(provider);
        faxJobDao = registered(FaxJobDao.class);
        faxConfigDao = registered(FaxConfigDao.class);
        faxClientLogDao = registered(FaxClientLogDao.class);
        registered(ProviderDataDao.class);
        registered(DemographicDao.class);
    }

    private <T> T registered(Class<T> type) {
        T collaborator = mock(type);
        registerMock(type, collaborator);
        return collaborator;
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(LoggedInInfo.class), eq(object), eq(level), isNull())).thenReturn(true);
    }

    private void grantAdminFaxWrite() {
        grant("_admin.fax", "w");
    }

    /** @param fields name, value, name, value ... */
    private static MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(ManageFaxesController.class)) {
            MockHttpServletRequest request = pages.signedIn(method, address);
            for (int i = 0; i < fields.length; i += 2) {
                request.setParameter(fields[i], fields[i + 1]);
            }
            return pages.send(request);
        }
    }

    private static MockHttpServletResponse post(String address, String... fields) throws Exception {
        return send("POST", address, fields);
    }

    private static JsonNode json(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(200);
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    /** A fax that waits, or that the provider has under the given number. */
    private FaxJob storedFax(int id, FaxJob.STATUS status, Long providerJobId) {
        FaxJob fax = new FaxJob();
        fax.setId(id);
        fax.setJobId(providerJobId);
        fax.setStatus(status);
        fax.setFax_line(LINE);
        fax.setUser("123456");
        when(faxJobDao.find(id)).thenReturn(fax);
        when(faxJobDao.findForUpdate(id)).thenReturn(fax);
        return fax;
    }

    private FaxConfig storedAccount() {
        FaxConfig account = new FaxConfig();
        account.setId(1);
        account.setActive(true);
        account.setFaxNumber(LINE);
        account.setFaxUser("123456");
        account.setProviderType(FaxConfig.ProviderType.SRFAX);
        when(faxConfigDao.getConfigByNumber(LINE)).thenReturn(account);
        return account;
    }

    private static FaxJob answer(FaxJob.STATUS status, String text) {
        FaxJob answer = new FaxJob();
        answer.setStatus(status);
        answer.setStatusString(text);
        return answer;
    }

    private void verifyNothingChanged() {
        verify(faxJobDao, never()).findForUpdate(anyInt());
        verify(faxJobDao, never()).merge(any());
    }

    private static Stream<Arguments> refusedMethods() {
        return Stream.of(CANCEL, CANCEL_LOCALLY, RESEND, RESOLVE, VERIFY).flatMap(address ->
                Stream.of("GET", "HEAD", "PUT", "PATCH", "DELETE", "TRACE", "post", "PoSt", "PO\u017fT")
                        .map(method -> Arguments.of(address, method)));
    }

    @ParameterizedTest(name = "{1} {0} is refused with 405")
    @MethodSource("refusedMethods")
    @DisplayName("should send 405 on every other method of an operation that changes something")
    void shouldSend405_onEveryOtherMethod(String address, String method) throws Exception {
        MockHttpServletResponse response = send(method, address, "jobId", "5", "outcome", "DELIVERED");

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(faxJobDao, faxConfigDao, faxClientLogDao, faxManager, providers, rights);
    }

    @ParameterizedTest
    @ValueSource(strings = {CANCEL, CANCEL_LOCALLY, RESEND, RESOLVE, VERIFY})
    @DisplayName("should change nothing when a browser only asks for the methods of an operation")
    void shouldChangeNothing_onOptions(String address) throws Exception {
        send("OPTIONS", address, "jobId", "5", "outcome", "DELIVERED");

        verifyNoInteractions(faxJobDao, faxConfigDao, faxManager, providers);
    }

    @ParameterizedTest
    @ValueSource(strings = {CANCEL, CANCEL_LOCALLY, RESEND, RESOLVE, VERIFY, SEARCH})
    @DisplayName("should refuse a user who may only read, or for the search may not even do that")
    void shouldRefuseUser_withoutTheRight(String address) throws Exception {
        if (!SEARCH.equals(address)) {
            grant("_admin.fax", "r");
            grant("_admin", "r");
        }
        assertThat(post(address, "jobId", "5", "outcome", "DELIVERED").getStatus()).isEqualTo(403);
        verifyNoInteractions(faxJobDao, faxConfigDao, faxManager, providers);
    }

    @ParameterizedTest
    @ValueSource(strings = {CANCEL, CANCEL_LOCALLY, RESEND, RESOLVE, VERIFY})
    @DisplayName("should let a user in who has only the broader right _admin, as the page does")
    void shouldPermitOperation_forBroaderAdminPrivilege(String address) throws Exception {
        grant("_admin", "w");

        // Without a fax: the request passes the right and stops at the missing number.
        assertThat(post(address).getStatus()).isEqualTo(400);
        verifyNoInteractions(faxJobDao, faxConfigDao, faxManager, providers);
    }

    @ParameterizedTest
    @ValueSource(strings = {CANCEL, CANCEL_LOCALLY, RESEND, RESOLVE, VERIFY})
    @DisplayName("should send 400 and ask nobody when the number of the fax cannot be read")
    void shouldSend400_forUnreadableJobId(String address) throws Exception {
        grantAdminFaxWrite();
        for (String unreadable : List.of("abc", "", "99999999999")) {
            assertThat(post(address, "jobId", unreadable, "outcome", "DELIVERED").getStatus()).as(unreadable).isEqualTo(400);
        }
        verifyNoInteractions(faxJobDao, faxConfigDao, faxManager, providers);
    }

    @ParameterizedTest
    @ValueSource(strings = {CANCEL, RESOLVE})
    @DisplayName("should send 400 without a change when there is no such fax")
    void shouldSend400_whenFaxIsUnknown(String address) throws Exception {
        grantAdminFaxWrite();

        assertThat(post(address, "jobId", "99").getStatus()).isEqualTo(400);
        verify(faxJobDao, never()).merge(any());
        verifyNoInteractions(providers);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DELIVERED", "NOT_DELIVERED", "unknown", "true", ""})
    void shouldRequireExplicitOutcome_whenVerifyingFax(String outcome) throws Exception {
        grantAdminFaxWrite();
        when(faxManager.verifyOutboundFax(any(), anyInt(), any(Boolean.class))).thenReturn(true);

        MockHttpServletResponse response = post(VERIFY, "jobId", "5", "outcome", outcome);

        if (outcome.endsWith("DELIVERED")) {
            assertThat(json(response).path("success").asBoolean()).isTrue();
            verify(faxManager).verifyOutboundFax(any(), eq(5), eq("DELIVERED".equals(outcome)));
        } else {
            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(faxManager);
        }
    }

    @Test
    void shouldSend400_whenVerifyingWithoutOutcome() throws Exception {
        grantAdminFaxWrite();

        assertThat(post(VERIFY, "jobId", "5").getStatus()).isEqualTo(400);
        verifyNoInteractions(faxManager);
    }

    @Test
    void shouldReturnLocalisedReason_whenResendRejectsTypedNumber() throws Exception {
        grantAdminFaxWrite();
        try (var service = mockStatic(FaxManager.class)) {
            service.when(FaxManager::isEnabled).thenReturn(true);
            when(faxManager.resendFax(any(), eq("123"), eq("604-555-010")))
                    .thenAnswer(invocation -> FaxDestination.readTyped(invocation.getArgument(2)));

            JsonNode answer = json(post(RESEND, "jobId", "123", "faxNumber", "604-555-010"));

            assertThat(answer.path("success").asBoolean(true)).isFalse();
            assertThat(answer.path("messageKey").asText()).isEqualTo("phone.error.digitCount");
            assertThat(answer.path("message").asText()).contains("9").doesNotContain("604");
            verifyNoInteractions(faxJobDao, providers);
        }
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "true,true"})
    void shouldAcknowledgeResend_onlyWhenEnabledAndQueued(boolean enabled, boolean queued) throws Exception {
        grantAdminFaxWrite();
        try (var service = mockStatic(FaxManager.class)) {
            service.when(FaxManager::isEnabled).thenReturn(enabled);
            when(faxManager.resendFax(any(), eq("123"), eq(LINE))).thenReturn(queued);

            assertThat(json(post(RESEND, "jobId", "123", "faxNumber", LINE)).path("success").asBoolean(!queued))
                    .isEqualTo(queued);
            if (!enabled) {
                verify(faxManager, never()).resendFax(any(), anyString(), any());
            }
        }
    }

    @Test
    @DisplayName("should reuse the stored number when the user left it as it was")
    void shouldLeaveNumberToTheStoredFax_whenNoneIsSent() throws Exception {
        grantAdminFaxWrite();
        try (var service = mockStatic(FaxManager.class)) {
            service.when(FaxManager::isEnabled).thenReturn(true);
            when(faxManager.resendFax(any(), eq("123"), isNull())).thenReturn(true);

            assertThat(json(post(RESEND, "jobId", "123")).path("success").asBoolean()).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "WAITING, CANCELLED, Fax Cancelled,                    true",
            "SENT,    CANCELLED, Fax cancelled but partially sent, true",
            "WAITING, SENT,      Fax transmission completed,       false"})
    @DisplayName("should store and report what the provider answers to a cancellation, whatever it is")
    void shouldStoreAnswerOfProvider_forCancellation(FaxJob.STATUS before, FaxJob.STATUS after, String text,
            boolean cancelled) throws Exception {
        grantAdminFaxWrite();
        FaxJob fax = storedFax(5, before, 123L);
        FaxConfig account = storedAccount();
        when(provider.cancelFax(account, fax)).thenReturn(answer(after, text));

        JsonNode answer = json(post(CANCEL, "jobId", "5"));

        assertThat(answer.path("success").asBoolean(!cancelled)).isEqualTo(cancelled);
        assertThat(answer.path("message").asText()).isEqualTo(text);
        assertThat(fax.getStatus()).isEqualTo(after);
        assertThat(fax.getStatusString()).isEqualTo(text);
        verify(provider).cancelFax(account, fax);
    }

    @Test
    @DisplayName("should keep the stored words when the provider sends none")
    void shouldKeepStoredWords_whenProviderSendsNone() throws Exception {
        grantAdminFaxWrite();
        FaxJob fax = storedFax(5, FaxJob.STATUS.SENT, 123L);
        fax.setStatusString("FAKE words");
        when(provider.cancelFax(storedAccount(), fax)).thenReturn(answer(FaxJob.STATUS.CANCELLED, null));

        assertThat(json(post(CANCEL, "jobId", "5")).path("message").asText()).isEqualTo("FAKE words");
        assertThat(fax.getStatus()).isEqualTo(FaxJob.STATUS.CANCELLED);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = 123L)
    void shouldRequireManualCancellation_whenLineIsRetired(Long remoteId) throws Exception {
        grantAdminFaxWrite();
        FaxJob.STATUS status = remoteId == null ? FaxJob.STATUS.WAITING : FaxJob.STATUS.SENT;
        FaxJob fax = storedFax(7, status, remoteId);
        storedAccount().setProviderType(FaxConfig.ProviderType.MIDDLEWARE);

        assertThat(post(CANCEL, "jobId", "7").getContentAsString()).contains("\"success\":false", "manually");
        assertThat(fax.getStatus()).isEqualTo(status);
        verifyNoInteractions(providers);
        verifyNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldNeverContactProvider_whenLocalCancellationSucceedsOrBecomesStale(boolean cancelled) throws Exception {
        grantAdminFaxWrite();
        when(faxJobDao.cancelBlockedWaitingJob(7)).thenReturn(cancelled);

        JsonNode answer = json(post(CANCEL_LOCALLY, "jobId", "7"));

        assertThat(answer.path("success").asBoolean(!cancelled)).isEqualTo(cancelled);
        assertThat(answer.path("message").asText(null)).isEqualTo(cancelled ? FaxJobDao.LOCAL_CANCELLATION_MESSAGE : null);
        verify(faxJobDao).cancelBlockedWaitingJob(7);
        verifyNoInteractions(providers, faxConfigDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should confirm cancellation only if the waiting fax was still available under lock")
    void shouldConfirmOnlyLocalCancellation_whenJobWasWaitingAtLookup(boolean cancelled) throws Exception {
        grantAdminFaxWrite();
        storedFax(7, FaxJob.STATUS.WAITING, null);
        storedAccount();
        when(faxJobDao.cancelWaiting(7, LINE)).thenReturn(cancelled);

        assertThat(json(post(CANCEL, "jobId", "7")).path("success").asBoolean(!cancelled)).isEqualTo(cancelled);

        verify(faxJobDao).cancelWaiting(7, LINE);
        // A cancellation that lost to the sender must not write over the row.
        verifyNoInteractions(providers);
        verifyNothingChanged();
    }

    @Test
    @DisplayName("should refuse provider cancellation when the line belongs to another account")
    void shouldRefuseProviderCancellation_whenLineBelongsToAnotherAccount() throws Exception {
        grantAdminFaxWrite();
        FaxJob fax = storedFax(11, FaxJob.STATUS.SENT, 456L);
        fax.setUser("654321");
        storedAccount();

        assertThat(post(CANCEL, "jobId", "11").getContentAsString()).contains("\"success\":false", "original account");
        assertThat(fax.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
        verifyNoInteractions(providers);
        verifyNothingChanged();
    }

    @ParameterizedTest
    @CsvSource({"COMPLETE,75,true", "SENT,,true", "WAITING,,false", "SENT,75,false"})
    @DisplayName("should refuse to cancel a fax that is through, that the provider never confirmed, or whose account is off")
    void shouldRefuseCancellation_whenFaxCannotBeTakenBack(FaxJob.STATUS status, Long remoteId, boolean active)
            throws Exception {
        grantAdminFaxWrite();
        storedFax(7, status, remoteId);
        storedAccount().setActive(active);

        assertThat(json(post(CANCEL, "jobId", "7")).path("success").asBoolean(true)).isFalse();
        verify(faxJobDao, never()).cancelWaiting(anyInt(), any());
        verifyNoInteractions(providers);
        verifyNothingChanged();
    }

    @Test
    void shouldRefuseCancellation_whenLineHasNoAccount() throws Exception {
        grantAdminFaxWrite();
        storedFax(7, FaxJob.STATUS.WAITING, null);

        assertThat(json(post(CANCEL, "jobId", "7")).path("success").asBoolean(true)).isFalse();
        verifyNoInteractions(providers);
        verifyNothingChanged();
    }

    @Test
    @DisplayName("should report failure without persisting when the provider cancel throws")
    void shouldReportFailureWithoutChange_whenProviderCancelThrows() throws Exception {
        grantAdminFaxWrite();
        FaxJob fax = storedFax(12, FaxJob.STATUS.WAITING, 789L);
        when(provider.cancelFax(storedAccount(), fax)).thenThrow(new FaxProviderException("PRIVATE_PROVIDER_MESSAGE",
                new IllegalStateException("PRIVATE_PROVIDER_CAUSE")));

        try (LogCapture logs = LogCapture.forLogger(FaxCancellationService.class)) {
            assertThat(post(CANCEL, "jobId", "12").getContentAsString()).contains("\"success\":false")
                    .contains("Unable to confirm fax cancellation. Check the fax status before retrying.")
                    .doesNotContain("PRIVATE_PROVIDER");
            assertThat(logs.messages()).anyMatch(message -> message.contains("cancel could not be confirmed"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_PROVIDER");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
        assertThat(fax.getStatus()).isEqualTo(FaxJob.STATUS.WAITING);
        verifyNothingChanged();
    }

    @Test
    void shouldMarkFailedFaxAsResolved_whenItIsAnError() throws Exception {
        grantAdminFaxWrite();
        FaxJob fax = storedFax(5, FaxJob.STATUS.ERROR, null);

        MockHttpServletResponse response = post(RESOLVE, "jobId", "5");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEmpty();
        assertThat(fax.getStatus()).isEqualTo(FaxJob.STATUS.RESOLVED);
    }

    @Test
    void shouldSend409_whenResolvingFaxWithoutError() throws Exception {
        grantAdminFaxWrite();
        FaxJob fax = storedFax(5, FaxJob.STATUS.SENT, 123L);

        assertThat(post(RESOLVE, "jobId", "5").getStatus()).isEqualTo(409);
        assertThat(fax.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should safely treat absent or invalid date filters as null without exposing submitted text")
    void shouldSearchWithoutLimits_whenFiltersAbsentOrInvalid(boolean invalidDates) throws Exception {
        grant("_admin.fax", "r");
        String[] fields = invalidDates ? new String[] {"dateBegin", "PRIVATE_DATE_BEGIN\nforged-log-entry",
                "dateEnd", "PRIVATE_DATE_END\nforged-log-entry"} : new String[0];

        try (LogCapture logs = LogCapture.forLogger(FaxQueueViewModelAssembler.class)) {
            assertThat(post(SEARCH, fields).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/faxStatusResults.jsp");

            assertThat(logs.messages().stream().filter(message -> message.contains("Unparseable fax status")).toList())
                    .hasSize(invalidDates ? 2 : 0);
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_DATE", "forged-log-entry");
        }
        verify(faxJobDao).getFaxStatusByDateDemographicProviderStatusTeam(
                isNull(), isNull(), isNull(), isNull(), isNull(), isNull());
    }

    @Test
    void shouldSearchWithoutLimits_whenEveryListStandsOnAll() throws Exception {
        grant("_admin", "r");

        post(SEARCH, "status", "-1", "team", "-1", "oscarUser", "-1", "demographic_no", "", "dateBegin", "", "dateEnd", "");

        verify(faxJobDao).getFaxStatusByDateDemographicProviderStatusTeam(
                isNull(), isNull(), isNull(), isNull(), isNull(), isNull());
    }

    @Test
    void shouldHandEveryFilterOn_whenTheyAreChosen() throws Exception {
        grant("_admin.fax", "r");

        post(SEARCH, "status", "SENT", "team", "123456", "oscarUser", "999998", "demographic_no", "7");

        verify(faxJobDao).getFaxStatusByDateDemographicProviderStatusTeam(
                eq("7"), eq("999998"), eq("SENT"), eq("123456"), isNull(), isNull());
    }

    @Test
    void shouldIncludeTheLastMillisecond_whenFilteringASingleFaxDay() throws Exception {
        grant("_admin.fax", "r");

        post(SEARCH, "dateBegin", "2026-03-08", "dateEnd", "2026-03-08");

        ArgumentCaptor<Date> start = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> end = ArgumentCaptor.forClass(Date.class);
        verify(faxJobDao).getFaxStatusByDateDemographicProviderStatusTeam(
                isNull(), isNull(), isNull(), isNull(), start.capture(), end.capture());
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");
        assertThat(format.format(start.getValue())).isEqualTo("2026-03-08 00:00:00.000");
        assertThat(format.format(end.getValue())).isEqualTo("2026-03-08 23:59:59.999");
    }

    /** A stored fax the user may look at, if they have the rights to faxes and to the patient. */
    private FaxJob viewedFax(Integer patient) {
        FaxJob fax = storedFax(5, FaxJob.STATUS.COMPLETE, 123L);
        fax.setFile_name("FAKE-fax.pdf");
        fax.setDemographicNo(patient);
        when(faxManager.getFaxJob(any(), eq(5))).thenReturn(fax);
        when(faxManager.getPageCount(any(), eq(5))).thenReturn(3);
        return fax;
    }

    @Test
    void shouldShowOnePageAsPicture_forFaxOfPatient() throws Exception {
        grant("_edoc", "r");
        grant("_fax", "r");
        viewedFax(7);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(7))).thenReturn(true);
        Path picture = Files.writeString(directory.resolve("FAKE page 2.png"), "FAKE picture");
        when(faxManager.getFaxPreviewImage(any(), eq("FAKE-fax.pdf"), eq(2))).thenReturn(picture);

        MockHttpServletResponse response = send("GET", VIEW, "jobId", "5", "pageNumber", "2");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("image/png");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("Content-Disposition")).startsWith("inline;").contains("FAKE");
        assertThat(response.getContentAsString()).isEqualTo("FAKE picture");
    }

    @Test
    void shouldSend404_whenThereIsNoPicture() throws Exception {
        grant("_edoc", "r");
        grant("_fax", "r");
        assertThat(send("GET", VIEW, "jobId", "5").getStatus()).as("no fax").isEqualTo(404);
        FaxJob fax = viewedFax(null);
        assertThat(send("GET", VIEW, "jobId", "5").getStatus()).as("no picture").isEqualTo(404);
        verify(faxManager).getFaxPreviewImage(any(), eq("FAKE-fax.pdf"), eq(1));
        fax.setFile_name(null);
        assertThat(send("GET", VIEW, "jobId", "5").getStatus()).as("no file").isEqualTo(404);
        assertThat(send("GET", VIEW, "jobId", "x").getStatus()).isEqualTo(400);
        assertThat(send("GET", VIEW, "jobId", "5", "pageNumber", "x").getStatus()).isEqualTo(400);
    }

    @Test
    void shouldCountPages_forFaxWithoutPatient() throws Exception {
        grant("_fax", "r");
        viewedFax(0);

        MockHttpServletResponse response = send("GET", PAGE_COUNT, "jobId", "5");

        assertThat(json(response)).isEqualTo(new ObjectMapper().readTree("{\"jobId\":5,\"pageCount\":3}"));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
        when(faxManager.getFaxJob(any(), eq(5))).thenReturn(null);
        assertThat(send("GET", PAGE_COUNT, "jobId", "5").getStatus()).isEqualTo(404);
    }

    @ParameterizedTest
    @ValueSource(strings = {VIEW, PAGE_COUNT})
    @DisplayName("should refuse a fax without the rights to documents and faxes, or without access to its patient")
    void shouldRefuseFax_withoutEveryRight(String address) throws Exception {
        viewedFax(7);
        assertThat(send("GET", address, "jobId", "5").getStatus()).as("no right").isEqualTo(403);
        grant("_edoc", "r");
        assertThat(send("GET", address, "jobId", "5").getStatus()).as("documents only").isEqualTo(403);
        verify(faxManager, never()).getFaxJob(any(), anyInt());
        grant("_fax", "r");
        try (LogCapture logs = LogCapture.forLogger(FaxPreviewService.class)) {
            assertThat(send("GET", address, "jobId", "5").getStatus()).as("not this patient").isEqualTo(403);
            assertThat(logs.messages()).hasSize(1);
        }
        verify(faxManager, never()).getFaxPreviewImage(any(), anyString(), anyInt());
        verify(faxManager, never()).getPageCount(any(), anyInt());
    }

    @Test
    void shouldShowThePage_withEitherRight() throws Exception {
        assertThat(send("GET", "/admin/ViewManageFaxes").getStatus()).isEqualTo(403);
        for (String right : List.of("_admin", "_admin.fax")) {
            grant(right, "r");
            assertThat(send("GET", "/admin/ViewManageFaxes").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/manageFaxes.jsp");
            when(rights.hasPrivilege(any(LoggedInInfo.class), eq(right), eq("r"), isNull())).thenReturn(false);
        }
    }
}
