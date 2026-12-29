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

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentDecisionCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Reading a posted answer to the consent prompt (DHDR09.04, plan section 6.2): the three
 * decisions, the blocked search's reference, and a reason that is trimmed and refused, not cut,
 * when it is longer than its 512-character column.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrConsentDecisionValidator: reading a posted consent decision")
class DhdrConsentDecisionValidatorUnitTest {

    private static final int DEMOGRAPHIC_NO = 90001;
    private static final String SEARCH_REF = "42";

    private final DhdrConsentDecisionValidator validator = new DhdrConsentDecisionValidator();

    private DhdrConsentDecisionValidator.Result parse(String decision, String reason) {
        return validator.parse(DEMOGRAPHIC_NO, SEARCH_REF, decision, reason);
    }

    @Nested
    @DisplayName("accepted answers")
    class AcceptedAnswers {

        @EnumSource(DhdrConsentCodes.Decision.class)
        @DisplayName("should read each decision into a command for the authorised patient and the named search")
        @ParameterizedTest(name = "{0}")
        void shouldReadCommand_forEachDecision(DhdrConsentCodes.Decision decision) {
            DhdrConsentDecisionValidator.Result result = parse(decision.name(), null);

            assertThat(result.isValid()).isTrue();
            assertThat(result.errors()).isEmpty();
            DhdrConsentDecisionCommand command = result.command();
            assertThat(command.demographicNo()).isEqualTo(DEMOGRAPHIC_NO);
            assertThat(command.searchTransactionId()).isEqualTo(42L);
            assertThat(command.decision()).isEqualTo(decision);
            assertThat(command.reason()).isNull();
        }

        @Test
        @DisplayName("should trim the posted decision and search reference")
        void shouldTrimValues_whenPaddedWithWhitespace() {
            DhdrConsentDecisionValidator.Result result = validator.parse(DEMOGRAPHIC_NO, "  42 ", " CONTINUE\t", null);

            assertThat(result.isValid()).isTrue();
            assertThat(result.command().searchTransactionId()).isEqualTo(42L);
            assertThat(result.command().decision()).isEqualTo(DhdrConsentCodes.Decision.CONTINUE);
        }

        @Test
        @DisplayName("should accept a search reference of eighteen digits")
        void shouldAcceptSearchRef_withEighteenDigits() {
            DhdrConsentDecisionValidator.Result result =
                    validator.parse(DEMOGRAPHIC_NO, "999999999999999999", "REFUSE", null);

            assertThat(result.isValid()).isTrue();
            assertThat(result.command().searchTransactionId()).isEqualTo(999_999_999_999_999_999L);
        }

        @Test
        @DisplayName("should keep a trimmed reason with Continue")
        void shouldKeepTrimmedReason_forContinue() {
            DhdrConsentDecisionValidator.Result result = parse("CONTINUE", "  FAKE-reason: urgent review \n");

            assertThat(result.command().reason()).isEqualTo("FAKE-reason: urgent review");
        }

        @Test
        @DisplayName("should keep the reason with Refuse")
        void shouldKeepReason_forRefuse() {
            DhdrConsentDecisionValidator.Result result = parse("REFUSE", "FAKE-reason");

            assertThat(result.command().reason()).isEqualTo("FAKE-reason");
        }

        @Test
        @DisplayName("should drop a reason that a Cancel carries")
        void shouldDropReason_forCancel() {
            DhdrConsentDecisionValidator.Result result = parse("CANCEL", "FAKE-reason");

            assertThat(result.isValid()).isTrue();
            assertThat(result.command().reason()).isNull();
        }

        @ValueSource(strings = {"", " ", "\t\n", "\u2003"})
        @DisplayName("should record no reason when the posted one is blank")
        @ParameterizedTest(name = "[{0}]")
        void shouldRecordNoReason_whenBlank(String reason) {
            DhdrConsentDecisionValidator.Result result = parse("CONTINUE", reason);

            assertThat(result.isValid()).isTrue();
            assertThat(result.command().reason()).isNull();
        }

        @Test
        @DisplayName("should strip Unicode whitespace around the reason")
        void shouldStripReason_whenSurroundedByUnicodeWhitespace() {
            DhdrConsentDecisionValidator.Result result = parse("CONTINUE", "\u2003FAKE-reason\u2003");

            assertThat(result.command().reason()).isEqualTo("FAKE-reason");
        }
    }

    @Nested
    @DisplayName("the decision")
    class DecisionValue {

        @NullAndEmptySource
        @ValueSource(strings = {" ", "continue", "Refuse", "cancel", "ACCEPT", "CONTINUE_", "CON TINUE", "0"})
        @DisplayName("should refuse a decision that is not exactly one of the three names")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseDecision_whenUnknown(String decision) {
            DhdrConsentDecisionValidator.Result result = parse(decision, null);

            assertThat(result.isValid()).isFalse();
            assertThat(result.command()).isNull();
            assertThat(result.errors()).containsExactly(DhdrConsentDecisionValidator.DECISION_INVALID);
        }
    }

    @Nested
    @DisplayName("the search reference")
    class SearchReference {

        @NullAndEmptySource
        @ValueSource(strings = {" ", "abc", "12a", "1.5", "1e3", "+7", "-1", "-42", "0", "000", "0x1F", "\uFF11"})
        @DisplayName("should refuse a reference that is not a positive whole number")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseSearch_whenNotPositiveWholeNumber(String searchRef) {
            DhdrConsentDecisionValidator.Result result = validator.parse(DEMOGRAPHIC_NO, searchRef, "CONTINUE", null);

            assertThat(result.isValid()).isFalse();
            assertThat(result.errors()).containsExactly(DhdrConsentDecisionValidator.SEARCH_INVALID);
        }

        @ValueSource(strings = {"1234567890123456789", "9223372036854775807", "9223372036854775808",
                "99999999999999999999"})
        @DisplayName("should refuse a reference longer than eighteen digits without overflowing")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseSearch_whenLongerThanEighteenDigits(String searchRef) {
            DhdrConsentDecisionValidator.Result result = validator.parse(DEMOGRAPHIC_NO, searchRef, "CONTINUE", null);

            assertThat(result.isValid()).isFalse();
            assertThat(result.errors()).containsExactly(DhdrConsentDecisionValidator.SEARCH_INVALID);
        }
    }

    @Nested
    @DisplayName("the reason's length")
    class ReasonLength {

        @Test
        @DisplayName("should accept a reason of exactly 512 characters")
        void shouldAcceptReason_whenExactly512Characters() {
            String reason = "F".repeat(DhdrConsentDecisionCommand.MAX_REASON);

            DhdrConsentDecisionValidator.Result result = parse("CONTINUE", reason);

            assertThat(result.isValid()).isTrue();
            assertThat(result.command().reason()).hasSize(512).isEqualTo(reason);
        }

        @Test
        @DisplayName("should refuse a reason of 513 characters rather than cut it")
        void shouldRejectReason_whenLongerThan512Characters() {
            DhdrConsentDecisionValidator.Result result = parse("CONTINUE", "F".repeat(513));

            assertThat(result.isValid()).isFalse();
            assertThat(result.command()).isNull();
            assertThat(result.errors()).containsExactly(DhdrConsentDecisionValidator.REASON_TOO_LONG);
        }

        @Test
        @DisplayName("should measure the reason after trimming, so padding around 512 characters is accepted")
        void shouldAcceptReason_whenPaddingTrimmedTo512Characters() {
            String reason = "F".repeat(512);

            DhdrConsentDecisionValidator.Result result = parse("REFUSE", "   " + reason + " \n");

            assertThat(result.isValid()).isTrue();
            assertThat(result.command().reason()).isEqualTo(reason);
        }

        @Test
        @DisplayName("should refuse an over-long reason whatever the decision, before anything is recorded")
        void shouldRejectReason_whenOverLongWithCancel() {
            DhdrConsentDecisionValidator.Result result = parse("CANCEL", "F".repeat(513));

            assertThat(result.errors()).containsExactly(DhdrConsentDecisionValidator.REASON_TOO_LONG);
        }
    }

    @Nested
    @DisplayName("the result")
    class ResultShape {

        @Test
        @DisplayName("should report every refused value together, in a fixed order")
        void shouldReportEveryError_whenAllValuesRefused() {
            DhdrConsentDecisionValidator.Result result =
                    validator.parse(DEMOGRAPHIC_NO, "-1", "MAYBE", "F".repeat(600));

            assertThat(result.isValid()).isFalse();
            assertThat(result.errors()).containsExactly(DhdrConsentDecisionValidator.DECISION_INVALID,
                    DhdrConsentDecisionValidator.SEARCH_INVALID, DhdrConsentDecisionValidator.REASON_TOO_LONG);
        }

        @Test
        @DisplayName("should hand out an error list that cannot be changed")
        void shouldReturnUnmodifiableErrors_forRefusedAnswer() {
            DhdrConsentDecisionValidator.Result result = parse("MAYBE", null);

            assertThatThrownBy(() -> result.errors().add("FAKE"))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        @DisplayName("should copy the error list and treat a missing one as empty")
        void shouldCopyErrors_whenResultBuilt() {
            List<String> errors = new ArrayList<>(List.of(DhdrConsentDecisionValidator.SEARCH_INVALID));
            DhdrConsentDecisionValidator.Result copied = new DhdrConsentDecisionValidator.Result(null, errors);
            errors.add(DhdrConsentDecisionValidator.REASON_TOO_LONG);

            assertThat(copied.errors()).containsExactly(DhdrConsentDecisionValidator.SEARCH_INVALID);
            assertThat(new DhdrConsentDecisionValidator.Result(null, null).errors()).isEmpty();
            assertThat(new DhdrConsentDecisionValidator.Result(null, null).isValid()).isFalse();
        }
    }
}
