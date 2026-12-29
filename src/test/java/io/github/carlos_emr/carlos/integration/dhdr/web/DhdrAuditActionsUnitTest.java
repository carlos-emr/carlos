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

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrConsentReportViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrTransactionLogViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentReportCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrTransactionLogCommand;
import io.github.carlos_emr.carlos.integration.dhdr.config.DhdrPrivileges;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAuditPage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReport;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionLogPages;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentReportLoader;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrTransactionLogLoader;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator.FilterError;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrConsentReportViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrPager;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrTransactionLogViewModel;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * The two DHDR audit routes, {@code admin/dhdr/consentReport} (DHDR13.02) and
 * {@code admin/dhdr/transactionLog} (DHDR15.01, CM07.01): each checks the audit right before
 * anything else, then the method, then that the install is an Ontario one; it shows the
 * unreadable-tables notice without reading, reads only valid filters, turns a failed read into a
 * notice, and writes an audit row that never carries a filter value. Every patient and provider
 * is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrAuditActionsUnitTest {

    private static final String PROVIDER = "999998";
    private static final String LAST_NAME = "FAKE-Patient";
    private static final String DEMO = "90001";
    private static final String DENIED = "missing required sec object (" + DhdrPrivileges.ADMIN_AUDIT + ")";
    private static final DhdrPager PAGER = new DhdrPager(0, 0, 1, "FAKE summary", List.of());

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo loggedIn = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DhdrAvailabilityResolver availabilityResolver = mock(DhdrAvailabilityResolver.class);
    private final DhdrAuditFilterValidator validator = new DhdrAuditFilterValidator();
    private final DhdrSettings settings = new DhdrSettings(true, "DHDR", DhdrQueryProfile.DOCUMENT_BUNDLE_2025,
            "dhdr/Bundle", "FHIR_iss", "PCOI_url", "hub.url", List.of(), DhdrSearchDefault.STANDARD,
            LocalDate.of(1900, 1, 1), 50, 1000, 120, 300, "https://fake.example/dhdr", null, null, 1L);

    private MockedStatic<LoggedInInfo> login;
    private MockedStatic<LogAction> log;

    @BeforeEach
    void setUp() {
        login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(loggedIn);
        log = mockStatic(LogAction.class);
        when(loggedIn.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.hasPrivilege(any(), eq(DhdrPrivileges.ADMIN_AUDIT), eq("r"), isNull())).thenReturn(true);
        when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.available(settings));
    }

    @AfterEach
    void tearDown() {
        log.close();
        login.close();
    }

    private void withoutAuditRight() {
        when(security.hasPrivilege(any(), eq(DhdrPrivileges.ADMIN_AUDIT), eq("r"), isNull())).thenReturn(false);
    }

    /**
     * Captures the one audit row written and returns its text arguments, so that a test can show
     * that none of them carries a filter value.
     */
    private List<String> auditRow() {
        ArgumentCaptor<String> action = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> contentId = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> demographicNo = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> data = ArgumentCaptor.forClass(String.class);
        log.verify(() -> LogAction.addLog(same(loggedIn), action.capture(), content.capture(), contentId.capture(),
                demographicNo.capture(), data.capture()));
        List<String> values = new ArrayList<>();
        values.add(action.getValue());
        values.add(content.getValue());
        values.add(contentId.getValue());
        values.add(demographicNo.getValue());
        values.add(data.getValue());
        return values;
    }

    private static void assertCarriesNone(List<String> values, String... forbidden) {
        for (String value : values) {
            if (value == null) {
                continue;
            }
            for (String filter : forbidden) {
                assertThat(value).as("audit argument").doesNotContain(filter);
            }
        }
    }

    @Nested
    @DisplayName("admin/dhdr/consentReport")
    class ConsentReport {

        private final DhdrConsentReportLoader loader = mock(DhdrConsentReportLoader.class);
        private final DhdrConsentReportViewModelAssembler assembler = mock(DhdrConsentReportViewModelAssembler.class);
        private final ViewDhdrConsentReportController action =
                new ViewDhdrConsentReportController(providerOf(availabilityResolver), providerOf(validator), providerOf(loader), providerOf(assembler));
        private final DhdrConsentReportViewModel model =
                new DhdrConsentReportViewModel(Map.of(), Map.of(), null, false, List.of(), PAGER);

        @BeforeEach
        void stubAssembler() {
            when(assembler.assemble(any(), any(), any(), any(), any())).thenReturn(model);
        }

        private DhdrConsentReport report(int page) {
            return new DhdrConsentReport(new DhdrAuditPage<>(List.of(), 150, page,
                    DhdrConsentReportLoader.PAGE_SIZE), false);
        }

        private void postFilters() {
            request.setMethod("POST");
            request.setParameter(DhdrAuditFilterValidator.FROM, "2026-12-01");
            request.setParameter(DhdrAuditFilterValidator.TO, "2026-12-08");
            request.setParameter(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, DEMO);
            request.setParameter(DhdrAuditFilterValidator.LAST_NAME, LAST_NAME);
            request.setParameter(DhdrAuditFilterValidator.PAGE, "2");
        }

        @SuppressWarnings("unchecked")
        private Map<String, String> filtersAssembled() {
            ArgumentCaptor<Map<String, String>> filters = ArgumentCaptor.forClass(Map.class);
            verify(assembler).assemble(filters.capture(), any(), any(), any(), any());
            return filters.getValue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "POST", "DELETE"})
        @DisplayName("should refuse a user without the audit right before the method or anything else")
        void shouldRefuse_withoutAuditRight(String method) {
            request.setMethod(method);
            withoutAuditRight();

            assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class).hasMessage(DENIED);

            verify(security).hasPrivilege(loggedIn, DhdrPrivileges.ADMIN_AUDIT, "r", null);
            verifyNoInteractions(availabilityResolver, loader, assembler);
            assertThat(response.getHeader("Allow")).isNull();
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(request.getAttribute("model")).isNull();
            log.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"PUT", "DELETE", "PATCH", "OPTIONS"})
        @DisplayName("should answer 405, allowing GET and POST, to any other method")
        void shouldAnswerMethodNotAllowed_forOtherMethods(String method) throws Exception {
            request.setMethod(method);

            DeclaredMethods.refuse(action, "execute", request, response);

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD, POST");
            verifyNoInteractions(availabilityResolver, loader, assembler);
        }

        @Test
        @DisplayName("should answer 404 on an install that is not an Ontario one")
        void shouldAnswerNotFound_whenNotOntario() throws Exception {
            request.setMethod("GET");
            when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.notOntario());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(404);
            verifyNoInteractions(loader, assembler);
            assertThat(request.getAttribute("model")).isNull();
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should show the report while DHDR is switched off")
        void shouldShowReport_whenDhdrSwitchedOff() throws Exception {
            request.setMethod("GET");
            when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.disabled(settings));
            when(loader.load(any())).thenReturn(report(0));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(loader).load(DhdrConsentReportCommand.FIRST_PAGE);
            assertThat(request.getAttribute("model")).isSameAs(model);
        }

        @Test
        @DisplayName("should say the tables cannot be read, without reading the report, when the schema is not ready")
        void shouldShowUnreadable_whenSchemaNotReady() throws Exception {
            request.setMethod("GET");
            when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.schemaNotReady());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(any(), eq(List.of()), isNull(),
                    eq(DhdrConsentReportViewModelAssembler.Problem.UNREADABLE), any());
            verifyNoInteractions(loader);
            assertThat(request.getAttribute("model")).isSameAs(model);
            assertThat(response.getHeader("Cache-Control")).contains("no-store");
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should ignore every query parameter on a GET, so that a name in an address is never used")
        void shouldIgnoreQueryParameters_onGet() throws Exception {
            request.setMethod("GET");
            request.setParameter(DhdrAuditFilterValidator.LAST_NAME, LAST_NAME);
            request.setParameter(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, DEMO);
            request.setParameter(DhdrAuditFilterValidator.PAGE, "2");
            when(loader.load(any())).thenReturn(report(0));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(loader).load(DhdrConsentReportCommand.FIRST_PAGE);
            assertThat(filtersAssembled()).isEmpty();
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.READ, LogConst.CON_DHDR, "consentReport", null,
                    "consentReport page=0"));
        }

        @Test
        @DisplayName("should read the posted filters and page, and show the page read")
        void shouldReadPostedFilters_onPost() throws Exception {
            postFilters();
            DhdrConsentReport report = report(2);
            when(loader.load(any())).thenReturn(report);

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(loader).load(new DhdrConsentReportCommand(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8),
                    90001, LAST_NAME, 2));
            verify(assembler).assemble(any(), eq(List.of()), same(report), isNull(), any());
            assertThat(filtersAssembled()).containsEntry(DhdrAuditFilterValidator.LAST_NAME, LAST_NAME)
                    .containsEntry(DhdrAuditFilterValidator.PAGE, "2");
            assertThat(request.getAttribute("model")).isSameAs(model);
            assertThat(response.getHeader("Cache-Control")).contains("no-store");
        }

        @Test
        @DisplayName("should write an audit row with the page read and no filter value")
        void shouldWriteAuditRow_withoutFilterValues() throws Exception {
            postFilters();
            when(loader.load(any())).thenReturn(report(2));

            action.execute(request, response);

            log.verify(() -> LogAction.addLog(loggedIn, LogConst.READ, LogConst.CON_DHDR, "consentReport", null,
                    "consentReport page=2 filtered"));
            assertCarriesNone(auditRow(), LAST_NAME, DEMO, "2026-12-01", "2026-12-08");
        }

        @Test
        @DisplayName("should not read the report, nor write an audit row, when a filter cannot be read")
        void shouldNotLoad_whenFiltersInvalid() throws Exception {
            request.setMethod("POST");
            request.setParameter(DhdrAuditFilterValidator.LAST_NAME, "FAKE%");

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verifyNoInteractions(loader);
            verify(assembler).assemble(any(), eq(List.of(new FilterError(DhdrAuditFilterValidator.LAST_NAME,
                    DhdrAuditFilterValidator.INVALID))), isNull(), isNull(), any());
            assertThat(request.getAttribute("model")).isSameAs(model);
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should say the report could not be read, and write no audit row, when reading fails")
        void shouldShowFailed_whenLoaderFails() throws Exception {
            postFilters();
            when(loader.load(any())).thenThrow(new IllegalStateException("FAKE detail that must not reach the page"));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(any(), eq(List.of()), isNull(),
                    eq(DhdrConsentReportViewModelAssembler.Problem.FAILED), any());
            assertThat(request.getAttribute("model")).isSameAs(model);
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should let a refusal from the reader through")
        void shouldRethrow_whenLoaderDenies() {
            postFilters();
            when(loader.load(any())).thenThrow(new SecurityException("FAKE denial"));

            assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class).hasMessage("FAKE denial");

            verify(assembler, never()).assemble(any(), any(), any(), any(), any());
            log.verifyNoInteractions();
        }
    }

    @Nested
    @DisplayName("admin/dhdr/transactionLog")
    class TransactionLog {

        private static final String FILTER_PROVIDER = "999997";
        private static final String REFERENCE = "FAKE-REF-1";
        private static final String OUTCOME = "CONSENT_BLOCKED";

        private final DhdrTransactionLogLoader loader = mock(DhdrTransactionLogLoader.class);
        private final DhdrTransactionLogViewModelAssembler assembler =
                mock(DhdrTransactionLogViewModelAssembler.class);
        private final ViewDhdrTransactionLogController action =
                new ViewDhdrTransactionLogController(providerOf(availabilityResolver), providerOf(validator), providerOf(loader), providerOf(assembler));
        private final DhdrTransactionLogViewModel model = new DhdrTransactionLogViewModel(Map.of(), Map.of(), null,
                "", List.of(), PAGER, List.of(), PAGER);
        private final DhdrTransactionLogCommand expected = new DhdrTransactionLogCommand(LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 8), FILTER_PROVIDER, 90001, OUTCOME, REFERENCE, 1, 0);

        @BeforeEach
        void stubAssembler() {
            when(assembler.assemble(any(), any(), any(), any(), any(), any())).thenReturn(model);
        }

        private DhdrTransactionLogPages pages(int dhdrPage, int cmsPage) {
            return new DhdrTransactionLogPages(
                    new DhdrAuditPage<>(List.of(), 120, dhdrPage, DhdrTransactionLogLoader.PAGE_SIZE),
                    new DhdrAuditPage<>(List.of(), 120, cmsPage, DhdrTransactionLogLoader.PAGE_SIZE),
                    Map.of());
        }

        private void getFilters() {
            request.setMethod("GET");
            request.setParameter(DhdrAuditFilterValidator.FROM, "2026-12-01");
            request.setParameter(DhdrAuditFilterValidator.TO, "2026-12-08");
            request.setParameter(DhdrAuditFilterValidator.PROVIDER_NO, FILTER_PROVIDER);
            request.setParameter(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, DEMO);
            request.setParameter(DhdrAuditFilterValidator.OUTCOME, OUTCOME);
            request.setParameter(DhdrAuditFilterValidator.REFERENCE, REFERENCE);
            request.setParameter(DhdrAuditFilterValidator.DHDR_PAGE, "1");
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "POST"})
        @DisplayName("should refuse a user without the audit right before the method or anything else")
        void shouldRefuse_withoutAuditRight(String method) {
            request.setMethod(method);
            withoutAuditRight();

            assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class).hasMessage(DENIED);

            verifyNoInteractions(availabilityResolver, loader, assembler);
            assertThat(response.getHeader("Allow")).isNull();
            assertThat(response.getStatus()).isEqualTo(200);
            log.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"POST", "PUT", "DELETE"})
        @DisplayName("should answer 405, allowing GET only, to any other method")
        void shouldAnswerMethodNotAllowed_forOtherMethods(String method) throws Exception {
            request.setMethod(method);

            DeclaredMethods.refuse(action, "execute", request, response);

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
            verifyNoInteractions(availabilityResolver, loader, assembler);
        }

        @Test
        @DisplayName("should answer 404 on an install that is not an Ontario one")
        void shouldAnswerNotFound_whenNotOntario() throws Exception {
            request.setMethod("GET");
            when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.notOntario());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(404);
            verifyNoInteractions(loader, assembler);
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should say the tables cannot be read, without reading the log, when the schema is not ready")
        void shouldShowUnreadable_whenSchemaNotReady() throws Exception {
            getFilters();
            when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.schemaNotReady());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(any(), eq(List.of()), isNull(), isNull(),
                    eq(DhdrTransactionLogViewModelAssembler.Problem.UNREADABLE), any());
            verifyNoInteractions(loader);
            assertThat(request.getAttribute("model")).isSameAs(model);
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should read every filter and both pages from the address")
        void shouldReadFilters_fromQuery() throws Exception {
            getFilters();
            request.setParameter(DhdrAuditFilterValidator.CMS_PAGE, "3");
            DhdrTransactionLogPages pages = pages(1, 2);
            when(loader.load(any())).thenReturn(pages);

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(loader).load(new DhdrTransactionLogCommand(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8),
                    FILTER_PROVIDER, 90001, OUTCOME, REFERENCE, 1, 3));
            verify(assembler).assemble(any(), eq(List.of()), any(DhdrTransactionLogCommand.class), same(pages),
                    isNull(), any());
            assertThat(request.getAttribute("model")).isSameAs(model);
            assertThat(response.getHeader("Cache-Control")).contains("no-store");
        }

        @Test
        @DisplayName("should read the first page of both lists when no parameter is given")
        void shouldReadFirstPages_whenNoParameters() throws Exception {
            request.setMethod("GET");
            when(loader.load(any())).thenReturn(pages(0, 0));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(loader).load(new DhdrTransactionLogCommand(null, null, null, null, null, null, 0, 0));
        }

        @Test
        @DisplayName("should write an audit row with the pages read and no filter value")
        void shouldWriteAuditRow_withoutFilterValues() throws Exception {
            getFilters();
            when(loader.load(any())).thenReturn(pages(1, 0));

            action.execute(request, response);

            log.verify(() -> LogAction.addLog(loggedIn, LogConst.READ, LogConst.CON_DHDR, "transactionLog", null,
                    "transactionLog dhdrPage=1 cmsPage=0"));
            assertCarriesNone(auditRow(), FILTER_PROVIDER, DEMO, OUTCOME, REFERENCE, "2026-12-01", "2026-12-08");
        }

        @Test
        @DisplayName("should not read the log, nor write an audit row, when a filter cannot be read")
        void shouldNotLoad_whenFiltersInvalid() throws Exception {
            request.setMethod("GET");
            request.setParameter(DhdrAuditFilterValidator.REFERENCE, "FAKE REF");

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verifyNoInteractions(loader);
            verify(assembler).assemble(any(), eq(List.of(new FilterError(DhdrAuditFilterValidator.REFERENCE,
                    DhdrAuditFilterValidator.INVALID))), isNull(), isNull(), isNull(), any());
            assertThat(request.getAttribute("model")).isSameAs(model);
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should say the log could not be read, keeping the filters read, when reading fails")
        void shouldShowFailed_whenLoaderFails() throws Exception {
            getFilters();
            when(loader.load(any())).thenThrow(new IllegalStateException("FAKE detail that must not reach the page"));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(any(), eq(List.of()), eq(expected), isNull(),
                    eq(DhdrTransactionLogViewModelAssembler.Problem.FAILED), any());
            assertThat(request.getAttribute("model")).isSameAs(model);
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should let a refusal from the reader through")
        void shouldRethrow_whenLoaderDenies() {
            getFilters();
            when(loader.load(any())).thenThrow(new SecurityException("FAKE denial"));

            assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class).hasMessage("FAKE denial");

            verify(assembler, never()).assemble(any(), any(), any(), any(), any(), any());
            log.verifyNoInteractions();
        }
    }
}
