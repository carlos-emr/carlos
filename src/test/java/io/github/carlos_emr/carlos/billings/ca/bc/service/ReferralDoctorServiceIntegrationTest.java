/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.EmptyResultDataAccessException;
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

import io.github.carlos_emr.carlos.commn.dao.BillingreferralDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManagerFactory;

/**
 * The referral doctors as they are stored.
 *
 * @since 2026-12-31
 */
@DisplayName("The stored referral doctors of British Columbia")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = ReferralDoctorServiceIntegrationTest.Config.class)
@Tag("integration")
@Tag("billing")
class ReferralDoctorServiceIntegrationTest {

    @Autowired private ReferralDoctorService service;
    @Autowired private InterruptedDoctors doctors;
    @Autowired private JdbcTemplate jdbc;

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @BeforeEach
    void startWithoutDoctors() {
        doctors.beforeWriting(() -> { });
        jdbc.update("DELETE FROM billingreferral");
    }

    private int store(String billingNumber, String lastName) {
        jdbc.update("INSERT INTO billingreferral (referral_no, last_name, country, phone) VALUES (?, ?, 'FAKE Country', '604 555 0199')",
                billingNumber, lastName);
        return jdbc.queryForObject("SELECT MAX(billingreferral_no) FROM billingreferral", Integer.class);
    }

    /** Each doctor as billing number, last name, country and phone. */
    private List<String> stored() {
        return jdbc.query("SELECT * FROM billingreferral ORDER BY billingreferral_no", (row, _) -> String.join("|",
                row.getString("referral_no"), row.getString("last_name"), row.getString("country"), row.getString("phone")));
    }

    @Test
    void shouldAddADoctor_whoseBillingNumberIsFree() {
        request.setParameter("phone", "+16045550100");

        assertThat(service.add("90001", doctor -> doctor.setLastName("FAKE-New"), request)).isTrue();

        assertThat(stored()).containsExactly("90001|FAKE-New|Canada|+16045550100");
    }

    @Test
    void shouldStoreNothing_whenAnotherDoctorHasTheBillingNumber() {
        store("90001", "FAKE-One");
        int second = store("90002", "FAKE-Two");

        assertThat(service.add("90001", doctor -> doctor.setLastName("FAKE-New"), request)).isFalse();
        assertThat(service.change(second, "90001", doctor -> doctor.setLastName("FAKE-New"), request)).isFalse();

        assertThat(stored()).containsExactly("90001|FAKE-One|FAKE Country|604 555 0199", "90002|FAKE-Two|FAKE Country|604 555 0199");
    }

    /** What the form does not show, and a number that nobody changed, stay as they were. */
    @Test
    void shouldChangeTheDoctor_underTheOldOrAFreeBillingNumber() {
        int id = store("90001", "FAKE-One");

        assertThat(service.change(id, "90001", doctor -> doctor.setLastName("FAKE-Married"), request)).isTrue();
        assertThat(stored()).containsExactly("90001|FAKE-Married|FAKE Country|604 555 0199");

        assertThat(service.change(id, "90003", doctor -> { }, request)).isTrue();
        assertThat(stored()).containsExactly("90003|FAKE-Married|FAKE Country|604 555 0199");
    }

    @Test
    void shouldAddNobody_whenTheDoctorToChangeIsGone() {
        assertThatThrownBy(() -> service.change(987654321, "90001", doctor -> { }, request))
                .isInstanceOf(EmptyResultDataAccessException.class);

        assertThat(service.find(987654321)).isEmpty();
        assertThat(stored()).isEmpty();
    }

    @Test
    void shouldKeepTheChangeOfAColleague_whenBothSaveAtTheSameTime() throws Exception {
        int id = store("90001", "FAKE-One");
        try (ExecutorService colleague = Executors.newSingleThreadExecutor()) {
            AtomicReference<Future<Integer>> writing = new AtomicReference<>();
            doctors.beforeWriting(() -> {
                writing.set(colleague.submit(() -> jdbc.update(
                        "UPDATE billingreferral SET country = 'New FAKE Country' WHERE billingreferral_no = ?", id)));
                try {
                    writing.get().get(1, TimeUnit.SECONDS);
                } catch (TimeoutException _) {
                    // The colleague waits until the doctor is saved.
                } catch (InterruptedException | ExecutionException failure) {
                    throw new IllegalStateException(failure);
                }
            });

            assertThat(service.change(id, "90001", doctor -> doctor.setLastName("FAKE-Married"), request)).isTrue();
            assertThat(writing.get().get(20, TimeUnit.SECONDS)).isOne();
        }

        assertThat(stored()).containsExactly("90001|FAKE-Married|New FAKE Country|604 555 0199");
    }

    @Test
    void shouldListTheDoctors_byPartOfTheirLastName() {
        store("90001", "FAKE-Zed");
        store("90002", "FAKE-Abel");
        store("90003", "Somebody");

        assertThat(service.named("FAKE")).extracting(Billingreferral::getReferralNo).containsExactly("90002", "90001");
        assertThat(service.named("%")).hasSize(3);
        assertThat(service.named("nobody")).isEmpty();
    }

    /** Lets something happen after a doctor was read and before it is written. */
    static class InterruptedDoctors extends BillingreferralDaoImpl {
        private volatile Runnable beforeWriting = () -> { };

        public void beforeWriting(Runnable action) {
            beforeWriting = action;
        }

        @Override
        public void updateBillingreferral(Billingreferral doctor) {
            beforeWriting.run();
            super.updateBillingreferral(doctor);
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("bc_referral_doctors");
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
            factory.setManagedTypes(PersistenceManagedTypes.of(Billingreferral.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        InterruptedDoctors doctors() {
            return new InterruptedDoctors();
        }

        @Bean
        ReferralDoctorService service(InterruptedDoctors doctors, PlatformTransactionManager transactionManager) {
            return new ReferralDoctorService(doctors,
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class), transactionManager);
        }
    }
}
