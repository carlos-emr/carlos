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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrIdentityComparisons;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrResumeViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSearchResultViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchDefaultCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrEmrMedicationLoader;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrFramePolicyResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrHistoryPdfComposer;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrPatientIdentityLoader;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrResultCacheService;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchDefaultPersister;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrHistoryViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrResumeViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The five DHDR routes: each checks the user's rights before anything else, refuses the wrong
 * method, hides itself while DHDR is switched off, and answers with what its page expects.
 * Every patient is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrWebActionsUnitTest {

    private static final int DEMO = 123;
    private static final String PROVIDER = "999998";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final Instant AT = Instant.parse("2026-12-08T15:30:00Z");

    private final LoggedInInfo loggedIn = new LoggedInInfo();
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DhdrAvailabilityResolver availabilityResolver = mock(DhdrAvailabilityResolver.class);
    private final DhdrSearchService searchService = mock(DhdrSearchService.class);
    private final DhdrSettings settings = new DhdrSettings(true, "DHDR", DhdrQueryProfile.DOCUMENT_BUNDLE_2025,
            "dhdr/Bundle", "FHIR_iss", "PCOI_url", "hub.url", List.of(), DhdrSearchDefault.STANDARD,
            LocalDate.of(1900, 1, 1), 50, 1000, 120, 300, "https://fake.example/dhdr", null, null, 1L);

    private IntegrationPages pages;
    private MockedStatic<LogAction> log;

    @BeforeEach
    void setUp() {
        loggedIn.setLoggedInProvider(new Provider(PROVIDER));
        log = mockStatic(LogAction.class);
        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), eq(DEMO))).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(DEMO))).thenReturn(true);
        when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.available(settings));
        when(searchService.today()).thenReturn(TODAY);
    }

    @AfterEach
    void tearDown() {
        log.close();
    }

    private void switchedOff() {
        when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.disabled(settings));
    }

    private JsonNode json() throws Exception {
        return new ObjectMapper().readTree(pages.response().getContentAsString(StandardCharsets.UTF_8));
    }

    private static DhdrSearchResult outcome(DhdrSearchOutcome outcome) {
        return new DhdrSearchResult(outcome, DhdrSearchPeriod.daysBack(30), TODAY.minusDays(30), null, List.of(),
                null, List.of(), DhdrSearchResult.Truncation.NONE, List.of(), List.of(), List.of(), null,
                null, false, null, "REF-1", 5L, "FAKE Clinic", AT, "token-1");
    }

    @Nested
    @DisplayName("dhdr/history")
    class ViewHistory {

        private final DhdrHistoryViewModelAssembler assembler = mock(DhdrHistoryViewModelAssembler.class);
        private final DhdrFramePolicyResolver framePolicy = mock(DhdrFramePolicyResolver.class);

        @BeforeEach
        void openPages() {
            pages = IntegrationPages.of(DhdrPageController.class, security, availabilityResolver, assembler, searchService, framePolicy)
                    .as(loggedIn);
        }

        private DhdrHistoryViewModel page() {
            return new DhdrHistoryViewModel(DEMO, Locale.ENGLISH, "DHDR", "FAKE-Patient, Ann",
                    DhdrIdentityComparisons.compare(null, null, null, TODAY), true, List.of(), "DAYS_BACK", "120",
                    "2026-08-10", "2026-12-08", "2026-12-08", "2026-12-09", "1900-01-01", 36_500, true, "before ",
                    "", " after", "{}");
        }

        @Test
        @DisplayName("should open the page with its model, a nonce policy and an audit row")
        void shouldOpenPage_forPatientUserMayRead() throws Exception {
            DhdrHistoryViewModel page = page();
            when(assembler.assemble(eq(DEMO), eq(PROVIDER), any(), eq(true), any(), eq(TODAY)))
                    .thenReturn(Optional.of(page));

            pages.get("/dhdr/history", "demographicNo", "123");

            assertThat(pages.page()).isEqualTo("dhdr/history");
            assertThat(pages.attribute("model")).isSameAs(page);
            assertThat(pages.attribute(DhdrWebReplies.NONCE_ATTRIBUTE)).isNotNull();
            assertThat(pages.response().getHeader("Content-Security-Policy"))
                    .contains("'nonce-" + pages.attribute(DhdrWebReplies.NONCE_ATTRIBUTE) + "'");
            assertThat(pages.response().getHeader("Cache-Control")).contains("no-store");
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.READ, LogConst.CON_DHDR, "123", "123", "history"));
        }

        @Test
        @DisplayName("should let the page frame only the origins the frame policy names")
        void shouldFrameOnlyAllowedOrigins_forConsentViewlet() throws Exception {
            when(framePolicy.frameOrigins()).thenReturn(List.of("https://login.fake.example",
                    "https://viewlet.fake.example"));
            when(assembler.assemble(anyInt(), anyString(), any(), anyBoolean(), any(), any()))
                    .thenReturn(Optional.of(page()));

            pages.get("/dhdr/history", "demographicNo", "123");

            assertThat(pages.response().getHeader("Content-Security-Policy"))
                    .contains("frame-src https://login.fake.example https://viewlet.fake.example");
        }

        @Test
        @DisplayName("should not offer to save a default to a user who may not change preferences")
        void shouldHideSaveDefault_withoutPreferenceRight() throws Exception {
            when(security.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(false);
            when(assembler.assemble(anyInt(), anyString(), any(), anyBoolean(), any(), any()))
                    .thenReturn(Optional.of(page()));

            pages.get("/dhdr/history", "demographicNo", "123");

            verify(assembler).assemble(eq(DEMO), eq(PROVIDER), any(), eq(false), any(), eq(TODAY));
        }

        @Test
        @DisplayName("should refuse a user without access to the patient before reading anything")
        void shouldRefuse_withoutPatientAccess() throws Exception {
            when(security.isAllowedAccessToPatientRecord(any(), eq(DEMO))).thenReturn(false);

            pages.get("/dhdr/history", "demographicNo", "123");

            assertThat(pages.refusal()).isEqualTo("missing required sec object (_rx)");
            verifyNoInteractions(availabilityResolver, assembler);
        }

        @Test
        @DisplayName("should refuse a request that names no patient")
        void shouldRefuse_withoutPatient() throws Exception {
            pages.get("/dhdr/history");

            assertThat(pages.refusal()).isEqualTo("missing required sec object (_rx)");
            verifyNoInteractions(assembler);
        }

        @Test
        @DisplayName("should answer 405 to a POST")
        void shouldRejectPost_withMethodNotAllowed() throws Exception {
            pages.post("/dhdr/history", "demographicNo", "123");

            assertThat(pages.response().getStatus()).isEqualTo(405);
            assertThat(pages.response().getHeader("Allow")).isEqualTo("GET, HEAD");
            verifyNoInteractions(assembler);
        }

        @Test
        @DisplayName("should answer 404 while DHDR is switched off")
        void shouldHidePage_whenSwitchedOff() throws Exception {
            switchedOff();

            pages.get("/dhdr/history", "demographicNo", "123");

            assertThat(pages.response().getStatus()).isEqualTo(404);
            verifyNoInteractions(assembler);
        }

        @Test
        @DisplayName("should answer 404, and log nothing, for a patient CARLOS does not have")
        void shouldAnswerNotFound_whenPatientMissing() throws Exception {
            when(assembler.assemble(anyInt(), anyString(), any(), anyBoolean(), any(), any()))
                    .thenReturn(Optional.empty());

            pages.get("/dhdr/history", "demographicNo", "123");

            assertThat(pages.response().getStatus()).isEqualTo(404);
            log.verifyNoInteractions();
        }
    }

    @Nested
    @DisplayName("dhdr/search")
    class Search {

        private final DhdrSearchResultViewModelAssembler assembler = new DhdrSearchResultViewModelAssembler(
                mock(DhdrPatientIdentityLoader.class), mock(DhdrEmrMedicationLoader.class));

        @BeforeEach
        void openPages() {
            pages = IntegrationPages.of(DhdrSearchController.class, security, availabilityResolver, searchService, assembler)
                    .as(loggedIn);
        }

        @Test
        @DisplayName("should search the period asked for and answer with the page's JSON")
        void shouldSearch_forValidPeriod() throws Exception {
            when(searchService.search(any(), eq(PROVIDER), any(), any())).thenReturn(outcome(DhdrSearchOutcome.NO_RECORDS));

            pages.post("/dhdr/search", "demographicNo", "123", "mode", "DAYS_BACK", "days", "30");

            ArgumentCaptor<DhdrSearchCommand> command = ArgumentCaptor.forClass(DhdrSearchCommand.class);
            verify(searchService).search(same(pages.request()), eq(PROVIDER), any(), command.capture());
            assertThat(command.getValue()).isEqualTo(DhdrSearchCommand.retrieval(DEMO, DhdrSearchPeriod.daysBack(30)));
            assertThat(pages.response().getStatus()).isEqualTo(200);
            assertThat(json().get("outcome").asText()).isEqualTo("NO_RECORDS");
            assertThat(json().get("printToken").asText()).isEqualTo("token-1");
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.READ, LogConst.CON_DHDR, "123", "123",
                    "search NO_RECORDS"));
        }

        @Test
        @DisplayName("should answer 400 with the fields at fault, and search nothing, for a bad period")
        void shouldRejectPeriod_whenInvalid() throws Exception {
            pages.post("/dhdr/search", "demographicNo", "123", "mode", "DAYS_BACK", "days", "abc");

            assertThat(pages.response().getStatus()).isEqualTo(400);
            assertThat(json().get("outcome").asText()).isEqualTo("INVALID_REQUEST");
            assertThat(json().get("invalidFields").get(0).asText()).isEqualTo("DAYS_INVALID");
            verify(searchService, never()).search(any(), any(), any(), any());
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should answer 503 without the failure's text when the search fails unexpectedly")
        void shouldAnswerUnavailable_whenSearchFails() throws Exception {
            when(searchService.search(any(), any(), any(), any()))
                    .thenThrow(new IllegalStateException("FAKE detail that must not reach the page"));

            pages.post("/dhdr/search", "demographicNo", "123", "mode", "ALL_EVENTS");

            assertThat(pages.response().getStatus()).isEqualTo(503);
            assertThat(json().get("outcome").asText()).isEqualTo("INTERNAL_ERROR");
            assertThat(pages.response().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("FAKE detail");
        }

        @Test
        @DisplayName("should refuse a user without access to the patient before searching")
        void shouldRefuse_withoutPatientAccess() throws Exception {
            when(security.hasPrivilege(any(), eq("_rx"), eq("r"), eq(DEMO))).thenReturn(false);

            pages.post("/dhdr/search", "demographicNo", "123");

            assertThat(pages.refusal()).isEqualTo("missing required sec object (_rx)");
            verifyNoInteractions(searchService, availabilityResolver);
        }

        @Test
        @DisplayName("should answer 405 to a GET and 404 while switched off")
        void shouldRefuse_forGetOrSwitchedOff() throws Exception {
            pages.get("/dhdr/search", "demographicNo", "123");
            assertThat(pages.response().getStatus()).isEqualTo(405);
            assertThat(pages.response().getHeader("Allow")).isEqualTo("POST");

            switchedOff();
            pages.post("/dhdr/search", "demographicNo", "123");
            assertThat(pages.response().getStatus()).isEqualTo(404);
            verify(searchService, never()).search(any(), any(), any(), any());
        }
    }

    @Nested
    @DisplayName("dhdr/resume")
    class Resume {


        @BeforeEach
        void openPages() {
            pages = IntegrationPages.of(DhdrPageController.class, security, availabilityResolver)
                    .as(loggedIn);
        }

        @Test
        @DisplayName("should give the return page the DHDR page's address and the note's age limit")
        void shouldOpenResumePage_forUserWithRxRead() throws Exception {
            pages.get("/dhdr/resume");

            assertThat(pages.page()).isEqualTo("dhdr/resume");

            DhdrResumeViewModel model = (DhdrResumeViewModel) pages.attribute("model");
            assertThat(model.historyPath()).isEqualTo("/carlos/dhdr/history");
            assertThat(model.maxAgeMinutes()).isEqualTo(DhdrResumeViewModelAssembler.NOTE_MAX_AGE_MINUTES);
            assertThat(pages.response().getHeader("Content-Security-Policy")).contains("'nonce-");
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should refuse a user without prescription read, or without a session")
        void shouldRefuse_withoutRxRead() throws Exception {
            when(security.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(false);
            pages.get("/dhdr/resume");

            assertThat(pages.refusal()).isEqualTo("missing required sec object (_rx)");
            assertThat(pages.as(null).get("/dhdr/resume").getStatus()).isEqualTo(403);
            verifyNoInteractions(availabilityResolver);
        }

        @Test
        @DisplayName("should answer 405 to a POST and 404 while switched off")
        void shouldRefuse_forPostOrSwitchedOff() throws Exception {
            pages.post("/dhdr/resume");
            assertThat(pages.response().getStatus()).isEqualTo(405);

            switchedOff();
            pages.get("/dhdr/resume");
            assertThat(pages.response().getStatus()).isEqualTo(404);
            assertThat(pages.attribute("model")).isNull();
        }
    }

    @Nested
    @DisplayName("dhdr/searchDefault")
    class SaveDefault {

        private final DhdrSearchDefaultPersister persister = mock(DhdrSearchDefaultPersister.class);

        @BeforeEach
        void openPages() {
            pages = IntegrationPages.of(DhdrSearchController.class, security, availabilityResolver, searchService, persister)
                    .as(loggedIn);
        }

        @Test
        @DisplayName("should save a range as days before today, so it moves with the date")
        void shouldSaveRange_asDaysAgo() throws Exception {
            pages.post("/dhdr/searchDefault", "mode", "DATE_RANGE", "from", "2026-11-08", "to", "2026-12-08");

            verify(persister).save(new DhdrSearchDefaultCommand(PROVIDER,
                    new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null, 30, 0)));
            assertThat(pages.response().getStatus()).isEqualTo(200);
            assertThat(json().get("saved").asBoolean()).isTrue();
            assertThat(json().get("message").asText()).isNotBlank().doesNotStartWith("dhdr.");
        }

        @Test
        @DisplayName("should answer 400 with the fields at fault and save nothing for a bad period")
        void shouldRejectPeriod_whenInvalid() throws Exception {
            pages.post("/dhdr/searchDefault", "mode", "DATE_RANGE", "from", "2026-12-08", "to", "2026-11-08");

            assertThat(pages.response().getStatus()).isEqualTo(400);
            assertThat(json().get("saved").asBoolean()).isFalse();
            assertThat(json().get("invalidFields").get(0).asText()).isEqualTo("FROM_AFTER_TO");
            verifyNoInteractions(persister);
        }

        @Test
        @DisplayName("should refuse a user who may not change preferences")
        void shouldRefuse_withoutPreferenceRight() throws Exception {
            when(security.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(false);

            pages.post("/dhdr/searchDefault");

            assertThat(pages.refusal()).isEqualTo("missing required sec object (_pref)");
            verifyNoInteractions(persister, availabilityResolver);
        }

        @Test
        @DisplayName("should refuse a user without prescription read")
        void shouldRefuse_withoutRxRead() throws Exception {
            when(security.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(false);

            pages.post("/dhdr/searchDefault");

            assertThat(pages.refusal()).isEqualTo("missing required sec object (_rx)");
            verifyNoInteractions(persister);
        }

        @Test
        @DisplayName("should answer 405 to a GET and 404 while switched off")
        void shouldRefuse_forGetOrSwitchedOff() throws Exception {
            pages.get("/dhdr/searchDefault");
            assertThat(pages.response().getStatus()).isEqualTo(405);

            switchedOff();
            pages.post("/dhdr/searchDefault");
            assertThat(pages.response().getStatus()).isEqualTo(404);
            verifyNoInteractions(persister);
        }
    }

    @Nested
    @DisplayName("dhdr/print")
    class Print {

        private final DhdrResultCacheService cache = mock(DhdrResultCacheService.class);
        private final DhdrSearchResultViewModelAssembler assembler = mock(DhdrSearchResultViewModelAssembler.class);
        private final DhdrHistoryPdfComposer composer = mock(DhdrHistoryPdfComposer.class);

        @BeforeEach
        void openPages() {
            pages = IntegrationPages.of(DhdrSearchController.class, security, availabilityResolver, cache, assembler, composer, searchService)
                    .as(loggedIn);
        }

        @Test
        @DisplayName("should send the PDF inline, after writing the audit row")
        void shouldSendPdf_forCachedResult() throws Exception {
            byte[] pdf = "%PDF-1.4 FAKE".getBytes(StandardCharsets.US_ASCII);
            when(cache.find("tok", PROVIDER, DEMO)).thenReturn(Optional.of(outcome(DhdrSearchOutcome.RESULTS)));
            when(composer.compose(any(), eq("https://fake.example/dhdr"), anyString(), any())).thenReturn(pdf);

            pages.post("/dhdr/print", "demographicNo", "123", "printToken", " tok ");

            assertThat(pages.response().getStatus()).isEqualTo(200);
            assertThat(pages.response().getContentType()).isEqualTo("application/pdf;charset=UTF-8");
            assertThat(pages.response().getHeader("Content-Disposition")).isEqualTo("inline; filename=\"dhdr-history.pdf\"");
            assertThat(pages.response().getHeader("Cache-Control")).contains("no-store");
            assertThat(pages.response().getContentAsByteArray()).isEqualTo(pdf);
            verify(assembler).assemble(any(), eq(DEMO), any(), any(), eq(TODAY));
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.READ, LogConst.CON_DHDR, "123", "123", "print"));
        }

        @Test
        @DisplayName("should answer 409 when the search to print is no longer held")
        void shouldAnswerConflict_whenResultExpired() throws Exception {
            when(cache.find("tok", PROVIDER, DEMO)).thenReturn(Optional.empty());

            pages.post("/dhdr/print", "demographicNo", "123", "printToken", "tok");

            assertThat(pages.response().getStatus()).isEqualTo(409);
            assertThat(json().get("outcome").asText()).isEqualTo("PRINT_EXPIRED");
            verifyNoInteractions(composer);
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should answer 400 to a print without a token")
        void shouldRejectPrint_withoutToken() throws Exception {
            pages.post("/dhdr/print", "demographicNo", "123", "printToken", "  ");

            assertThat(pages.response().getStatus()).isEqualTo(400);
            verifyNoInteractions(cache, composer);
        }

        @Test
        @DisplayName("should send nothing, and log nothing, when the printout is not a PDF or cannot be built")
        void shouldSendNothing_whenPrintoutFails() throws Exception {
            when(cache.find("tok", PROVIDER, DEMO)).thenReturn(Optional.of(outcome(DhdrSearchOutcome.RESULTS)));
            when(composer.compose(any(), any(), anyString(), any()))
                    .thenReturn("<html>".getBytes(StandardCharsets.US_ASCII))
                    .thenThrow(new IllegalStateException("FAKE"));

            for (int attempt = 0; attempt < 2; attempt++) {
                pages.post("/dhdr/print", "demographicNo", "123", "printToken", "tok");
                assertThat(pages.response().getStatus()).isEqualTo(500);
                assertThat(pages.response().getContentAsByteArray()).isEmpty();
            }
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should refuse a user without access to the patient before reading the held result")
        void shouldRefuse_withoutPatientAccess() throws Exception {
            when(security.isAllowedAccessToPatientRecord(any(), eq(DEMO))).thenReturn(false);

            pages.post("/dhdr/print", "demographicNo", "123", "printToken", "tok");

            assertThat(pages.refusal()).isEqualTo("missing required sec object (_rx)");
            verifyNoInteractions(cache, composer);
        }

        @Test
        @DisplayName("should answer 405 to a GET")
        void shouldRejectGet_withMethodNotAllowed() throws Exception {
            pages.get("/dhdr/print", "demographicNo", "123");

            assertThat(pages.response().getStatus()).isEqualTo(405);
            verifyNoInteractions(cache);
        }
    }
}
