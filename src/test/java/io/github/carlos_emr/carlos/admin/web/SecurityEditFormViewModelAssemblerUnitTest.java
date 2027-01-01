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

import java.sql.Date;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SecurityEditFormViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("admin")
@DisplayName("SecurityEditFormViewModelAssembler")
class SecurityEditFormViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final SecurityEditFormViewModelAssembler assembler = new SecurityEditFormViewModelAssembler(securityDao);

    @Test
    void shouldReturnNotFoundView_whenLoginDoesNotExist() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        request.addPreferredLocale(Locale.ENGLISH);

        SecurityEditFormViewModel model = assembler.assemble(99, request);

        assertThat(model.found()).isFalse();
        assertThat(model.securityNo()).isEqualTo(99);
        assertThat(model.settings().mfaResetUrl()).isEqualTo("/carlos/securityRecord/mfaReset");
    }

    @Test
    void shouldProjectLoginFieldsAndVersion_whenLoginExists() {
        Security login = new Security();
        login.setSecurityNo(41);
        login.setUserName("fakelogin");
        login.setProviderNo("700123");
        login.setBExpireset(1);
        login.setDateExpiredate(Date.valueOf("2100-01-01"));
        login.setBLocallockset(1);
        login.setBRemotelockset(0);
        login.setForcePasswordReset(true);
        login.setUsingMfa(false);
        login.setMfaSecret("FAKE-MFA-SECRET");
        when(securityDao.find(Integer.valueOf(41))).thenReturn(login);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        request.addHeader("Accept-Language", "fr");
        request.addPreferredLocale(Locale.FRENCH);

        SecurityEditFormViewModel model = assembler.assemble(41, request);

        assertThat(model.found()).isTrue();
        assertThat(model.userName()).isEqualTo("fakelogin");
        assertThat(model.providerNo()).isEqualTo("700123");
        assertThat(model.expireSet()).isTrue();
        assertThat(model.dateExpireDate()).isEqualTo("2100-01-01");
        assertThat(model.localLockSet()).isTrue();
        assertThat(model.remoteLockSet()).isFalse();
        assertThat(model.forcePasswordReset()).isTrue();
        assertThat(model.securityVersion()).isEqualTo(SecurityEditVersion.of(login));
        assertThat(model.maxPasswordLength()).isEqualTo(SecurityUpdatePasswordValidator.MAX_PASSWORD_LENGTH);
        assertThat(model.calendarLang()).isEqualTo("calendar-fr.js");
    }
}
