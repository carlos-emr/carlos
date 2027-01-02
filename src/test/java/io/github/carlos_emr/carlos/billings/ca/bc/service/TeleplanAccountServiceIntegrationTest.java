/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;

import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanAccountService.LogOn;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanAccountService.Overview;
import io.github.carlos_emr.carlos.commn.dao.PropertyDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import jakarta.persistence.EntityManagerFactory;

@Tag("integration")
@Tag("billing")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = TeleplanAccountServiceIntegrationTest.Config.class)
class TeleplanAccountServiceIntegrationTest {

    private static final String KEY = "{FAKE}";

    @Autowired private TeleplanAccountService account;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void startWithoutAnAccount() {
        jdbc.update("DELETE FROM property");
    }

    @Test
    void shouldHaveNoLogOn_whenNothingIsStored() {
        assertThat(account.logOn()).isEqualTo(new LogOn(null, null));
        assertThat(account.overview()).isEqualTo(new Overview(false, "0"));
    }

    @Test
    void shouldEncryptThePassword_whenTheLogOnIsStored() {
        try (var encryption = encryption()) {
            account.saveLogOn("fake-user", "fake-pass");

            assertThat(stored()).containsExactly("teleplan_password={FAKE}fake-pass", "teleplan_username=fake-user");
            assertThat(account.logOn()).isEqualTo(new LogOn("fake-user", "fake-pass"));
        }
    }

    @Test
    void shouldReplaceTheEarlierValues_whenTheyAreStoredAgain() {
        try (var encryption = encryption()) {
            account.saveLogOn("fake-user", "fake-pass");
            account.saveSequenceNumber(7);
            account.saveLogOn("fake-other-user", "fake-other-pass");
            account.saveSequenceNumber(8);
        }

        assertThat(stored()).containsExactly("teleplan_password={FAKE}fake-other-pass", "teleplan_sequence=8",
                "teleplan_username=fake-other-user");
        assertThat(account.overview()).isEqualTo(new Overview(true, "8"));
    }

    /** User name and password belong together, and a password is never stored as it was typed. */
    @Test
    void shouldStoreNothing_whenThePasswordCannotBeEncrypted() {
        try (var encryption = encryption()) {
            account.saveLogOn("fake-user", "fake-pass");
        }
        try (var encryption = failingEncryption()) {
            assertThatThrownBy(() -> account.saveLogOn("fake-other-user", "fake-other-pass"))
                    .isInstanceOf(IllegalStateException.class);
        }

        assertThat(stored()).containsExactly("teleplan_password={FAKE}fake-pass", "teleplan_username=fake-user");
    }

    @Test
    void shouldEncryptAStoredPassword_whenItIsStillPlain() {
        store("teleplan_password", "fake-pass");

        try (var encryption = encryption()) {
            assertThat(account.logOn().password()).isEqualTo("fake-pass");
        }

        assertThat(stored()).containsExactly("teleplan_password={FAKE}fake-pass");
    }

    @Test
    void shouldStillLogOn_whenAPlainPasswordCannotBeEncrypted() {
        store("teleplan_password", "fake-pass");

        try (var encryption = failingEncryption()) {
            assertThat(account.logOn().password()).isEqualTo("fake-pass");
        }

        assertThat(stored()).containsExactly("teleplan_password=fake-pass");
    }

    @Test
    void shouldNotNameThePassword_whenTheLogOnIsPrinted() {
        assertThat(new LogOn("fake-user", "fake-pass").toString()).doesNotContain("fake-pass");
    }

    private void store(String name, String value) {
        jdbc.update("INSERT INTO property (name, `value`) VALUES (?, ?)", name, value);
    }

    private List<String> stored() {
        return jdbc.query("SELECT name, `value` AS stored FROM property ORDER BY name",
                (row, _) -> row.getString("name") + "=" + row.getString("stored"));
    }

    /** The key of the installation is not known to a test. */
    private static MockedStatic<EncryptionUtils> encryption() {
        MockedStatic<EncryptionUtils> encryption = mockStatic(EncryptionUtils.class);
        encryption.when(() -> EncryptionUtils.encrypt(anyString())).thenAnswer(call -> KEY + call.getArgument(0));
        encryption.when(() -> EncryptionUtils.decrypt(anyString()))
                .thenAnswer(call -> call.<String>getArgument(0).substring(KEY.length()));
        encryption.when(() -> EncryptionUtils.isEncrypted(anyString()))
                .thenAnswer(call -> call.<String>getArgument(0).startsWith(KEY));
        return encryption;
    }

    private static MockedStatic<EncryptionUtils> failingEncryption() {
        MockedStatic<EncryptionUtils> encryption = mockStatic(EncryptionUtils.class);
        encryption.when(() -> EncryptionUtils.encrypt(anyString())).thenThrow(new IllegalStateException("FAKE: no key"));
        return encryption;
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("teleplan_account");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        JdbcTemplate jdbc(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource, IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(Property.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        PropertyDaoImpl properties() {
            return new PropertyDaoImpl();
        }

        @Bean
        TeleplanAccountService account(PropertyDaoImpl properties) {
            return new TeleplanAccountService(properties);
        }
    }
}
