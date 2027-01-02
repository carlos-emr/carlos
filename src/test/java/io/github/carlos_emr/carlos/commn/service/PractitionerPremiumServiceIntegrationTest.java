/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPremiumDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.RaHeaderDao;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.BillingONPremium;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.service.PractitionerPremiumService.Choice;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManagerFactory;

/** Remittance 71 has the premium 101, which the provider 999998 has, and 102, which nobody has. Remittance 72 has 103. */
@DisplayName("The premiums of a remittance advice")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = PractitionerPremiumServiceIntegrationTest.Config.class)
@Tag("integration")
@Tag("billing")
class PractitionerPremiumServiceIntegrationTest {

    @Autowired private PractitionerPremiumService service;
    @Autowired private RefusingPremiums premiums;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        premiums.refuse(0);
        jdbc.update("DELETE FROM billing_on_premium");
        store(101, 71, "999998", true);
        store(102, 71, null, false);
        store(103, 72, null, false);
    }

    private void store(int id, int remittance, String provider, boolean applied) {
        jdbc.update("INSERT INTO billing_on_premium (premium_id, raheader_no, provider_no, providerohip_no, pay_date, amount_pay,"
                + " create_date, creator, status) VALUES (?, ?, ?, ?, '2026-01-02', '777.77', '2026-01-02 03:04:05', '999998', ?)",
                id, remittance, provider, "FAKE" + id, applied);
    }

    private List<String> stored() {
        return jdbc.query("SELECT premium_id, provider_no, status, amount_pay FROM billing_on_premium ORDER BY premium_id",
                (row, _) -> row.getInt(1) + " " + row.getString(2) + " " + row.getBoolean(3) + " " + row.getString(4));
    }

    @Test
    void shouldGiveAPremiumToAProvider_andLeaveTheOthers() {
        assertThat(service.apply(71, Map.of("102", new Choice("999997", true), "103", new Choice("999997", true)))).isTrue();

        assertThat(stored()).containsExactly("101 999998 true 777.77", "102 999997 true 777.77", "103 null false 777.77");
    }

    @Test
    void shouldTakeTheProviderAway_whenThePremiumIsNotApplied() {
        assertThat(service.apply(71, Map.of("101", new Choice("999998", false)))).isTrue();

        assertThat(stored()).startsWith("101 null false 777.77", "102 null false 777.77");
    }

    @Test
    void shouldStoreNothing_whenOneProviderIsUnknown() {
        assertThat(service.apply(71, Map.of("101", new Choice("999998", false), "102", new Choice("654321", true)))).isFalse();

        assertThat(stored()).startsWith("101 999998 true 777.77", "102 null false 777.77");
    }

    @Test
    void shouldStoreNothing_whenOnePremiumCannotBeStored() {
        premiums.refuse(102);

        var choices = Map.of("101", new Choice("999998", false), "102", new Choice("999997", true));
        assertThatThrownBy(() -> service.apply(71, choices))
                .hasMessage("FAKE failure");

        assertThat(stored()).startsWith("101 999998 true 777.77", "102 null false 777.77");
    }

    /** The table, which can refuse to store one premium. */
    static class RefusingPremiums extends BillingONPremiumDaoImpl {
        private int refused;

        /** A method: the test holds a proxy, whose fields are not those of the DAO. */
        public void refuse(int premium) {
            refused = premium;
        }

        @Override
        public void merge(AbstractModel<?> premium) {
            if (Integer.valueOf(refused).equals(premium.getId())) {
                throw new IllegalStateException("FAKE failure");
            }
            super.merge(premium);
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("premiums");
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
            factory.setManagedTypes(PersistenceManagedTypes.of(BillingONPremium.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        RefusingPremiums premiums() {
            return new RefusingPremiums();
        }

        @Bean
        RaHeaderDao raHeaderDao() {
            return mock(RaHeaderDao.class);
        }

        @Bean
        PractitionerPremiumService service(RefusingPremiums premiums) {
            ProviderDao providers = mock(ProviderDao.class);
            when(providers.getProvider("999997")).thenReturn(new Provider());
            when(providers.getProvider("999998")).thenReturn(new Provider());
            return new PractitionerPremiumService(premiums, providers);
        }
    }
}
