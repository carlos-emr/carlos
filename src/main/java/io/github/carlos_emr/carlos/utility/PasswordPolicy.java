/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.CarlosProperties;

/**
 * Shared configured password-complexity checks for account creation, forced resets and a
 * provider's own password change.
 * Required values and confirmation are checked by each request handler before this policy.
 * @since 2026-10-03
 */
public final class PasswordPolicy {
    private PasswordPolicy() { }

    /** Default for {@code password_min_length} when the property is absent or malformed. */
    private static final int DEFAULT_POLICY_MIN_LENGTH = 8;
    /** Default for {@code password_pin_min_length} when the property is absent or malformed. */
    private static final int DEFAULT_POLICY_PIN_MIN_LENGTH = 4;
    /** Default for {@code password_min_groups} when the property is absent or malformed. */
    private static final int DEFAULT_POLICY_MIN_GROUPS = 3;
    /** Default for {@code password.pastPasswordsToNotUse} when the property is absent or malformed: rule off. */
    private static final int DEFAULT_POLICY_PAST_PASSWORDS = 0;
    /** Default for {@code password_group_lower_chars} when the property is absent. */
    private static final String DEFAULT_POLICY_LOWER_CHARS = "abcdefghijklmnopqrstuvwxyz";
    /** Default for {@code password_group_upper_chars} when the property is absent. */
    private static final String DEFAULT_POLICY_UPPER_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    /** Default for {@code password_group_digits} when the property is absent. */
    private static final String DEFAULT_POLICY_DIGIT_CHARS = "0123456789";
    /** Default for {@code password_group_special} when the property is absent. */
    private static final String DEFAULT_POLICY_SPECIAL_CHARS = "! @#$%^&*()_+|~-=`{}[]\\:\";'<>?,./";

    /**
     * Evaluates the clinic's length and character-group requirements without storing credentials.
     * The explicit IGNORE_PASSWORD_REQUIREMENTS setting bypasses complexity checks only.
     * @param password candidate password
     * @param properties clinic configuration
     * @return policy decision with localization keys and a non-sensitive audit reason
     */
    public static Validation validate(String password, CarlosProperties properties) {
        Requirements requirements = requirements(properties);
        if (requirements.ignored()) {
            return new Validation(null, 0, null, null);
        }
        int length = requirements.minLength();
        if (password == null || password.length() < length) {
            return new Validation("password.policy.violation.msgPasswordLengthError", length,
                    "password.policy.violation.msgSymbols", "password_policy_min_length");
        }
        int groups = requirements.minGroups();
        if (countGroups(password, requirements.lowerChars(), requirements.upperChars(),
                requirements.digitChars(), requirements.specialChars()) < groups) {
            return new Validation("password.policy.violation.msgPasswordStrengthError", groups,
                    "password.policy.violation.msgPasswordGroups", "password_policy_min_groups");
        }
        return new Validation(null, 0, null, null);
    }

    /**
     * Resolves the clinic's effective password requirements, applying the same defaults and range
     * checks that {@link #validate} applies. Pages that show the rules to the user (the forced
     * password reset checklist) read them here so the page never describes a different policy
     * from the one the server enforces. The page's checks are feedback only; {@link #validate}
     * remains authoritative.
     *
     * @param properties clinic configuration
     * @return the effective requirements; {@link Requirements#ignored()} is true when
     *         {@code IGNORE_PASSWORD_REQUIREMENTS} switches the complexity checks off
     * @since 2026-11-29
     */
    public static Requirements requirements(CarlosProperties properties) {
        // The switch is read first: a clinic that has the checks off is not warned, on every
        // validation and every render of the reset page, about numbers it does not use.
        boolean ignored = Boolean.parseBoolean(properties.getProperty("IGNORE_PASSWORD_REQUIREMENTS"));
        return new Requirements(
                ignored,
                ignored ? DEFAULT_POLICY_MIN_LENGTH
                        : intProperty(properties, "password_min_length", DEFAULT_POLICY_MIN_LENGTH, 1, Integer.MAX_VALUE),
                ignored ? DEFAULT_POLICY_MIN_GROUPS
                        : intProperty(properties, "password_min_groups", DEFAULT_POLICY_MIN_GROUPS, 1, 4),
                properties.getProperty("password_group_lower_chars", DEFAULT_POLICY_LOWER_CHARS),
                properties.getProperty("password_group_upper_chars", DEFAULT_POLICY_UPPER_CHARS),
                properties.getProperty("password_group_digits", DEFAULT_POLICY_DIGIT_CHARS),
                properties.getProperty("password_group_special", DEFAULT_POLICY_SPECIAL_CHARS));
    }

    /**
     * Effective password requirements, as resolved by {@link #requirements}.
     *
     * @param ignored      true when complexity checks are switched off; the two minimums are then
     *                     the defaults, because the clinic's values are not read
     * @param minLength    minimum number of characters
     * @param minGroups    minimum number of character groups (1 to 4) the password must draw from
     * @param lowerChars   characters counted as the lowercase group
     * @param upperChars   characters counted as the uppercase group
     * @param digitChars   characters counted as the digit group
     * @param specialChars characters counted as the symbol group
     */
    public record Requirements(boolean ignored, int minLength, int minGroups, String lowerChars,
                               String upperChars, String digitChars, String specialChars) { }

    /**
     * Evaluates the clinic's minimum PIN length, the rule the change-password form states and
     * checks in the browser. Unlike the password rules it is not bypassed by
     * IGNORE_PASSWORD_REQUIREMENTS, which the browser check does not consult for a PIN either.
     * @param pin candidate PIN
     * @param properties clinic configuration
     * @return policy decision with localization keys and a non-sensitive audit reason
     */
    public static Validation validatePinLength(String pin, CarlosProperties properties) {
        int length = intProperty(properties, "password_pin_min_length", DEFAULT_POLICY_PIN_MIN_LENGTH, 1,
                Integer.MAX_VALUE);
        if (pin == null || pin.length() < length) {
            return new Validation("password.policy.violation.msgPinLengthError", length,
                    "password.policy.violation.msgDigits", "pin_policy_min_length");
        }
        return new Validation(null, 0, null, null);
    }

    /**
     * How many earlier passwords of a login the clinic forbids ({@code password.pastPasswordsToNotUse}).
     * An unusable value reads as the shipped default: it must not stop everybody who has to choose a
     * new password from signing in.
     * @param properties clinic configuration
     * @return number of replaced passwords to compare with; 0 when the rule is off
     */
    public static int passwordsToRemember(CarlosProperties properties) {
        return intProperty(properties, "password.pastPasswordsToNotUse", DEFAULT_POLICY_PAST_PASSWORDS, 0,
                Integer.MAX_VALUE);
    }

    /**
     * A policy decision containing no password or other credential data.
     * @param messageKey localized error prefix, or null for acceptance
     * @param minimum required length or number of groups
     * @param unitMessageKey localized unit following the minimum
     * @param auditReason stable rejection code, or null for acceptance
     */
    public record Validation(String messageKey, int minimum, String unitMessageKey, String auditReason) {
        public boolean isValid() { return auditReason == null; }

        /**
         * The sentence the password forms show for the broken rule: prefix, minimum, unit.
         * @param bundle resolves a localization key to its text
         * @return display-safe rejection text; meaningful only for a rejection
         */
        public String message(java.util.function.UnaryOperator<String> bundle) {
            return bundle.apply(messageKey) + " " + minimum + " " + bundle.apply(unitMessageKey);
        }
    }

    /**
     * Counts configured groups represented by at least one character; groups may overlap.
     * @param password candidate, with null and empty candidates using zero groups
     * @param lowerChars lowercase group characters
     * @param upperChars uppercase group characters
     * @param digitChars numeric group characters
     * @param specialChars special group characters
     * @return number of represented groups, from zero through four
     */
    public static int countGroups(String password, String lowerChars, String upperChars, String digitChars,
                                   String specialChars) {
        if (password == null || password.isEmpty()) {
            return 0;
        }

        return (containsAny(password, lowerChars) ? 1 : 0)
                + (containsAny(password, upperChars) ? 1 : 0)
                + (containsAny(password, digitChars) ? 1 : 0)
                + (containsAny(password, specialChars) ? 1 : 0);
    }

    private static boolean containsAny(String password, String characters) {
        if (characters == null) return false;
        for (int i = 0; i < password.length(); i++) {
            if (characters.indexOf(password.charAt(i)) >= 0) return true;
        }
        return false;
    }

    /**
     * Reads an integer password-policy property with a safe fallback.
     *
     * <p>Misconfigured policy values should not make password changes impossible. Invalid values
     * are logged for operators and the conservative application default remains in force.</p>
     */
    private static int intProperty(CarlosProperties properties, String key, int defaultValue, int minimum, int maximum) {
        String value = properties.getProperty(key);
        if (value == null) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed < minimum || parsed > maximum) {
                throw new NumberFormatException("Policy value outside supported range");
            }
            return parsed;
        } catch (NumberFormatException _) {
            MiscUtils.getLogger().warn("Invalid integer property {}={}, using default {}", key, LogSafe.sanitize(value), // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    defaultValue);
            return defaultValue;
        }
    }

}
