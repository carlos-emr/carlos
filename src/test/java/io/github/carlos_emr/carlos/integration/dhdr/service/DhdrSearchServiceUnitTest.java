/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConnection;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrEndpoint;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrGatewayExchange;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTimeBudget;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionRecord;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * How one DHDR search runs from its period to its result: what is refused before anything is
 * sent, one log row per gateway call, the paging limits and the outcome of every kind of reply.
 * The gateway is replaced by scripted replies; the patient and every reply are synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrSearchServiceUnitTest {

    private static final ZoneId CLINIC = ZoneOffset.UTC;
    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final Duration WHOLE_CALL = Duration.ofSeconds(72);
    private static final DhdrEndpoint ENDPOINT = DhdrEndpoint.of("https://fhir.example.test", "/api/v1/dhdr/Bundle");
    private static final String NEXT = "https://fhir.example.test/api/v1/dhdr/Bundle?page=2";
    private static final int DEMOGRAPHIC = 42;

    private final MutableClock clock = new MutableClock(NOW);
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final DhdrPatientIdentityLoader identityLoader = mock(DhdrPatientIdentityLoader.class);
    private final DhdrGatewayService gatewayService = mock(DhdrGatewayService.class);
    private final DhdrEndpointResolver endpointResolver = mock(DhdrEndpointResolver.class);
    private final DhdrTransactionLogPersister logPersister = mock(DhdrTransactionLogPersister.class);
    private final DhdrResultCacheService resultCache = mock(DhdrResultCacheService.class);
    private final Deque<DhdrGatewayExchange> replies = new ArrayDeque<>();
    private final AtomicLong nextRow = new AtomicLong(100);
    private Duration callTakes = Duration.ofSeconds(2);

    private DhdrSearchService service;

    @BeforeEach
    void setUp() {
        service = new DhdrSearchService(new DhdrSearchValidator(), identityLoader, gatewayService, endpointResolver,
                new DhdrSearchRequestComposer(), new DhdrBundleParser(new DhdrOperationOutcomeParser(), CLINIC),
                logPersister, resultCache, clock, CLINIC);
        when(identityLoader.load(DEMOGRAPHIC)).thenReturn(Optional.of(new DhdrPatientIdentity(
                List.of("FAKE-Ada"), "FAKE-Tester", "9999999999", "female", LocalDate.of(1980, 2, 29))));
        when(gatewayService.connect(request)).thenReturn(readyConnection());
        when(endpointResolver.resolve(any(), any())).thenReturn(ENDPOINT);
        when(logPersister.record(any())).thenAnswer(invocation -> {
            long row = nextRow.getAndIncrement();
            return new DhdrTransactionLogPersister.Receipt(row, "SR-" + row);
        });
        when(resultCache.put(anyString(), anyInt(), any())).thenReturn("token-1");
        when(gatewayService.search(eq(request), any(), eq(ENDPOINT), anyString(), eq(DEMOGRAPHIC), anyBoolean()))
                .thenAnswer(invocation -> {
                    Instant started = clock.instant();
                    clock.advance(callTakes);
                    DhdrGatewayExchange scripted = replies.removeFirst();
                    return new DhdrGatewayExchange(scripted.kind(), scripted.httpStatus(), scripted.body(),
                            "req-1", "req-1", null, null, scripted.supportRef(), scripted.reasonCode(),
                            started, clock.instant());
                });
    }

    private static DhdrConnection readyConnection() {
        OneIdLaunchContext context = new OneIdLaunchContext(5L, "UAO-FAKE", "FAKE Clinic",
                OneIdLaunchParameters.EMPTY, NOW.plusSeconds(1800), NOW.plusSeconds(1800));
        return new DhdrConnection(DhdrConnection.State.READY, context, "client-fake", WHOLE_CALL);
    }

    private static DhdrSettings settings(int maxEvents, int deadlineSeconds) {
        return settings(DhdrQueryProfile.DOCUMENT_BUNDLE_2025, maxEvents, deadlineSeconds);
    }

    private static DhdrSettings settings(DhdrQueryProfile profile, int maxEvents, int deadlineSeconds) {
        return new DhdrSettings(true, "DHDR", profile, "dhdr/Bundle",
                "fhir_iss", "PCOI_url", "cms", List.of("https://cms.example.test"), DhdrSearchDefault.STANDARD,
                LocalDate.of(2000, 1, 1), 50, maxEvents, deadlineSeconds, 300, null, null, null, 1L);
    }

    private static DhdrAvailability available() {
        return DhdrAvailability.available(settings(1_000, 240));
    }

    private static DhdrSearchCommand command() {
        return DhdrSearchCommand.retrieval(DEMOGRAPHIC, DhdrSearchPeriod.daysBack(120));
    }

    private void reply(DhdrGatewayExchange.Kind kind, Integer status, String body) {
        replies.add(new DhdrGatewayExchange(kind, status, body, null, null, null, null, "GW-" + replies.size(),
                null, NOW, NOW));
    }

    private void replyPage(String nextLink, String patientFamily, String... dispensedDays) {
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, page(nextLink, patientFamily, dispensedDays));
    }

    /** A page of the older shape: each dispense names a contained patient. */
    private static String page(String nextLink, String patientFamily, String... dispensedDays) {
        StringBuilder entries = new StringBuilder();
        for (int i = 0; i < dispensedDays.length; i++) {
            if (i > 0) {
                entries.append(',');
            }
            entries.append("""
                {"resource":{"resourceType":"MedicationDispense","id":"d%1$s","status":"completed",
                  "contained":[{"resourceType":"Patient","id":"p","name":[{"family":"%3$s","given":["FAKE-Ada"]}],
                    "identifier":[{"system":"https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn","value":"9999999999"}],
                    "gender":"female","birthDate":"1980-02-29"}],
                  "subject":{"reference":"#p"},
                  "medicationCodeableConcept":{"text":"FAKEDRUGINE %1$s"},
                  "whenPrepared":"%2$s"}}
                """.formatted(dispensedDays[i] + "-" + i, dispensedDays[i], patientFamily));
        }
        String links = nextLink == null ? "" : "\"link\":[{\"relation\":\"next\",\"url\":\"" + nextLink + "\"}],";
        return "{\"resourceType\":\"Bundle\",\"type\":\"searchset\"," + links + "\"entry\":[" + entries + "]}";
    }

    private List<DhdrTransactionRecord> loggedRows(int expected) {
        ArgumentCaptor<DhdrTransactionRecord> rows = ArgumentCaptor.forClass(DhdrTransactionRecord.class);
        verify(logPersister, times(expected)).record(rows.capture());
        return rows.getAllValues();
    }

    @Test
    @DisplayName("should refuse a search when DHDR is not enabled")
    void shouldThrow_whenDhdrNotEnabled() {
        assertThatThrownBy(() -> service.search(request, "999998", DhdrAvailability.notOntario(), command()))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(logPersister, gatewayService);
    }

    @Test
    @DisplayName("should answer an unacceptable period without a log row or a call")
    void shouldReturnInvalidRequest_withoutRow() {
        DhdrSearchCommand bad = DhdrSearchCommand.retrieval(DEMOGRAPHIC, DhdrSearchPeriod.daysBack(0));

        DhdrSearchResult result = service.search(request, "999998", available(), bad);

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.INVALID_REQUEST);
        assertThat(result.invalidFields()).containsExactly(DhdrSearchValidator.DAYS_OUT_OF_RANGE);
        verifyNoInteractions(logPersister, gatewayService, identityLoader);
    }

    @Test
    @DisplayName("should log one row and name what is missing when set-up is not finished")
    void shouldReturnNotSetUp_whenSetupIncomplete() {
        DhdrAvailability notSetUp = DhdrAvailability.notSetUp(
                List.of(DhdrAvailability.Missing.ENDPOINT_VALUE), settings(1_000, 240));

        DhdrSearchResult result = service.search(request, "999998", notSetUp, command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.NOT_SET_UP);
        assertThat(result.missingSetup()).containsExactly("ENDPOINT_VALUE");
        assertThat(result.supportRef()).isEqualTo("SR-100");
        assertThat(loggedRows(1).get(0).outcome()).isEqualTo(DhdrSearchOutcome.NOT_SET_UP);
        verify(gatewayService, never()).search(any(), any(), any(), anyString(), anyInt(), anyBoolean());
    }

    @Test
    @DisplayName("should log one row and name the missing items when the patient lacks a card or birth date")
    void shouldReturnMissingPatientData_whenCardMissing() {
        when(identityLoader.load(DEMOGRAPHIC)).thenReturn(Optional.of(new DhdrPatientIdentity(
                List.of("FAKE-Ada"), "FAKE-Tester", null, "female", null)));

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.MISSING_PATIENT_DATA);
        assertThat(result.missingPatientItems()).containsExactlyInAnyOrder(
                DhdrPatientIdentity.Item.HEALTH_CARD_NUMBER, DhdrPatientIdentity.Item.BIRTH_DATE);
        assertThat(loggedRows(1).get(0).exchange()).isNull();
        verify(gatewayService, never()).connect(any());
    }

    @Test
    @DisplayName("should ask to connect and say whether that can happen without a prompt")
    void shouldReturnConnectRequired_withUnaskedFlag() {
        when(gatewayService.connect(request)).thenReturn(DhdrConnection.unusable(DhdrConnection.State.CONNECT_REQUIRED));
        when(gatewayService.canConnectUnasked(request)).thenReturn(true);

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.CONNECT_REQUIRED);
        assertThat(result.connectUnasked()).isTrue();
        assertThat(loggedRows(1).get(0).uao()).isNull();
    }

    @Test
    @DisplayName("should wait for the organisation choice without sending anything")
    void shouldReturnAuthorityPending_whenChoicePending() {
        when(gatewayService.connect(request)).thenReturn(DhdrConnection.unusable(DhdrConnection.State.AUTHORITY_PENDING));

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.AUTHORITY_PENDING);
        assertThat(result.connectUnasked()).isFalse();
        loggedRows(1);
    }

    @Test
    @DisplayName("should report the address problem as set-up when no usable address can be built")
    void shouldReturnNotSetUp_whenEndpointUnusable() {
        when(endpointResolver.resolve(any(), any())).thenReturn(DhdrEndpoint.unusable(DhdrEndpoint.Problem.ISSUER_MISSING));

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.NOT_SET_UP);
        assertThat(result.missingSetup()).containsExactly("ISSUER_MISSING");
        assertThat(result.reasonCode()).isEqualTo("ISSUER_MISSING");
        assertThat(loggedRows(1).get(0).uao()).isEqualTo("UAO-FAKE");
    }

    @Test
    @DisplayName("should refuse to start when the request's budget no longer covers a whole call")
    void shouldReturnOutOfTime_whenBudgetSpent() {
        DhdrSearchCommand late = new DhdrSearchCommand(DEMOGRAPHIC, DhdrSearchPeriod.daysBack(120),
                DhdrSearchCommand.TYPE_RETRIEVAL, new DhdrTimeBudget(NOW.plusSeconds(30)));

        DhdrSearchResult result = service.search(request, "999998", available(), late);

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.OUT_OF_TIME);
        assertThat(result.reasonCode()).isEqualTo("REQUEST_BUDGET_USED");
        loggedRows(1);
        verify(gatewayService, never()).search(any(), any(), any(), anyString(), anyInt(), anyBoolean());
    }

    @Test
    @DisplayName("should log one row, sort the events most recent first and keep the result for printing")
    void shouldReturnResults_forOnePage() {
        replyPage(null, "FAKE-Tester", "2026-10-01", "2026-12-01", "2026-11-01");

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.RESULTS);
        assertThat(result.events()).extracting(event -> event.dispensed().display())
                .containsExactly("2026-12-01", "2026-11-01", "2026-10-01");
        assertThat(result.from()).isEqualTo(LocalDate.of(2026, 8, 10));
        assertThat(result.to()).isNull();
        assertThat(result.httpStatus()).isEqualTo(200);
        assertThat(result.transactionId()).isEqualTo(100L);
        assertThat(result.organisationName()).isEqualTo("FAKE Clinic");
        assertThat(result.printToken()).isEqualTo("token-1");
        assertThat(result.dhdrPatient().familyName()).isEqualTo("FAKE-Tester");
        DhdrTransactionRecord row = loggedRows(1).get(0);
        assertThat(row.outcome()).isEqualTo(DhdrSearchOutcome.RESULTS);
        assertThat(row.gatewayClientId()).isEqualTo("client-fake");
        assertThat(row.page().events()).hasSize(3);
        verify(gatewayService).search(eq(request), any(), eq(ENDPOINT), anyString(), eq(DEMOGRAPHIC), eq(false));
    }

    @Test
    @DisplayName("should log no records without keeping anything for printing")
    void shouldReturnNoRecords_forEmptyBundle() {
        replyPage(null, "FAKE-Tester");

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.NO_RECORDS);
        assertThat(result.printToken()).isNull();
        verifyNoInteractions(resultCache);
    }

    @Test
    @DisplayName("should report the reply unreadable, not empty, when it holds records but no event")
    void shouldReturnUnreadable_whenNoReturnedRecordGivesAnEvent() {
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, withUnreadEntries(page(null, "FAKE-Tester"), 2));

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.UNREADABLE_RESPONSE);
        assertThat(result.supportRef()).isNotNull();
        assertThat(loggedRows(1)).extracting(DhdrTransactionRecord::outcome)
                .containsExactly(DhdrSearchOutcome.UNREADABLE_RESPONSE);
        verifyNoInteractions(resultCache);
    }

    @Test
    @DisplayName("should show the events that were read, and count the records that were not over all pages")
    void shouldCountUnreadRecords_overEveryPage() {
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, withUnreadEntries(page(NEXT, "FAKE-Tester"), 2));
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, withUnreadEntries(page(null, "FAKE-Tester", "2026-11-01"), 1));

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.RESULTS);
        assertThat(result.events()).hasSize(1);
        assertThat(result.unreadEntries()).isEqualTo(3);
        assertThat(result.isTruncated()).isFalse();
        assertThat(result.withPrintToken("token-2").unreadEntries()).isEqualTo(3);
        assertThat(result.reasonCode()).isNull();
    }

    /** The page with entries added that name an address and hold no resource. */
    private static String withUnreadEntries(String page, int count) {
        String unread = String.join(",",
                java.util.Collections.nCopies(count, "{\"fullUrl\":\"urn:uuid:FAKE-no-resource\"}"));
        return page.replace("\"entry\":[", "\"entry\":[" + unread + (page.contains("\"entry\":[]") ? "" : ","));
    }

    @Test
    @DisplayName("should follow the next link, log a row per page and combine the events")
    void shouldFollowPages_withRowPerCall() {
        replyPage(NEXT, "FAKE-Tester", "2026-11-01");
        replyPage(null, "FAKE-Tester", "2026-12-01");

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.RESULTS);
        assertThat(result.events()).hasSize(2);
        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.NONE);
        assertThat(result.transactionId()).isEqualTo(100L);
        loggedRows(2);
        verify(gatewayService).search(eq(request), any(), eq(ENDPOINT), eq("page=2"), eq(DEMOGRAPHIC), eq(true));
    }

    @Test
    @DisplayName("should stop at the event limit and say the result is partial")
    void shouldTruncate_atEventLimit() {
        replyPage(NEXT, "FAKE-Tester", "2026-11-01", "2026-11-02");
        replyPage(NEXT, "FAKE-Tester", "2026-11-03", "2026-11-04");

        DhdrSearchResult result = service.search(request, "999998",
                DhdrAvailability.available(settings(3, 240)), command());

        assertThat(result.events()).hasSize(3);
        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.EVENT_LIMIT);
        assertThat(result.isTruncated()).isTrue();
        assertThat(result.newestFirst()).isTrue();
        loggedRows(2);
    }

    @ParameterizedTest
    @EnumSource(value = DhdrQueryProfile.class, names = "DOCUMENT_BUNDLE_2025", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("should say the events did not come newest first on a profile that names no sort")
    void shouldMarkUnordered_forProfileWithoutSort(DhdrQueryProfile profile) {
        replyPage(NEXT, "FAKE-Tester", "2026-11-01", "2026-11-02");
        replyPage(NEXT, "FAKE-Tester", "2026-11-03", "2026-11-04");

        DhdrSearchResult result = service.search(request, "999998",
                DhdrAvailability.available(settings(profile, 3, 240)), command());

        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.EVENT_LIMIT);
        assertThat(result.newestFirst()).isFalse();
    }

    @Test
    @DisplayName("should not follow a next link to another address")
    void shouldTruncate_whenNextLinkRefused() {
        replyPage("https://other.example.test/api/v1/dhdr/Bundle?page=2", "FAKE-Tester", "2026-11-01");

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.RESULTS);
        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.NEXT_LINK_REFUSED);
        loggedRows(1);
    }

    @Test
    @DisplayName("should stop and say the result is partial when a next link leads back to a page already read")
    void shouldTruncate_whenNextLinkRepeats() {
        replyPage(NEXT, "FAKE-Tester", "2026-11-01");
        replyPage(NEXT, "FAKE-Tester", "2026-11-02");

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.RESULTS);
        assertThat(result.events()).hasSize(2);
        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.NEXT_LINK_REPEATED);
        loggedRows(2);
        verify(gatewayService, times(1)).search(eq(request), any(), eq(ENDPOINT), eq("page=2"), eq(DEMOGRAPHIC),
                eq(true));
    }

    @Test
    @DisplayName("should not start another page when a whole call no longer fits before the deadline")
    void shouldTruncate_atDeadline() {
        callTakes = Duration.ofSeconds(60);
        replyPage(NEXT, "FAKE-Tester", "2026-11-01");
        replyPage(NEXT, "FAKE-Tester", "2026-11-02");

        // 120 s: the first call ends at 60 s; 60 + 72 > 120, so no second call.
        DhdrSearchResult result = service.search(request, "999998",
                DhdrAvailability.available(settings(1_000, 120)), command());

        assertThat(result.events()).hasSize(1);
        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.DEADLINE);
        loggedRows(1);
    }

    @Test
    @DisplayName("should show the earlier pages when a later page fails and keep the first call's identifiers")
    void shouldKeepEarlierPages_whenLaterPageFails() {
        replyPage(NEXT, "FAKE-Tester", "2026-11-01");
        reply(DhdrGatewayExchange.Kind.HTTP_ERROR, 503, null);

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.RESULTS);
        assertThat(result.pageFailure()).isEqualTo(DhdrSearchOutcome.SERVICE_ERROR);
        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.PAGE_FAILED);
        assertThat(result.events()).hasSize(1);
        assertThat(result.transactionId()).isEqualTo(100L);
        assertThat(result.httpStatus()).isEqualTo(503);
        assertThat(loggedRows(2)).extracting(DhdrTransactionRecord::outcome)
                .containsExactly(DhdrSearchOutcome.RESULTS, DhdrSearchOutcome.SERVICE_ERROR);
    }

    @Test
    @DisplayName("should show the issues of an error reply's OperationOutcome")
    void shouldReadErrorBody_forHttpError() {
        reply(DhdrGatewayExchange.Kind.HTTP_ERROR, 400, """
            {"resourceType":"OperationOutcome","issue":[{"severity":"error","code":"invalid","diagnostics":"FAKE bad parameter"}]}
            """);

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.REQUEST_REJECTED);
        assertThat(result.httpStatus()).isEqualTo(400);
        assertThat(result.issues()).singleElement()
                .satisfies(issue -> assertThat(issue.description()).isEqualTo("FAKE bad parameter"));
        assertThat(result.printToken()).isNull();
    }

    @Test
    @DisplayName("should say the patient was not found when a 404 carries DHDR's not-found error")
    void shouldReturnPatientNotFound_forNotFoundError() {
        reply(DhdrGatewayExchange.Kind.HTTP_ERROR, 404, outcomeBody("error", "not-found",
                "Not found: ECID for requested Patient ID"));

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.PATIENT_NOT_FOUND);
        assertThat(result.httpStatus()).isEqualTo(404);
        assertThat(result.issues()).singleElement()
                .satisfies(issue -> assertThat(issue.code()).isEqualTo("not-found"));
        assertThat(loggedRows(1).get(0).outcome()).isEqualTo(DhdrSearchOutcome.PATIENT_NOT_FOUND);
    }

    @ParameterizedTest(name = "{0} {1} {2} -> {3}")
    @CsvSource({
            "404, error, not-supported, NOT_AVAILABLE",
            "404, information, not-found, NOT_AVAILABLE",
            "403, error, not-found, NOT_AVAILABLE",
            "500, error, not-found, SERVICE_ERROR"
    })
    @DisplayName("should not take another error reply for an unknown patient")
    void shouldKeepStatusOutcome_withoutNotFoundError(
            int status, String severity, String code, DhdrSearchOutcome expected) {
        reply(DhdrGatewayExchange.Kind.HTTP_ERROR, status, outcomeBody(severity, code, "FAKE text"));

        assertThat(service.search(request, "999998", available(), command()).outcome()).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "<html>FAKE not found</html>"})
    @DisplayName("should keep a 404 without a FHIR body as not available")
    void shouldReturnNotAvailable_forBare404(String body) {
        reply(DhdrGatewayExchange.Kind.HTTP_ERROR, 404, body);

        assertThat(service.search(request, "999998", available(), command()).outcome())
                .isEqualTo(DhdrSearchOutcome.NOT_AVAILABLE);
    }

    @Test
    @DisplayName("should not report the patient as unknown when only a later page was not found")
    void shouldKeepPageFailure_whenLaterPageNotFound() {
        replyPage(NEXT, "FAKE-Tester");
        reply(DhdrGatewayExchange.Kind.HTTP_ERROR, 404, outcomeBody("error", "not-found", "FAKE page is gone"));

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.NOT_AVAILABLE);
        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.PAGE_FAILED);
    }

    private static String outcomeBody(String severity, String code, String text) {
        return """
            {"resourceType":"OperationOutcome","issue":[{"severity":"%s","code":"%s","details":{"text":"%s"}}]}
            """.formatted(severity, code, text);
    }

    @Test
    @DisplayName("should say whether the page may reconnect unasked when DHDR answers 401")
    void shouldReportConnectUnasked_whenUnauthorized() {
        reply(DhdrGatewayExchange.Kind.HTTP_ERROR, 401, "");
        when(gatewayService.canConnectUnasked(request)).thenReturn(true);

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.UNAUTHORIZED);
        assertThat(result.connectUnasked()).isTrue();
        assertThat(result.printToken()).isNull();
        verify(gatewayService).canConnectUnasked(request);
    }

    @Test
    @DisplayName("should not ask about reconnecting when DHDR refuses for another reason")
    void shouldNotAskConnectUnasked_whenRejected() {
        reply(DhdrGatewayExchange.Kind.HTTP_ERROR, 400, "");

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.REQUEST_REJECTED);
        assertThat(result.connectUnasked()).isFalse();
        verify(gatewayService, never()).canConnectUnasked(any());
    }

    @Test
    @DisplayName("should report a consent block as its own outcome")
    void shouldReturnConsentBlocked_forSuppressedIssue() {
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, """
            {"resourceType":"OperationOutcome","issue":[{"severity":"warning","code":"suppressed",
              "details":{"coding":[{"code":"CONSENT_EXISTS"}]}}]}
            """);

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.CONSENT_BLOCKED);
        assertThat(loggedRows(1).get(0).outcome()).isEqualTo(DhdrSearchOutcome.CONSENT_BLOCKED);
    }

    @Test
    @DisplayName("should keep the events sent with a consent block, follow the pages and stay blocked")
    void shouldCollectUnblockedEvents_afterConsentBlock() {
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200,
                withConsentBlock(page(NEXT, "FAKE-Tester", "2026-11-01", "2026-11-02")));
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, withConsentBlock(page(null, "FAKE-Tester", "2026-12-01")));

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.CONSENT_BLOCKED);
        assertThat(result.events()).extracting(event -> event.dispensed().display())
                .containsExactly("2026-12-01", "2026-11-02", "2026-11-01");
        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.NONE);
        assertThat(result.printToken()).isEqualTo("token-1");
        // The decision on the block is recorded against the search row that reported it.
        assertThat(result.transactionId()).isEqualTo(100L);
        assertThat(result.supportRef()).isEqualTo("SR-100");
        loggedRows(2);
    }

    @Test
    @DisplayName("should name the page that reported the block when an earlier page did not")
    void shouldReferToBlockedPage_whenBlockComesLater() {
        replyPage(NEXT, "FAKE-Tester", "2026-11-01");
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, withConsentBlock(page(null, "FAKE-Tester", "2026-12-01")));

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.CONSENT_BLOCKED);
        assertThat(result.events()).hasSize(2);
        assertThat(result.transactionId()).isEqualTo(101L);
        assertThat(result.supportRef()).isEqualTo("SR-101");
    }

    @Test
    @DisplayName("should apply the event limit to the events sent with a consent block")
    void shouldTruncateBlockedResult_atEventLimit() {
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200,
                withConsentBlock(page(NEXT, "FAKE-Tester", "2026-11-01", "2026-11-02", "2026-11-03")));

        DhdrSearchResult result = service.search(request, "999998",
                DhdrAvailability.available(settings(2, 240)), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.CONSENT_BLOCKED);
        assertThat(result.events()).hasSize(2);
        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.EVENT_LIMIT);
        loggedRows(1);
    }

    @Test
    @DisplayName("should stay blocked and partial when a page after the block fails")
    void shouldStayBlocked_whenLaterPageFails() {
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, withConsentBlock(page(NEXT, "FAKE-Tester", "2026-11-01")));
        reply(DhdrGatewayExchange.Kind.HTTP_ERROR, 503, null);

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.CONSENT_BLOCKED);
        assertThat(result.events()).hasSize(1);
        assertThat(result.truncation()).isEqualTo(DhdrSearchResult.Truncation.PAGE_FAILED);
        assertThat(result.transactionId()).isEqualTo(100L);
    }

    /** The page with the entry added that says the patient has blocked some records. */
    private static String withConsentBlock(String page) {
        return page.replace("\"entry\":[", """
            "entry":[{"resource":{"resourceType":"OperationOutcome","issue":[{"severity":"warning","code":"suppressed",
              "details":{"coding":[{"code":"CONSENT_EXISTS"}]}}]}},""");
    }

    @Test
    @DisplayName("should report a reply that is not readable FHIR")
    void shouldReturnUnreadable_forGarbageBody() {
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, "<html>FAKE</html>");

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.UNREADABLE_RESPONSE);
        assertThat(result.reasonCode()).isEqualTo("UNREADABLE_RESPONSE");
    }

    @Test
    @DisplayName("should report an error issue with no events as the service's own error")
    void shouldReturnServiceReportedError_forErrorIssueOnly() {
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, """
            {"resourceType":"Bundle","type":"searchset","entry":[{"resource":{"resourceType":"OperationOutcome",
              "issue":[{"severity":"error","code":"processing","diagnostics":"FAKE failure"}]}}]}
            """);

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.SERVICE_REPORTED_ERROR);
    }

    @Test
    @DisplayName("should map a timeout and a refused call to their outcomes with the client's reason")
    void shouldMapExchangeKinds_toOutcomes() {
        replies.add(new DhdrGatewayExchange(DhdrGatewayExchange.Kind.TIMEOUT, null, null, null, null, null, null,
                "GW-0", "READ_TIMEOUT", NOW, NOW));

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.outcome()).isEqualTo(DhdrSearchOutcome.NOT_RESPONDING);
        assertThat(result.reasonCode()).isEqualTo("READ_TIMEOUT");
        assertThat(result.httpStatus()).isNull();
    }

    @Test
    @DisplayName("should keep every event with its own patient when the documents describe more than one person")
    void shouldKeepEachPatient_whenDocumentsDisagree() {
        String two = "{\"resourceType\":\"Bundle\",\"type\":\"searchset\",\"entry\":["
                + entryOf(page(null, "FAKE-Tester", "2026-11-01")) + ","
                + entryOf(page(null, "FAKE-Other", "2026-11-02")) + "]}";
        reply(DhdrGatewayExchange.Kind.SUCCESS, 200, two);

        DhdrSearchResult result = service.search(request, "999998", available(), command());

        assertThat(result.events()).extracting(event -> event.patient().familyName())
                .containsExactly("FAKE-Other", "FAKE-Tester");
        assertThat(result.dhdrPatient().familyName()).isEqualTo("FAKE-Other");
    }

    /** The single entry of a one-event page, for building a page of mixed events. */
    private static String entryOf(String page) {
        int start = page.indexOf("\"entry\":[") + "\"entry\":[".length();
        return page.substring(start, page.lastIndexOf(']'));
    }

    @Test
    @DisplayName("should fail the search when its log row cannot be written")
    void shouldPropagate_whenLogWriteFails() {
        replyPage(null, "FAKE-Tester", "2026-11-01");
        when(logPersister.record(any())).thenThrow(new DataAccessResourceFailureException("FAKE down"));

        assertThatThrownBy(() -> service.search(request, "999998", available(), command()))
                .isInstanceOf(DataAccessResourceFailureException.class);
        verifyNoInteractions(resultCache);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "400, REQUEST_REJECTED",
            "401, UNAUTHORIZED",
            "403, NOT_AVAILABLE",
            "404, NOT_AVAILABLE",
            "405, NOT_AVAILABLE",
            "500, SERVICE_ERROR",
            "503, SERVICE_ERROR",
            "599, SERVICE_ERROR",
            "422, UNEXPECTED_STATUS",
            "429, UNEXPECTED_STATUS",
            "302, UNEXPECTED_STATUS"
    })
    @DisplayName("should give every HTTP status its outcome")
    void shouldMapHttpStatus_toOutcome(int status, DhdrSearchOutcome expected) {
        assertThat(DhdrSearchService.httpOutcome(status)).isEqualTo(expected);
    }

    @Test
    @DisplayName("should treat no status as no response")
    void shouldMapMissingStatus_toNotResponding() {
        assertThat(DhdrSearchService.httpOutcome(null)).isEqualTo(DhdrSearchOutcome.NOT_RESPONDING);
    }

    /** A clock the scripted gateway moves forward by the time each call takes. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
