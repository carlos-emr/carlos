/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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

import io.github.carlos_emr.carlos.commn.dao.UserDSMessagePrefsDaoImpl;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.UserDSMessagePrefs;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManagerFactory;

@DisplayName("The stored notes about seen messages")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = ProviderNotificationPersisterIntegrationTest.Config.class)
@Tag("integration")
class ProviderNotificationPersisterIntegrationTest {

    @Autowired private ProviderNotificationPersister notifications;
    @Autowired private RefusingNotifications stored;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void startWithOneNote() {
        stored.refuse(false);
        jdbc.update("DELETE FROM user_ds_message_prefs");
        notifications.replace("101", "drug", "D-7");
    }

    private List<String> current() {
        return jdbc.queryForList("SELECT CONCAT(provider_no, ' ', resource_type, ' ', resource_id) FROM user_ds_message_prefs"
                + " WHERE archived = false ORDER BY id", String.class);
    }

    @Test
    void shouldKeepOneCurrentNote_forEachProviderAndResource() {
        Integer first = jdbc.queryForObject("SELECT id FROM user_ds_message_prefs", Integer.class);

        assertThat(notifications.replace("101", "drug", "D-7")).isGreaterThan(first);
        notifications.replace("102", "drug", "D-7");

        assertThat(current()).containsExactly("101 drug D-7", "102 drug D-7");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_ds_message_prefs", Integer.class)).isEqualTo(3);
    }

    @Test
    void shouldKeepTheOlderNote_whenTheNewOneCannotBeStored() {
        stored.refuse(true);

        assertThatThrownBy(() -> notifications.replace("101", "drug", "D-7")).hasMessage("FAKE failure");

        assertThat(current()).containsExactly("101 drug D-7");
    }

    static class RefusingNotifications extends UserDSMessagePrefsDaoImpl {
        private volatile boolean refuses;

        public void refuse(boolean refuse) {
            refuses = refuse;
        }

        @Override
        public void persist(AbstractModel<?> note) {
            if (refuses) throw new IllegalStateException("FAKE failure");
            super.persist(note);
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("notifications");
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
            factory.setManagedTypes(PersistenceManagedTypes.of(UserDSMessagePrefs.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        RefusingNotifications stored() {
            return new RefusingNotifications();
        }

        @Bean
        ProviderNotificationPersister notifications(RefusingNotifications stored) {
            return new ProviderNotificationPersister(stored);
        }
    }
}
