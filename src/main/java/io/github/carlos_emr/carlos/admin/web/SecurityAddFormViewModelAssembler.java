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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.ProviderLoginCreationService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PasswordPolicy;

/**
 * Assembles {@link SecurityAddFormViewModel} for {@code admin/securityaddarecord.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class SecurityAddFormViewModelAssembler {

    private static final Pattern CALENDAR_SCRIPT = Pattern.compile("calendar-[a-z]{2}\\.js");
    private static final String DEFAULT_CALENDAR_SCRIPT = "calendar-en.js";
    private static final int DEFAULT_PIN_MIN_LENGTH = 4;

    private final ProviderDao providerDao;
    private final ProviderSiteDao providerSiteDao;
    private final SecurityDao securityDao;
    private final UserAdminTargetValidator targetValidator;
    private final ProviderLoginCreationService loginCreationService;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates the assembler with injected collaborators.
     *
     * @param providerDao          ProviderDao active provider lookup
     * @param providerSiteDao      ProviderSiteDao site-scoped provider lookup
     * @param securityDao          SecurityDao existing login lookup
     * @param targetValidator      UserAdminTargetValidator target provider scope validator
     * @param loginCreationService ProviderLoginCreationService assignable role lookup
     * @param securityInfoManager  SecurityInfoManager site-access-privacy check
     */
    public SecurityAddFormViewModelAssembler(ProviderDao providerDao,
                                             ProviderSiteDao providerSiteDao,
                                             SecurityDao securityDao,
                                             UserAdminTargetValidator targetValidator,
                                             ProviderLoginCreationService loginCreationService,
                                             SecurityInfoManager securityInfoManager) {
        this.providerDao = providerDao;
        this.providerSiteDao = providerSiteDao;
        this.securityDao = securityDao;
        this.targetValidator = targetValidator;
        this.loginCreationService = loginCreationService;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the form view model for the acting administrator.
     *
     * @param user    LoggedInInfo acting administrator
     * @param request HttpServletRequest current request for locale resolution
     * @return SecurityAddFormViewModel populated page model
     */
    public SecurityAddFormViewModel assemble(LoggedInInfo user, HttpServletRequest request) {
        CarlosProperties properties = CarlosProperties.getInstance();
        PasswordPolicy.Requirements requirements = PasswordPolicy.requirements(properties);
        int pinMinLength = parseMinLength(properties.getProperty("password_pin_min_length"), DEFAULT_PIN_MIN_LENGTH);
        boolean legacyPinEnabled = MfaManager.isOscarLegacyPinEnabled();
        boolean newUserPinControl = properties.getBooleanProperty("NEW_USER_PIN_CONTROL", "yes");
        boolean caisiEnabled = properties.getBooleanProperty("caisi", "on");
        boolean mandatoryPasswordReset = properties.getBooleanProperty("mandatory_password_reset", "false");
        boolean mfaEnabled = MfaManager.isOscarMfaEnabled();
        boolean siteAccessPrivacy = user != null
                && securityInfoManager.hasPrivilege(user, "_site_access_privacy", SecurityInfoManager.READ, null);

        List<SecurityAddFormViewModel.ProviderOption> providers = loadEligibleProviders(user, siteAccessPrivacy);
        List<String> assignableRoles = loginCreationService.assignableRoleNames(user);

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
        String calendarLang = resolveCalendarLang(bundle);

        SecurityAddFormViewModel.Messages messages = new SecurityAddFormViewModel.Messages(
                bundle.getString("admin.securityrecord.msgProviderAlreadyHasSecurityRec"),
                bundle.getString("admin.securityrecord.formUserName"),
                bundle.getString("admin.securityrecord.msgIsRequired"),
                bundle.getString("admin.securityrecord.formPassword"),
                bundle.getString("admin.securityrecord.msgPasswordNotConfirmed"),
                bundle.getString("admin.securityrecord.formProviderNo"),
                bundle.getString("admin.securityrecord.formRole"),
                bundle.getString("admin.securityrecord.formDate"),
                bundle.getString("admin.securityrecord.formPIN"),
                bundle.getString("admin.securityrecord.msgPinNotConfirmed"),
                bundle.getString("password.policy.violation.msgPasswordLengthError"),
                bundle.getString("password.policy.violation.msgSymbols"),
                bundle.getString("password.policy.violation.msgPasswordStrengthError"),
                bundle.getString("password.policy.violation.msgPasswordGroups"),
                bundle.getString("password.policy.violation.msgPinLengthError"),
                bundle.getString("password.policy.violation.msgDigits"),
                bundle.getString("password.policy.violation.msgPinGroups"));

        SecurityAddFormViewModel.Settings settings = new SecurityAddFormViewModel.Settings(
                requirements.ignored(),
                requirements.minLength(),
                requirements.minGroups(),
                requirements.lowerChars(),
                requirements.upperChars(),
                requirements.digitChars(),
                requirements.specialChars(),
                pinMinLength,
                legacyPinEnabled,
                mfaEnabled,
                messages);

        return new SecurityAddFormViewModel(
                providers,
                assignableRoles,
                requirements.minLength(),
                pinMinLength,
                legacyPinEnabled,
                newUserPinControl,
                caisiEnabled,
                mandatoryPasswordReset,
                mfaEnabled,
                calendarLang,
                settings);
    }

    private List<SecurityAddFormViewModel.ProviderOption> loadEligibleProviders(LoggedInInfo user,
                                                                                boolean siteAccessPrivacy) {
        // Load all existing logins once instead of querying per provider (avoids N+1).
        Set<String> providerNosWithLogin = new HashSet<>();
        for (Security existingLogin : securityDao.findAllOrderBy("userName")) {
            if (existingLogin.getProviderNo() != null) {
                providerNosWithLogin.add(existingLogin.getProviderNo());
            }
        }
        // Multisite check prevents empty dropdown on standalone installs where providersite is unpopulated.
        List<Provider> candidates = siteAccessPrivacy && IsPropertiesOn.isMultisitesEnable()
                ? providerSiteDao.findActiveProvidersBySharedSites(user.getLoggedInProviderNo())
                : providerDao.getActiveProviders();
        List<SecurityAddFormViewModel.ProviderOption> options = new ArrayList<>();
        for (Provider provider : candidates) {
            if (!providerNosWithLogin.contains(provider.getProviderNo())
                    && targetValidator.mayAdministerProvider(user, provider.getProviderNo())) {
                options.add(new SecurityAddFormViewModel.ProviderOption(
                        provider.getProviderNo(), provider.getFormattedName()));
            }
        }
        return options;
    }

    static String resolveCalendarLang(ResourceBundle bundle) {
        String candidate = bundle.containsKey("global.javascript.calendar")
                ? bundle.getString("global.javascript.calendar") : DEFAULT_CALENDAR_SCRIPT;
        return candidate != null && CALENDAR_SCRIPT.matcher(candidate.trim()).matches()
                ? candidate.trim() : DEFAULT_CALENDAR_SCRIPT;
    }

    static int parseMinLength(String value, int defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed > 0 ? parsed : defaultValue;
        } catch (NumberFormatException _) {
            return defaultValue;
        }
    }
}
