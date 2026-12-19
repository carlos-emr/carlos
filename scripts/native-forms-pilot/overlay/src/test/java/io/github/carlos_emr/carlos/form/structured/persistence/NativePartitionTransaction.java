/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.persistence;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.form.NativeFormArchive;
import io.github.carlos_emr.carlos.form.structured.row.NativeWideVisitAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real Spring ledger, Hibernate DAO, adapter and MariaDB session with a synthetic authenticated clinician. */
public final class NativePartitionTransaction {
    private static final int CHART = 555005;
    private NativePartitionTransaction() {}

    @EnableTransactionManagement
    static class Transactions {}

    public static void verify(DataSource dataSource, Definition d, int source, boolean bcHistory) {
        var jdbc = new JdbcTemplate(dataSource);
        var security = new Security();
        security.setSecurityNo(jdbc.queryForObject("SELECT security_no FROM security WHERE provider_no='999998'", Integer.class));
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInSecurity()).thenReturn(security);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        var access = mock(SecurityInfoManager.class);
        when(access.hasPrivilege(actor, "_form", "r", "555005")).thenReturn(true);
        when(access.hasPrivilege(actor, "_form", "w", "555005")).thenReturn(true);
        when(access.hasPrivilege(actor, "_demographic", "r", "555005")).thenReturn(true);
        when(access.isAllowedAccessToPatientRecord(actor, CHART)).thenReturn(true);
        var patients = mock(DemographicManager.class);
        var chart = new Demographic();
        chart.setDemographicNo(CHART);
        chart.setFirstName("Sam");
        chart.setLastName("DEMO");
        chart.setSex("F");
        chart.setYearOfBirth("2026");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("16");
        when(patients.getDemographic(actor, CHART)).thenReturn(chart);
        try (var context = new AnnotationConfigApplicationContext(); var beans = mockStatic(SpringUtils.class);
             var archive = mockStatic(NativeFormArchive.class)) {
            context.register(Transactions.class, NativeFormLedger.class, NativeFormLedgerDao.class);
            context.registerBean(SecurityInfoManager.class, () -> access);
            context.registerBean("entityManagerFactory", LocalContainerEntityManagerFactoryBean.class, () -> {
                var factory = new LocalContainerEntityManagerFactoryBean();
                factory.setDataSource(dataSource);
                factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
                factory.setPackagesToScan(NativeFormLedger.class.getPackageName());
                return factory;
            });
            context.registerBean(JpaTransactionManager.class,
                    () -> new JpaTransactionManager(context.getBean(EntityManagerFactory.class)));
            context.refresh();
            var tx = context.getBean(JpaTransactionManager.class);
            var ledger = context.getBean(NativeFormLedger.class);
            beans.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(dataSource);
            beans.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(tx);
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(access);
            beans.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(patients);
            var adapter = assertInstanceOf(NativeWideVisitAdapter.class, d.adapter());
            assertThrows(SecurityException.class, () -> adapter.open(actor, d, 555006, source, d.view()));
            var baseline = adapter.open(actor, d, CHART, source, d.view());
            assertFalse(baseline.readOnly());
            assertEquals(bcHistory, baseline.context().containsKey("historicalAnswers"));
            var changes = Map.of("p1_pConcern1w", "History round trip", "p4_pConcern24m", "Suivi");
            var command = new NativeFormLedger.Command(UUID.randomUUID(), d.table(), CHART, source, d.release(), changes);
            assertThrows(IllegalStateException.class, () -> adapter.save(actor, d, CHART, source, baseline.fingerprint(), changes));
            new TransactionTemplate(tx).executeWithoutResult(status -> {
                status.setRollbackOnly();
                int id = ledger.save(actor, command, adapter.childTables(),
                        () -> adapter.save(actor, d, CHART, source, baseline.fingerprint(), changes));
                assertTrue(id > source);
                assertEquals(id, ledger.replay(actor, command.editor(), CHART, source, changes).orElseThrow());
                assertEquals(id, ledger.save(actor, command, adapter.childTables(), () -> fail("Duplicate append")));
                assertEquals(d.release(), ledger.provenance(actor, d.table(), CHART, id).orElseThrow());
                var reopened = adapter.open(actor, d, CHART, id, d.view());
                assertEquals("History round trip", reopened.values().columns().get("p1_pConcern1w"));
                assertEquals("Suivi", reopened.values().columns().get("p4_pConcern24m"));
                assertEquals(baseline.context().get("historicalAnswers"), reopened.context().get("historicalAnswers"));
                assertTrue(adapter.open(actor, d, CHART, source, d.view()).readOnly());
            });
            assertTrue(ledger.replay(actor, command.editor(), CHART, source, changes).isEmpty());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM native_rourke2009", Integer.class));
            assertEquals(baseline.fingerprint(), adapter.open(actor, d, CHART, source, d.view()).fingerprint());
            archive.when(NativeFormArchive::enabled).thenReturn(true);
            var locked = adapter.open(actor, d, CHART, source, d.view());
            assertTrue(locked.readOnly());
            assertTrue(locked.context().get("launchWarnings").toString().contains("XML archive"));
            assertTrue(adapter.open(actor, d, CHART, 0, d.view()).readOnly());
            assertThrows(StorageUnavailable.class, () -> ledger.save(actor, command, adapter.childTables(),
                    () -> adapter.save(actor, d, CHART, source, baseline.fingerprint(), changes)));
            assertTrue(ledger.replay(actor, command.editor(), CHART, source, changes).isEmpty());
        }
    }
}
