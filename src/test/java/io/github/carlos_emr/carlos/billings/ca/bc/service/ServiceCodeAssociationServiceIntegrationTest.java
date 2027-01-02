/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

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

import io.github.carlos_emr.carlos.billing.CA.BC.dao.CtlServiceCodesDxCodesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingTrayFee;
import io.github.carlos_emr.carlos.billing.CA.BC.model.CtlServiceCodesDxCodes;
import io.github.carlos_emr.carlos.billings.ca.bc.data.ServiceCodeAssociation;
import io.github.carlos_emr.carlos.billings.ca.bc.data.SupServiceCodeAssocDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManagerFactory;

/**
 * The stored diagnoses and tray fees of the service codes.
 *
 * @since 2026-12-31
 */
@DisplayName("The stored associations of service codes")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = ServiceCodeAssociationServiceIntegrationTest.Config.class)
@Tag("integration")
@Tag("billing")
class ServiceCodeAssociationServiceIntegrationTest {

    @Autowired private ServiceCodeAssociationService associations;
    @Autowired private RefusingAssociations rows;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void startWithTwoServiceCodes() {
        rows.refuse(null);
        for (String table : List.of("ctl_servicecodes_dxcodes", "billing_trayfees", "billingservice")) {
            jdbc.update("DELETE FROM " + table);
        }
        store("00100", "250");
        store("11000", "401");
        store("00100", "401");
    }

    private void store(String serviceCode, String dxCode) {
        jdbc.update("INSERT INTO ctl_servicecodes_dxcodes (service_code, dxcode) VALUES (?, ?)", serviceCode, dxCode);
    }

    private static ServiceCodeAssociation association(String serviceCode, String... dxCodes) {
        return new ServiceCodeAssociation(serviceCode, List.of(dxCodes));
    }

    @Test
    void shouldListEachServiceCodeOnce_withAllItsDiagnoses() {
        assertThat(associations.all()).containsExactly(association("00100", "250", "401"), association("11000", "401"));
        assertThat(associations.find("11000")).contains(association("11000", "401"));
        assertThat(associations.find("99999")).isEmpty();
    }

    @Test
    void shouldReplaceTheDiagnoses_ofOneServiceCode() {
        associations.replace(association("00100", "780"));

        assertThat(associations.all()).containsExactlyInAnyOrder(association("00100", "780"), association("11000", "401"));
    }

    @Test
    void shouldKeepTheOldDiagnoses_whenANewOneCannotBeStored() {
        rows.refuse("780");

        var refused = association("00100", "250", "780");
        assertThatThrownBy(() -> associations.replace(refused)).hasMessage("FAKE failure");

        assertThat(associations.find("00100")).contains(association("00100", "250", "401"));
    }

    @Test
    void shouldAddAndRemove_aServiceCode() {
        associations.add(association("99999", "250", "401"));
        assertThat(associations.find("99999")).contains(association("99999", "250", "401"));

        associations.remove("99999");
        associations.remove("99999");

        assertThat(associations.find("99999")).isEmpty();
        assertThat(associations.all()).hasSize(2);
    }

    @Test
    void shouldGiveAProcedureOneTrayFee_untilItIsRemoved() {
        for (String code : List.of("00100", "11000", "12000")) {
            jdbc.update("INSERT INTO billingservice (service_code, region, gstFlag, sliFlag) VALUES (?, 'BC', false, false)", code);
        }

        associations.saveTrayFee("00100", "11000");
        associations.saveTrayFee("00100", "12000");

        assertThat(associations.trayFees(0).getRows()).singleElement().satisfies(row -> {
            assertThat(row).containsEntry(SupServiceCodeAssocDAO.KEY_BILLING_SERVICE_NO, "00100")
                    .containsEntry(SupServiceCodeAssocDAO.KEY_BILLING_SERVICE_TRAY_NO, "12000");
            int id = Integer.parseInt(row.get(SupServiceCodeAssocDAO.KEY_ID));
            associations.removeTrayFee(id);
            associations.removeTrayFee(id);
        });
        assertThat(associations.trayFees(0).getRows()).isEmpty();
    }

    /** Fails when it has to store one diagnosis. */
    static class RefusingAssociations extends CtlServiceCodesDxCodesDao {
        private volatile String refused;

        public void refuse(String dxCode) {
            refused = dxCode;
        }

        @Override
        public void persist(AbstractModel<?> row) {
            if (((CtlServiceCodesDxCodes) row).getDxCode().equals(refused)) {
                throw new IllegalStateException("FAKE failure");
            }
            super.persist(row);
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("bc_code_assoc");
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
            factory.setManagedTypes(PersistenceManagedTypes.of(CtlServiceCodesDxCodes.class.getName(),
                    BillingTrayFee.class.getName(), BillingService.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        RefusingAssociations rows() {
            return new RefusingAssociations();
        }

        @Bean
        SupServiceCodeAssocDAO trayFees() {
            return new SupServiceCodeAssocDAO();
        }

        @Bean
        ServiceCodeAssociationService associations(RefusingAssociations rows, SupServiceCodeAssocDAO trayFees) {
            return new ServiceCodeAssociationService(rows, trayFees, mock(BillingServiceDao.class), mock(DiagnosticCodeDao.class));
        }
    }
}
