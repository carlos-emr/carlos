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
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.ProviderLoginCreationService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SecurityAddFormViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("admin")
@DisplayName("SecurityAddFormViewModelAssembler")
class SecurityAddFormViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final ProviderSiteDao providerSiteDao = mock(ProviderSiteDao.class);
    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final UserAdminTargetValidator targetValidator = mock(UserAdminTargetValidator.class);
    private final ProviderLoginCreationService loginCreation = mock(ProviderLoginCreationService.class);
    private final SecurityInfoManager securityInfo = mock(SecurityInfoManager.class);
    private final SecurityAddFormViewModelAssembler assembler = new SecurityAddFormViewModelAssembler(
            providerDao, providerSiteDao, securityDao, targetValidator, loginCreation, securityInfo);

    private MockedStatic<IsPropertiesOn> propertiesOn;
    private LoggedInInfo user;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        propertiesOn = mockStatic(IsPropertiesOn.class);
        user = new LoggedInInfo();
        Provider actorProvider = new Provider();
        actorProvider.setProviderNo("999998");
        user.setLoggedInProvider(actorProvider);
        request = new MockHttpServletRequest();
        request.addPreferredLocale(Locale.ENGLISH);
        when(loginCreation.assignableRoleNames(user)).thenReturn(List.of("doctor"));
    }

    @AfterEach
    void tearDown() {
        propertiesOn.close();
    }

    private static Provider provider(String no, String last, String first) {
        Provider p = new Provider();
        p.setProviderNo(no);
        p.setLastName(last);
        p.setFirstName(first);
        return p;
    }

    @Test
    void shouldUseSharedSiteProviders_whenSitePrivacyAndMultisitesEnabled() {
        propertiesOn.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
        when(securityInfo.hasPrivilege(user, "_site_access_privacy", SecurityInfoManager.READ, null)).thenReturn(true);
        Security existing = new Security();
        existing.setProviderNo("100");
        when(securityDao.findAllOrderBy("userName")).thenReturn(List.of(existing));
        when(providerSiteDao.findActiveProvidersBySharedSites("999998")).thenReturn(List.of(
                provider("100", "FAKE", "Existing"),
                provider("200", "FAKE", "Allowed"),
                provider("300", "FAKE", "Denied")));
        when(targetValidator.mayAdministerProvider(user, "200")).thenReturn(true);
        when(targetValidator.mayAdministerProvider(user, "300")).thenReturn(false);

        SecurityAddFormViewModel model = assembler.assemble(user, request);

        assertThat(model.providers()).extracting(SecurityAddFormViewModel.ProviderOption::providerNo)
                .containsExactly("200");
        assertThat(model.assignableRoles()).containsExactly("doctor");
        assertThat(model.calendarLang()).isEqualTo("calendar-en.js");
        verify(providerDao, never()).getActiveProviders();
    }

    @Test
    void shouldUseAllActiveProviders_whenStandaloneInstallHasSitePrivacy() {
        propertiesOn.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
        when(securityInfo.hasPrivilege(user, "_site_access_privacy", SecurityInfoManager.READ, null)).thenReturn(true);
        when(securityDao.findAllOrderBy("userName")).thenReturn(List.of());
        when(providerDao.getActiveProviders()).thenReturn(List.of(provider("200", "FAKE", "One")));
        when(targetValidator.mayAdministerProvider(user, "200")).thenReturn(true);

        SecurityAddFormViewModel model = assembler.assemble(user, request);

        assertThat(model.providers()).extracting(SecurityAddFormViewModel.ProviderOption::providerNo)
                .containsExactly("200");
        verify(providerSiteDao, never()).findActiveProvidersBySharedSites("999998");
    }
}
