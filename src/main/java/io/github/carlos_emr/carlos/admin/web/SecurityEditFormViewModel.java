/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.admin.web;

/**
 * View model for {@code WEB-INF/jsp/admin/securityupdatesecurity.jsp}.
 *
 * @param found                  boolean whether the requested login record exists
 * @param securityNo             Integer login identifier
 * @param userName               String login username
 * @param providerNo             String owning provider number
 * @param expireSet              boolean whether expiry date is active
 * @param dateExpireDate         String expiry date ({@code yyyy-MM-dd}) or blank
 * @param remoteLockSet          boolean whether remote PIN lock is enabled
 * @param localLockSet           boolean whether local PIN lock is enabled
 * @param forcePasswordReset     Boolean stored forced password reset flag (nullable)
 * @param usingMfa               boolean whether MFA is enabled for this login
 * @param mfaRegistrationNeeded  boolean whether MFA enrolment is pending
 * @param lockFlagsDisabled      boolean whether lock/PIN inputs are disabled due to MFA
 * @param showResetMfaLink       boolean whether the Reset MFA link should initially display
 * @param showMfaNote            boolean whether the MFA enrolment note should initially display
 * @param securityVersion        String optimistic concurrency token from {@code SecurityEditVersion}
 * @param passwordMinLength      int configured minimum password length
 * @param pinMinLength           int configured minimum PIN length
 * @param maxPasswordLength      int maximum allowed password character length
 * @param legacyPinEnabled       boolean whether legacy PIN controls are shown
 * @param mandatoryPasswordReset boolean whether clinic-wide forced password reset is enabled
 * @param mfaEnabled             boolean whether MFA controls are shown
 * @param calendarLang           String validated calendar locale script filename
 * @param settings               Settings client-side validation and MFA reset configuration
 * @since 2027-01-01
 */
public record SecurityEditFormViewModel(
        boolean found,
        Integer securityNo,
        String userName,
        String providerNo,
        boolean expireSet,
        String dateExpireDate,
        boolean remoteLockSet,
        boolean localLockSet,
        Boolean forcePasswordReset,
        boolean usingMfa,
        boolean mfaRegistrationNeeded,
        boolean lockFlagsDisabled,
        boolean showResetMfaLink,
        boolean showMfaNote,
        String securityVersion,
        int passwordMinLength,
        int pinMinLength,
        int maxPasswordLength,
        boolean legacyPinEnabled,
        boolean mandatoryPasswordReset,
        boolean mfaEnabled,
        String calendarLang,
        Settings settings) {

    /**
     * Client-side configuration serialized via {@code carlos:forJsonAttribute}.
     *
     * @param ignorePasswordRequirements boolean whether password complexity checks are skipped
     * @param passwordMinLength          int minimum password length
     * @param passwordMinGroups          int minimum character groups required
     * @param lowerChars                 String lowercase character group
     * @param upperChars                 String uppercase character group
     * @param digitChars                 String digit character group
     * @param specialChars               String special character group
     * @param pinMinLength               int minimum PIN length
     * @param maxPasswordLength          int maximum password character length
     * @param maxPasswordBytes           int maximum password UTF-8 byte length
     * @param legacyPinEnabled           boolean whether legacy PIN controls are rendered
     * @param mfaEnabled                 boolean whether MFA controls are rendered
     * @param mfaResetUrl                String POST endpoint to reset MFA
     * @param messages                   Messages localized alert and confirm strings
     */
    public record Settings(
            boolean ignorePasswordRequirements,
            int passwordMinLength,
            int passwordMinGroups,
            String lowerChars,
            String upperChars,
            String digitChars,
            String specialChars,
            int pinMinLength,
            int maxPasswordLength,
            int maxPasswordBytes,
            boolean legacyPinEnabled,
            boolean mfaEnabled,
            String mfaResetUrl,
            Messages messages) {
    }

    /**
     * Localized strings displayed by {@code js/admin/securityUpdateSecurity.js}.
     *
     * @param userNameLabel           String username label
     * @param isRequired              String required suffix
     * @param atMost                  String maximum length prefix
     * @param alphaNumeric            String alphanumeric unit
     * @param passwordLabel           String password label
     * @param passwordTooLong         String formatted password-too-long message
     * @param passwordEncodingTooLong String password UTF-8 byte limit message
     * @param passwordNotConfirmed    String password mismatch message
     * @param dateLabel               String expiry date label
     * @param pinLabel                String PIN label
     * @param pinNotConfirmed         String PIN mismatch message
     * @param mfaResetConfirm         String MFA reset confirmation prompt
     * @param mfaResetFailed          String MFA reset failure message
     * @param passwordLengthError     String password length error prefix
     * @param symbols                 String symbols unit
     * @param passwordStrengthError   String password strength error prefix
     * @param passwordGroups          String password groups unit
     * @param pinLengthError          String PIN length error prefix
     * @param digits                  String digits unit
     * @param pinGroups               String digits-only PIN error message
     */
    public record Messages(
            String userNameLabel,
            String isRequired,
            String atMost,
            String alphaNumeric,
            String passwordLabel,
            String passwordTooLong,
            String passwordEncodingTooLong,
            String passwordNotConfirmed,
            String dateLabel,
            String pinLabel,
            String pinNotConfirmed,
            String mfaResetConfirm,
            String mfaResetFailed,
            String passwordLengthError,
            String symbols,
            String passwordStrengthError,
            String passwordGroups,
            String pinLengthError,
            String digits,
            String pinGroups) {
    }
}
