/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;
import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFavouriteDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFavourite;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingFavouriteForm;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A favourite with several rows, as an import from OSCAR 19 can bring, is changed as a whole or not at all. */
@SpringJUnitConfig(BillingFavouriteTransactionIntegrationTest.Database.class)
@Tag("integration")
@Tag("billing")
class BillingFavouriteTransactionIntegrationTest {

    private static final BillingFavouriteForm CHANGE = new BillingFavouriteForm("FAKE", "FAKE", List.of("A001A"),
            List.of("2"), List.of("1"), "250", "", "");

    @Autowired private BillingFavouriteService favourites;
    @Autowired private FavouriteRows rows;

    @BeforeEach
    void setUp() {
        rows.breakRow(null);
        rows.findCurrent().forEach(rows::remove);
        rows.persist(row());
        rows.persist(row());
    }

    @Test
    void shouldChangeAndDeleteEveryRow_forASharedName() {
        favourites.save(CHANGE, "999998");
        assertThat(rows.findCurrent()).extracting(BillingONFavourite::getServiceDx)
                .containsExactly("A001A|2|1|250|", "A001A|2|1|250|");

        favourites.delete("FAKE", "999998");
        assertThat(rows.findCurrent()).isEmpty();
    }

    @Test
    void shouldChangeNoRow_whenOneOfThemCannotBeStored() {
        rows.breakRow(rows.findCurrent().getLast().getId());

        assertThatThrownBy(() -> favourites.save(CHANGE, "999998")).hasMessage("FAKE database failure");
        assertThatThrownBy(() -> favourites.delete("FAKE", "999998")).hasMessage("FAKE database failure");

        assertThat(rows.findCurrent()).extracting(BillingONFavourite::getServiceDx)
                .containsExactly("B002B|1|1|", "B002B|1|1|");
    }

    private static BillingONFavourite row() {
        BillingONFavourite row = new BillingONFavourite();
        row.setName("FAKE");
        row.setServiceDx("B002B|1|1|");
        return row;
    }

    /** The stored favourites, of which one can be made unchangeable. */
    static class FavouriteRows extends BillingONFavouriteDao {

        private Integer broken;

        public void breakRow(Integer id) {
            broken = id;
        }

        @Override
        public void merge(AbstractModel<?> row) {
            if (row.getId().equals(broken)) {
                throw new IllegalStateException("FAKE database failure");
            }
            super.merge(row);
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Database {

        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("billing_favourite");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource, IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(BillingONFavourite.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        FavouriteRows favouriteRows() {
            return new FavouriteRows();
        }

        @Bean
        BillingFavouriteService favourites(BillingONFavouriteDao rows) {
            return new BillingFavouriteService(rows);
        }
    }
}
