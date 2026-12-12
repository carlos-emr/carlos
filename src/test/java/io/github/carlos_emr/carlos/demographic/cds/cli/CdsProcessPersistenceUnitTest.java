/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.demographic.cds.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard;
import io.github.carlos_emr.carlos.temporal.TemporalRehearsal;
import jakarta.persistence.EntityManagerFactory;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class CdsProcessPersistenceUnitTest {
    private static Properties configuration() {
        var settings = new Properties();
        settings.setProperty("db_uri", "jdbc:mariadb://localhost:3306/");
        settings.setProperty("db_driver", "org.mariadb.jdbc.Driver");
        settings.setProperty("db_name", "cds_" + UUID.randomUUID());
        settings.setProperty("db_username", "sa");
        settings.setProperty("db_password", UUID.randomUUID().toString());
        return settings;
    }

    @Test
    void shouldUseTheStandalonePropertiesOnUnpooledRehearsalConnections() throws Exception {
        var settings = configuration();
        settings.setProperty("db_default_use_information_schema", "true");
        var config = mock(TemporalRehearsal.class);
        try (var rehearsal = mockStatic(TemporalRehearsal.class)) {
            rehearsal.when(TemporalRehearsal::enabled).thenReturn(true);
            rehearsal.when(TemporalRehearsal::configured).thenReturn(config);
            var driver = mock(java.sql.Driver.class);
            var connection = mock(java.sql.Connection.class);
            org.mockito.Mockito.when(driver.connect(any(), any())).thenReturn(connection);
            try (var pool = CdsProcessPersistence.dataSource(settings)) {
                pool.setDriver(driver);
                try (var lease = pool.openUnpooledCdsMaintenanceConnection()) {
                    assertThat(lease).isSameAs(connection);
                    verify(config).verify(same(lease), same(settings), eq(false));
                    verify(config).requireVerifiedRun(lease);
                    assertThat(pool.getNumActive()).isZero();
                }
                verify(connection).close();
                var ordinary = mock(java.sql.Connection.class);
                org.mockito.Mockito.when(driver.connect(any(), any())).thenReturn(ordinary, connection);
                try (var admission = mockStatic(CdsJdbcAdmissionGuard.class)) {
                    var permit = mock(CdsJdbcAdmissionGuard.OrdinaryAdmissionLease.class);
                    admission.when(() -> CdsJdbcAdmissionGuard.ordinaryLease(ordinary, null)).thenReturn(permit);
                    try (var lease = pool.acquireOrdinaryAdmissionLease()) {
                        assertThat(lease).isSameAs(permit);
                        verify(config).verify(same(ordinary), same(settings), eq(false));
                        verify(config).requireVerifiedRun(ordinary);
                    }
                }
                var refused = new java.sql.SQLException("mismatched session");
                org.mockito.Mockito.doThrow(refused).when(config).requireVerifiedRun(connection);
                assertThatThrownBy(pool::acquireOrdinaryAdmissionLease).isSameAs(refused);
                verify(connection, org.mockito.Mockito.times(2)).close();
            }
        }
    }

    @Test
    void shouldRetainValidationOnlyAndStrictSessionInitializationWhenDisabled() throws Exception {
        var settings = configuration();
        try (var pool = CdsProcessPersistence.dataSource(settings)) {
            assertThat(pool.isBoundedCdsConnections()).isTrue();
            assertThat(pool.getConnectionInitSqls()).anyMatch(sql -> sql.contains("STRICT_ALL_TABLES"));
            assertThat(CdsProcessPersistence.schemaGate(pool, settings)).isNotNull();
            assertThat(CdsProcessPersistence.admissionInitializer(pool)).isNotNull();
            var factory = CdsProcessPersistence.entityManagerFactory(pool, settings);
            assertThat(factory.getJpaPropertyMap()).containsEntry("hibernate.hbm2ddl.auto", "none");
            assertThat(CdsProcessPersistence.transactionManager(mock(EntityManagerFactory.class))).isNotNull();
        }
        settings.setProperty("db_default_use_information_schema", " ");
        try (var pool = CdsProcessPersistence.dataSource(settings)) {
            assertThat(pool.getMaxTotal()).isEqualTo(4);
        }
        settings.setProperty("db_password", " ");
        assertThatThrownBy(() -> CdsProcessPersistence.dataSource(settings))
                .hasMessage("CDS_DATABASE_CONFIGURATION_REQUIRED");
        settings.remove("db_password");
        assertThatThrownBy(() -> CdsProcessPersistence.dataSource(settings))
                .hasMessage("CDS_DATABASE_CONFIGURATION_REQUIRED");
    }
}
