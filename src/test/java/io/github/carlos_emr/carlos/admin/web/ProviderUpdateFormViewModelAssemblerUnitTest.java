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

import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.BillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderBillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.BillCenter;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderBillCenter;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProviderUpdateFormViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("admin")
@DisplayName("ProviderUpdateFormViewModelAssembler")
class ProviderUpdateFormViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private final ProviderDataDao providerDataDao = mock(ProviderDataDao.class);
    private final ProviderSiteDao providerSiteDao = mock(ProviderSiteDao.class);
    private final SiteDao siteDao = mock(SiteDao.class);
    private final LookupListManager lookupListManager = mock(LookupListManager.class);
    private final UserPropertyDAO userPropertyDao = mock(UserPropertyDAO.class);
    private final ClinicNbrDao clinicNbrDao = mock(ClinicNbrDao.class);
    private final BillCenterDao billCenterDao = mock(BillCenterDao.class);
    private final ProviderBillCenterDao providerBillCenterDao = mock(ProviderBillCenterDao.class);
    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final ProviderUpdateFormViewModelAssembler assembler = new ProviderUpdateFormViewModelAssembler(
            providerDataDao, providerSiteDao, siteDao, lookupListManager, userPropertyDao,
            clinicNbrDao, billCenterDao, providerBillCenterDao, securityInfoManager);

    private MockedStatic<IsPropertiesOn> propertiesOn;
    private LoggedInInfo user;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        propertiesOn = mockStatic(IsPropertiesOn.class);
        propertiesOn.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
        user = new LoggedInInfo();
        Provider actorProvider = new Provider();
        actorProvider.setProviderNo("999998");
        user.setLoggedInProvider(actorProvider);
        request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.5");
        request.addPreferredLocale(Locale.ENGLISH);
    }

    @AfterEach
    void tearDown() {
        propertiesOn.close();
    }

    @Test
    void shouldReturnNotFoundWithoutAudit_whenProviderIsMissing() {
        ProviderUpdateFormViewModel model = assembler.assemble("990999", user, request);

        assertThat(model.found()).isFalse();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldKeepUnlistedTypeAndAuditRead_whenProviderExists() {
        ProviderData stored = new ProviderData();
        stored.set("990001");
        stored.setLastName("FAKE-Last");
        stored.setFirstName("FAKE-First");
        stored.setProviderType("custom_role");
        stored.setStatus("1");
        when(providerDataDao.findByProviderNo("990001")).thenReturn(stored);
        BillCenter center = new BillCenter();
        center.setBillCenterCode("FC");
        center.setBillCenterDesc("FAKE Centre");
        when(billCenterDao.findAll()).thenReturn(List.of(center));
        ProviderBillCenter assigned = new ProviderBillCenter();
        assigned.setBillCenterCode("FC");
        when(providerBillCenterDao.find("990001")).thenReturn(assigned);

        ProviderUpdateFormViewModel model = assembler.assemble("990001", user, request);

        assertThat(model.found()).isTrue();
        assertThat(model.providerNo()).isEqualTo("990001");
        assertThat(model.providerTypeOptions())
                .anySatisfy(opt -> assertThat(opt)
                        .isEqualTo(new ProviderUpdateFormViewModel.SelectOption("custom_role", "custom_role", true)));
        assertThat(model.billCenters()).singleElement()
                .isEqualTo(new ProviderUpdateFormViewModel.SelectOption("FC", "FAKE Centre", true));
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, "adminUpdateUser", "990001", "192.0.2.5"));
    }
}
