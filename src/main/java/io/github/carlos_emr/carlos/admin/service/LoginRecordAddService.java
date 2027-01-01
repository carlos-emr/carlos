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
package io.github.carlos_emr.carlos.admin.service;

import java.util.Date;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.admin.web.LoginRecordCreateForm;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.PinCredentials;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PasswordPolicy;

/**
 * Validates the Add a Login Record form and delegates creation of the login and initial role to
 * {@link ProviderLoginCreationService}.
 *
 * @since 2027-01-01
 */
@Service
public class LoginRecordAddService {

    /**
     * Outcome of attempting to add a new login record.
     *
     * @param messageKey   String resource bundle key describing the outcome
     * @param assignedRole String role assigned when creation succeeded, or {@code null} otherwise
     */
    public record AddResult(String messageKey, String assignedRole) {
    }

    private static final String USER_NAME_PATTERN = "[a-zA-Z0-9]{1,30}";

    private final SecurityDao securityDao;
    private final SecurityManager securityManager;
    private final ProviderLoginCreationService loginCreationService;

    /**
     * Creates the service with injected collaborators.
     *
     * @param securityDao          SecurityDao login record DAO
     * @param securityManager      SecurityManager password encoding service
     * @param loginCreationService ProviderLoginCreationService transactional login and role creator
     */
    public LoginRecordAddService(SecurityDao securityDao,
                                 SecurityManager securityManager,
                                 ProviderLoginCreationService loginCreationService) {
        this.securityDao = securityDao;
        this.securityManager = securityManager;
        this.loginCreationService = loginCreationService;
    }

    /**
     * Validates {@code form} and creates the login with its selected role in one transaction.
     *
     * @param loggedInInfo LoggedInInfo acting administrator
     * @param form         LoginRecordCreateForm submitted creation form
     * @return AddResult bundle message key and optional assigned role
     */
    public AddResult addLogin(LoggedInInfo loggedInInfo, LoginRecordCreateForm form) {
        String userName = form.user_name() == null ? "" : form.user_name().trim();
        if (!userName.matches(USER_NAME_PATTERN)) {
            return new AddResult("admin.securityaddsecurity.msgUserNameInvalid", null);
        }

        String passwordError = validatePassword(form.password(), form.conPassword());
        if (passwordError != null) {
            return new AddResult(passwordError, null);
        }

        String pin = form.pin();
        if (pin != null && !pin.isEmpty() && !PinCredentials.validForLogin(pin)) {
            return new AddResult("admin.securityrecord.msgPinInvalid", null);
        }

        String providerNo = form.provider_no();
        if (!securityDao.findByProviderNo(providerNo).isEmpty()) {
            return new AddResult("admin.securityaddsecurity.msgLoginAlreadyExistsForProvider", null);
        }
        if (!securityDao.findByUserName(userName).isEmpty()) {
            return new AddResult("admin.securityaddsecurity.msgAdditionFailureDuplicate", null);
        }
        if (!loginCreationService.isEligibleProvider(loggedInInfo, providerNo)) {
            return new AddResult("admin.securityaddsecurity.msgAdditionFailure", null);
        }

        String roleName = form.role_name();
        if (roleName == null || !loginCreationService.assignableRoleNames(loggedInInfo).contains(roleName)) {
            return new AddResult("admin.securityaddsecurity.msgRoleInvalid", null);
        }

        Security login = newLogin(form, providerNo, userName, form.password());
        try {
            loginCreationService.createLoginWithRole(loggedInInfo, login, roleName);
        } catch (ProviderLoginCreationService.UnknownRoleException _) {
            return new AddResult("admin.securityaddsecurity.msgRoleInvalid", null);
        }
        return new AddResult("admin.securityaddsecurity.msgAdditionSuccess", roleName);
    }

    private static String validatePassword(String password, String confirmation) {
        if (password == null || password.isEmpty()) {
            return "admin.securityaddsecurity.msgPasswordInvalid";
        }
        if (!password.equals(confirmation)) {
            return "admin.securityrecord.msgPasswordNotConfirmed";
        }
        return PasswordPolicy.validate(password, CarlosProperties.getInstance()).isValid()
                ? null : "admin.securityaddsecurity.msgPasswordInvalid";
    }

    private Security newLogin(LoginRecordCreateForm form, String providerNo, String userName, String password) {
        Security login = new Security();
        login.setUserName(userName);
        login.setPassword(securityManager.encodePassword(password));
        login.setProviderNo(providerNo);
        login.setPin(PinCredentials.encodeNew(securityManager, form.pin()));
        login.setBExpireset(form.b_ExpireSet() == null ? 0 : form.b_ExpireSet());
        login.setDateExpiredate(MyDateFormat.getSysDate(form.date_ExpireDate()));
        login.setBLocallockset(form.b_LocalLockSet() == null ? 0 : form.b_LocalLockSet());
        login.setBRemotelockset(form.b_RemoteLockSet() == null ? 0 : form.b_RemoteLockSet());
        login.setForcePasswordReset("1".equals(form.forcePasswordReset()));
        login.setPasswordUpdateDate(new Date());
        login.setPinUpdateDate(new Date());
        if ("1".equals(form.enableMfa())) {
            login.setUsingMfa(Boolean.TRUE);
            login.setBLocallockset(0);
            login.setBRemotelockset(0);
        } else {
            login.setUsingMfa(Boolean.FALSE);
        }
        return login;
    }
}
