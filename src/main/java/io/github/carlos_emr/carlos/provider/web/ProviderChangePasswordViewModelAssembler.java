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

import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.provider.web.ProviderChangePasswordViewModel.Messages;
import io.github.carlos_emr.carlos.provider.web.ProviderChangePasswordViewModel.Settings;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link ProviderChangePasswordViewModel} for {@code provider/providerchangepassword.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class ProviderChangePasswordViewModelAssembler {

    private static final int DEFAULT_PASSWORD_MIN_LENGTH = 8;
    private static final int DEFAULT_PASSWORD_MIN_GROUPS = 3;
    private static final int DEFAULT_PIN_MIN_LENGTH = 4;

    private final SecurityDao securityDao;

    /**
     * Creates the assembler.
     *
     * @param securityDao SecurityDao used to verify the signed-in account and lock PIN flags
     */
    public ProviderChangePasswordViewModelAssembler(SecurityDao securityDao) {
        this.securityDao = securityDao;
    }

    /**
     * Builds the view model for the password and PIN change form.
     *
     * @param user         LoggedInInfo signed-in provider
     * @param errorMessage optional {@code errormsg} query parameter
     * @param locale       Locale for localized validation messages
     * @return ProviderChangePasswordViewModel immutable view model
     * @throws ResponseStatusException with 403 when the security record does not match the signed-in provider
     */
    public ProviderChangePasswordViewModel assemble(LoggedInInfo user, String errorMessage, Locale locale) {
        String providerNo = user == null ? null : user.getLoggedInProviderNo();
        Security signedIn = user == null ? null : user.getLoggedInSecurity();
        Security record = signedIn == null || signedIn.getId() == null ? null : securityDao.find(signedIn.getId());
        if (record == null || providerNo == null || !providerNo.equals(record.getProviderNo())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        Integer localLock = record.getBLocallockset();
        Integer remoteLock = record.getBRemotelockset();
        boolean pinEnabled = localLock != null && remoteLock != null
                && (localLock.intValue() == 1 || remoteLock.intValue() == 1);

        CarlosProperties properties = CarlosProperties.getInstance();
        int passwordMinLength = parseInt(properties.getProperty("password_min_length"), DEFAULT_PASSWORD_MIN_LENGTH);
        int passwordMinGroups = parseInt(properties.getProperty("password_min_groups"), DEFAULT_PASSWORD_MIN_GROUPS);
        int pinMinLength = parseInt(properties.getProperty("password_pin_min_length"), DEFAULT_PIN_MIN_LENGTH);
        boolean ignoreRequirements = Boolean.parseBoolean(properties.getProperty("IGNORE_PASSWORD_REQUIREMENTS"));

        Locale effectiveLocale = locale != null ? locale : Locale.getDefault();
        Messages messages = new Messages(
                LocaleUtils.getMessage(effectiveLocale, "provider.providerchangepassword.msgPasswordAndPINBlank"),
                LocaleUtils.getMessage(effectiveLocale, "provider.providerchangepassword.msgCurrPasswordError"),
                LocaleUtils.getMessage(effectiveLocale, "provider.providerchangepassword.msgPasswordConfirmError"),
                LocaleUtils.getMessage(effectiveLocale, "provider.providerchangepassword.msgCurrPinError"),
                LocaleUtils.getMessage(effectiveLocale, "password.policy.violation.msgPinLengthError"),
                LocaleUtils.getMessage(effectiveLocale, "password.policy.violation.msgDigits"),
                LocaleUtils.getMessage(effectiveLocale, "provider.providerchangepassword.msgPinConfirmError"),
                LocaleUtils.getMessage(effectiveLocale, "password.policy.violation.msgPasswordLengthError"),
                LocaleUtils.getMessage(effectiveLocale, "password.policy.violation.msgSymbols"),
                LocaleUtils.getMessage(effectiveLocale, "password.policy.violation.msgPasswordStrengthError"),
                LocaleUtils.getMessage(effectiveLocale, "password.policy.violation.msgPasswordGroups"));

        Settings settings = new Settings(
                pinEnabled,
                ignoreRequirements,
                passwordMinLength,
                passwordMinGroups,
                nonNull(properties.getProperty("password_group_lower_chars")),
                nonNull(properties.getProperty("password_group_upper_chars")),
                nonNull(properties.getProperty("password_group_digits")),
                nonNull(properties.getProperty("password_group_special")),
                pinMinLength,
                messages);

        return new ProviderChangePasswordViewModel(
                nonNull(errorMessage),
                pinEnabled,
                passwordMinLength,
                pinMinLength,
                settings);
    }

    private static int parseInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
