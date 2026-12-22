/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.CarlosProperties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Configuration boundaries and explicit clinic character-set compatibility. */
@Tag("unit")
class PasswordPolicyUnitTest extends CarlosUnitTestBase {
    private static final String EIGHT_CHARACTERS_THREE_GROUPS =
            new String(new char[] {'A', 'b', 'c', 'd', 'e', 'f', 'g', '1'});
    private CarlosProperties properties() {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        return properties;
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "5", "2147483647", "bad"})
    void shouldUseDefaultGroups_whenConfigurationIsInvalid(String value) {
        CarlosProperties properties = properties();
        when(properties.getProperty("password_min_groups")).thenReturn(value);
        String twoGroups = new String(new char[] {'A', 'b', 'c', 'd', 'e', 'f', 'g', 'h'});
        assertThat(PasswordPolicy.validate(twoGroups, properties).isValid()).isFalse();
        assertThat(PasswordPolicy.validate(EIGHT_CHARACTERS_THREE_GROUPS, properties).isValid()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "bad", "2147483648"})
    void shouldUseDefaultLength_whenConfigurationIsInvalid(String value) {
        CarlosProperties properties = properties();
        when(properties.getProperty("password_min_length")).thenReturn(value);
        // Synthetic boundary input: seven characters must fail despite all four character groups.
        String shortCandidate = new String(new char[] {'A', 'b', '1', '!', 'x', 'y', 'z'});
        assertThat(PasswordPolicy.validate(shortCandidate, properties).isValid()).isFalse();
        assertThat(PasswordPolicy.validate(EIGHT_CHARACTERS_THREE_GROUPS, properties).isValid()).isTrue();
    }

    @Test
    void shouldRefuseWithLengthRule_whenPasswordIsShorterThanConfiguredMinimum() {
        CarlosProperties properties = properties();
        when(properties.getProperty("password_min_length")).thenReturn("10");
        String nineCharacters = new String(new char[] {'A', 'b', 'c', 'd', 'e', 'f', 'g', '1', '!'});

        PasswordPolicy.Validation refused = PasswordPolicy.validate(nineCharacters, properties);

        assertThat(refused.isValid()).isFalse();
        assertThat(refused.auditReason()).isEqualTo("password_policy_min_length");
        assertThat(refused.message(key -> "[" + key + "]")).isEqualTo(
                "[password.policy.violation.msgPasswordLengthError] 10 [password.policy.violation.msgSymbols]");
        assertThat(PasswordPolicy.validate(nineCharacters + "x", properties).isValid()).isTrue();
    }

    @Test
    void shouldRefuseWithGroupRule_whenPasswordUsesFewerGroupsThanConfigured() {
        CarlosProperties properties = properties();
        when(properties.getProperty("password_min_groups")).thenReturn("4");

        PasswordPolicy.Validation refused = PasswordPolicy.validate(EIGHT_CHARACTERS_THREE_GROUPS, properties);

        assertThat(refused.isValid()).isFalse();
        assertThat(refused.auditReason()).isEqualTo("password_policy_min_groups");
        assertThat(refused.message(key -> "[" + key + "]")).isEqualTo(
                "[password.policy.violation.msgPasswordStrengthError] 4 [password.policy.violation.msgPasswordGroups]");
        assertThat(PasswordPolicy.validate(EIGHT_CHARACTERS_THREE_GROUPS + "!", properties).isValid()).isTrue();
    }

    @Test
    void shouldAcceptAnyPassword_whenRequirementsAreIgnored() {
        CarlosProperties properties = properties();
        when(properties.getProperty("IGNORE_PASSWORD_REQUIREMENTS")).thenReturn("true");

        assertThat(PasswordPolicy.validate("a", properties).isValid()).isTrue();
    }

    @Test
    void shouldNotWarnAboutUnusedMinimums_whenRequirementsAreIgnored() {
        CarlosProperties properties = properties();
        when(properties.getProperty("IGNORE_PASSWORD_REQUIREMENTS")).thenReturn("true");
        when(properties.getProperty("password_min_length")).thenReturn("bad");
        when(properties.getProperty("password_min_groups")).thenReturn("9");

        try (LogCapture logs = LogCapture.forLogger(PasswordPolicy.class)) {
            // Both the server check and the reset page's render read the policy.
            assertThat(PasswordPolicy.validate("a", properties).isValid()).isTrue();
            PasswordPolicy.Requirements requirements = PasswordPolicy.requirements(properties);

            assertThat(requirements.ignored()).isTrue();
            assertThat(logs.messages()).isEmpty();
        }
        verify(properties, never()).getProperty("password_min_length");
        verify(properties, never()).getProperty("password_min_groups");
    }

    @Test
    void shouldStillWarnAboutBadMinimum_whenRequirementsAreEnforced() {
        CarlosProperties properties = properties();
        when(properties.getProperty("password_min_length")).thenReturn("bad");

        try (LogCapture logs = LogCapture.forLogger(PasswordPolicy.class)) {
            PasswordPolicy.validate(EIGHT_CHARACTERS_THREE_GROUPS, properties);

            assertThat(logs.messages()).anySatisfy(message ->
                    assertThat(message).contains("password_min_length"));
        }
    }

    @Test
    void shouldRefusePin_whenShorterThanConfiguredMinimum() {
        CarlosProperties properties = properties();
        when(properties.getProperty("password_pin_min_length")).thenReturn("6");

        PasswordPolicy.Validation refused = PasswordPolicy.validatePinLength("12345", properties);

        assertThat(refused.isValid()).isFalse();
        assertThat(refused.auditReason()).isEqualTo("pin_policy_min_length");
        assertThat(refused.message(key -> "[" + key + "]")).isEqualTo(
                "[password.policy.violation.msgPinLengthError] 6 [password.policy.violation.msgDigits]");
        assertThat(PasswordPolicy.validatePinLength("123456", properties).isValid()).isTrue();
        assertThat(PasswordPolicy.validatePinLength(null, properties).isValid()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "bad", "2147483648"})
    void shouldUseDefaultPinLength_whenConfigurationIsInvalid(String value) {
        CarlosProperties properties = properties();
        when(properties.getProperty("password_pin_min_length")).thenReturn(value);

        assertThat(PasswordPolicy.validatePinLength("123", properties).isValid()).isFalse();
        assertThat(PasswordPolicy.validatePinLength("1234", properties).isValid()).isTrue();
    }

    @Test
    void shouldKeepPinRule_whenPasswordRequirementsAreIgnored() {
        CarlosProperties properties = properties();
        when(properties.getProperty("IGNORE_PASSWORD_REQUIREMENTS")).thenReturn("true");

        assertThat(PasswordPolicy.validatePinLength("12", properties).isValid()).isFalse();
    }

    @Test
    void shouldResolveDefaults_whenRequirementsAreNotConfigured() {
        PasswordPolicy.Requirements requirements = PasswordPolicy.requirements(properties());

        assertThat(requirements.ignored()).isFalse();
        assertThat(requirements.minLength()).isEqualTo(8);
        assertThat(requirements.minGroups()).isEqualTo(3);
        assertThat(requirements.lowerChars()).isEqualTo("abcdefghijklmnopqrstuvwxyz");
        assertThat(requirements.upperChars()).isEqualTo("ABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertThat(requirements.digitChars()).isEqualTo("0123456789");
        assertThat(requirements.specialChars()).isEqualTo("! @#$%^&*()_+|~-=`{}[]\\:\";'<>?,./");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "5", "bad"})
    void shouldResolveSameGroupMinimumAsValidate_whenConfigurationIsInvalid(String value) {
        CarlosProperties properties = properties();
        when(properties.getProperty("password_min_groups")).thenReturn(value);

        // The reset page's checklist reads requirements(); it must describe the rule validate() enforces.
        assertThat(PasswordPolicy.requirements(properties).minGroups()).isEqualTo(3);
    }

    @Test
    void shouldReportConfiguredRequirements_whenClinicOverridesThem() {
        CarlosProperties properties = properties();
        when(properties.getProperty("password_min_length")).thenReturn("12");
        when(properties.getProperty("password_min_groups")).thenReturn("4");
        when(properties.getProperty("password_group_special", "! @#$%^&*()_+|~-=`{}[]\\:\";'<>?,./"))
                .thenReturn("!?");

        PasswordPolicy.Requirements requirements = PasswordPolicy.requirements(properties);

        assertThat(requirements.ignored()).isFalse();
        assertThat(requirements.minLength()).isEqualTo(12);
        assertThat(requirements.minGroups()).isEqualTo(4);
        assertThat(requirements.specialChars()).isEqualTo("!?");
    }

    @Test
    void shouldReportDefaultMinimumsAndConfiguredCharacters_whenRequirementsAreIgnored() {
        CarlosProperties properties = properties();
        when(properties.getProperty("IGNORE_PASSWORD_REQUIREMENTS")).thenReturn("true");
        when(properties.getProperty("password_min_length")).thenReturn("12");
        when(properties.getProperty("password_group_special", "! @#$%^&*()_+|~-=`{}[]\\:\";'<>?,./"))
                .thenReturn("!?");

        PasswordPolicy.Requirements requirements = PasswordPolicy.requirements(properties);

        // Nothing reads the minimums while the checks are off (the reset page hides its checklist
        // and skips its own checks), so the clinic's values are not parsed at all.
        assertThat(requirements.ignored()).isTrue();
        assertThat(requirements.minLength()).isEqualTo(8);
        assertThat(requirements.minGroups()).isEqualTo(3);
        assertThat(requirements.specialChars()).isEqualTo("!?");
    }

    @Test
    void shouldHonorConfiguredCharacters_whenWhitespaceIsExplicitlyInSpecialGroup() {
        assertThat(PasswordPolicy.countGroups("abcdefG ", "abcdef", "G", "123", "! ")).isEqualTo(3);
        assertThat(PasswordPolicy.countGroups("abcdefG ", "abcdef", "G", "123", "!")).isEqualTo(2);
    }
}
