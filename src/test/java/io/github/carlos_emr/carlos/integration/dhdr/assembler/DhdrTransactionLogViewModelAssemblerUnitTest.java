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
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrTransactionLogViewModelAssembler.Problem;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrTransactionLogCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAuditPage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionLogPages;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrTransactionLogLoader;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator.FilterError;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrPageLink;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrPager;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrTransactionLogViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrTransactionLogViewModel.CmsRow;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrTransactionLogViewModel.Detail;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrTransactionLogViewModel.DhdrRow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.ListResourceBundle;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

/**
 * The transaction log page's view model (DHDR15.01, CM07.01, OAG04.01): each DHDR and Context
 * Management interaction as a row with its identifiers, the users' names, the status colours,
 * the outcome note, and pager links that keep the filters and the other list's page. The
 * wording comes from a small bundle of this test's own. Every value is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrTransactionLogViewModelAssembler")
class DhdrTransactionLogViewModelAssemblerUnitTest {

    /** The wording the log reads. */
    static final class Words extends ListResourceBundle {
        @Override
        protected Object[][] getContents() {
            return new Object[][] {
                {"dhdr.audit.pager.summary", "Rows {0} to {1} of {2}"},
                {"dhdr.audit.pager.empty", "No interactions"},
                {"dhdr.audit.msg.unreadable", "Apply migration {0}"},
                {"dhdr.audit.msg.failed", "The log could not be read"},
                {"dhdr.audit.msg.filterErrors", "Correct the filters"},
                {"dhdr.audit.filter.error.INVALID", "{0} is not valid"},
                {"dhdr.audit.filter.providerNo", "User"},
                {"dhdr.transactionLog.msg.outcomeDhdrOnly", "The outcome narrows the DHDR list only"},
                {"dhdr.transactionLog.period", "{0} from {1} to {2}"},
                {"dhdr.transactionLog.detail.completedAt", "Completed"},
                {"dhdr.transactionLog.detail.gatewayTransactionId", "Gateway transaction"},
                {"dhdr.transactionLog.detail.correlationId", "Correlation"},
                {"dhdr.transactionLog.detail.ehrTransactionId", "EHR transaction"},
                {"dhdr.transactionLog.detail.supportRef", "Support reference"},
                {"dhdr.transactionLog.detail.gatewayClientId", "Gateway client"},
                {"dhdr.transactionLog.detail.uao", "Organisation"},
                {"dhdr.transactionLog.detail.period", "Period"},
                {"dhdr.transactionLog.detail.bundleId", "Bundle"},
                {"dhdr.transactionLog.detail.documentIds", "Documents"},
                {"dhdr.transactionLog.detail.dispenseRefs", "Dispenses"},
                {"dhdr.transactionLog.detail.issues", "Issues"},
                {"dhdr.transactionLog.detail.emrMessage", "CARLOS message"},
                {"dhdr.transactionLog.detail.service", "Service"},
                {"dhdr.transactionLog.detail.errorCodes", "Error codes"},
                {"dhdr.transactionLog.detail.cmsMessage", "Context Management message"},
            };
        }
    }

    private static final ResourceBundle BUNDLE = new Words();
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final Instant STARTED = Instant.parse("2026-12-08T15:30:00Z");
    private static final int PAGE_SIZE = DhdrTransactionLogLoader.PAGE_SIZE;
    private static final DhdrTransactionLogCommand FILTERED = new DhdrTransactionLogCommand(
            LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8), "999998", 90001, "CONSENT_BLOCKED", "FAKE-REF-1",
            1, 2);
    private static final String FILTER_QUERY = "?from=2026-12-01&to=2026-12-08&providerNo=999998"
            + "&demographicNo=90001&outcome=CONSENT_BLOCKED&reference=FAKE-REF-1";

    private final DhdrTransactionLogViewModelAssembler assembler = new DhdrTransactionLogViewModelAssembler(ZONE);

    private static DhdrTransactionLog dhdr(String status) {
        DhdrTransactionLog row = new DhdrTransactionLog();
        row.setId(1L);
        row.setStartedAt(STARTED);
        row.setProviderNo("999998");
        row.setDemographicNo(90001);
        row.setTransactionType("DHDR_SEARCH");
        row.setStatus(status);
        row.setHttpStatus(200);
        row.setOutcome("RESULTS");
        row.setResultCount(3);
        row.setEmrTransactionId("FAKE-EMR-1");
        return row;
    }

    private static CmsContextLog cms(String status) {
        CmsContextLog row = new CmsContextLog();
        row.setId(2L);
        row.setCreatedAt(STARTED);
        row.setProviderNo("999997");
        row.setDemographicNo(90001);
        row.setAction("Patient-open");
        row.setAttemptNo(2);
        row.setStatus(status);
        row.setHttpStatus(503);
        row.setXRequestId("FAKE-REQ-2");
        return row;
    }

    private static <T> DhdrAuditPage<T> page(List<T> rows, long total, int page) {
        return new DhdrAuditPage<>(rows, total, page, PAGE_SIZE);
    }

    private static DhdrTransactionLogPages pages(List<DhdrTransactionLog> dhdr, List<CmsContextLog> cms) {
        return new DhdrTransactionLogPages(page(dhdr, dhdr.size(), 0), page(cms, cms.size(), 0),
                Map.of("999998", "FAKE-Doctor FAKE-Provider"));
    }

    private static DhdrTransactionLogCommand unfiltered() {
        return new DhdrTransactionLogCommand(null, null, null, null, null, null, 0, 0);
    }

    private DhdrTransactionLogViewModel assemble(DhdrTransactionLogCommand command, DhdrTransactionLogPages pages) {
        return assembler.assemble(Map.of(), List.of(), command, pages, null, BUNDLE);
    }

    private static DhdrPageLink number(DhdrPager pager, int page) {
        return pager.links().stream()
                .filter(link -> DhdrPageLink.NUMBER.equals(link.kind()) && link.page() == page)
                .findFirst()
                .orElseThrow();
    }

    @Nested
    @DisplayName("DHDR rows")
    class DhdrRows {

        @Test
        @DisplayName("should show each column of an interaction, at the clinic's time")
        void shouldShowColumns_forDhdrInteraction() {
            DhdrRow row = assemble(unfiltered(), pages(List.of(dhdr("SUCCESS")), List.of())).dhdrRows().get(0);

            assertThat(row.started()).isEqualTo("2026-12-08 10:30");
            assertThat(row.user()).isEqualTo("FAKE-Doctor FAKE-Provider (999998)");
            assertThat(row.patientNo()).isEqualTo("90001");
            assertThat(row.type()).isEqualTo("DHDR_SEARCH");
            assertThat(row.status()).isEqualTo("SUCCESS");
            assertThat(row.statusLevel()).isEqualTo("success");
            assertThat(row.httpStatus()).isEqualTo("200");
            assertThat(row.outcome()).isEqualTo("RESULTS");
            assertThat(row.results()).isEqualTo("3");
            assertThat(row.requestId()).isEqualTo("FAKE-EMR-1");
            assertThat(row.details()).isEmpty();
        }

        @Test
        @DisplayName("should list only the identifiers and messages that have a value, labelled, in order")
        void shouldListDetails_onlyWhenPresent() {
            DhdrTransactionLog row = dhdr("FAILURE");
            row.setCompletedAt(STARTED.plusSeconds(90));
            row.setGatewayTransactionId("FAKE-GW-1");
            row.setCorrelationId("   ");
            row.setEhrTransactionId("");
            row.setSupportRef("FAKE-SUP-1");
            row.setUao("FAKE-UAO");
            row.setSearchMode("DATE_RANGE");
            row.setSearchFrom(LocalDate.of(2026, 11, 8));
            row.setSearchTo(LocalDate.of(2026, 12, 8));
            row.setIssues("FAKE issue text");
            row.setEmrMessage("FAKE message");

            DhdrRow shown = assemble(unfiltered(), pages(List.of(row), List.of())).dhdrRows().get(0);

            assertThat(shown.details()).containsExactly(
                    new Detail("Completed", "2026-12-08 10:31"),
                    new Detail("Gateway transaction", "FAKE-GW-1"),
                    new Detail("Support reference", "FAKE-SUP-1"),
                    new Detail("Organisation", "FAKE-UAO"),
                    new Detail("Period", "DATE_RANGE from 2026-11-08 to 2026-12-08"),
                    new Detail("Issues", "FAKE issue text"),
                    new Detail("CARLOS message", "FAKE message"));
        }

        @Test
        @DisplayName("should list every identifier a DHDR interaction can carry")
        void shouldListAllDetails_whenAllPresent() {
            DhdrTransactionLog row = dhdr("SUCCESS");
            row.setCorrelationId("FAKE-COR-1");
            row.setEhrTransactionId("FAKE-EHR-1");
            row.setGatewayClientId("FAKE-CLIENT");
            row.setBundleId("FAKE-BUNDLE");
            row.setDocumentIds("FAKE-DOC-1,FAKE-DOC-2");
            row.setDispenseRefs("FAKE-DISP-1");

            DhdrRow shown = assemble(unfiltered(), pages(List.of(row), List.of())).dhdrRows().get(0);

            assertThat(shown.details()).extracting(Detail::label).containsExactly("Correlation", "EHR transaction",
                    "Gateway client", "Bundle", "Documents", "Dispenses");
        }

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({"SUCCESS, success", "FAILURE, danger", "NOT_SENT, secondary", "FAKE_OTHER, secondary"})
        @DisplayName("should colour an answered search green, a failed one red and the rest grey")
        void shouldGiveStatusLevel_forDhdrStatus(String status, String level) {
            DhdrRow row = assemble(unfiltered(), pages(List.of(dhdr(status)), List.of())).dhdrRows().get(0);

            assertThat(row.statusLevel()).isEqualTo(level);
        }

        @Test
        @DisplayName("should show a user with no name on file by number, and no user as empty text")
        void shouldShowUser_byNumberOrEmpty() {
            DhdrTransactionLog unnamed = dhdr(null);
            unnamed.setProviderNo("999997");
            DhdrTransactionLog nobody = dhdr(null);
            nobody.setProviderNo(null);
            nobody.setDemographicNo(null);
            nobody.setHttpStatus(null);
            nobody.setResultCount(null);

            List<DhdrRow> rows = assemble(unfiltered(), pages(List.of(unnamed, nobody), List.of())).dhdrRows();

            assertThat(rows.get(0).user()).isEqualTo("999997");
            assertThat(rows.get(0).statusLevel()).isEqualTo("secondary");
            assertThat(rows.get(1).user()).isEmpty();
            assertThat(rows.get(1).patientNo()).isEmpty();
            assertThat(rows.get(1).httpStatus()).isEmpty();
            assertThat(rows.get(1).results()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Context Management rows")
    class CmsRows {

        @Test
        @DisplayName("should show each column of an attempt and its identifiers")
        void shouldShowColumns_forCmsAttempt() {
            CmsContextLog row = cms("FAILED");
            row.setServiceName("FAKE-CMS");
            row.setXCorrelationId("FAKE-COR-2");
            row.setXLobTxId("FAKE-LOB-2");
            row.setSupportRef("FAKE-SUP-2");
            row.setGatewayClientId(" ");
            row.setErrorCodes("FAKE-E1");
            row.setCmsMessage("FAKE refusal");
            row.setEmrMessage(null);

            CmsRow shown = assemble(unfiltered(), pages(List.of(), List.of(row))).cmsRows().get(0);

            assertThat(shown.at()).isEqualTo("2026-12-08 10:30");
            assertThat(shown.user()).isEqualTo("999997");
            assertThat(shown.patientNo()).isEqualTo("90001");
            assertThat(shown.action()).isEqualTo("Patient-open");
            assertThat(shown.attempt()).isEqualTo("2");
            assertThat(shown.status()).isEqualTo("FAILED");
            assertThat(shown.statusLevel()).isEqualTo(DhdrNotice.DANGER);
            assertThat(shown.httpStatus()).isEqualTo("503");
            assertThat(shown.requestId()).isEqualTo("FAKE-REQ-2");
            assertThat(shown.details()).containsExactly(
                    new Detail("Service", "FAKE-CMS"),
                    new Detail("Correlation", "FAKE-COR-2"),
                    new Detail("EHR transaction", "FAKE-LOB-2"),
                    new Detail("Support reference", "FAKE-SUP-2"),
                    new Detail("Error codes", "FAKE-E1"),
                    new Detail("Context Management message", "FAKE refusal"));
        }

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({"ACKNOWLEDGED, success", "NOT_NEEDED, success", "NOT_SENT, secondary", "FAILED, danger",
                "FAKE_OTHER, danger"})
        @DisplayName("should colour an acknowledged or unneeded event green, one never sent grey and the rest red")
        void shouldGiveStatusLevel_forCmsStatus(String status, String level) {
            CmsRow row = assemble(unfiltered(), pages(List.of(), List.of(cms(status)))).cmsRows().get(0);

            assertThat(row.statusLevel()).isEqualTo(level);
        }

        @Test
        @DisplayName("should colour an attempt with no status grey")
        void shouldGiveSecondary_whenCmsStatusMissing() {
            CmsRow row = assemble(unfiltered(), pages(List.of(), List.of(cms(null)))).cmsRows().get(0);

            assertThat(row.statusLevel()).isEqualTo("secondary");
            assertThat(row.status()).isEmpty();
        }

        @Test
        @DisplayName("should show a named user with the number in brackets")
        void shouldShowNamedUser_withNumber() {
            CmsContextLog row = cms("ACKNOWLEDGED");
            row.setProviderNo("999998");

            CmsRow shown = assemble(unfiltered(), pages(List.of(), List.of(row))).cmsRows().get(0);

            assertThat(shown.user()).isEqualTo("FAKE-Doctor FAKE-Provider (999998)");
        }
    }

    @Nested
    @DisplayName("outcome note and paging")
    class OutcomeNoteAndPaging {

        @Test
        @DisplayName("should say the outcome narrows the DHDR list only when an outcome filter is in force")
        void shouldShowOutcomeNote_whenOutcomeFiltered() {
            DhdrTransactionLogViewModel model = assemble(FILTERED, pages(List.of(), List.of()));

            assertThat(model.outcomeNote()).isEqualTo("The outcome narrows the DHDR list only");
            assertThat(model.notice()).isNull();
        }

        @Test
        @DisplayName("should show no outcome note without an outcome filter")
        void shouldShowNoOutcomeNote_whenNoOutcomeFilter() {
            assertThat(assemble(unfiltered(), pages(List.of(), List.of())).outcomeNote()).isEmpty();
        }

        @Test
        @DisplayName("should keep the filters and the other list's page in each list's links")
        void shouldKeepFiltersAndOtherPage_inPagerQueries() {
            DhdrTransactionLogPages pages = new DhdrTransactionLogPages(
                    page(Collections.nCopies(3, dhdr("SUCCESS")), 120, 1),
                    page(List.of(cms("ACKNOWLEDGED")), 120, 2),
                    Map.of());

            DhdrTransactionLogViewModel model = assemble(FILTERED, pages);

            assertThat(model.dhdrPager().page()).isEqualTo(1);
            assertThat(number(model.dhdrPager(), 0).query()).isEqualTo(FILTER_QUERY + "&cmsPage=2");
            assertThat(number(model.dhdrPager(), 2).query()).isEqualTo(FILTER_QUERY + "&dhdrPage=2&cmsPage=2");
            assertThat(number(model.dhdrPager(), 1).query()).isEmpty();
            assertThat(model.cmsPager().page()).isEqualTo(2);
            assertThat(number(model.cmsPager(), 0).query()).isEqualTo(FILTER_QUERY + "&dhdrPage=1");
            assertThat(number(model.cmsPager(), 1).query()).isEqualTo(FILTER_QUERY + "&dhdrPage=1&cmsPage=1");
            assertThat(model.dhdrPager().summary()).isEqualTo("Rows 51 to 53 of 120");
        }

        @Test
        @DisplayName("should carry only the page when no filter is in force")
        void shouldCarryOnlyPage_whenUnfiltered() {
            DhdrTransactionLogPages pages = new DhdrTransactionLogPages(page(List.of(dhdr("SUCCESS")), 120, 0),
                    page(List.of(), 0, 0), Map.of());

            DhdrTransactionLogViewModel model = assemble(unfiltered(), pages);

            assertThat(number(model.dhdrPager(), 1).query()).isEqualTo("?dhdrPage=1");
            assertThat(model.cmsPager().links()).isEmpty();
            assertThat(model.cmsPager().summary()).isEqualTo("No interactions");
        }
    }

    @Nested
    @DisplayName("problems")
    class Problems {

        private final DhdrTransactionLogPages full = new DhdrTransactionLogPages(
                page(List.of(dhdr("SUCCESS")), 120, 1), page(List.of(cms("FAILED")), 120, 1),
                Map.of("999998", "FAKE-Doctor FAKE-Provider"));

        @Test
        @DisplayName("should name the migration to apply and show empty lists when the tables cannot be read")
        void shouldShowUnreadable_whenSchemaNotReady() {
            DhdrTransactionLogViewModel model = assembler.assemble(Map.of(), List.of(), null, null,
                    Problem.UNREADABLE, BUNDLE);

            assertThat(model.notice().kind()).isEqualTo("log");
            assertThat(model.notice().level()).isEqualTo(DhdrNotice.DANGER);
            assertThat(model.notice().text()).isEqualTo("Apply migration " + DhdrAvailabilityResolver.MIGRATION);
            assertThat(model.dhdrRows()).isEmpty();
            assertThat(model.cmsRows()).isEmpty();
            assertThat(model.dhdrPager().links()).isEmpty();
            assertThat(model.cmsPager().links()).isEmpty();
            assertThat(model.outcomeNote()).isEmpty();
        }

        @Test
        @DisplayName("should say the log could not be read and show neither list, even with pages and an outcome")
        void shouldShowFailed_whenLoadFailed() {
            DhdrTransactionLogViewModel model = assembler.assemble(Map.of(), List.of(), FILTERED, full,
                    Problem.FAILED, BUNDLE);

            assertThat(model.notice().text()).isEqualTo("The log could not be read");
            assertThat(model.dhdrRows()).isEmpty();
            assertThat(model.cmsRows()).isEmpty();
            assertThat(model.dhdrPager().total()).isZero();
            assertThat(model.dhdrPager().links()).isEmpty();
            assertThat(model.cmsPager().links()).isEmpty();
            assertThat(model.outcomeNote()).isEmpty();
        }

        @Test
        @DisplayName("should ask for the filters to be corrected, word each one and show neither list")
        void shouldShowFilterErrors_whenFiltersInvalid() {
            DhdrTransactionLogViewModel model = assembler.assemble(
                    Map.of(DhdrAuditFilterValidator.PROVIDER_NO, "1234567"),
                    List.of(new FilterError(DhdrAuditFilterValidator.PROVIDER_NO, DhdrAuditFilterValidator.INVALID)),
                    FILTERED, full, null, BUNDLE);

            assertThat(model.notice().text()).isEqualTo("Correct the filters");
            assertThat(model.filterErrors()).containsOnly(entry(DhdrAuditFilterValidator.PROVIDER_NO,
                    "User is not valid"));
            assertThat(model.dhdrRows()).isEmpty();
            assertThat(model.cmsRows()).isEmpty();
            assertThat(model.dhdrPager().links()).isEmpty();
            assertThat(model.outcomeNote()).isEmpty();
        }

        @Test
        @DisplayName("should show empty lists when no command or no pages were read")
        void shouldShowEmptyLists_whenNothingRead() {
            DhdrTransactionLogViewModel noCommand = assembler.assemble(Map.of(), List.of(), null, full, null, BUNDLE);
            DhdrTransactionLogViewModel noPages = assembler.assemble(Map.of(), List.of(), FILTERED, null, null,
                    BUNDLE);

            assertThat(noCommand.dhdrRows()).isEmpty();
            assertThat(noCommand.notice()).isNull();
            assertThat(noPages.cmsRows()).isEmpty();
            assertThat(noPages.outcomeNote()).isEmpty();
        }
    }

    @Test
    @DisplayName("should show the log's filters again, trimmed, with empty text for the rest")
    void shouldEchoLogFilters_only() {
        DhdrTransactionLogViewModel model = assembler.assemble(Map.of(
                DhdrAuditFilterValidator.REFERENCE, " FAKE-REF-1 ",
                DhdrAuditFilterValidator.DHDR_PAGE, "3",
                DhdrAuditFilterValidator.LAST_NAME, "FAKE-Patient"), List.of(), unfiltered(),
                pages(List.of(), List.of()), null, BUNDLE);

        assertThat(model.filters().keySet()).containsExactlyInAnyOrderElementsOf(DhdrAuditFilterValidator.LOG_FILTERS);
        assertThat(model.filters()).containsEntry(DhdrAuditFilterValidator.REFERENCE, "FAKE-REF-1")
                .containsEntry(DhdrAuditFilterValidator.FROM, "")
                .doesNotContainKey(DhdrAuditFilterValidator.DHDR_PAGE)
                .doesNotContainKey(DhdrAuditFilterValidator.LAST_NAME);
    }

    @Test
    @DisplayName("should have English labels for every detail, the outcome note and every notice")
    void shouldWordEveryLabel_inEnglishBundle() {
        ResourceBundle english = ResourceBundle.getBundle(DhdrText.BUNDLE, Locale.ENGLISH);
        DhdrTransactionLog dhdr = dhdr("SUCCESS");
        dhdr.setCompletedAt(STARTED);
        dhdr.setGatewayTransactionId("FAKE-GW-1");
        dhdr.setCorrelationId("FAKE-COR-1");
        dhdr.setEhrTransactionId("FAKE-EHR-1");
        dhdr.setSupportRef("FAKE-SUP-1");
        dhdr.setGatewayClientId("FAKE-CLIENT");
        dhdr.setUao("FAKE-UAO");
        dhdr.setSearchMode("DAYS_BACK");
        dhdr.setSearchFrom(LocalDate.of(2026, 11, 8));
        dhdr.setSearchTo(LocalDate.of(2026, 12, 8));
        dhdr.setBundleId("FAKE-BUNDLE");
        dhdr.setDocumentIds("FAKE-DOC-1");
        dhdr.setDispenseRefs("FAKE-DISP-1");
        dhdr.setIssues("FAKE issue");
        dhdr.setEmrMessage("FAKE message");
        CmsContextLog cms = cms("FAILED");
        cms.setServiceName("FAKE-CMS");
        cms.setXCorrelationId("FAKE-COR-2");
        cms.setXLobTxId("FAKE-LOB-2");
        cms.setSupportRef("FAKE-SUP-2");
        cms.setGatewayClientId("FAKE-CLIENT");
        cms.setErrorCodes("FAKE-E1");
        cms.setCmsMessage("FAKE refusal");
        cms.setEmrMessage("FAKE message");

        DhdrTransactionLogViewModel model = assembler.assemble(Map.of(), List.of(), FILTERED,
                pages(List.of(dhdr), List.of(cms)), null, english);

        assertThat(model.dhdrRows().get(0).details()).hasSize(13)
                .allSatisfy(detail -> assertThat(detail.label()).isNotBlank().doesNotStartWith("dhdr."));
        assertThat(model.dhdrRows().get(0).details()).extracting(Detail::value)
                .anySatisfy(value -> assertThat(value).contains("DAYS_BACK", "2026-11-08", "2026-12-08"));
        assertThat(model.cmsRows().get(0).details()).hasSize(8)
                .allSatisfy(detail -> assertThat(detail.label()).isNotBlank().doesNotStartWith("dhdr."));
        assertThat(model.outcomeNote()).isNotBlank().doesNotStartWith("dhdr.");
        assertThat(model.dhdrPager().summary()).isNotBlank().doesNotStartWith("dhdr.");
        assertThat(assembler.assemble(Map.of(), List.of(), null, null, Problem.UNREADABLE, english).notice().text())
                .contains(DhdrAvailabilityResolver.MIGRATION).doesNotContain("dhdr.");
        assertThat(assembler.assemble(Map.of(), List.of(), null, null, Problem.FAILED, english).notice().text())
                .isNotBlank().doesNotStartWith("dhdr.");
        for (String field : DhdrAuditFilterValidator.LOG_FILTERS) {
            DhdrTransactionLogViewModel refused = assembler.assemble(Map.of(), List.of(new FilterError(field,
                    DhdrAuditFilterValidator.INVALID)), null, null, null, english);
            assertThat(refused.filterErrors().get(field)).as("message for %s", field).isNotBlank()
                    .doesNotContain("dhdr.");
            assertThat(refused.notice().text()).isNotBlank().doesNotStartWith("dhdr.");
        }
    }

    @Test
    @DisplayName("should refuse a missing zone")
    void shouldRefuse_whenZoneMissing() {
        assertThatThrownBy(() -> new DhdrTransactionLogViewModelAssembler(null))
                .isInstanceOf(NullPointerException.class);
    }
}
