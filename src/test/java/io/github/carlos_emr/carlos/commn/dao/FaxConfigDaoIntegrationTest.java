/**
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
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests for {@link FaxConfigDao} fax-number lookups.
 *
 * <p>Uses fictitious 416555xxxx / 905555xxxx numbers and a placeholder access id only -
 * password fields are deliberately left empty so no encryption machinery is exercised.</p>
 *
 * @since 2026-08-21
 * @see FaxConfigDao
 */
@DisplayName("FaxConfig Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("fax")
@Transactional
public class FaxConfigDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private FaxConfigDao faxConfigDao;

    @Test
    void shouldResolveOnlyTheSelectedLine_whenThePostedAccountHasAnExtension() {
        var account = persistFaxConfig("6045550123", true);
        assertThat(faxConfigDao.getActiveConfigByNumber("+16045550123;ext=22").getId()).isEqualTo(account.getId());
        assertThat(faxConfigDao.getConfigByNumber("604.555.0123").getId()).isEqualTo(account.getId());
        assertThat(faxConfigDao.getActiveConfigByNumber("+6045550123")).isNull();
    }

    @Test
    @Tag("read")
    @DisplayName("should return the config matching a fax number")
    void shouldReturnConfig_byNumber() {
        // Given
        FaxConfig saved = persistFaxConfig("4165550100", true);
        persistFaxConfig("4165550199", true);

        // When
        FaxConfig found = faxConfigDao.getConfigByNumber("4165550100");

        // Then: exact-number match regardless of active flag
        assertThat(found).isNotNull();
        assertThat(found.getId()).isEqualTo(saved.getId());
        assertThat(found.getFaxNumber()).isEqualTo("4165550100");

        // Then: unknown numbers yield null, not an exception
        assertThat(faxConfigDao.getConfigByNumber("9055550000")).isNull();
    }

    @Test
    @Tag("read")
    @DisplayName("should return active config by number only when active")
    void shouldReturnActiveConfig_byNumberOnlyWhenActive() {
        // Given: one inactive and one active config on distinct numbers
        persistFaxConfig("9055550111", false);
        FaxConfig activeConfig = persistFaxConfig("9055550122", true);

        // When / Then: the inactive row is invisible to the active lookup...
        assertThat(faxConfigDao.getActiveConfigByNumber("9055550111")).isNull();

        // ...while the plain lookup still sees it
        assertThat(faxConfigDao.getConfigByNumber("9055550111")).isNotNull();

        // When / Then: the active row is returned
        FaxConfig found = faxConfigDao.getActiveConfigByNumber("9055550122");
        assertThat(found).isNotNull();
        assertThat(found.getId()).isEqualTo(activeConfig.getId());
        assertThat(found.isActive()).isTrue();
    }

    @Test
    @Tag("query")
    @DisplayName("should count all configs after persisting")
    void shouldCountAllConfigs_afterPersist() {
        // Given
        int existing = faxConfigDao.getCountAll(); // Flyway includes a default account.
        persistFaxConfig("4165550101", true);
        persistFaxConfig("4165550102", false);

        // When
        int count = faxConfigDao.getCountAll();

        // Then
        assertThat(count).isEqualTo(existing + 2);
    }

    // -- helper methods --

    private FaxConfig persistFaxConfig(String faxNumber, boolean active) {
        FaxConfig config = new FaxConfig();
        config.setFaxNumber(faxNumber);
        config.setActive(active);
        config.setDownload(active);
        config.setFaxUser("test-access-id");
        config.setAccountName("Test Fax Account " + faxNumber);
        config.setQueue(1);
        config.setProviderType(FaxConfig.ProviderType.SRFAX);
        faxConfigDao.persist(config);
        assertThat(config.getId()).isPositive();
        return config;
    }

    @Test
    void shouldExcludeRetiredLines_evenWhenAnActiveSrfaxAccountSharesTheLine() {
        FaxConfig retired = persistFaxConfig("4165550103", false);
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        persistFaxConfig("4165550103", true);
        assertThat(faxConfigDao.getActiveConfigByNumber("14165550103")).isNull();
        assertThat(faxConfigDao.getConfigByNumber("4165550103").getId()).isEqualTo(retired.getId());
        assertThat(retired.getProviderType()).isEqualTo(FaxConfig.ProviderType.MIDDLEWARE);
    }

    @Test
    void shouldRejectLineAlreadyAssigned_whenSavingAfterStaleValidation() {
        FaxConfig existing = persistFaxConfig("4165550182", true);
        FaxConfig duplicate = new FaxConfig();
        duplicate.setFaxNumber(existing.getFaxNumber());
        duplicate.setProviderType(FaxConfig.ProviderType.SRFAX);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> faxConfigDao.saveEntity(duplicate))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already assigned");
        assertThat(duplicate.getId()).isNull();
    }

    @Test
    void shouldRejectSecondDownloaderOnDifferentLine_whenInboxIsAlreadyActive() {
        FaxConfig first = persistFaxConfig("4165550181", true);
        FaxConfig second = new FaxConfig();
        second.setFaxNumber("4165550182");
        second.setFaxUser(first.getFaxUser());
        second.setActive(true);
        second.setDownload(true);
        second.setProviderType(FaxConfig.ProviderType.SRFAX);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> faxConfigDao.saveEntity(second))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("inbox already assigned");
        assertThat(second.getId()).isNull();
    }

    @Test
    void shouldReserveBothDomesticForms_whenLegacyAccountUsesCountryCode() {
        FaxConfig retired = persistFaxConfig("14165550181", false);
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        persistFaxConfig("4165550181", true);
        assertThat(faxConfigDao.getActiveConfigByNumber("4165550181")).isNull();
        assertThat(faxConfigDao.getConfigByNumber("14165550181").getId()).isEqualTo(retired.getId());
    }

    @Test
    void shouldSaveAndEditTheSameOwner_whenTheLineIsAvailable() {
        FaxConfig account = new FaxConfig();
        account.setFaxNumber("4165550184");
        account.setProviderType(FaxConfig.ProviderType.SRFAX);
        account.setActive(true);
        assertThat(faxConfigDao.saveEntity(account).getId()).isPositive();
        account.setAccountName("Updated account");
        faxConfigDao.saveEntity(account);
        assertThat(faxConfigDao.getActiveConfigByNumber("14165550184").getAccountName())
                .isEqualTo("Updated account");
    }

    @Test
    void shouldRefuseToSaveRetiredOwner_evenWhenTheRowIdIsUnchanged() {
        FaxConfig retired = persistFaxConfig("4165550183", false);
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> faxConfigDao.saveEntity(retired))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already assigned");
    }

    @Test
    void shouldMatchFormattedLegacyLine_whenLookingUpOrSavingAccount() {
        FaxConfig retired = persistFaxConfig("(416) 555-0188", false);
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);

        assertThat(faxConfigDao.getConfigByNumber("4165550188").getId()).isEqualTo(retired.getId());
        assertThat(faxConfigDao.getActiveConfigByNumber("14165550188")).isNull();

        FaxConfig duplicate = new FaxConfig();
        duplicate.setFaxNumber("4165550188");
        duplicate.setProviderType(FaxConfig.ProviderType.SRFAX);
        duplicate.setActive(true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> faxConfigDao.saveEntity(duplicate))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already assigned");
    }
}
