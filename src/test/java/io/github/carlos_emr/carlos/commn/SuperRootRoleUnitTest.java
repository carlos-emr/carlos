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
package io.github.carlos_emr.carlos.commn;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SuperRootRole}: which login is a multisite installation's unrestricted
 * administrator.
 *
 * @since 2026-12-07
 */
@Tag("unit")
@Tag("security")
@Tag("admin")
@DisplayName("SuperRootRole")
@Isolated("Temporarily sets multioffice.admin.role.name")
class SuperRootRoleUnitTest {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private String originalName;

    @BeforeEach
    void setUp() {
        originalName = CarlosProperties.getInstance().getProperty(SuperRootRole.PROPERTY);
        CarlosProperties.getInstance().setProperty(SuperRootRole.PROPERTY, " admin ");
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
    }

    @AfterEach
    void restore() {
        if (originalName == null) {
            CarlosProperties.getInstance().remove(SuperRootRole.PROPERTY);
        } else {
            CarlosProperties.getInstance().setProperty(SuperRootRole.PROPERTY, originalName);
        }
    }

    private static Secuserrole role(String name, Integer activeyn) {
        Secuserrole role = new Secuserrole();
        role.setProviderNo("100");
        role.setRoleName(name);
        role.setActiveyn(activeyn);
        return role;
    }

    @Test
    void shouldRecogniseTheFullAdministrator_whenAnActiveAssignmentNamesTheRoleInAnyAsciiCase() {
        assertThat(SuperRootRole.configuredName()).isEqualTo("admin");
        when(security.getRoles(login)).thenReturn(List.of(role("doctor", 1), role(" ADMIN ", 1)));

        assertThat(SuperRootRole.isHeldByFullAdministrator(security, login)).isTrue();
    }

    @Test
    void shouldRefuseTheRole_whenTheLoginLacksFullAdminWriteOrAnActiveAssignment() {
        when(security.getRoles(login)).thenReturn(List.of(role("admin", 0), role("admin", null), role("doctor", 1)));
        assertThat(SuperRootRole.isHeldByFullAdministrator(security, login)).isFalse();

        when(security.getRoles(login)).thenReturn(Arrays.asList(null, role(null, 1), role("admin", 1)));
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(false);
        assertThat(SuperRootRole.isHeldByFullAdministrator(security, login)).isFalse();

        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        assertThat(SuperRootRole.isHeldByFullAdministrator(security, login)).isTrue();

        when(security.getRoles(login)).thenReturn(null);
        assertThat(SuperRootRole.isHeldByFullAdministrator(security, login)).isFalse();
        assertThat(SuperRootRole.isHeldByFullAdministrator(security, null)).isFalse();
        assertThat(SuperRootRole.isHeldByFullAdministrator(null, login)).isFalse();
    }

    @Test
    void shouldNotFoldOtherUnicodeCharacters_intoTheRoleName() {
        // A dotted capital I (U+0130) lowercases to "i" under some locales; it must not match "admin".
        when(security.getRoles(login)).thenReturn(List.of(role("ADMİN", 1)));

        assertThat(SuperRootRole.isHeldByFullAdministrator(security, login)).isFalse();
    }

    @Test
    void shouldExemptNobody_whenNoRoleIsConfigured() {
        CarlosProperties.getInstance().setProperty(SuperRootRole.PROPERTY, "  ");
        SecurityInfoManager untouched = mock(SecurityInfoManager.class);

        assertThat(SuperRootRole.configuredName()).isNull();
        assertThat(SuperRootRole.isHeldByFullAdministrator(untouched, login)).isFalse();
        verifyNoInteractions(untouched);
    }
}
