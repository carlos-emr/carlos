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
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCredentialVaultDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCredentialVaultEntry;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralClinicianMessageService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralSettingsService;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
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
 * What a clinician or an administrator changes in one step is stored as a whole or not at all: a message with its
 * place in the queue, the settings with the credential of the partner and the entries that record the change. Real
 * tables and real transactions, because a mocked DAO cannot show what a rollback leaves behind. FAKE data only.
 */
@Tag("integration")
@Tag("ereferral")
@Tag("update")
@DisplayName("eReferral changes that belong together")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = EReferralChangesTransactionIntegrationTest.Config.class)
class EReferralChangesTransactionIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final String REFERRAL = "FAKE-sr-together";
    private static final String PARTNER = "https://partner.example.test/fhir";
    private static final List<Class<?>> TABLES = List.of(EReferralCommunication.class, EReferralMessageLog.class,
            EReferralCredentialVaultEntry.class, SmartAuditLog.class, EReferralConfig.class, EReferralRequest.class);

    @Autowired private EReferralClinicianMessageService messages;
    @Autowired private EReferralSettingsService settings;
    @Autowired private EReferralPartnerCredentialService credentials;
    @Autowired private EReferralRequestDao referrals;
    @Autowired private EReferralConfigDao configs;
    @Autowired private EntityManagerFactory database;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private Disk disk;

    private final LoggedInInfo administrator = new LoggedInInfo();
    private EReferralRequest referral;

    /** Refuses to store the rows of a test's choice, as a full table or a lost connection would. */
    static final class Disk {
        private Predicate<AbstractModel<?>> refuses = _ -> false;

        private void check(AbstractModel<?> row) {
            if (refuses.test(row)) {
                throw new IllegalStateException("synthetic storage failure");
            }
        }
    }

    @BeforeEach
    void setUp() {
        disk.refuses = _ -> false;
        administrator.setLoggedInProvider(new Provider("999998"));
        try (var entities = database.createEntityManager()) {
            entities.getTransaction().begin();
            TABLES.forEach(table -> entities.createQuery("DELETE FROM " + table.getSimpleName()).executeUpdate());
            entities.getTransaction().commit();
        }
        inTransaction(() -> configs.saveOrUpdate(settings(PARTNER, 3)));
        referral = new EReferralRequest();
        referral.setFhirServiceRequestId(REFERRAL);
        referral.setDemographicNo(1001);
        referral.setProviderNo("999998");
        referral.setStatus("active");
        referral.setCreatedAt(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        referral.setLastUpdateDate(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        inTransaction(() -> referrals.persist(referral));
    }

    @Test
    @DisplayName("should store a message and its place in the queue in one step")
    void shouldStoreMessageAndQueueEntry_whenAPartnerIsSet() {
        assertThat(messages.send(referral, " FAKE question ", "999998")).isTrue();

        assertThat(rows()).containsEntry("EReferralCommunication", 1L).containsEntry("EReferralMessageLog", 1L);
    }

    @Test
    @DisplayName("should keep no message that nobody would send")
    void shouldStoreNoMessage_whenItCannotBeQueued() {
        disk.refuses = EReferralMessageLog.class::isInstance;

        assertThatThrownBy(() -> messages.send(referral, "FAKE question", "999998"))
                .hasMessage("synthetic storage failure");

        assertThat(rows()).containsEntry("EReferralCommunication", 0L).containsEntry("EReferralMessageLog", 0L);
    }

    @Test
    @DisplayName("should store settings, credential and their audit entries in one step")
    void shouldStoreSettingsAndCredential_whenEverythingCanBeRecorded() {
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            settings.save(settings("https://other.example.test/fhir", 4), credentials.seal("FAKE-token"), administrator);
        }

        assertThat(stored().getPccgEndpointUrl()).isEqualTo("https://other.example.test/fhir");
        assertThat(stored().getMaxRetryAttempts()).isEqualTo(4);
        assertThat(credentials.isStored()).isTrue();
        assertThat(rows()).containsEntry("SmartAuditLog", 2L);
    }

    @Test
    @DisplayName("should change no setting when the change cannot be recorded")
    void shouldChangeNoSetting_whenTheChangeCannotBeRecorded() {
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class, _ -> {
            throw new IllegalStateException("synthetic log failure");
        })) {
            var changed = settings("https://other.example.test/fhir", 4);
            assertThatThrownBy(() -> settings.save(changed, null, administrator))
                    .hasMessage("synthetic log failure");
        }

        assertThat(stored().getPccgEndpointUrl()).isEqualTo(PARTNER);
        assertThat(stored().getMaxRetryAttempts()).isEqualTo(3);
        assertThat(rows()).containsEntry("SmartAuditLog", 0L);
    }

    @Test
    @DisplayName("should keep neither the credential nor the settings when the last audit entry cannot be stored")
    void shouldStoreNeitherCredentialNorSettings_whenTheAuditEntryCannotBeStored() {
        disk.refuses = row -> row instanceof SmartAuditLog entry
                && "EREFERRAL_ADMIN_SETTINGS_SAVED".equals(entry.getOperation());

        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            var changed = settings("https://other.example.test/fhir", 4);
            var sealed = credentials.seal("FAKE-token");
            assertThatThrownBy(() -> settings.save(changed,
                    sealed, administrator)).hasMessage("synthetic storage failure");
        }

        assertThat(stored().getPccgEndpointUrl()).isEqualTo(PARTNER);
        assertThat(credentials.isStored()).isFalse();
        assertThat(rows()).containsEntry("EReferralCredentialVaultEntry", 0L).containsEntry("SmartAuditLog", 0L);
    }

    private static EReferralConfig settings(String partner, int retries) {
        EReferralConfig config = new EReferralConfig();
        config.setEnabled(true);
        config.setDirectMessagingEnabled(true);
        config.setPccgEndpointUrl(partner);
        config.setMaxRetryAttempts(retries);
        config.setLastUpdateUser("999998");
        config.setLastUpdateDate(NOW);
        return config;
    }

    private EReferralConfig stored() {
        return configs.findSingleton().orElseThrow();
    }

    /** How many rows each table holds, read by a connection of its own. */
    private Map<String, Long> rows() {
        try (var entities = database.createEntityManager()) {
            return TABLES.stream().collect(Collectors.toMap(Class::getSimpleName, table -> entities
                    .createQuery("SELECT COUNT(e) FROM " + table.getSimpleName() + " e", Long.class)
                    .getSingleResult()));
        }
    }

    private void inTransaction(Runnable work) {
        new TransactionTemplate(transactions).executeWithoutResult(_ -> work.run());
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close") IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("ereferral_change");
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

        @Bean EReferralRequestDao requestDao() {
            return new EReferralRequestDao();
        }

        @Bean EReferralConfigDao configDao() {
            return new EReferralConfigDao();
        }

        @Bean EReferralCommunicationDao communicationDao() {
            return new EReferralCommunicationDao();
        }

        @Bean EReferralCredentialVaultDao vaultDao() {
            return new EReferralCredentialVaultDao();
        }

        @Bean EReferralMessageLogDao messageLogDao(Disk disk) {
            return new EReferralMessageLogDao() {
                @Override
                public void persist(AbstractModel<?> row) {
                    disk.check(row);
                    super.persist(row);
                }
            };
        }

        @Bean SmartAuditLogDao auditLogDao(Disk disk) {
            return new SmartAuditLogDao() {
                @Override
                public void persist(AbstractModel<?> row) {
                    disk.check(row);
                    super.persist(row);
                }
            };
        }

        @Bean Clock smartClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean SmartAuditService auditService(SmartAuditLogDao entries, Clock clock) {
            return new SmartAuditService(entries, clock);
        }

        @Bean EReferralPartnerCredentialService credentialService(EReferralCredentialVaultDao vault, Clock clock) {
            return new EReferralPartnerCredentialService(
                    vault, new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES")), clock);
        }

        @Bean EReferralClinicianMessageService messageService(EReferralRequestDao referrals, EReferralConfigDao settings,
                EReferralCommunicationDao messages, EReferralMessageLogDao queue, Clock clock) {
            return new EReferralClinicianMessageService(referrals, settings, messages, queue, clock);
        }

        @Bean EReferralSettingsService settingsService(EReferralConfigDao settings,
                EReferralPartnerCredentialService credentials, SmartAuditService audit, Clock clock) {
            return new EReferralSettingsService(settings, credentials, audit, clock);
        }
    }
}
