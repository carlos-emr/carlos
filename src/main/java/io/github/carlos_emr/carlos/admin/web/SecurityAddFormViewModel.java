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

import java.util.List;

/**
 * View model for {@code WEB-INF/jsp/admin/securityaddarecord.jsp}.
 *
 * @param providers              List&lt;ProviderOption&gt; eligible active providers without a login
 * @param assignableRoles        List&lt;String&gt; roles the acting administrator may assign
 * @param passwordMinLength      int configured minimum password length
 * @param pinMinLength           int configured minimum PIN length
 * @param legacyPinEnabled       boolean whether legacy PIN controls are shown
 * @param newUserPinControl      boolean whether remote/local PIN checkboxes are shown
 * @param caisiEnabled           boolean whether CAISI PIN checkbox defaults apply
 * @param mandatoryPasswordReset boolean whether forced password reset is mandatory clinic-wide
 * @param mfaEnabled             boolean whether MFA controls are shown
 * @param calendarLang           String validated calendar locale script filename
 * @param settings               Settings client-side validation settings and localized messages
 * @since 2027-01-01
 */
public record SecurityAddFormViewModel(
        List<ProviderOption> providers,
        List<String> assignableRoles,
        int passwordMinLength,
        int pinMinLength,
        boolean legacyPinEnabled,
        boolean newUserPinControl,
        boolean caisiEnabled,
        boolean mandatoryPasswordReset,
        boolean mfaEnabled,
        String calendarLang,
        Settings settings) {

    /** Defensively copies lists. */
    public SecurityAddFormViewModel {
        providers = providers == null ? List.of() : List.copyOf(providers);
        assignableRoles = assignableRoles == null ? List.of() : List.copyOf(assignableRoles);
    }

    /**
     * One selectable provider option without an existing login.
     *
     * @param providerNo    String provider identifier
     * @param formattedName String provider display name
     */
    public record ProviderOption(String providerNo, String formattedName) {
    }

    /**
     * Client-side password/PIN validation configuration serialized via {@code carlos:forJsonAttribute}.
     *
     * @param ignorePasswordRequirements boolean whether password complexity checks are skipped
     * @param passwordMinLength          int minimum password length
     * @param passwordMinGroups          int minimum character groups required
     * @param lowerChars                 String lowercase character group
     * @param upperChars                 String uppercase character group
     * @param digitChars                 String digit character group
     * @param specialChars               String special character group
     * @param pinMinLength               int minimum PIN length
     * @param legacyPinEnabled           boolean whether legacy PIN fields exist on the form
     * @param mfaEnabled                 boolean whether MFA controls exist on the form
     * @param messages                   Messages localized dialog text values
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
            boolean legacyPinEnabled,
            boolean mfaEnabled,
            Messages messages) {
    }

    /**
     * Localized messages used by {@code js/admin/securityAddRecord.js}.
     *
     * @param providerHasSecurityRecord String message when selected provider already has a login
     * @param userNameLabel               String username label
     * @param isRequired                  String required suffix
     * @param passwordLabel               String password label
     * @param passwordNotConfirmed        String password mismatch message
     * @param providerNoLabel             String provider number label
     * @param roleLabel                   String role label
     * @param dateLabel                   String expiry date label
     * @param pinLabel                    String PIN label
     * @param pinNotConfirmed             String PIN mismatch message
     * @param passwordLengthError         String password length error prefix
     * @param symbols                     String symbols unit
     * @param passwordStrengthError       String password strength error prefix
     * @param passwordGroups              String password groups unit
     * @param pinLengthError              String PIN length error prefix
     * @param digits                      String digits unit
     * @param pinGroups                   String digits-only PIN error message
     */
    public record Messages(
            String providerHasSecurityRecord,
            String userNameLabel,
            String isRequired,
            String passwordLabel,
            String passwordNotConfirmed,
            String providerNoLabel,
            String roleLabel,
            String dateLabel,
            String pinLabel,
            String pinNotConfirmed,
            String passwordLengthError,
            String symbols,
            String passwordStrengthError,
            String passwordGroups,
            String pinLengthError,
            String digits,
            String pinGroups) {
    }
}
