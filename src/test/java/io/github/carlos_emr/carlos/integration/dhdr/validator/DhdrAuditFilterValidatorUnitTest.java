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
package io.github.carlos_emr.carlos.integration.dhdr.validator;

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentReportCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrTransactionLogCommand;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator.FilterError;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator.Result;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The filters of the two DHDR audit pages: the temporary consent unblock report (DHDR13.02) and
 * the transaction log (DHDR15.01, CM07.01). Every filter is optional; each one has a strict form,
 * and a value outside it is refused by name rather than widened or guessed at. Every value is
 * synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrAuditFilterValidator")
class DhdrAuditFilterValidatorUnitTest {

    private final DhdrAuditFilterValidator validator = new DhdrAuditFilterValidator();

    private static Map<String, String> posted(String... pairs) {
        Map<String, String> values = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            values.put(pairs[i], pairs[i + 1]);
        }
        return values;
    }

    private Result<DhdrConsentReportCommand> report(String... pairs) {
        return validator.consentReport(posted(pairs));
    }

    private Result<DhdrTransactionLogCommand> log(String... pairs) {
        return validator.transactionLog(posted(pairs));
    }

    private static void assertRefused(Result<?> result, String field, String code) {
        assertThat(result.isValid()).isFalse();
        assertThat(result.command()).isNull();
        assertThat(result.errors()).containsExactly(new FilterError(field, code));
    }

    @Nested
    @DisplayName("consent report")
    class ConsentReport {

        @Test
        @DisplayName("should read no filters as the unfiltered first page")
        void shouldReadFirstPage_whenNothingPosted() {
            Result<DhdrConsentReportCommand> result = report();

            assertThat(result.isValid()).isTrue();
            assertThat(result.errors()).isEmpty();
            assertThat(result.command()).isEqualTo(DhdrConsentReportCommand.FIRST_PAGE);
            assertThat(result.command().isFiltered()).isFalse();
        }

        @Test
        @DisplayName("should read every filter and the page, trimmed")
        void shouldReadEveryFilter_whenAllValid() {
            Result<DhdrConsentReportCommand> result = report(
                    DhdrAuditFilterValidator.FROM, " 2026-12-01 ",
                    DhdrAuditFilterValidator.TO, "2026-12-08",
                    DhdrAuditFilterValidator.DEMOGRAPHIC_NO, " 90001 ",
                    DhdrAuditFilterValidator.LAST_NAME, "  FAKE-Patient ",
                    DhdrAuditFilterValidator.PAGE, " 3 ");

            assertThat(result.isValid()).isTrue();
            assertThat(result.command()).isEqualTo(new DhdrConsentReportCommand(LocalDate.of(2026, 12, 1),
                    LocalDate.of(2026, 12, 8), 90001, "FAKE-Patient", 3));
            assertThat(result.command().isFiltered()).isTrue();
        }

        @Test
        @DisplayName("should read blank filters as no filter")
        void shouldReadBlankAsNull_forEveryFilter() {
            Result<DhdrConsentReportCommand> result = report(
                    DhdrAuditFilterValidator.FROM, "  ",
                    DhdrAuditFilterValidator.TO, "",
                    DhdrAuditFilterValidator.DEMOGRAPHIC_NO, "\t",
                    DhdrAuditFilterValidator.LAST_NAME, " ",
                    DhdrAuditFilterValidator.PAGE, " ");

            assertThat(result.command()).isEqualTo(DhdrConsentReportCommand.FIRST_PAGE);
        }

        @Test
        @DisplayName("should refuse a first day after the last, naming the first day")
        void shouldRefuseFromAfterTo_onFromField() {
            assertRefused(report(DhdrAuditFilterValidator.FROM, "2026-12-09", DhdrAuditFilterValidator.TO,
                    "2026-12-08"), DhdrAuditFilterValidator.FROM, DhdrAuditFilterValidator.FROM_AFTER_TO);
        }

        @Test
        @DisplayName("should accept a period of one day")
        void shouldAcceptPeriod_whenFromEqualsTo() {
            Result<DhdrConsentReportCommand> result = report(DhdrAuditFilterValidator.FROM, "2026-12-08",
                    DhdrAuditFilterValidator.TO, "2026-12-08");

            assertThat(result.command().from()).isEqualTo(result.command().to());
        }

        @ParameterizedTest
        @ValueSource(strings = {"FAKE-Patient", "O'Brien", "O\u2019Brien", "St. John", "C\u00f4t\u00e9",
                "van der Berg", "Ann-Marie"})
        @DisplayName("should accept a last name of letters, spaces, apostrophes, hyphens and periods")
        void shouldAcceptLastName_forNameCharacters(String name) {
            assertThat(report(DhdrAuditFilterValidator.LAST_NAME, name).command().lastName()).isEqualTo(name);
        }

        @Test
        @DisplayName("should compose a last name typed with separate accent marks, as charts hold it")
        void shouldComposeLastName_whenTypedWithSeparateMarks() {
            assertThat(report(DhdrAuditFilterValidator.LAST_NAME, "Co\u0302te\u0301").command().lastName())
                    .isEqualTo("C\u00f4t\u00e9");
        }

        @ParameterizedTest
        @ValueSource(strings = {"FAKE%", "%", "FAKE_Patient", "_", "Patient2", "1", "-FAKE", "'FAKE", ".FAKE",
                "FAKE,Ann", "FAKE*", "FAKE;DROP", "\u0301FAKE", "\u2019FAKE"})
        @DisplayName("should refuse a last name that could widen the search or is not a name")
        void shouldRefuseLastName_forWildcardOrDigits(String name) {
            assertRefused(report(DhdrAuditFilterValidator.LAST_NAME, name), DhdrAuditFilterValidator.LAST_NAME,
                    DhdrAuditFilterValidator.INVALID);
        }

        @Test
        @DisplayName("should accept a last name of the longest length and refuse one letter more")
        void shouldRefuseLastName_whenOverLength() {
            String longest = "F".repeat(DhdrAuditFilterValidator.MAX_LAST_NAME);

            assertThat(report(DhdrAuditFilterValidator.LAST_NAME, longest).command().lastName()).isEqualTo(longest);
            assertRefused(report(DhdrAuditFilterValidator.LAST_NAME, longest + "F"),
                    DhdrAuditFilterValidator.LAST_NAME, DhdrAuditFilterValidator.INVALID);
        }

        @Test
        @DisplayName("should list every filter at fault, in the order they are read")
        void shouldListEveryError_whenSeveralInvalid() {
            Result<DhdrConsentReportCommand> result = report(
                    DhdrAuditFilterValidator.FROM, "yesterday",
                    DhdrAuditFilterValidator.TO, "2026-13-01",
                    DhdrAuditFilterValidator.DEMOGRAPHIC_NO, "0",
                    DhdrAuditFilterValidator.LAST_NAME, "FAKE%");

            assertThat(result.isValid()).isFalse();
            assertThat(result.command()).isNull();
            assertThat(result.errors()).containsExactly(
                    new FilterError(DhdrAuditFilterValidator.FROM, DhdrAuditFilterValidator.INVALID),
                    new FilterError(DhdrAuditFilterValidator.TO, DhdrAuditFilterValidator.INVALID),
                    new FilterError(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, DhdrAuditFilterValidator.INVALID),
                    new FilterError(DhdrAuditFilterValidator.LAST_NAME, DhdrAuditFilterValidator.INVALID));
        }

        @Test
        @DisplayName("should refuse a missing map")
        void shouldRefuseNullMap_forConsentReport() {
            assertThatThrownBy(() -> validator.consentReport(null)).isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("dates")
    class Dates {

        @ParameterizedTest
        @ValueSource(strings = {"1900-01-01", "2026-02-28", "2024-02-29", "9999-12-30"})
        @DisplayName("should accept a real day from 1900 to the day before the database's last")
        void shouldAcceptDate_forRealDayInRange(String day) {
            assertThat(report(DhdrAuditFilterValidator.FROM, day).command().from()).isEqualTo(LocalDate.parse(day));
            assertThat(log(DhdrAuditFilterValidator.TO, day).command().to()).isEqualTo(LocalDate.parse(day));
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-02-30", "2025-02-29", "2026-04-31", "2026-13-01", "2026-00-10", "2026-1-5",
                "26-12-08", "2026/12/08", "2026-12-08T00:00", "1899-12-31", "0001-01-01", "9999-12-31", "10000-01-01",
                "+2026-12-08", "20261208", "today"})
        @DisplayName("should refuse a day that does not exist, is out of range or is not yyyy-MM-dd")
        void shouldRefuseDate_forImpossibleOrMalformedDay(String day) {
            assertRefused(report(DhdrAuditFilterValidator.FROM, day), DhdrAuditFilterValidator.FROM,
                    DhdrAuditFilterValidator.INVALID);
            assertRefused(log(DhdrAuditFilterValidator.TO, day), DhdrAuditFilterValidator.TO,
                    DhdrAuditFilterValidator.INVALID);
        }

        @Test
        @DisplayName("should report only the unreadable day when the other is valid")
        void shouldReportOnlyInvalidDay_whenOtherValid() {
            assertRefused(report(DhdrAuditFilterValidator.FROM, "2026-02-30", DhdrAuditFilterValidator.TO,
                    "2026-01-01"), DhdrAuditFilterValidator.FROM, DhdrAuditFilterValidator.INVALID);
        }
    }

    @Nested
    @DisplayName("patient numbers")
    class PatientNumbers {

        @ParameterizedTest
        @ValueSource(strings = {"1", "90001", "000123", "999999999"})
        @DisplayName("should accept a positive whole number of up to nine digits")
        void shouldAcceptDemographicNo_forPositiveWholeNumber(String number) {
            Integer expected = Integer.valueOf(number);

            assertThat(report(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, number).command().demographicNo())
                    .isEqualTo(expected);
            assertThat(log(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, number).command().demographicNo())
                    .isEqualTo(expected);
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "000", "-1", "+5", "1.5", "1e3", "abc", "1234567890", "12 34", "9OOO1"})
        @DisplayName("should refuse zero, a sign, a fraction, letters or ten digits")
        void shouldRefuseDemographicNo_forNonPositiveOrMalformed(String number) {
            assertRefused(report(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, number),
                    DhdrAuditFilterValidator.DEMOGRAPHIC_NO, DhdrAuditFilterValidator.INVALID);
            assertRefused(log(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, number),
                    DhdrAuditFilterValidator.DEMOGRAPHIC_NO, DhdrAuditFilterValidator.INVALID);
        }
    }

    @Nested
    @DisplayName("pages")
    class Pages {

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "  ", "abc", "-1", "1.5", "+2", "1234567890"})
        @DisplayName("should read a page that cannot be read as page 0, without an error")
        void shouldReadPageZero_whenPageUnreadable(String page) {
            Result<DhdrConsentReportCommand> report = report(DhdrAuditFilterValidator.PAGE, page);
            Result<DhdrTransactionLogCommand> log = log(DhdrAuditFilterValidator.DHDR_PAGE, page,
                    DhdrAuditFilterValidator.CMS_PAGE, page);

            assertThat(report.isValid()).isTrue();
            assertThat(report.command().page()).isZero();
            assertThat(log.isValid()).isTrue();
            assertThat(log.command().dhdrPage()).isZero();
            assertThat(log.command().cmsPage()).isZero();
        }

        @Test
        @DisplayName("should cap a very large page at the most pages there can be")
        void shouldCapPage_atMaxPage() {
            assertThat(report(DhdrAuditFilterValidator.PAGE, "999999999").command().page())
                    .isEqualTo(DhdrAuditFilterValidator.MAX_PAGE);
            assertThat(report(DhdrAuditFilterValidator.PAGE, Integer.toString(DhdrAuditFilterValidator.MAX_PAGE))
                    .command().page()).isEqualTo(DhdrAuditFilterValidator.MAX_PAGE);
            assertThat(report(DhdrAuditFilterValidator.PAGE,
                    Integer.toString(DhdrAuditFilterValidator.MAX_PAGE - 1)).command().page())
                    .isEqualTo(DhdrAuditFilterValidator.MAX_PAGE - 1);
            assertThat(log(DhdrAuditFilterValidator.DHDR_PAGE, "123456789").command().dhdrPage())
                    .isEqualTo(DhdrAuditFilterValidator.MAX_PAGE);
        }

        @Test
        @DisplayName("should read the two lists' pages of the log on their own")
        void shouldReadLogPages_independently() {
            DhdrTransactionLogCommand command = log(DhdrAuditFilterValidator.DHDR_PAGE, "4",
                    DhdrAuditFilterValidator.CMS_PAGE, " 7 ").command();

            assertThat(command.dhdrPage()).isEqualTo(4);
            assertThat(command.cmsPage()).isEqualTo(7);
        }
    }

    @Nested
    @DisplayName("transaction log")
    class TransactionLog {

        @Test
        @DisplayName("should read no filters as the unfiltered first pages")
        void shouldReadFirstPages_whenNothingPosted() {
            Result<DhdrTransactionLogCommand> result = log();

            assertThat(result.isValid()).isTrue();
            assertThat(result.command())
                    .isEqualTo(new DhdrTransactionLogCommand(null, null, null, null, null, null, 0, 0));
        }

        @Test
        @DisplayName("should read every filter and both pages, trimmed")
        void shouldReadEveryFilter_whenAllValid() {
            Result<DhdrTransactionLogCommand> result = log(
                    DhdrAuditFilterValidator.FROM, "2026-12-01",
                    DhdrAuditFilterValidator.TO, " 2026-12-08",
                    DhdrAuditFilterValidator.PROVIDER_NO, " 999998 ",
                    DhdrAuditFilterValidator.DEMOGRAPHIC_NO, "90001",
                    DhdrAuditFilterValidator.OUTCOME, "CONSENT_BLOCKED",
                    DhdrAuditFilterValidator.REFERENCE, " FAKE-REF-1 ",
                    DhdrAuditFilterValidator.DHDR_PAGE, "1",
                    DhdrAuditFilterValidator.CMS_PAGE, "2");

            assertThat(result.isValid()).isTrue();
            assertThat(result.command()).isEqualTo(new DhdrTransactionLogCommand(LocalDate.of(2026, 12, 1),
                    LocalDate.of(2026, 12, 8), "999998", 90001, "CONSENT_BLOCKED", "FAKE-REF-1", 1, 2));
        }

        @Test
        @DisplayName("should not read a last name, which the log does not filter by")
        void shouldIgnoreLastName_forTransactionLog() {
            Result<DhdrTransactionLogCommand> result = log(DhdrAuditFilterValidator.LAST_NAME, "FAKE%");

            assertThat(result.isValid()).isTrue();
        }

        @Test
        @DisplayName("should refuse a first day after the last, naming the first day")
        void shouldRefuseFromAfterTo_onFromField() {
            assertRefused(log(DhdrAuditFilterValidator.FROM, "2027-01-01", DhdrAuditFilterValidator.TO,
                    "2026-12-31"), DhdrAuditFilterValidator.FROM, DhdrAuditFilterValidator.FROM_AFTER_TO);
        }

        @ParameterizedTest
        @ValueSource(strings = {"999998", "1", "abc123", "-1", "-12345", "-ABC123", "XYZ"})
        @DisplayName("should accept a provider number of up to six letters or digits, with a leading minus")
        void shouldAcceptProviderNo_forProviderPattern(String providerNo) {
            assertThat(log(DhdrAuditFilterValidator.PROVIDER_NO, providerNo).command().providerNo())
                    .isEqualTo(providerNo);
        }

        @ParameterizedTest
        @ValueSource(strings = {"1234567", "--1", "-", "1-2", "99 98", "9999%", "99_98", "99.98", "-1234567",
                "99998'"})
        @DisplayName("should refuse a provider number that is too long or holds other characters")
        void shouldRefuseProviderNo_forOtherForms(String providerNo) {
            assertRefused(log(DhdrAuditFilterValidator.PROVIDER_NO, providerNo), DhdrAuditFilterValidator.PROVIDER_NO,
                    DhdrAuditFilterValidator.INVALID);
        }

        @ParameterizedTest
        @ValueSource(strings = {"SUCCESS", "CONSENT_BLOCKED", "A", "HTTP_503", "NO_RECORDS"})
        @DisplayName("should accept an upper-case outcome code")
        void shouldAcceptOutcome_forUpperCaseCode(String outcome) {
            assertThat(log(DhdrAuditFilterValidator.OUTCOME, outcome).command().outcome()).isEqualTo(outcome);
        }

        @ParameterizedTest
        @ValueSource(strings = {"success", "Consent_Blocked", "1ABC", "_ABC", "NO-RECORDS", "NO RECORDS", "ABC%"})
        @DisplayName("should refuse an outcome that is not an upper-case code")
        void shouldRefuseOutcome_forOtherForms(String outcome) {
            assertRefused(log(DhdrAuditFilterValidator.OUTCOME, outcome), DhdrAuditFilterValidator.OUTCOME,
                    DhdrAuditFilterValidator.INVALID);
        }

        @Test
        @DisplayName("should accept an outcome of forty characters and refuse one of forty-one")
        void shouldRefuseOutcome_whenOverLength() {
            String longest = "A".repeat(40);

            assertThat(log(DhdrAuditFilterValidator.OUTCOME, longest).command().outcome()).isEqualTo(longest);
            assertRefused(log(DhdrAuditFilterValidator.OUTCOME, longest + "A"), DhdrAuditFilterValidator.OUTCOME,
                    DhdrAuditFilterValidator.INVALID);
        }

        @ParameterizedTest
        @ValueSource(strings = {"FAKE-REF-1", "urn:uuid:0000-fake", "a.b_c", "7", "FAKE_SUP:1.2-3"})
        @DisplayName("should accept a reference of letters, digits, periods, underscores, colons and hyphens")
        void shouldAcceptReference_forReferencePattern(String reference) {
            assertThat(log(DhdrAuditFilterValidator.REFERENCE, reference).command().reference()).isEqualTo(reference);
        }

        @ParameterizedTest
        @ValueSource(strings = {"-FAKE", ".FAKE", ":FAKE", "_FAKE", "FAKE REF", "FAKE/REF", "FAKE%", "FAKE*",
                "FAKE'REF", "FAKE<REF>"})
        @DisplayName("should refuse a reference that starts with punctuation or holds other characters")
        void shouldRefuseReference_forOtherForms(String reference) {
            assertRefused(log(DhdrAuditFilterValidator.REFERENCE, reference), DhdrAuditFilterValidator.REFERENCE,
                    DhdrAuditFilterValidator.INVALID);
        }

        @Test
        @DisplayName("should accept a reference of 128 characters and refuse one of 129")
        void shouldRefuseReference_whenOverLength() {
            String longest = "R".repeat(128);

            assertThat(log(DhdrAuditFilterValidator.REFERENCE, longest).command().reference()).isEqualTo(longest);
            assertRefused(log(DhdrAuditFilterValidator.REFERENCE, longest + "R"), DhdrAuditFilterValidator.REFERENCE,
                    DhdrAuditFilterValidator.INVALID);
        }

        @Test
        @DisplayName("should list every filter at fault, in the order they are read")
        void shouldListEveryError_whenSeveralInvalid() {
            Result<DhdrTransactionLogCommand> result = log(
                    DhdrAuditFilterValidator.FROM, "2026-12-09",
                    DhdrAuditFilterValidator.TO, "2026-12-08",
                    DhdrAuditFilterValidator.PROVIDER_NO, "1234567",
                    DhdrAuditFilterValidator.DEMOGRAPHIC_NO, "-4",
                    DhdrAuditFilterValidator.OUTCOME, "lower",
                    DhdrAuditFilterValidator.REFERENCE, "FAKE REF");

            assertThat(result.command()).isNull();
            assertThat(result.errors()).containsExactly(
                    new FilterError(DhdrAuditFilterValidator.FROM, DhdrAuditFilterValidator.FROM_AFTER_TO),
                    new FilterError(DhdrAuditFilterValidator.PROVIDER_NO, DhdrAuditFilterValidator.INVALID),
                    new FilterError(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, DhdrAuditFilterValidator.INVALID),
                    new FilterError(DhdrAuditFilterValidator.OUTCOME, DhdrAuditFilterValidator.INVALID),
                    new FilterError(DhdrAuditFilterValidator.REFERENCE, DhdrAuditFilterValidator.INVALID));
        }

        @Test
        @DisplayName("should refuse a missing map")
        void shouldRefuseNullMap_forTransactionLog() {
            assertThatThrownBy(() -> validator.transactionLog(null)).isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("results")
    class Results {

        @Test
        @DisplayName("should not count a result without a command as valid, even with no errors")
        void shouldBeInvalid_whenCommandMissing() {
            Result<DhdrConsentReportCommand> result = new Result<>(null, null);

            assertThat(result.errors()).isEmpty();
            assertThat(result.isValid()).isFalse();
        }

        @Test
        @DisplayName("should keep its own copy of the errors")
        void shouldCopyErrors_onConstruction() {
            List<FilterError> errors = new ArrayList<>();
            errors.add(new FilterError(DhdrAuditFilterValidator.FROM, DhdrAuditFilterValidator.INVALID));
            Result<DhdrConsentReportCommand> result = new Result<>(null, errors);

            errors.clear();

            assertThat(result.errors()).hasSize(1);
            assertThatThrownBy(() -> result.errors().clear()).isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        @DisplayName("should require both parts of a filter error")
        void shouldRequireFieldAndCode_forFilterError() {
            assertThatThrownBy(() -> new FilterError(null, DhdrAuditFilterValidator.INVALID))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new FilterError(DhdrAuditFilterValidator.FROM, null))
                    .isInstanceOf(NullPointerException.class);
        }
    }
}
