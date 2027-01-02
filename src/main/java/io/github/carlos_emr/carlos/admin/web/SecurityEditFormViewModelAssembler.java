/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.admin.web;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.PasswordPolicy;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;

/**
 * Assembles {@link SecurityEditFormViewModel} for {@code admin/securityupdatesecurity.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class SecurityEditFormViewModelAssembler {

    private static final int DEFAULT_PIN_MIN_LENGTH = 4;

    private final SecurityDao securityDao;

    /**
     * Creates the assembler with the login DAO.
     *
     * @param securityDao SecurityDao login record lookup
     */
    public SecurityEditFormViewModelAssembler(SecurityDao securityDao) {
        this.securityDao = securityDao;
    }

    /**
     * Builds the edit form view model for {@code securityNo}.
     *
     * @param securityNo Integer validated login identifier
     * @param request    HttpServletRequest current request for context path and locale
     * @return SecurityEditFormViewModel populated page model
     */
    public SecurityEditFormViewModel assemble(Integer securityNo, HttpServletRequest request) {
        CarlosProperties properties = CarlosProperties.getInstance();
        PasswordPolicy.Requirements requirements = PasswordPolicy.requirements(properties);
        int pinMinLength = SecurityAddFormViewModelAssembler.parseMinLength(
                properties.getProperty("password_pin_min_length"), DEFAULT_PIN_MIN_LENGTH);
        boolean legacyPinEnabled = MfaManager.isOscarLegacyPinEnabled();
        boolean mandatoryPasswordReset = properties.getBooleanProperty("mandatory_password_reset", "false");
        boolean mfaEnabled = MfaManager.isOscarMfaEnabled();

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
        String calendarLang = SecurityAddFormViewModelAssembler.resolveCalendarLang(bundle);

        String passwordTooLong = MessageFormat.format(
                bundle.getString("admin.securityupdate.msgPasswordTooLong"),
                SecurityUpdatePasswordValidator.MAX_PASSWORD_LENGTH);

        SecurityEditFormViewModel.Messages messages = new SecurityEditFormViewModel.Messages(
                bundle.getString("admin.securityrecord.formUserName"),
                bundle.getString("admin.securityrecord.msgIsRequired"),
                bundle.getString("admin.securityrecord.msgAtMost"),
                bundle.getString("admin.securityrecord.msgAlphaNumeric"),
                bundle.getString("admin.securityrecord.formPassword"),
                passwordTooLong,
                bundle.getString("admin.securityupdate.msgPasswordEncodingTooLong"),
                bundle.getString("admin.securityrecord.msgPasswordNotConfirmed"),
                bundle.getString("admin.securityrecord.formDate"),
                bundle.getString("admin.securityrecord.formPIN"),
                bundle.getString("admin.securityrecord.msgPinNotConfirmed"),
                bundle.getString("admin.securityAddRecord.mfa.reset.confirm"),
                bundle.getString("admin.securityAddRecord.mfa.reset.failed"),
                bundle.getString("password.policy.violation.msgPasswordLengthError"),
                bundle.getString("password.policy.violation.msgSymbols"),
                bundle.getString("password.policy.violation.msgPasswordStrengthError"),
                bundle.getString("password.policy.violation.msgPasswordGroups"),
                bundle.getString("password.policy.violation.msgPinLengthError"),
                bundle.getString("password.policy.violation.msgDigits"),
                bundle.getString("password.policy.violation.msgPinGroups"));

        SecurityEditFormViewModel.Settings settings = new SecurityEditFormViewModel.Settings(
                requirements.ignored(),
                requirements.minLength(),
                requirements.minGroups(),
                requirements.lowerChars(),
                requirements.upperChars(),
                requirements.digitChars(),
                requirements.specialChars(),
                pinMinLength,
                SecurityUpdatePasswordValidator.MAX_PASSWORD_LENGTH,
                SecurityUpdatePasswordValidator.MAX_PASSWORD_BYTES,
                legacyPinEnabled,
                mfaEnabled,
                request.getContextPath() + "/securityRecord/mfaReset",
                messages);

        Security security = securityDao.find(securityNo);
        if (security == null) {
            return new SecurityEditFormViewModel(
                    false,
                    securityNo,
                    "",
                    "",
                    false,
                    "",
                    false,
                    false,
                    null,
                    false,
                    false,
                    false,
                    false,
                    false,
                    "",
                    requirements.minLength(),
                    pinMinLength,
                    SecurityUpdatePasswordValidator.MAX_PASSWORD_LENGTH,
                    legacyPinEnabled,
                    mandatoryPasswordReset,
                    mfaEnabled,
                    calendarLang,
                    settings);
        }

        boolean usingMfa = security.isUsingMfa();
        boolean mfaRegistrationNeeded = security.isMfaRegistrationNeeded();
        return new SecurityEditFormViewModel(
                true,
                security.getSecurityNo(),
                security.getUserName() == null ? "" : security.getUserName(),
                security.getProviderNo() == null ? "" : security.getProviderNo(),
                security.getBExpireset() != 0,
                security.getDateExpiredate() == null ? "" : security.getDateExpiredate().toString(),
                security.getBRemotelockset() != 0,
                security.getBLocallockset() != 0,
                security.isForcePasswordReset(),
                usingMfa,
                mfaRegistrationNeeded,
                mfaEnabled && usingMfa,
                mfaEnabled && usingMfa && !mfaRegistrationNeeded,
                mfaEnabled && usingMfa && mfaRegistrationNeeded,
                SecurityEditVersion.of(security),
                requirements.minLength(),
                pinMinLength,
                SecurityUpdatePasswordValidator.MAX_PASSWORD_LENGTH,
                legacyPinEnabled,
                mandatoryPasswordReset,
                mfaEnabled,
                calendarLang,
                settings);
    }
}
