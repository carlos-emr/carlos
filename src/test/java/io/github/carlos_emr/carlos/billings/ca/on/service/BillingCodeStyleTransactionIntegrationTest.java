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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;
import javax.sql.DataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.CSSStylesDAO;
import io.github.carlos_emr.carlos.commn.dao.CSSStylesDaoImpl;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.CssStyle;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@DisplayName("Styles of the service codes and the codes that have them")
@SpringJUnitConfig(BillingCodeStyleTransactionIntegrationTest.Database.class)
@Tag("integration")
@Tag("billing")
class BillingCodeStyleTransactionIntegrationTest {

    @Autowired private BillingCodeStyleService styles;
    @Autowired private Codes codes;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext private EntityManager entityManager;
    private Integer first;
    private Integer second;

    @BeforeEach
    void setUp() {
        codes.setBroken(false);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            entityManager.createQuery("delete from BillingService").executeUpdate();
            entityManager.createQuery("delete from CssStyle").executeUpdate();
        });
        styles.add("First", "color:red;");
        styles.add("Second", "color:red;");
        first = styles.all().getFirst().getId();
        second = styles.all().getLast().getId();
        codes.persist(code("A001A", first));
        codes.persist(code("A007A", second));
        codes.persist(code("K005A", second));
    }

    @Test
    void shouldChangeOnlyTheChosenStyle_whenTwoHaveTheSameDeclarations() {
        assertThat(styles.change(second, "Changed", "color:blue;")).isTrue();

        assertThat(styles.all()).extracting(CssStyle::getId, CssStyle::getName, CssStyle::getStyle)
                .containsExactly(tuple(second, "Changed", "color:blue;"), tuple(first, "First", "color:red;"));
    }

    @Test
    void shouldDeleteTheStyle_andTakeItFromItsCodes() {
        assertThat(styles.delete(second)).isTrue();

        assertThat(styles.all()).extracting(CssStyle::getId).containsExactly(first);
        assertThat(stylesOfTheCodes()).containsExactly(first, null, null);
    }

    @Test
    @DisplayName("should keep the style and the codes if the codes cannot be changed")
    void shouldDeleteNothing_whenTheCodesCannotBeChanged() {
        codes.setBroken(true);

        assertThatThrownBy(() -> styles.delete(second)).hasMessage("FAKE database failure");

        assertThat(styles.all()).extracting(CssStyle::getId).containsExactly(first, second);
        assertThat(stylesOfTheCodes()).containsExactly(first, second, second);
    }

    @Test
    void shouldChangeNothing_whenTheStyleIsDeletedOrUnknown() {
        styles.delete(second);

        assertThat(styles.change(second, "Changed", "color:blue;")).isFalse();
        assertThat(styles.delete(second)).isFalse();
        assertThat(styles.delete(-1)).isFalse();
        assertThat(styles.change(null, "Changed", "color:blue;")).isFalse();

        assertThat(styles.all()).extracting(CssStyle::getName).containsExactly("First");
    }

    private List<Integer> stylesOfTheCodes() {
        return entityManager.createQuery("select b from BillingService b order by b.serviceCode", BillingService.class)
                .getResultList().stream().map(BillingService::getDisplayStyle).toList();
    }

    private static BillingService code(String serviceCode, Integer style) {
        BillingService code = new BillingService();
        code.setServiceCode(serviceCode);
        code.setDisplayStyle(style);
        return code;
    }

    /** The stored service codes, which can be made unchangeable. */
    static class Codes extends BillingServiceDaoImpl {

        private boolean isBroken;

        /** A method, because the test only has the proxy, whose fields are not those of the DAO. */
        public void setBroken(boolean isBroken) {
            this.isBroken = isBroken;
        }

        @Override
        public void clearDisplayStyle(Integer styleId) {
            super.clearDisplayStyle(styleId);
            if (isBroken) {
                throw new IllegalStateException("FAKE database failure");
            }
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Database {

        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("billing_code_style");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource, IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(BillingService.class.getName(), CssStyle.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        CSSStylesDAO cssStyles() {
            return new CSSStylesDaoImpl();
        }

        @Bean
        Codes codes() {
            return new Codes();
        }

        @Bean
        BillingCodeStyleService styles(CSSStylesDAO cssStyles, BillingServiceDao codes) {
            return new BillingCodeStyleService(cssStyles, codes);
        }
    }
}
