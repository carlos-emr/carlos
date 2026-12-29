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

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Reading the PCOI viewlet's return codes and deciding how the consent session ended (plan
 * section 6.3, DHDR11.01): the code pattern, the per-list cap, the dropped count, and every row
 * of the classification table, read in order with the first that applies deciding.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("PcoiViewletMessageParser: the viewlet's return codes and the session's outcome")
class PcoiViewletMessageParserUnitTest {

    private static final String SUCCESS_02 = "PCOI_CONSENT_SUCCESS_02";
    private static final String SUCCESS_01 = "PCOI_CONSENT_SUCCESS_01";
    private static final String ERROR_01 = "PCOI_CONSENT_ERROR_01";
    private static final String ERROR_02 = "PCOI_CONSENT_ERROR_02";

    private final PcoiViewletMessageParser parser = new PcoiViewletMessageParser();

    private static String[] codes(String... values) {
        return values;
    }

    /** {@code count} distinct valid codes, {@code FAKE_CODE_01} onwards. */
    private static String[] distinctCodes(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> String.format("FAKE_CODE_%02d", i))
                .toArray(String[]::new);
    }

    private static PcoiViewletMessage message(List<String> successes, List<String> errors, List<String> utility) {
        return new PcoiViewletMessage(successes, errors, utility, 0);
    }

    @Nested
    @DisplayName("reading the codes")
    class ReadingCodes {

        @Test
        @DisplayName("should keep valid codes in their own lists, in the order posted")
        void shouldKeepCodes_inPostedListsAndOrder() {
            PcoiViewletMessage read = parser.read(codes(SUCCESS_02, "201", SUCCESS_01), codes(ERROR_01, ERROR_02),
                    codes(PcoiViewletMessageParser.CANCELLED), 0);

            assertThat(read.successes()).containsExactly(SUCCESS_02, "201", SUCCESS_01);
            assertThat(read.errors()).containsExactly(ERROR_01, ERROR_02);
            assertThat(read.utility()).containsExactly("PCOI_CONSENT_CANCELLED");
            assertThat(read.dropped()).isZero();
        }

        @ValueSource(strings = {"201", "0", "A", "_", "PCOI_CONSENT_SUCCESS_02", " 201 ", "\tPCOI_CONSENT_CANCELLED\n"})
        @DisplayName("should accept a code of capitals, digits and underscores, numeric-looking ones included,"
                + " after trimming")
        @ParameterizedTest(name = "[{0}]")
        void shouldAcceptCode_whenMatchingPattern(String code) {
            PcoiViewletMessage read = parser.read(codes(code), null, null, 0);

            assertThat(read.successes()).containsExactly(code.trim());
            assertThat(read.dropped()).isZero();
        }

        @ValueSource(strings = {"", " ", "pcoi_consent_success_02", "Pcoi_Consent_Success_02", "PCOI-CONSENT",
                "PCOI CONSENT", "PCOI.CONSENT", "PCOI_\u00C9", "<b>201</b>", "201;DROP"})
        @DisplayName("should drop and count a code that does not match the pattern")
        @ParameterizedTest(name = "[{0}]")
        void shouldDropCode_whenNotMatchingPattern(String code) {
            PcoiViewletMessage read = parser.read(codes(code), null, null, 0);

            assertThat(read.successes()).isEmpty();
            assertThat(read.dropped()).isEqualTo(1);
        }

        @Test
        @DisplayName("should drop and count a missing entry in a posted list")
        void shouldDropCode_whenEntryIsNull() {
            PcoiViewletMessage read = parser.read(new String[] {null, "201"}, null, null, 0);

            assertThat(read.successes()).containsExactly("201");
            assertThat(read.dropped()).isEqualTo(1);
        }

        @Test
        @DisplayName("should accept a code of 64 characters and drop one of 65")
        void shouldDropCode_whenLongerThan64Characters() {
            String longest = "C".repeat(64);

            PcoiViewletMessage read = parser.read(codes(longest, "C".repeat(65)), null, null, 0);

            assertThat(read.successes()).containsExactly(longest);
            assertThat(read.dropped()).isEqualTo(1);
        }

        @Test
        @DisplayName("should match the documented pattern")
        void shouldExposePattern_forPageAndServer() {
            assertThat(PcoiViewletMessageParser.CODE.pattern()).isEqualTo("^[A-Z0-9_]{1,64}$");
            assertThat(PcoiViewletMessageParser.CANCELLED).isEqualTo("PCOI_CONSENT_CANCELLED");
            assertThat(PcoiViewletMessageParser.MAX_CODES).isEqualTo(20);
        }

        @Test
        @DisplayName("should keep a repeated code once")
        void shouldKeepCodeOnce_whenRepeated() {
            PcoiViewletMessage read = parser.read(codes("201", " 201", "201"), null, null, 0);

            assertThat(read.successes()).containsExactly("201");
            assertThat(read.dropped()).isZero();
        }

        @Test
        @DisplayName("should keep at most 20 codes from one list and count the rest as dropped")
        void shouldCapList_whenMoreThanTwentyCodes() {
            String[] posted = distinctCodes(25);

            PcoiViewletMessage read = parser.read(posted, null, null, 0);

            assertThat(read.successes()).containsExactly(Arrays.copyOf(posted, 20));
            assertThat(read.dropped()).isEqualTo(5);
        }

        @Test
        @DisplayName("should keep exactly 20 codes without dropping any")
        void shouldKeepAllCodes_whenExactlyTwenty() {
            PcoiViewletMessage read = parser.read(distinctCodes(20), null, null, 0);

            assertThat(read.successes()).hasSize(20);
            assertThat(read.dropped()).isZero();
        }

        @Test
        @DisplayName("should apply the cap to each list separately")
        void shouldCapEachList_separately() {
            PcoiViewletMessage read = parser.read(distinctCodes(21), distinctCodes(22), distinctCodes(23), 0);

            assertThat(read.successes()).hasSize(20);
            assertThat(read.errors()).hasSize(20);
            assertThat(read.utility()).hasSize(20);
            assertThat(read.dropped()).isEqualTo(1 + 2 + 3);
        }

        @Test
        @DisplayName("should count dropped codes across all three lists")
        void shouldCountDrops_acrossAllLists() {
            PcoiViewletMessage read = parser.read(codes("bad one", "201"), codes("error"),
                    codes("Cancelled", PcoiViewletMessageParser.CANCELLED), 0);

            assertThat(read.successes()).containsExactly("201");
            assertThat(read.errors()).isEmpty();
            assertThat(read.utility()).containsExactly(PcoiViewletMessageParser.CANCELLED);
            assertThat(read.dropped()).isEqualTo(3);
        }

        @Test
        @DisplayName("should treat missing lists as empty and add nothing to the dropped count")
        void shouldReadEmptyMessage_whenListsAreNull() {
            PcoiViewletMessage read = parser.read(null, null, null, 0);

            assertThat(read).isEqualTo(PcoiViewletMessage.NONE);
            assertThat(read.isEmpty()).isTrue();
        }

        @Test
        @DisplayName("should add the page's dropped count to the codes dropped here")
        void shouldAddPageDrops_toServerDrops() {
            PcoiViewletMessage read = parser.read(codes("lowercase", "201"), null, codes("E".repeat(65)), 4);

            assertThat(read.dropped()).isEqualTo(4 + 2);
        }

        @Test
        @DisplayName("should keep the page's dropped count when every list is missing")
        void shouldKeepPageDrops_whenListsAreNull() {
            assertThat(parser.read(null, null, null, 7).dropped()).isEqualTo(7);
        }

        @Test
        @DisplayName("should treat a negative dropped count from the page as zero")
        void shouldIgnoreNegativePageDrops_forDroppedCount() {
            PcoiViewletMessage read = parser.read(codes("bad code"), null, null, -5);

            assertThat(read.dropped()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("classifying a message")
    class ClassifyingMessage {

        private DhdrConsentCodes.FinalOutcome classify(PcoiViewletMessage message) {
            return parser.classify(DhdrConsentCodes.Ending.MESSAGE, message);
        }

        @ValueSource(strings = {SUCCESS_02, "201", SUCCESS_01})
        @DisplayName("should report the override for any success code alone")
        @ParameterizedTest(name = "{0}")
        void shouldReportOverride_whenAnySuccess(String success) {
            assertThat(classify(message(List.of(success), List.of(), List.of())))
                    .isEqualTo(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED);
        }

        @Test
        @DisplayName("should report the override when a success comes with errors and the cancel code")
        void shouldReportOverride_whenSuccessWithErrorsAndCancel() {
            PcoiViewletMessage mixed = message(List.of(SUCCESS_02), List.of(ERROR_01, ERROR_02),
                    List.of(PcoiViewletMessageParser.CANCELLED));

            assertThat(classify(mixed)).isEqualTo(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED);
        }

        @Test
        @DisplayName("should report a viewlet error for errors without a success")
        void shouldReportError_whenErrorsWithoutSuccess() {
            assertThat(classify(message(List.of(), List.of(ERROR_01), List.of())))
                    .isEqualTo(DhdrConsentCodes.FinalOutcome.VIEWLET_ERROR);
        }

        @Test
        @DisplayName("should report a viewlet error when errors come with the cancel code")
        void shouldReportError_whenErrorsWithCancel() {
            assertThat(classify(message(List.of(), List.of(ERROR_01), List.of(PcoiViewletMessageParser.CANCELLED))))
                    .isEqualTo(DhdrConsentCodes.FinalOutcome.VIEWLET_ERROR);
        }

        @Test
        @DisplayName("should report a cancel for the cancel code and nothing else")
        void shouldReportCancel_whenCancelCodeAlone() {
            assertThat(classify(message(List.of(), List.of(), List.of(PcoiViewletMessageParser.CANCELLED))))
                    .isEqualTo(DhdrConsentCodes.FinalOutcome.VIEWLET_CANCELLED);
        }

        @Test
        @DisplayName("should still report a cancel when only invalid codes were dropped beside it")
        void shouldReportCancel_whenOnlyDroppedCodesBeside() {
            PcoiViewletMessage read = parser.read(codes("bad code"), null,
                    codes(PcoiViewletMessageParser.CANCELLED), 2);

            assertThat(classify(read)).isEqualTo(DhdrConsentCodes.FinalOutcome.VIEWLET_CANCELLED);
        }

        @Test
        @DisplayName("should report no result when the cancel code comes with another utility code")
        void shouldReportNoResult_whenCancelWithOtherUtilityCode() {
            assertThat(classify(message(List.of(), List.of(),
                    List.of(PcoiViewletMessageParser.CANCELLED, "FAKE_UTILITY_01"))))
                    .isEqualTo(DhdrConsentCodes.FinalOutcome.NO_RESULT_REPORTED);
        }

        @Test
        @DisplayName("should report no result for another utility code alone")
        void shouldReportNoResult_whenOnlyOtherUtilityCode() {
            assertThat(classify(message(List.of(), List.of(), List.of("FAKE_UTILITY_01"))))
                    .isEqualTo(DhdrConsentCodes.FinalOutcome.NO_RESULT_REPORTED);
        }

        @Test
        @DisplayName("should report no result for a message with no code")
        void shouldReportNoResult_whenMessageEmpty() {
            assertThat(classify(PcoiViewletMessage.NONE)).isEqualTo(DhdrConsentCodes.FinalOutcome.NO_RESULT_REPORTED);
        }

        @Test
        @DisplayName("should report no result for a missing message")
        void shouldReportNoResult_whenMessageNull() {
            assertThat(classify(null)).isEqualTo(DhdrConsentCodes.FinalOutcome.NO_RESULT_REPORTED);
        }
    }

    @Nested
    @DisplayName("classifying the other endings")
    class ClassifyingOtherEndings {

        @CsvSource({
                "CLOSED_NO_MESSAGE,   NO_RESULT_REPORTED,  true",
                "WINDOW_LEFT,         WINDOW_LEFT,         false",
                "CONTEXT_ABANDONED,   CONTEXT_ABANDONED,   false",
                "ORGANISATION_SWITCH, ORGANISATION_SWITCH, false",
                "SUPERSEDED,          SUPERSEDED,          false",
                "NOT_LOADED,          VIEWLET_NOT_LOADED,  false"})
        @DisplayName("should map each ending to its own outcome, whatever codes a message would have carried")
        @ParameterizedTest(name = "{0} -> {1}")
        void shouldMapEnding_toItsOwnOutcome(DhdrConsentCodes.Ending ending, DhdrConsentCodes.FinalOutcome expected,
                boolean searchFollows) {
            PcoiViewletMessage codes = message(List.of(SUCCESS_02), List.of(ERROR_01),
                    List.of(PcoiViewletMessageParser.CANCELLED));

            DhdrConsentCodes.FinalOutcome outcome = parser.classify(ending, codes);

            assertThat(outcome).isEqualTo(expected);
            assertThat(parser.classify(ending, null)).isEqualTo(expected);
            assertThat(outcome.isViewletResult()).isEqualTo(searchFollows);
        }

        @EnumSource(DhdrConsentCodes.Ending.class)
        @DisplayName("should classify every ending")
        @ParameterizedTest(name = "{0}")
        void shouldClassify_forEveryEnding(DhdrConsentCodes.Ending ending) {
            assertThat(parser.classify(ending, PcoiViewletMessage.NONE)).isNotNull();
        }

        @Test
        @DisplayName("should require an ending")
        void shouldRequireEnding_whenClassifying() {
            assertThatThrownBy(() -> parser.classify(null, PcoiViewletMessage.NONE))
                    .isInstanceOf(NullPointerException.class).hasMessage("ending");
        }
    }
}
