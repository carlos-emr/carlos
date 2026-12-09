/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.AppDefinitionDao;
import io.github.carlos_emr.carlos.commn.model.AppDefinition;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the privilege checks that guard the app definitions in {@link AppManagerImpl}.
 *
 * <p>Saving or updating an app definition needs the {@code _appDefinition} write privilege and
 * reading one needs the read privilege. Every test starts from a user who holds nothing and
 * grants only what the case needs, so a dropped check, or one that asks for the wrong access
 * level, fails a test. A refusal must leave the DAO untouched.</p>
 *
 * <p>Three methods ask for no privilege at all: {@code getAppDefinitions}, {@code hasAppDefinition}
 * and {@code getAppDefinitionConsentId} read the DAO and the user's apps directly. They are not
 * covered here, because there is no check to pin; whether they should have one is a separate decision.</p>
 *
 * @since 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AppManagerImpl app definition privileges")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("security")
class AppManagerPrivilegeUnitTest extends CarlosUnitTestBase {

    private static final String APP_NAME = "fake-app";

    @Mock
    private AppDefinitionDao appDefinitionDao;
    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private LoggedInInfo loggedInInfo;

    private AppManagerImpl manager;

    @BeforeEach
    void setUp() {
        manager = new AppManagerImpl();
        injectDependency(manager, "appDefinitionDao", appDefinitionDao);
        injectDependency(manager, "securityInfoManager", securityInfoManager);
        // A mock answers false to every hasPrivilege call, so nothing is allowed until a test grants it.
    }

    private void grant(String level) {
        lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_appDefinition", level, (String) null))
                .thenReturn(true);
    }

    private static AppDefinition app() {
        AppDefinition appDefinition = new AppDefinition();
        appDefinition.setId(7);
        appDefinition.setName(APP_NAME);
        return appDefinition;
    }

    @Test
    @DisplayName("should refuse to save an app definition when nothing is allowed")
    void shouldRefuseToSave_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.saveAppDefinition(loggedInInfo, app()))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(NullPointerException.class);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_appDefinition", "w", (String) null);

        verifyNoInteractions(appDefinitionDao);
    }

    @Test
    @DisplayName("should refuse to save an app definition when the user can only read")
    void shouldRefuseToSave_whenTheUserCanOnlyRead() {
        grant("r");

        assertThatThrownBy(() -> manager.saveAppDefinition(loggedInInfo, app()))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(NullPointerException.class);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_appDefinition", "w", (String) null);

        verifyNoInteractions(appDefinitionDao);
    }

    @Test
    @DisplayName("should save the app definition when the write is allowed")
    void shouldSave_whenTheWriteIsAllowed() {
        grant("w");
        AppDefinition appDefinition = app();

        assertThat(manager.saveAppDefinition(loggedInInfo, appDefinition)).isSameAs(appDefinition);

        verify(appDefinitionDao).persist(appDefinition);
    }

    @Test
    @DisplayName("should refuse to update an app definition when nothing is allowed")
    void shouldRefuseToUpdate_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.updateAppDefinition(loggedInInfo, app()))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(NullPointerException.class);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_appDefinition", "w", (String) null);

        verifyNoInteractions(appDefinitionDao);
    }

    @Test
    @DisplayName("should refuse to update an app definition when the user can only read")
    void shouldRefuseToUpdate_whenTheUserCanOnlyRead() {
        grant("r");

        assertThatThrownBy(() -> manager.updateAppDefinition(loggedInInfo, app()))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(NullPointerException.class);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_appDefinition", "w", (String) null);

        verifyNoInteractions(appDefinitionDao);
    }

    @Test
    @DisplayName("should update the app definition when the write is allowed")
    void shouldUpdate_whenTheWriteIsAllowed() {
        grant("w");
        AppDefinition appDefinition = app();

        assertThat(manager.updateAppDefinition(loggedInInfo, appDefinition)).isSameAs(appDefinition);

        verify(appDefinitionDao).merge(appDefinition);
    }

    @Test
    @DisplayName("should refuse to read an app definition when nothing is allowed")
    void shouldRefuseToRead_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.getAppDefinition(loggedInInfo, APP_NAME))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(NullPointerException.class);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_appDefinition", "r", (String) null);

        verifyNoInteractions(appDefinitionDao);
    }

    @Test
    @DisplayName("should refuse to read an app definition when the user can only write")
    void shouldRefuseToRead_whenTheUserCanOnlyWrite() {
        grant("w");

        assertThatThrownBy(() -> manager.getAppDefinition(loggedInInfo, APP_NAME))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(NullPointerException.class);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_appDefinition", "r", (String) null);

        verifyNoInteractions(appDefinitionDao);
    }

    @Test
    @DisplayName("should return the app definition when the read is allowed")
    void shouldReturnTheDefinition_whenTheReadIsAllowed() {
        grant("r");
        AppDefinition appDefinition = app();
        when(appDefinitionDao.findByName(APP_NAME)).thenReturn(appDefinition);

        assertThat(manager.getAppDefinition(loggedInInfo, APP_NAME)).isSameAs(appDefinition);
    }
}
