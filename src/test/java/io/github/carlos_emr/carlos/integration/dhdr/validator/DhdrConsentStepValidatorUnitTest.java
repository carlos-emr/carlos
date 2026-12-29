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

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentContextCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentSessionCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletAttemptCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletOutcomeCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletMessageParser;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Reading the posted values of the four requests that continue a consent step (plan sections
 * 6.2 to 6.4): the context retry, a viewlet attempt, the viewlet's outcome and the session check.
 * The ONE ID trust roots are mocked to allow only {@code https://viewlet.fake.example}; the return
 * codes go through the real {@link PcoiViewletMessageParser}.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrConsentStepValidator: reading the requests that continue a consent step")
class DhdrConsentStepValidatorUnitTest {

    private static final int DEMOGRAPHIC_NO = 90001;
    private static final String ALLOWED_ORIGIN = "https://viewlet.fake.example";
    private static final String ENDPOINT = ALLOWED_ORIGIN + "/pcoi";
    private static final String BLOCKED_ORIGIN = "https://blocked.fake.example";
    private static final String HOST_SUFFIX = ".fake.example";

    private final OneIdDeploymentTrustRoots trustRoots = mock(OneIdDeploymentTrustRoots.class);
    private final DhdrConsentStepValidator validator =
            new DhdrConsentStepValidator(trustRoots, new PcoiViewletMessageParser());

    @BeforeEach
    void allowOnlyTheFakeViewletOrigin() {
        when(trustRoots.isAllowedViewletUrl(anyString())).thenAnswer(call -> {
            String url = call.getArgument(0);
            return url.equals(ALLOWED_ORIGIN) || url.startsWith(ALLOWED_ORIGIN + "/");
        });
    }

    private Optional<DhdrViewletAttemptCommand> attempt(String attemptRef, String status, String endpoint,
            String blockedOrigin) {
        return validator.attempt(DEMOGRAPHIC_NO, "7", attemptRef, status, endpoint, blockedOrigin);
    }

    private Optional<DhdrViewletOutcomeCommand> outcome(String ending, String[] successes, String[] errors,
            String[] utility, String droppedRef) {
        return validator.outcome(DEMOGRAPHIC_NO, "7", ending, successes, errors, utility, droppedRef);
    }

    /** An address under the allowed origin exactly {@code length} characters long. */
    private static String endpointOfLength(int length) {
        return ALLOWED_ORIGIN + "/" + "p".repeat(length - ALLOWED_ORIGIN.length() - 1);
    }

    /** A plain HTTPS origin exactly {@code length} characters long. */
    private static String originOfLength(int length) {
        return "https://" + "b".repeat(length - "https://".length() - HOST_SUFFIX.length()) + HOST_SUFFIX;
    }

    @Nested
    @DisplayName("construction")
    class Construction {

        @Test
        @DisplayName("should require the trust roots and the message parser")
        void shouldRequireCollaborators_whenConstructed() {
            PcoiViewletMessageParser parser = new PcoiViewletMessageParser();

            assertThatThrownBy(() -> new DhdrConsentStepValidator(null, parser))
                    .isInstanceOf(NullPointerException.class).hasMessage("trustRoots");
            assertThatThrownBy(() -> new DhdrConsentStepValidator(trustRoots, null))
                    .isInstanceOf(NullPointerException.class).hasMessage("messageParser");
        }
    }

    @Nested
    @DisplayName("the decision number every request carries")
    class DecisionNumber {

        @NullAndEmptySource
        @ValueSource(strings = {" ", "0", "000", "-1", "-42", "abc", "12a", "1.5", "1e3", "+7", "0x1F",
                "1234567890123456789", "9223372036854775807", "99999999999999999999"})
        @DisplayName("should refuse every request whose decision number is not a positive whole number of 18 digits"
                + " at most")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseEveryRequest_whenDecisionNumberInvalid(String overrideRef) {
            assertThat(validator.context(DEMOGRAPHIC_NO, overrideRef, null, null)).isEmpty();
            assertThat(validator.context(DEMOGRAPHIC_NO, overrideRef, "true", "8")).isEmpty();
            assertThat(validator.session(DEMOGRAPHIC_NO, overrideRef)).isEmpty();
            assertThat(validator.attempt(DEMOGRAPHIC_NO, overrideRef, "1", "LOADED", ENDPOINT, null)).isEmpty();
            assertThat(validator.outcome(DEMOGRAPHIC_NO, overrideRef, "MESSAGE", null, null, null, null)).isEmpty();
        }

        @Test
        @DisplayName("should trim the decision number and accept eighteen digits")
        void shouldAcceptDecisionNumber_whenTrimmedOrEighteenDigits() {
            assertThat(validator.session(DEMOGRAPHIC_NO, " 12 ")).map(DhdrConsentSessionCommand::overrideId)
                    .contains(12L);
            assertThat(validator.session(DEMOGRAPHIC_NO, "999999999999999999"))
                    .map(DhdrConsentSessionCommand::overrideId).contains(999_999_999_999_999_999L);
        }

        @CsvSource(value = {"7,7", "' 7 ',7", "000000000000000001,1", "0,0", "-3,0", "abc,0", "NULL,0", "'',0",
                "1234567890123456789,0"}, nullValues = "NULL")
        @DisplayName("should read a positive whole number, or zero when the value holds none")
        @ParameterizedTest(name = "[{0}] -> {1}")
        void shouldReadPositiveLong_forPostedValue(String raw, long expected) {
            assertThat(DhdrConsentStepValidator.positiveLong(raw)).isEqualTo(expected);
        }
    }

    @Nested
    @DisplayName("the context retry")
    class Context {

        @Test
        @DisplayName("should read a retry without a take-over when the flag is absent")
        void shouldReadContext_whenTakeOverAbsent() {
            Optional<DhdrConsentContextCommand> command = validator.context(DEMOGRAPHIC_NO, "7", null, null);

            assertThat(command).contains(new DhdrConsentContextCommand(DEMOGRAPHIC_NO, 7L, null));
            assertThat(command).map(DhdrConsentContextCommand::takeOver).contains(false);
        }

        @NullAndEmptySource
        @DisplayName("should read a retry without a take-over when the flag is false and no session is named")
        @ParameterizedTest(name = "[{0}]")
        void shouldReadContext_whenTakeOverFalse(String takeOverRef) {
            assertThat(validator.context(DEMOGRAPHIC_NO, "7", "false", takeOverRef))
                    .contains(new DhdrConsentContextCommand(DEMOGRAPHIC_NO, 7L, null));
        }

        @Test
        @DisplayName("should read a take-over of the session it names")
        void shouldReadTakeOver_whenOtherSessionNamed() {
            Optional<DhdrConsentContextCommand> command = validator.context(DEMOGRAPHIC_NO, "7", "true", "8");

            assertThat(command).contains(new DhdrConsentContextCommand(DEMOGRAPHIC_NO, 7L, 8L));
            assertThat(command).map(DhdrConsentContextCommand::takeOver).contains(true);
        }

        @NullAndEmptySource
        @ValueSource(strings = {" ", "0", "-8", "abc", "7", "1234567890123456789"})
        @DisplayName("should refuse a take-over that names no other session")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseTakeOver_whenOtherSessionNotNamed(String takeOverRef) {
            assertThat(validator.context(DEMOGRAPHIC_NO, "7", "true", takeOverRef)).isEmpty();
        }

        @CsvSource(value = {"NULL,8", "false,8", "false,' '"}, nullValues = "NULL")
        @DisplayName("should refuse a session named by a request that takes nothing over")
        @ParameterizedTest(name = "[{0}] [{1}]")
        void shouldRefuseContext_whenSessionNamedWithoutTakeOver(String takeOver, String takeOverRef) {
            assertThat(validator.context(DEMOGRAPHIC_NO, "7", takeOver, takeOverRef)).isEmpty();
        }

        @ValueSource(strings = {"", " ", "TRUE", "False", "yes", "1", " true", "false "})
        @DisplayName("should refuse a take-over flag that is neither absent nor exactly true or false")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseContext_whenTakeOverUnknown(String takeOver) {
            assertThat(validator.context(DEMOGRAPHIC_NO, "7", takeOver, "8")).isEmpty();
            assertThat(validator.context(DEMOGRAPHIC_NO, "7", takeOver, null)).isEmpty();
        }
    }

    @Nested
    @DisplayName("the session check")
    class Session {

        @Test
        @DisplayName("should read the patient and the decision")
        void shouldReadSession_whenDecisionNumberValid() {
            assertThat(validator.session(DEMOGRAPHIC_NO, "7"))
                    .contains(new DhdrConsentSessionCommand(DEMOGRAPHIC_NO, 7L));
        }
    }

    @Nested
    @DisplayName("a viewlet attempt")
    class Attempt {

        @Test
        @DisplayName("should read an attempt when every value is accepted")
        void shouldReadAttempt_whenEveryValueAccepted() {
            Optional<DhdrViewletAttemptCommand> command = attempt("1", "LOADED", ENDPOINT, null);

            assertThat(command).contains(new DhdrViewletAttemptCommand(DEMOGRAPHIC_NO, 7L, 1,
                    DhdrConsentCodes.AttemptStatus.LOADED, ENDPOINT, null));
        }

        @CsvSource({"0,false", "1,true", "2,true", "3,true", "4,false"})
        @DisplayName("should accept attempts 1 to 3 only")
        @ParameterizedTest(name = "attempt {0} accepted: {1}")
        void shouldAcceptAttempt_whenNumberedOneToThree(String attemptRef, boolean accepted) {
            Optional<DhdrViewletAttemptCommand> command = attempt(attemptRef, "FAILED", ENDPOINT, null);

            assertThat(command.isPresent()).isEqualTo(accepted);
            command.ifPresent(read -> assertThat(read.attemptNo()).isEqualTo(Integer.parseInt(attemptRef)));
        }

        @NullAndEmptySource
        @ValueSource(strings = {" ", "-1", "abc", "1.0", "99999999999999999999"})
        @DisplayName("should refuse an attempt number that is not a whole number")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseAttempt_whenNumberNotWhole(String attemptRef) {
            assertThat(attempt(attemptRef, "LOADED", ENDPOINT, null)).isEmpty();
        }

        @EnumSource(value = DhdrConsentCodes.AttemptStatus.class, names = {"LOADED", "FAILED", "BLOCKED"})
        @DisplayName("should read each status a page reports")
        @ParameterizedTest(name = "{0}")
        void shouldReadStatus_forEachReportedStatus(DhdrConsentCodes.AttemptStatus status) {
            assertThat(attempt("2", " " + status.name() + " ", ENDPOINT, null))
                    .map(DhdrViewletAttemptCommand::status).contains(status);
        }

        @NullAndEmptySource
        @ValueSource(strings = {" ", "COMPLETED", "loaded", "Blocked", "OPEN", "BLOCK"})
        @DisplayName("should refuse a status a page does not report, including COMPLETED")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseAttempt_whenStatusUnknown(String status) {
            assertThat(attempt("1", status, ENDPOINT, null)).isEmpty();
        }
    }

    @Nested
    @DisplayName("the address an attempt loaded")
    class AttemptEndpoint {

        @ValueSource(strings = {"https://viewlet.fake.example/", "https://viewlet.fake.example/pcoi/consent/",
                "https://viewlet.fake.example/~fake/pcoi-v1.0", "https://viewlet.fake.example/_fake/pcoi"})
        @DisplayName("should record a plain https address under an allowed origin as posted")
        @ParameterizedTest(name = "{0}")
        void shouldRecordEndpoint_whenPlainAndAllowed(String endpoint) {
            assertThat(attempt("1", "LOADED", endpoint, null)).map(DhdrViewletAttemptCommand::endpoint)
                    .contains(endpoint);
            verify(trustRoots).isAllowedViewletUrl(endpoint);
        }

        @Test
        @DisplayName("should record an origin with no path as its root, the form a launch address takes")
        void shouldRecordRootPath_whenOriginHasNoPath() {
            assertThat(attempt("1", "LOADED", "https://viewlet.fake.example", null))
                    .map(DhdrViewletAttemptCommand::endpoint).contains("https://viewlet.fake.example/");
            verify(trustRoots).isAllowedViewletUrl("https://viewlet.fake.example");
        }

        @ValueSource(strings = {"https://viewlet.fake.example/pcoi%20consent", "https://viewlet.fake.example/~fake/pcoi;v=1",
                "https://viewlet.fake.example//pcoi", "https://viewlet.fake.example/./pcoi",
                "https://viewlet.fake.example/../pcoi", "https://viewlet.fake.example/pcoi/.hidden"})
        @DisplayName("should refuse a path a launch address could not have, without consulting the allowlist")
        @ParameterizedTest(name = "{0}")
        void shouldRefuseEndpoint_whenPathNotPlain(String endpoint) {
            assertThat(attempt("1", "LOADED", endpoint, null)).isEmpty();
            verify(trustRoots, never()).isAllowedViewletUrl(anyString());
        }

        @Test
        @DisplayName("should trim the address before checking it against the allowlist")
        void shouldTrimEndpoint_beforeAllowlistCheck() {
            assertThat(attempt("1", "LOADED", "  " + ENDPOINT + " \t", null))
                    .map(DhdrViewletAttemptCommand::endpoint).contains(ENDPOINT);
            verify(trustRoots).isAllowedViewletUrl(ENDPOINT);
        }

        @NullAndEmptySource
        @ValueSource(strings = {" ", "http://viewlet.fake.example/pcoi",
                "https://viewlet.fake.example/pcoi?launch=FAKE", "https://viewlet.fake.example/pcoi?",
                "https://viewlet.fake.example/pcoi#frame", "https://viewlet.fake.example/pcoi#",
                "https://FAKE-user@viewlet.fake.example/pcoi",
                "viewlet.fake.example/pcoi", "https:///pcoi", "https:viewlet.fake.example",
                "https://viewlet.fake.example/pc oi", "https://viewlet.fake.example/caf\u00E9", "javascript:alert(1)"})
        @DisplayName("should refuse an address that is not plain https, without consulting the allowlist")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseEndpoint_whenNotPlainHttps(String endpoint) {
            assertThat(attempt("1", "LOADED", endpoint, null)).isEmpty();
            verify(trustRoots, never()).isAllowedViewletUrl(anyString());
        }

        @ValueSource(strings = {"https://other.fake.example/pcoi", "https://viewlet.fake.example.other.example/pcoi",
                "https://viewlet.fake.example:8443/pcoi"})
        @DisplayName("should refuse an address whose origin the allowlist does not hold")
        @ParameterizedTest(name = "{0}")
        void shouldRefuseEndpoint_whenOriginNotAllowed(String endpoint) {
            assertThat(attempt("1", "LOADED", endpoint, null)).isEmpty();
            verify(trustRoots).isAllowedViewletUrl(endpoint);
        }

        @Test
        @DisplayName("should accept an address of 512 characters and refuse one of 513")
        void shouldRefuseEndpoint_whenLongerThan512Characters() {
            String longest = endpointOfLength(512);
            String tooLong = endpointOfLength(513);

            assertThat(attempt("1", "LOADED", longest, null)).map(DhdrViewletAttemptCommand::endpoint)
                    .contains(longest);
            assertThat(attempt("1", "LOADED", tooLong, null)).isEmpty();
            verify(trustRoots, never()).isAllowedViewletUrl(tooLong);
        }
    }

    @Nested
    @DisplayName("the origin a blocked attempt names")
    class BlockedOrigin {

        @Test
        @DisplayName("should record a plain https origin without checking it against the allowlist")
        void shouldRecordBlockedOrigin_whenPlainHttpsOrigin() {
            assertThat(attempt("1", "BLOCKED", ENDPOINT, BLOCKED_ORIGIN))
                    .map(DhdrViewletAttemptCommand::blockedOrigin).contains(BLOCKED_ORIGIN);
            verify(trustRoots).isAllowedViewletUrl(ENDPOINT);
            verifyNoMoreInteractions(trustRoots);
        }

        @ValueSource(strings = {"  https://blocked.fake.example  ", "https://blocked.fake.example:8443"})
        @DisplayName("should trim the origin and keep a port that is not the default")
        @ParameterizedTest(name = "[{0}]")
        void shouldRecordBlockedOrigin_whenTrimmedOrNonDefaultPort(String blockedOrigin) {
            assertThat(attempt("1", "BLOCKED", ENDPOINT, blockedOrigin))
                    .map(DhdrViewletAttemptCommand::blockedOrigin).contains(blockedOrigin.trim());
        }

        @NullAndEmptySource
        @ValueSource(strings = {" ", "\t"})
        @DisplayName("should accept a blocked attempt that names no origin")
        @ParameterizedTest(name = "[{0}]")
        void shouldAcceptBlockedAttempt_whenOriginAbsent(String blockedOrigin) {
            Optional<DhdrViewletAttemptCommand> command = attempt("1", "BLOCKED", ENDPOINT, blockedOrigin);

            assertThat(command).isPresent();
            assertThat(command.get().status()).isEqualTo(DhdrConsentCodes.AttemptStatus.BLOCKED);
            assertThat(command.get().blockedOrigin()).isNull();
        }

        @ValueSource(strings = {"http://blocked.fake.example", "https://blocked.fake.example/",
                "https://blocked.fake.example/frame", "https://blocked.fake.example/frame?x=1",
                "https://blocked.fake.example?x=1", "https://blocked.fake.example#x", "https://Blocked.fake.example",
                "https://blocked.fake.example:443", "blocked.fake.example", "https://FAKE-user@blocked.fake.example",
                "not an origin"})
        @DisplayName("should refuse the attempt when the blocked origin is not exactly a canonical https origin")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseAttempt_whenBlockedOriginNotPlain(String blockedOrigin) {
            assertThat(attempt("1", "BLOCKED", ENDPOINT, blockedOrigin)).isEmpty();
        }

        @Test
        @DisplayName("should accept a blocked origin of 255 characters and refuse one of 256")
        void shouldRefuseBlockedOrigin_whenLongerThan255Characters() {
            String longest = originOfLength(255);

            assertThat(longest).hasSize(255);
            assertThat(attempt("1", "BLOCKED", ENDPOINT, longest)).map(DhdrViewletAttemptCommand::blockedOrigin)
                    .contains(longest);
            assertThat(attempt("1", "BLOCKED", ENDPOINT, originOfLength(256))).isEmpty();
        }

        @EnumSource(value = DhdrConsentCodes.AttemptStatus.class, names = {"LOADED", "FAILED"})
        @DisplayName("should ignore a blocked origin, even a malformed one, on an attempt that was not blocked")
        @ParameterizedTest(name = "{0}")
        void shouldIgnoreBlockedOrigin_whenStatusNotBlocked(DhdrConsentCodes.AttemptStatus status) {
            Optional<DhdrViewletAttemptCommand> malformed = attempt("1", status.name(), ENDPOINT, "not an origin");
            Optional<DhdrViewletAttemptCommand> plain = attempt("1", status.name(), ENDPOINT, BLOCKED_ORIGIN);

            assertThat(malformed).isPresent();
            assertThat(malformed.get().blockedOrigin()).isNull();
            assertThat(plain).isPresent();
            assertThat(plain.get().blockedOrigin()).isNull();
        }
    }

    @Nested
    @DisplayName("the viewlet's outcome")
    class Outcome {

        @EnumSource(DhdrConsentCodes.Ending.class)
        @DisplayName("should read each ending the page reports")
        @ParameterizedTest(name = "{0}")
        void shouldReadOutcome_forEachEnding(DhdrConsentCodes.Ending ending) {
            Optional<DhdrViewletOutcomeCommand> command = outcome(" " + ending.name() + " ", null, null, null, null);

            assertThat(command).isPresent();
            assertThat(command.get().demographicNo()).isEqualTo(DEMOGRAPHIC_NO);
            assertThat(command.get().overrideId()).isEqualTo(7L);
            assertThat(command.get().ending()).isEqualTo(ending);
            assertThat(command.get().message()).isEqualTo(PcoiViewletMessage.NONE);
        }

        @NullAndEmptySource
        @ValueSource(strings = {" ", "message", "Message", "CLOSED", "DONE", "COMPLETED", "CANCELLED"})
        @DisplayName("should refuse an ending that is not exactly one of the known names")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseOutcome_whenEndingUnknown(String ending) {
            assertThat(outcome(ending, null, null, null, null)).isEmpty();
        }

        @Test
        @DisplayName("should keep the codes of a message, apart as successes, errors and utility codes")
        void shouldKeepCodes_whenEndingIsMessage() {
            PcoiViewletMessage message = outcome("MESSAGE", new String[] {"PCOI_CONSENT_SUCCESS_02", "201"},
                    new String[] {"PCOI_CONSENT_ERROR_01"}, new String[] {"PCOI_CONSENT_CANCELLED"}, "2")
                    .orElseThrow().message();

            assertThat(message.successes()).containsExactly("PCOI_CONSENT_SUCCESS_02", "201");
            assertThat(message.errors()).containsExactly("PCOI_CONSENT_ERROR_01");
            assertThat(message.utility()).containsExactly("PCOI_CONSENT_CANCELLED");
            assertThat(message.dropped()).isEqualTo(2);
        }

        @Test
        @DisplayName("should add the codes the server drops to those the page dropped")
        void shouldAddServerDrops_toPageDroppedCount() {
            PcoiViewletMessage message = outcome("MESSAGE", new String[] {"pcoi_consent_success_02", "201"},
                    new String[] {"E".repeat(65)}, null, "3").orElseThrow().message();

            assertThat(message.successes()).containsExactly("201");
            assertThat(message.errors()).isEmpty();
            assertThat(message.utility()).isEmpty();
            assertThat(message.dropped()).isEqualTo(5);
        }

        @CsvSource(value = {"NULL,0", "'',0", "' ',0", "0,0", "3,3", "' 7 ',7", "1000,1000", "1001,1000",
                "999999999999999999,1000"}, nullValues = "NULL")
        @DisplayName("should read the page's dropped count, absent as zero and capped at 1000")
        @ParameterizedTest(name = "[{0}] -> {1}")
        void shouldReadDroppedCount_forPostedValue(String droppedRef, int expected) {
            assertThat(outcome("MESSAGE", null, null, null, droppedRef)).map(read -> read.message().dropped())
                    .contains(expected);
        }

        @ValueSource(strings = {"-1", "abc", "1.5", "+2", "1234567890123456789"})
        @DisplayName("should refuse a dropped count that is not a whole number of 18 digits at most")
        @ParameterizedTest(name = "[{0}]")
        void shouldRefuseOutcome_whenDroppedCountInvalid(String droppedRef) {
            assertThat(outcome("MESSAGE", null, null, null, droppedRef)).isEmpty();
        }

        @EnumSource(value = DhdrConsentCodes.Ending.class, mode = EnumSource.Mode.EXCLUDE, names = "MESSAGE")
        @DisplayName("should keep no codes and no dropped count for an ending that is not a message")
        @ParameterizedTest(name = "{0}")
        void shouldDropCodes_whenEndingIsNotMessage(DhdrConsentCodes.Ending ending) {
            Optional<DhdrViewletOutcomeCommand> command = outcome(ending.name(), new String[] {"201"},
                    new String[] {"PCOI_CONSENT_ERROR_01", "bad code"}, new String[] {"PCOI_CONSENT_CANCELLED"}, "4");

            assertThat(command).isPresent();
            assertThat(command.get().message()).isEqualTo(PcoiViewletMessage.NONE);
        }
    }
}
