/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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

import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDaoImpl;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationPersister.Target;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService.ScopeLevel;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManagerFactory;

/**
 * The changes of a flowsheet as they are stored: each reaches only the rows of its clinic, provider or patient, and an undo
 * of several rows undoes all of them or none.
 *
 * @since 2026-12-31
 */
@DisplayName("The stored changes of a flowsheet")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = FlowSheetCustomizationPersisterIntegrationTest.Config.class)
@Tag("integration")
class FlowSheetCustomizationPersisterIntegrationTest {

    private static final Target CLINIC = new Target("tracker", ScopeLevel.CLINIC, null, "101");
    private static final Target PROVIDER = new Target("tracker", ScopeLevel.PROVIDER, null, "101");
    private static final Target PATIENT = new Target("tracker", ScopeLevel.PATIENT, 42, "101");

    @Autowired private FlowSheetCustomizationPersister changes;
    @Autowired private RefusingCustomizations customizations;
    @Autowired private JdbcTemplate jdbc;

    private MockedStatic<MeasurementTemplateFlowSheetConfig> templateLookup;

    @BeforeEach
    void startWithoutChanges() {
        // Only reads the XML of an item here. The flowsheets of the clinic are not under test.
        MeasurementTemplateFlowSheetConfig templates = mock(MeasurementTemplateFlowSheetConfig.class);
        when(templates.getItemFromString(anyString())).thenCallRealMethod();
        templateLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class);
        templateLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(templates);
        customizations.refuseAfter(Integer.MAX_VALUE);
        jdbc.update("DELETE FROM flowsheet_customization");
    }

    @AfterEach
    void release() {
        templateLookup.close();
    }

    private void store(String action, String provider, String patient) {
        jdbc.update("INSERT INTO flowsheet_customization (flowsheet, action, measurement, provider_no, demographic_no, archived)"
                + " VALUES ('tracker', ?, 'WT', ?, ?, false)", action, provider, patient);
    }

    private List<String> current() {
        return jdbc.queryForList("SELECT CONCAT(action, ' ', provider_no, '/', demographic_no) FROM flowsheet_customization"
                + " WHERE archived = false ORDER BY id", String.class);
    }

    @Test
    void shouldTakeBackOnlyTheOwnRows_whenAMeasurementIsShownAgain() {
        for (String patient : List.of("42", "42", "43")) {
            store("delete", "102", patient);
        }
        store("delete", "101", "43");
        store("update", "101", "42");

        assertThat(changes.restore(PATIENT, "WT").isBlocked()).isFalse();

        assertThat(current()).containsExactly("delete 102/43", "delete 101/43", "update 101/42");
    }

    @Test
    void shouldKeepAllRows_whenOneOfThemCannotBeRemoved() {
        store("delete", "101", "0");
        store("delete", "101", "0");
        customizations.refuseAfter(1);

        assertThatThrownBy(() -> changes.restore(PROVIDER, "WT")).hasMessage("FAKE failure");

        assertThat(current()).containsExactly("delete 101/0", "delete 101/0");
    }

    @Test
    void shouldKeepAllUpdates_whenOneOfThemCannotBeArchived() {
        store("update", "101", "0");
        store("update", "101", "0");
        customizations.refuseAfter(1);

        assertThatThrownBy(() -> changes.revert(PROVIDER, "WT")).hasMessage("FAKE failure");

        assertThat(current()).containsExactly("update 101/0", "update 101/0");
    }

    @Test
    void shouldRefuseTheProvider_whenTheClinicHidTheMeasurement() {
        store("delete", "", "0");
        store("delete", "101", "0");

        assertThat(changes.restore(PROVIDER, "WT").getBlockingLevel()).isEqualTo("clinic");
        assertThat(changes.hide(PATIENT, "WT").getBlockingLevel()).isEqualTo("clinic");

        assertThat(current()).containsExactly("delete /0", "delete 101/0");
    }

    @Test
    void shouldShowAMeasurementAgain_whenTheClinicHadHiddenIt() {
        changes.hide(CLINIC, "WT");
        assertThat(current()).containsExactly("delete /0");

        assertThat(changes.restore(CLINIC, "WT").isBlocked()).isFalse();

        assertThat(current()).isEmpty();
    }

    /** The row of an added measurement names the one that it follows. */
    private void storeAdded(String measurement, String after, String provider, String patient) {
        jdbc.update("INSERT INTO flowsheet_customization (flowsheet, action, measurement, payload, provider_no, demographic_no, archived)"
                + " VALUES ('tracker', 'add', ?, ?, ?, ?, false)", after, item(measurement), provider, patient);
    }

    private static String item(String measurement) {
        return "<item measurement_type=\"" + measurement + "\" display_name=\"FAKE\"/>";
    }

    @Test
    void shouldRefuseToAdd_whatAHigherLevelHasAdded() {
        storeAdded("WT", null, "", "0");
        storeAdded("BP", "HR", "101", "0");

        assertThat(changes.add(PROVIDER, "WT", item("WT"), "HR").getBlockingLevel()).isEqualTo("clinic");
        assertThat(changes.add(PATIENT, "WT", item("WT"), "HR").getBlockingLevel()).isEqualTo("clinic");
        assertThat(changes.add(PATIENT, "BP", item("BP"), "HR").getBlockingLevel()).isEqualTo("provider");

        assertThat(current()).containsExactly("add /0", "add 101/0");
    }

    @Test
    void shouldAdd_whatNoHigherLevelHasAdded() {
        storeAdded("BP", "WT", "", "0");
        storeAdded("WT", null, "102", "0");
        storeAdded("WT", null, "101", "43");
        jdbc.update("INSERT INTO flowsheet_customization (flowsheet, action, measurement, payload, provider_no, demographic_no, archived)"
                + " VALUES ('tracker', 'add', null, ?, '', '0', true)", item("WT"));

        assertThat(changes.add(PROVIDER, "WT", item("WT"), "BP").isBlocked()).as("the clinic added BP after WT").isFalse();
        assertThat(changes.add(CLINIC, "WT", item("WT"), null).isBlocked()).as("nothing is above the clinic").isFalse();

        assertThat(current()).containsExactly("add /0", "add 102/0", "add 101/43", "add 101/0", "add /0");
    }

    static class RefusingCustomizations extends FlowSheetCustomizationDaoImpl {
        private volatile int allowed = Integer.MAX_VALUE;

        public void refuseAfter(int changes) {
            allowed = changes;
        }

        private void count() {
            if (allowed-- <= 0) {
                throw new IllegalStateException("FAKE failure");
            }
        }

        @Override
        public boolean remove(Object id) {
            count();
            return super.remove(id);
        }

        @Override
        public void merge(AbstractModel<?> row) {
            count();
            super.merge(row);
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("flowsheet_changes");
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
            factory.setManagedTypes(PersistenceManagedTypes.of(FlowSheetCustomization.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        RefusingCustomizations customizations() {
            return new RefusingCustomizations();
        }

        @Bean
        FlowSheetCustomizationPersister changes(RefusingCustomizations customizations) {
            return new FlowSheetCustomizationPersister(customizations,
                    new FlowSheetCustomizationService(customizations, mock(SecurityInfoManager.class)));
        }
    }
}
