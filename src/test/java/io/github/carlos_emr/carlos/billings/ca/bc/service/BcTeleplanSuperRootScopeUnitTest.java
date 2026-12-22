/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SuperRootRole;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * The BC Teleplan scope of a multisite installation's super-root administrator: the seed data
 * grants the {@code admin} role {@code _site_access_privacy}, which must not leave the clinic with
 * nobody who may generate clinic-wide batches or open those made before the upgrade.
 *
 * @since 2026-12-07
 */
@Tag("unit")
@Tag("billing")
@Tag("security")
@DisplayName("BC Teleplan scope of the super-root administrator")
@Isolated("Temporarily sets multioffice.admin.role.name")
class BcTeleplanSuperRootScopeUnitTest {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final ProviderDataDao providerDataDao = mock(ProviderDataDao.class);
    private final SiteDao siteDao = mock(SiteDao.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private String originalName;
    private MockedStatic<IsPropertiesOn> properties;

    @BeforeEach
    void setUp() {
        originalName = CarlosProperties.getInstance().getProperty(SuperRootRole.PROPERTY);
        CarlosProperties.getInstance().setProperty(SuperRootRole.PROPERTY, "admin");
        properties = mockStatic(IsPropertiesOn.class);
        properties.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
        when(login.getLoggedInProviderNo()).thenReturn("100001");
        // The seeded admin role: _admin and _admin.billing, and _site_access_privacy.
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_admin.billing", "w", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_site_access_privacy", "r", null)).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        properties.close();
        if (originalName == null) {
            CarlosProperties.getInstance().remove(SuperRootRole.PROPERTY);
        } else {
            CarlosProperties.getInstance().setProperty(SuperRootRole.PROPERTY, originalName);
        }
    }

    private static Secuserrole role(String name) {
        Secuserrole role = new Secuserrole();
        role.setProviderNo("100001");
        role.setRoleName(name);
        role.setActiveyn(1);
        return role;
    }

    private static BillActivity preUpgradeBatch() {
        // Batches made before the upgrade record no practitioners.
        BillActivity batch = new BillActivity();
        batch.setOhipFilename("H1234.001");
        batch.setHtmlFilename("H1234.htm");
        batch.setProviderOhipNo("all");
        return batch;
    }

    @Test
    void shouldLeaveTheSuperRootAdministratorUnrestricted_whenTheSeedGrantsSitePrivacy() throws Exception {
        when(security.getRoles(login)).thenReturn(List.of(role("admin")));

        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, login)).isTrue();
        BcTeleplanAccessValidator.requireGeneratePrivilege(security, login, "all", providerDataDao, siteDao, providerDao);
        BcTeleplanAccessValidator.Scope read = BcTeleplanAccessValidator.resolveReadScope(
                security, login, providerDataDao, siteDao, providerDao);
        BcTeleplanAccessValidator.Scope generate = BcTeleplanAccessValidator.resolveGenerateScope(
                security, login, providerDataDao, siteDao, providerDao);
        assertThat(read.unrestricted()).isTrue();
        assertThat(generate.unrestricted()).isTrue();
        assertThat(BcTeleplanAccessValidator.permitsBatch(preUpgradeBatch(), read)).isTrue();
    }

    @Test
    void shouldKeepTheSiteRestriction_forAnyOtherBillingAdministrator() throws Exception {
        when(security.getRoles(login)).thenReturn(List.of(role("siteadmin")));

        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, login)).isFalse();
        assertThatThrownBy(() -> BcTeleplanAccessValidator.requireGeneratePrivilege(
                security, login, "all", providerDataDao, siteDao, providerDao))
                .isInstanceOf(SecurityException.class);
        BcTeleplanAccessValidator.Scope read = BcTeleplanAccessValidator.resolveReadScope(
                security, login, providerDataDao, siteDao, providerDao);
        assertThat(read.unrestricted()).isFalse();
        assertThat(BcTeleplanAccessValidator.permitsBatch(preUpgradeBatch(), read)).isFalse();

        // The super-root role without full _admin write does not lift the restriction either.
        when(security.getRoles(login)).thenReturn(List.of(role("admin")));
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(false);
        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, login)).isFalse();
    }

    @Test
    void shouldKeepTeamRestrictions_forTheSuperRootAdministrator() {
        when(security.getRoles(login)).thenReturn(List.of(role("admin")));
        when(security.hasPrivilege(login, "_team_access_privacy", "r", null)).thenReturn(true);

        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, login)).isFalse();
    }
}
