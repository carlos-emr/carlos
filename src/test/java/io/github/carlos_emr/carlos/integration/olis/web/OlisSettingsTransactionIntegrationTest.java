/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The page of the OLIS settings sends the connection and a polling target in one form: both are stored or neither, and
 * how far a poll has read is never set back. Real tables and real transactions, because a mocked DAO cannot show what
 * a rollback leaves behind. FAKE data only.
 */
@Tag("integration")
@Tag("olis")
@Tag("update")
@DisplayName("OLIS settings and their polling target")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = OlisSettingsTransactionIntegrationTest.Config.class)
class OlisSettingsTransactionIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final List<Class<?>> TABLES =
            List.of(OlisConfig.class, OlisProviderPollState.class, OlisAlertEvent.class);

    @Autowired private OlisSettingsService settings;
    @Autowired private OlisProviderPollStateDao targets;
    @Autowired private EntityManagerFactory database;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private Disk disk;

    private final LoggedInInfo administrator = new LoggedInInfo();

    /** Refuses to store a polling target, as a full table or a lost connection would. */
    static final class Disk {
        private boolean full;
    }

    @BeforeEach
    void setUp() {
        disk.full = false;
        administrator.setLoggedInProvider(new Provider("999998"));
        inOwnTransaction(entities -> {
            TABLES.forEach(table -> entities.createQuery("DELETE FROM " + table.getSimpleName()).executeUpdate());
            return null;
        });
    }

    @Test
    @DisplayName("should store the settings and the target of the form in one step")
    void shouldStoreSettingsAndTarget_whenBothAreValid() {
        save(form("FAKE-HIC"), target("900001"));

        assertThat(storedHic()).containsExactly("FAKE-HIC");
        assertThat(storedTargets()).singleElement().satisfies(target -> {
            assertThat(target.getLicenseNumber()).isEqualTo("900001");
            assertThat(target.isEnabled()).isTrue();
            assertThat(target.getLastUpdateUser()).isEqualTo("999998");
        });
    }

    @Test
    @DisplayName("should keep the stored settings when the target cannot be stored")
    void shouldKeepTheStoredSettings_whenTheTargetCannotBeStored() {
        save(form("FAKE-HIC"), target(""));
        disk.full = true;

        var changed = form("FAKE-OTHER");
        var otherTarget = target("900001");
        assertThatThrownBy(() -> save(changed, otherTarget)).hasMessage("synthetic storage failure");

        assertThat(storedHic()).containsExactly("FAKE-HIC");
        assertThat(storedTargets()).isEmpty();
    }

    @Test
    @DisplayName("should read a target anew once it is locked")
    void shouldSeeHowFarAPollHasRead_onceTheTargetIsLocked() {
        save(form("FAKE-HIC"), target("900001"));
        Long id = storedTargets().getFirst().getId();

        new TransactionTemplate(transactions).executeWithoutResult(_ -> {
            OlisProviderPollState shown = targets.find(id);
            inOwnTransaction(poll -> poll.createQuery(
                    "UPDATE OlisProviderPollState t SET t.lastPollTimestamp = :now, t.lastRunStatus = 'SUCCESS'")
                    .setParameter("now", NOW).executeUpdate());

            OlisProviderPollState locked = targets.lockForUpdate(shown);

            assertThat(locked.getLastPollTimestamp()).isEqualTo(NOW);
            assertThat(locked.getLastRunStatus()).isEqualTo("SUCCESS");
        });
    }

    private void save(OlisSettingsForm form, OlisPollTargetForm target) {
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            settings.save(administrator, form, target);
        }
    }

    /** What the page sends when only the name of the clinic at OLIS was entered. */
    private static OlisSettingsForm form(String hicId) {
        return new OlisSettingsForm(false, true, false, "", "", "", "", "", hicId, "", "", "", "", "", "", "", "",
                "", "", "", "", "", false, "");
    }

    /** A practitioner whose reports are asked for from the first of December; without a number no target. */
    private static OlisPollTargetForm target(String licenseNumber) {
        return licenseNumber.isEmpty()
                ? new OlisPollTargetForm("", "PROVIDER_Z04", "", "", "", "", false)
                : new OlisPollTargetForm("", "PROVIDER_Z04", "MDL", licenseNumber, "101", "2026-12-01T08:00", true);
    }

    private List<String> storedHic() {
        return inOwnTransaction(entities ->
                entities.createQuery("SELECT c.hicId FROM OlisConfig c", String.class).getResultList());
    }

    private List<OlisProviderPollState> storedTargets() {
        return inOwnTransaction(entities ->
                entities.createQuery("FROM OlisProviderPollState", OlisProviderPollState.class).getResultList());
    }

    /** Works on a connection of its own, as another user or a poll does. */
    private <T> T inOwnTransaction(Function<EntityManager, T> work) {
        try (EntityManager entities = database.createEntityManager()) {
            entities.getTransaction().begin();
            T result = work.apply(entities);
            entities.getTransaction().commit();
            return result;
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close") IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("olis_settings");
        }

        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(database.dataSource());
            factory.setManagedTypes(PersistenceManagedTypes.of(TABLES.stream().map(Class::getName)
                    .toArray(String[]::new)));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean Disk disk() {
            return new Disk();
        }

        @Bean OlisConfigDao configDao() {
            return new OlisConfigDao();
        }

        @Bean OlisAlertEventDao alertDao() {
            return new OlisAlertEventDao();
        }

        @Bean OlisProviderPollStateDao targetDao(Disk disk) {
            return new OlisProviderPollStateDao() {
                @Override
                public OlisProviderPollState saveOrUpdate(OlisProviderPollState target) {
                    if (disk.full) {
                        throw new IllegalStateException("synthetic storage failure");
                    }
                    return super.saveOrUpdate(target);
                }
            };
        }

        @Bean OlisFeatureAvailability availability() {
            OlisFeatureAvailability offered = mock(OlisFeatureAvailability.class);
            when(offered.isAvailable()).thenReturn(true);
            when(offered.isHl7TransportOffered()).thenReturn(true);
            return offered;
        }

        @Bean Clock olisClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean OlisCredentialVaultService vault(OlisConfigDao settings, OlisFeatureAvailability offered, Clock clock) {
            SecurityInfoManager rights = mock(SecurityInfoManager.class, call -> call.getMethod().getReturnType()
                    == boolean.class ? Boolean.TRUE : null);
            return new OlisCredentialVaultService(settings, rights, offered, () -> true, clock);
        }

        @Bean OlisSettingsService settingsService(OlisFeatureAvailability offered, OlisProviderPollStateDao targets,
                OlisAlertEventDao alerts, Clock clock, ObjectProvider<OlisCredentialVaultService> vault) {
            ProviderDao providers = mock(ProviderDao.class);
            when(providers.getActiveProviders()).thenReturn(List.of(new Provider("101")));
            return new OlisSettingsService(offered, targets, alerts, providers, clock, vault);
        }
    }
}
