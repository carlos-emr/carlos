/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providerchangepassword.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

/**
 * Immutable view model for {@code provider/providerchangepassword.jsp}.
 *
 * @param errorMessage      error message returned from a failed update redirect, or empty
 * @param pinEnabled        whether the signed-in account has local or remote lock PIN enabled
 * @param passwordMinLength minimum password length shown in form hints
 * @param pinMinLength      minimum PIN length shown in form hints
 * @param settings          client-side policy validation configuration and localized messages
 * @since 2027-01-01
 */
public record ProviderChangePasswordViewModel(
        String errorMessage,
        boolean pinEnabled,
        int passwordMinLength,
        int pinMinLength,
        Settings settings) {

    /**
     * Client-side password and PIN policy settings serialized into {@code data-settings}.
     *
     * @param pinEnabled                 whether PIN inputs are rendered and validated
     * @param ignorePasswordRequirements whether password complexity checks are skipped
     * @param passwordMinLength          configured minimum password length
     * @param passwordMinGroups          configured minimum character groups required
     * @param lowerChars                 characters counted as lower-case group
     * @param upperChars                 characters counted as upper-case group
     * @param digitChars                 characters counted as digit group
     * @param specialChars               characters counted as special-character group
     * @param pinMinLength               configured minimum PIN length
     * @param messages                   localized alert messages
     */
    public record Settings(
            boolean pinEnabled,
            boolean ignorePasswordRequirements,
            int passwordMinLength,
            int passwordMinGroups,
            String lowerChars,
            String upperChars,
            String digitChars,
            String specialChars,
            int pinMinLength,
            Messages messages) {
    }

    /**
     * Localized client-side validation messages.
     *
     * @param passwordAndPinBlank   alert when both password and PIN are blank
     * @param currentPasswordError  alert when current password is missing
     * @param passwordConfirmError  alert when password confirmation does not match
     * @param currentPinError       alert when current PIN is missing
     * @param pinLengthError        prefix alert when PIN is shorter than minimum length
     * @param digits                localized word for digits
     * @param pinConfirmError       alert when PIN confirmation does not match
     * @param passwordLengthError   prefix alert when password is shorter than minimum length
     * @param symbols               localized word for symbols
     * @param passwordStrengthError prefix alert when password lacks required character groups
     * @param passwordGroups        localized suffix for character groups message
     */
    public record Messages(
            String passwordAndPinBlank,
            String currentPasswordError,
            String passwordConfirmError,
            String currentPinError,
            String pinLengthError,
            String digits,
            String pinConfirmError,
            String passwordLengthError,
            String symbols,
            String passwordStrengthError,
            String passwordGroups) {
    }
}
