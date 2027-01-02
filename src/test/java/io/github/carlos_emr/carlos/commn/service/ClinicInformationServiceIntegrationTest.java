/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAOImpl;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.service.ClinicInformationService.ClinicalSettings;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManagerFactory;

/**
 * The clinic and its settings are stored together, and next to a colleague who changes the clinic as well.
 *
 * @since 2026-12-31
 */
@DisplayName("Saving the clinic information")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = ClinicInformationServiceIntegrationTest.Config.class)
@Tag("integration")
class ClinicInformationServiceIntegrationTest {

    private static final ClinicalSettings SETTINGS = new ClinicalSettings(true, 3, false, true);

    @Autowired private ClinicInformationService service;
    @Autowired private InterruptedClinics clinics;
    @Autowired private RefusingPreferences preferences;
    @Autowired private JdbcTemplate jdbc;

    private int stored;

    @BeforeEach
    void storeClinic() {
        clinics.beforeWriting(() -> { });
        preferences.refuse(false);
        jdbc.update("DELETE FROM SystemPreferences");
        jdbc.update("DELETE FROM clinic");
        jdbc.update("INSERT INTO clinic (clinic_name, clinic_city, status) VALUES ('FAKE Clinic', 'Faketown', 'A')");
        stored = jdbc.queryForObject("SELECT clinic_no FROM clinic", Integer.class);
    }

    private void rename(Integer shownId, ClinicalSettings settings) {
        service.save(shownId, clinic -> clinic.setClinicName("FAKE Clinic renamed"), settings, new MockHttpServletRequest());
    }

    private void assertClinic(String name, String city) {
        assertThat(jdbc.queryForList("SELECT clinic_name, clinic_city FROM clinic")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("clinic_name", name).containsEntry("clinic_city", city));
    }

    @Test
    void shouldStoreClinicAndSettings_withOneSave() {
        rename(stored, SETTINGS);

        assertClinic("FAKE Clinic renamed", "Faketown");
        assertThat(service.settings()).isEqualTo(SETTINGS);
    }

    @Test
    void shouldLeaveTheSettings_whenTheFormHadNone() {
        rename(stored, SETTINGS);

        rename(stored, null);

        assertThat(service.settings()).isEqualTo(SETTINGS);
    }

    @Test
    void shouldStoreNothing_whenTheSettingsCannotBeStored() {
        preferences.refuse(true);

        assertThatThrownBy(() -> rename(stored, SETTINGS)).hasMessage("FAKE failure");

        assertClinic("FAKE Clinic", "Faketown");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM SystemPreferences", Integer.class)).isZero();
    }

    @Test
    void shouldStoreNothing_whenTheFormShowedAnotherClinic() {
        assertThatThrownBy(() -> rename(stored + 1, SETTINGS)).isInstanceOf(OptimisticLockingFailureException.class);
        assertThatThrownBy(() -> rename(null, SETTINGS)).isInstanceOf(OptimisticLockingFailureException.class);

        assertClinic("FAKE Clinic", "Faketown");
    }

    /** Very old installations have a clinic with such a number. It is shown, but it cannot be changed here. */
    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void shouldStoreNothing_whenTheClinicHasNoOrdinaryNumber(int number) {
        jdbc.update("UPDATE clinic SET clinic_no = ?", number);

        assertThatThrownBy(() -> rename(number, SETTINGS)).isInstanceOf(OptimisticLockingFailureException.class);
        assertThatThrownBy(() -> rename(null, SETTINGS)).isInstanceOf(OptimisticLockingFailureException.class);

        assertClinic("FAKE Clinic", "Faketown");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM SystemPreferences", Integer.class)).isZero();
    }

    @Test
    void shouldStoreTheFirstClinic_whenThereIsNone() {
        jdbc.update("DELETE FROM clinic");

        rename(null, SETTINGS);

        assertClinic("FAKE Clinic renamed", null);
    }

    @Test
    void shouldKeepTheChangeOfAColleague_whenBothSaveAtTheSameTime() throws Exception {
        try (ExecutorService colleague = Executors.newSingleThreadExecutor()) {
            AtomicReference<Future<Integer>> writing = new AtomicReference<>();
            clinics.beforeWriting(() -> {
                writing.set(colleague.submit(() ->
                        jdbc.update("UPDATE clinic SET clinic_city = 'Newville' WHERE clinic_no = ?", stored)));
                try {
                    writing.get().get(1, TimeUnit.SECONDS);
                } catch (TimeoutException _) {
                    // The colleague waits until the clinic is saved.
                } catch (InterruptedException | ExecutionException failure) {
                    throw new IllegalStateException(failure);
                }
            });

            rename(stored, null);
            assertThat(writing.get().get(20, TimeUnit.SECONDS)).isOne();
        }

        assertClinic("FAKE Clinic renamed", "Newville");
    }

    /** Lets something happen after the clinic was read and before it is written. */
    static class InterruptedClinics extends ClinicDAOImpl {
        private volatile Runnable beforeWriting = () -> { };

        public void beforeWriting(Runnable action) {
            beforeWriting = action;
        }

        @Override
        public void save(Clinic clinic) {
            beforeWriting.run();
            super.save(clinic);
        }
    }

    static class RefusingPreferences extends SystemPreferencesDaoImpl {
        private volatile boolean refuses;

        public void refuse(boolean refuse) {
            refuses = refuse;
        }

        @Override
        public <T extends Enum<T>> void upsertPreferences(Map<T, String> values) {
            super.upsertPreferences(values);
            if (refuses) {
                throw new IllegalStateException("FAKE failure");
            }
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("clinic_information");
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
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
                IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(Clinic.class.getName(), SystemPreferences.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        InterruptedClinics clinicDao() {
            return new InterruptedClinics();
        }

        @Bean
        RefusingPreferences systemPreferencesDao() {
            return new RefusingPreferences();
        }

        @Bean
        ClinicInformationService clinicInformationService(InterruptedClinics clinics, RefusingPreferences preferences,
                PlatformTransactionManager transactionManager) {
            return new ClinicInformationService(clinics, preferences,
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class), transactionManager);
        }
    }
}
