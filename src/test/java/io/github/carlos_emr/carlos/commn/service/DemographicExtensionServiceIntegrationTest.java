/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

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

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManagerFactory;

/** The rules for the values are in {@code DemographicExtensionControllerUnitTest}. */
@DisplayName("An additional value of a master record")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = DemographicExtensionServiceIntegrationTest.Config.class)
@Tag("integration")
class DemographicExtensionServiceIntegrationTest {

    @Autowired private DemographicExtensionService service;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void startWithoutValues() {
        // The patient is a mock, so there is no row that the reference of a value could lead to.
        jdbc.execute("SET REFERENTIAL_INTEGRITY FALSE");
        jdbc.update("DELETE FROM demographicExt");
    }

    @Test
    void shouldStoreNeitherNumberNorPreference_whenTheTypedTextCannotBeArchived() {
        PhoneOriginalDao archive = mock(PhoneOriginalDao.class);
        doThrow(new IllegalStateException("FAKE failure")).when(archive).save(any(), any());
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(PhoneOriginalDao.class)).thenReturn(archive);

            assertThatThrownBy(() -> service.save(42, "demo_cell", "416-555-0101*", "999998")).hasMessage("FAKE failure");
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM demographicExt", Integer.class)).isZero();
    }

    @Test
    void shouldStoreNothing_whenThePatientDoesNotExist() {
        assertThat(service.save(43, "clinic_custom", "FAKE", "999998")).isEmpty();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM demographicExt", Integer.class)).isZero();
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("patient_extras");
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
            factory.setManagedTypes(PersistenceManagedTypes.of(DemographicExt.class.getName(),
                    Demographic.class.getName(), DemographicMerged.class.getName(), Provider.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        DemographicExtDao extensions() {
            return new DemographicExtDaoImpl();
        }

        @Bean
        DemographicExtensionService service(DemographicExtDao extensions) {
            DemographicDao patients = mock(DemographicDao.class);
            when(patients.findForUpdate(42)).thenReturn(new Demographic());
            return new DemographicExtensionService(patients, extensions);
        }
    }
}
