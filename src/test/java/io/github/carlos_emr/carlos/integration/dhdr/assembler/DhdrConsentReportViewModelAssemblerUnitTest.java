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

import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrConsentReportViewModelAssembler.Problem;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAuditPage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes.FinalOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReport;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReportEntry;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentReportLoader;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator.FilterError;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrConsentReportViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrConsentReportViewModel.Row;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.ListResourceBundle;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

/**
 * The temporary consent unblock report's view model (DHDR13.02 items a to f, DHDR15.02 items d
 * to f): each decision's row in words, the notice above the list, whether a filter is in force,
 * and the filters shown again. The wording comes from a small bundle of this test's own, so that
 * a code with no words can be told from one that has them. Every patient and provider is
 * synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrConsentReportViewModelAssembler")
class DhdrConsentReportViewModelAssemblerUnitTest {

    /** The wording the report reads; codes left out here must be shown as stored. */
    static final class Words extends ListResourceBundle {
        @Override
        protected Object[][] getContents() {
            return new Object[][] {
                {"dhdr.audit.pager.summary", "Rows {0} to {1} of {2}"},
                {"dhdr.audit.pager.empty", "No decisions"},
                {"dhdr.audit.msg.unreadable", "Apply migration {0}"},
                {"dhdr.audit.msg.failed", "The report could not be read"},
                {"dhdr.audit.msg.filterErrors", "Correct the filters"},
                {"dhdr.audit.filter.error.INVALID", "{0} is not valid"},
                {"dhdr.audit.filter.lastName", "Last name"},
                {"dhdr.consentReport.msg.tooManyNames", "More than {0} patients"},
                {"dhdr.consentReport.choice.CONTINUE", "Continue"},
                {"dhdr.consentReport.choice.REFUSE", "Refuse"},
                {"dhdr.consentReport.outcome.OVERRIDE_REPORTED", "Override reported"},
                {"dhdr.consentReport.outcome.REFUSED", "Refused"},
                {"dhdr.consentReport.outcome.LAPSED", "Lapsed"},
                {"dhdr.consentReport.outcome.inProgress", "In progress"},
                {"dhdr.consentReport.close.ACKNOWLEDGED", "Closed"},
            };
        }
    }

    private static final ResourceBundle BUNDLE = new Words();
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final Instant DECIDED = Instant.parse("2026-12-08T15:30:00Z");
    private static final Set<FinalOutcome> WARNING_OUTCOMES = Set.of(FinalOutcome.VIEWLET_ERROR,
            FinalOutcome.VIEWLET_NOT_LOADED, FinalOutcome.CONTEXT_ABANDONED, FinalOutcome.CONNECTION_CHANGED,
            FinalOutcome.NOT_STARTED, FinalOutcome.LAPSED);

    private final DhdrConsentReportViewModelAssembler assembler = new DhdrConsentReportViewModelAssembler(ZONE);

    private static DhdrConsentOverride decision(String finalOutcome) {
        DhdrConsentOverride decision = new DhdrConsentOverride();
        decision.setId(7L);
        decision.setCreatedAt(DECIDED);
        decision.setProviderNo("999998");
        decision.setDemographicNo(90001);
        decision.setDecision(DhdrConsentCodes.Decision.CONTINUE.name());
        decision.setReason("FAKE reason given at the prompt");
        decision.setFinalOutcome(finalOutcome);
        decision.setPatientCloseStatus(DhdrConsentCodes.CloseStatus.ACKNOWLEDGED.name());
        decision.setResubmitOutcome("RESULTS");
        return decision;
    }

    private static DhdrTransactionLog search() {
        DhdrTransactionLog search = new DhdrTransactionLog();
        search.setId(11L);
        search.setEmrTransactionId("FAKE-EMR-11");
        search.setTransactionType("DHDR_SEARCH");
        search.setStatus("FAILURE");
        return search;
    }

    private static DhdrConsentReportEntry reportEntry(DhdrConsentOverride decision, DhdrTransactionLog search,
            boolean lapsed) {
        return new DhdrConsentReportEntry(decision, search, "FAKE-Doctor FAKE-Provider", " Ann ", "FAKE-Patient",
                "FAKE-HIN-0001 ZZ", lapsed);
    }

    private static DhdrConsentReport report(DhdrConsentReportEntry... entries) {
        return new DhdrConsentReport(new DhdrAuditPage<>(List.of(entries), entries.length, 0,
                DhdrConsentReportLoader.PAGE_SIZE), false);
    }

    private DhdrConsentReportViewModel assemble(DhdrConsentReport report) {
        return assembler.assemble(Map.of(), List.of(), report, null, BUNDLE);
    }

    private Row row(DhdrConsentReportEntry entry) {
        return assemble(report(entry)).rows().get(0);
    }

    @Nested
    @DisplayName("rows")
    class Rows {

        @Test
        @DisplayName("should show every column of a finished decision in words, at the clinic's time")
        void shouldShowRow_forFinishedDecision() {
            DhdrConsentOverride decision = decision(FinalOutcome.OVERRIDE_REPORTED.name());

            Row row = row(reportEntry(decision, search(), false));

            assertThat(row.when()).isEqualTo("2026-12-08 10:30");
            assertThat(row.userName()).isEqualTo("FAKE-Doctor FAKE-Provider");
            assertThat(row.providerNo()).isEqualTo("999998");
            assertThat(row.patientNo()).isEqualTo("90001");
            assertThat(row.patientName()).isEqualTo("Ann FAKE-Patient");
            assertThat(row.healthCard()).isEqualTo("FAKE-HIN-0001 ZZ");
            assertThat(row.choice()).isEqualTo("Continue");
            assertThat(row.choiceCode()).isEqualTo("CONTINUE");
            assertThat(row.reason()).isEqualTo("FAKE reason given at the prompt");
            assertThat(row.outcome()).isEqualTo("Override reported");
            assertThat(row.outcomeLevel()).isEqualTo("success");
            assertThat(row.closeStatus()).isEqualTo("Closed");
            assertThat(row.searchId()).isEqualTo("FAKE-EMR-11");
            assertThat(row.searchType()).isEqualTo("DHDR_SEARCH");
            assertThat(row.searchStatus()).isEqualTo("FAILURE");
            assertThat(row.resubmit()).isEqualTo("RESULTS");
        }

        @ParameterizedTest
        @EnumSource(FinalOutcome.class)
        @DisplayName("should colour the viewlet's success green, endings that need a look amber and the rest grey")
        void shouldGiveOutcomeLevel_forEachFinalOutcome(FinalOutcome outcome) {
            Row row = row(reportEntry(decision(outcome.name()), search(), false));

            String expected = outcome == FinalOutcome.OVERRIDE_REPORTED ? "success"
                    : WARNING_OUTCOMES.contains(outcome) ? "warning" : "secondary";
            assertThat(row.outcomeLevel()).isEqualTo(expected);
        }

        @Test
        @DisplayName("should show an open session past its eight hours as lapsed")
        void shouldShowLapsed_whenOpenSessionLapsed() {
            Row row = row(reportEntry(decision(null), search(), true));

            assertThat(row.outcome()).isEqualTo("Lapsed");
            assertThat(row.outcomeLevel()).isEqualTo("warning");
        }

        @Test
        @DisplayName("should show an open session that has not lapsed as in progress")
        void shouldShowInProgress_whenOpenSessionCurrent() {
            Row row = row(reportEntry(decision(null), search(), false));

            assertThat(row.outcome()).isEqualTo("In progress");
            assertThat(row.outcomeLevel()).isEqualTo(DhdrNotice.INFO);
        }

        @Test
        @DisplayName("should show the final outcome even when the entry is marked lapsed")
        void shouldPreferFinalOutcome_overLapsed() {
            Row row = row(reportEntry(decision(FinalOutcome.REFUSED.name()), search(), true));

            assertThat(row.outcome()).isEqualTo("Refused");
            assertThat(row.outcomeLevel()).isEqualTo("secondary");
        }

        @Test
        @DisplayName("should leave the search columns empty when the blocked search's row is gone")
        void shouldLeaveSearchEmpty_whenSearchMissing() {
            Row row = row(reportEntry(decision(FinalOutcome.OVERRIDE_REPORTED.name()), null, false));

            assertThat(row.searchId()).isEmpty();
            assertThat(row.searchType()).isEmpty();
            assertThat(row.searchStatus()).isEmpty();
        }

        @Test
        @DisplayName("should show a code that has no words as it is stored")
        void shouldShowCodeAsStored_whenNoWords() {
            DhdrConsentOverride decision = decision("FAKE_FUTURE_OUTCOME");
            decision.setDecision("FAKE_CHOICE");
            decision.setPatientCloseStatus(DhdrConsentCodes.CloseStatus.NOT_SENT.name());

            Row row = row(reportEntry(decision, search(), false));

            assertThat(row.outcome()).isEqualTo("FAKE_FUTURE_OUTCOME");
            assertThat(row.outcomeLevel()).isEqualTo("secondary");
            assertThat(row.choice()).isEqualTo("FAKE_CHOICE");
            assertThat(row.choiceCode()).isEqualTo("FAKE_CHOICE");
            assertThat(row.closeStatus()).isEqualTo("NOT_SENT");
        }

        @Test
        @DisplayName("should leave unknown values empty, never null")
        void shouldLeaveMissingValuesEmpty_forSparseDecision() {
            DhdrConsentOverride decision = new DhdrConsentOverride();
            decision.setDecision(DhdrConsentCodes.Decision.REFUSE.name());

            Row row = row(new DhdrConsentReportEntry(decision, null, null, null, null, null, false));

            assertThat(row.when()).isEmpty();
            assertThat(row.userName()).isEmpty();
            assertThat(row.providerNo()).isEmpty();
            assertThat(row.patientNo()).isEmpty();
            assertThat(row.patientName()).isEmpty();
            assertThat(row.healthCard()).isEmpty();
            assertThat(row.choice()).isEqualTo("Refuse");
            assertThat(row.reason()).isEmpty();
            assertThat(row.closeStatus()).isEmpty();
            assertThat(row.resubmit()).isEmpty();
        }

        @Test
        @DisplayName("should keep the rows in the order read and page them without links to follow")
        void shouldKeepOrderAndPostedPaging_forPage() {
            DhdrConsentOverride first = decision(FinalOutcome.OVERRIDE_REPORTED.name());
            DhdrConsentOverride second = decision(FinalOutcome.REFUSED.name());
            second.setProviderNo("999997");
            DhdrConsentReport report = new DhdrConsentReport(new DhdrAuditPage<>(
                    List.of(reportEntry(first, search(), false), reportEntry(second, search(), false)), 120, 1,
                    DhdrConsentReportLoader.PAGE_SIZE), false);

            DhdrConsentReportViewModel model = assemble(report);

            assertThat(model.rows()).extracting(Row::providerNo).containsExactly("999998", "999997");
            assertThat(model.pager().total()).isEqualTo(120);
            assertThat(model.pager().page()).isEqualTo(1);
            assertThat(model.pager().pageCount()).isEqualTo(3);
            assertThat(model.pager().summary()).isEqualTo("Rows 51 to 52 of 120");
            assertThat(model.pager().links()).isNotEmpty().allSatisfy(link -> assertThat(link.query()).isEmpty());
        }
    }

    @Nested
    @DisplayName("notices")
    class Notices {

        @Test
        @DisplayName("should show no notice, and the words for an empty list, when nothing matches")
        void shouldShowNoNotice_whenReportEmpty() {
            DhdrConsentReportViewModel model = assemble(report());

            assertThat(model.notice()).isNull();
            assertThat(model.rows()).isEmpty();
            assertThat(model.pager().summary()).isEqualTo("No decisions");
            assertThat(model.pager().links()).isEmpty();
        }

        @Test
        @DisplayName("should name the migration to apply, and show no rows, when the tables cannot be read")
        void shouldShowUnreadable_whenSchemaNotReady() {
            DhdrConsentReportViewModel model = assembler.assemble(Map.of(), List.of(), null, Problem.UNREADABLE,
                    BUNDLE);

            assertThat(model.notice().level()).isEqualTo(DhdrNotice.DANGER);
            assertThat(model.notice().kind()).isEqualTo("report");
            assertThat(model.notice().text()).isEqualTo("Apply migration " + DhdrAvailabilityResolver.MIGRATION);
            assertThat(model.rows()).isEmpty();
            assertThat(model.pager().total()).isZero();
        }

        @Test
        @DisplayName("should say the report could not be read, and show no rows even if a page was given")
        void shouldShowFailed_whenLoadFailed() {
            DhdrConsentReportViewModel model = assembler.assemble(Map.of(), List.of(),
                    report(reportEntry(decision(null), search(), false)), Problem.FAILED, BUNDLE);

            assertThat(model.notice().level()).isEqualTo(DhdrNotice.DANGER);
            assertThat(model.notice().text()).isEqualTo("The report could not be read");
            assertThat(model.rows()).isEmpty();
        }

        @Test
        @DisplayName("should ask for the filters to be corrected and word each one at fault")
        void shouldShowFilterErrors_whenFiltersInvalid() {
            List<FilterError> errors = List.of(new FilterError(DhdrAuditFilterValidator.LAST_NAME,
                    DhdrAuditFilterValidator.INVALID));

            DhdrConsentReportViewModel model = assembler.assemble(Map.of(DhdrAuditFilterValidator.LAST_NAME, "FAKE%"),
                    errors, report(reportEntry(decision(null), search(), false)), null, BUNDLE);

            assertThat(model.notice().level()).isEqualTo(DhdrNotice.DANGER);
            assertThat(model.notice().text()).isEqualTo("Correct the filters");
            assertThat(model.filterErrors()).containsOnly(entry(DhdrAuditFilterValidator.LAST_NAME,
                    "Last name is not valid"));
            assertThat(model.rows()).isEmpty();
        }

        @Test
        @DisplayName("should put a read problem before the filters at fault")
        void shouldPreferProblem_overFilterErrors() {
            DhdrConsentReportViewModel model = assembler.assemble(Map.of(), List.of(new FilterError(
                    DhdrAuditFilterValidator.FROM, DhdrAuditFilterValidator.INVALID)), null, Problem.UNREADABLE,
                    BUNDLE);

            assertThat(model.notice().text()).startsWith("Apply migration");
        }

        @Test
        @DisplayName("should ask for a narrower name when too many patients have it")
        void shouldWarnTooManyNames_whenNameTooCommon() {
            DhdrConsentReport tooMany = new DhdrConsentReport(DhdrAuditPage.empty(DhdrConsentReportLoader.PAGE_SIZE),
                    true);

            DhdrConsentReportViewModel model = assembler.assemble(Map.of(DhdrAuditFilterValidator.LAST_NAME, "FAKE"),
                    List.of(), tooMany, null, BUNDLE);

            assertThat(model.notice().level()).isEqualTo(DhdrNotice.WARNING);
            assertThat(model.notice().text()).isEqualTo("More than 500 patients");
            assertThat(model.rows()).isEmpty();
        }
    }

    @Nested
    @DisplayName("filters")
    class Filters {

        @Test
        @DisplayName("should count the report as filtered when any filter has a value")
        void shouldBeFiltered_whenFilterGiven() {
            assertThat(assembler.assemble(Map.of(DhdrAuditFilterValidator.LAST_NAME, "FAKE-Patient"), List.of(),
                    report(), null, BUNDLE).filtered()).isTrue();
            assertThat(assembler.assemble(Map.of(DhdrAuditFilterValidator.TO, "2026-12-08"), List.of(), report(),
                    null, BUNDLE).filtered()).isTrue();
        }

        @Test
        @DisplayName("should not count blank filters or the page as a filter")
        void shouldNotBeFiltered_whenOnlyBlankOrPage() {
            assertThat(assemble(report()).filtered()).isFalse();
            assertThat(assembler.assemble(Map.of(DhdrAuditFilterValidator.LAST_NAME, "   ",
                    DhdrAuditFilterValidator.PAGE, "3"), List.of(), report(), null, BUNDLE).filtered()).isFalse();
        }

        @Test
        @DisplayName("should show the report's filters again, trimmed, with empty text for the rest")
        void shouldEchoReportFilters_only() {
            DhdrConsentReportViewModel model = assembler.assemble(Map.of(
                    DhdrAuditFilterValidator.LAST_NAME, " FAKE-Patient ",
                    DhdrAuditFilterValidator.DEMOGRAPHIC_NO, "90001",
                    DhdrAuditFilterValidator.PAGE, "2"), List.of(), report(), null, BUNDLE);

            assertThat(model.filters()).containsOnly(
                    entry(DhdrAuditFilterValidator.LAST_NAME, "FAKE-Patient"),
                    entry(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, "90001"),
                    entry(DhdrAuditFilterValidator.FROM, ""),
                    entry(DhdrAuditFilterValidator.TO, ""));
            assertThat(model.filterErrors()).isEmpty();
        }

        @Test
        @DisplayName("should read missing posted values and errors as none")
        void shouldTreatNullsAsEmpty_forPostedAndErrors() {
            DhdrConsentReportViewModel model = assembler.assemble(null, null, report(), null, BUNDLE);

            assertThat(model.notice()).isNull();
            assertThat(model.filtered()).isFalse();
            assertThat(model.filters()).hasSize(DhdrAuditFilterValidator.REPORT_FILTERS.size());
        }
    }

    @Nested
    @DisplayName("English wording")
    class EnglishWording {

        private final ResourceBundle english = ResourceBundle.getBundle(DhdrText.BUNDLE, Locale.ENGLISH);

        private Row englishRow(DhdrConsentOverride decision, boolean lapsed) {
            return assembler.assemble(Map.of(), List.of(), report(reportEntry(decision, search(), lapsed)), null,
                    english).rows().get(0);
        }

        private void assertWorded(String shown, String code) {
            assertThat(shown).as("words for %s", code).isNotBlank().isNotEqualTo(code).doesNotStartWith("dhdr.");
        }

        @Test
        @DisplayName("should have English words for every choice, ending and close status the report can show")
        void shouldWordEveryCode_inEnglishBundle() {
            for (FinalOutcome outcome : FinalOutcome.values()) {
                assertWorded(englishRow(decision(outcome.name()), false).outcome(), outcome.name());
            }
            for (DhdrConsentCodes.Decision choice : DhdrConsentCodes.Decision.values()) {
                DhdrConsentOverride decision = decision(null);
                decision.setDecision(choice.name());
                assertWorded(englishRow(decision, false).choice(), choice.name());
            }
            for (DhdrConsentCodes.CloseStatus status : DhdrConsentCodes.CloseStatus.values()) {
                DhdrConsentOverride decision = decision(null);
                decision.setPatientCloseStatus(status.name());
                assertWorded(englishRow(decision, false).closeStatus(), status.name());
            }
            assertWorded(englishRow(decision(null), false).outcome(), "inProgress");
            assertWorded(englishRow(decision(null), true).outcome(), FinalOutcome.LAPSED.name());
        }

        @Test
        @DisplayName("should have English words for every notice, filter message and the pager")
        void shouldWordNoticesAndFilters_inEnglishBundle() {
            assertThat(assembler.assemble(Map.of(), List.of(), null, Problem.UNREADABLE, english).notice().text())
                    .contains(DhdrAvailabilityResolver.MIGRATION).doesNotContain("dhdr.");
            assertWorded(assembler.assemble(Map.of(), List.of(), null, Problem.FAILED, english).notice().text(),
                    "failed");
            DhdrConsentReport tooMany = new DhdrConsentReport(DhdrAuditPage.empty(DhdrConsentReportLoader.PAGE_SIZE),
                    true);
            assertThat(assembler.assemble(Map.of(), List.of(), tooMany, null, english).notice().text())
                    .contains("500").doesNotContain("dhdr.");
            for (String field : DhdrAuditFilterValidator.REPORT_FILTERS) {
                DhdrConsentReportViewModel model = assembler.assemble(Map.of(), List.of(new FilterError(field,
                        DhdrAuditFilterValidator.INVALID)), null, null, english);
                assertThat(model.filterErrors().get(field)).as("message for %s", field).isNotBlank()
                        .doesNotContain("dhdr.");
                assertWorded(model.notice().text(), "filterErrors");
            }
            assertThat(assembler.assemble(Map.of(), List.of(new FilterError(DhdrAuditFilterValidator.FROM,
                    DhdrAuditFilterValidator.FROM_AFTER_TO)), null, null, english).filterErrors()
                    .get(DhdrAuditFilterValidator.FROM)).isNotBlank().doesNotContain("dhdr.");
            assertWorded(assembler.assemble(Map.of(), List.of(), report(), null, english).pager().summary(), "empty");
            assertWorded(assembler.assemble(Map.of(), List.of(), report(reportEntry(decision(null), search(), false)),
                    null, english).pager().summary(), "summary");
        }
    }

    @Test
    @DisplayName("should refuse a missing zone")
    void shouldRefuse_whenZoneMissing() {
        assertThatThrownBy(() -> new DhdrConsentReportViewModelAssembler(null))
                .isInstanceOf(NullPointerException.class);
    }
}
