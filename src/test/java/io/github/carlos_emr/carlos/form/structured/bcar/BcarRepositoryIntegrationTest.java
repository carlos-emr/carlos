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
package io.github.carlos_emr.carlos.form.structured.bcar;

import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarLayout.Coordinate;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarSnapshot.Key;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarSnapshot.Stored;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.BCAR2020FormSaveService;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A failed receipt must roll back the header and both child groups, including batches already flushed by JPA. */
@Tag("integration")
@Tag("form")
@ContextConfiguration(locations = "classpath:test-context-bcar2020.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BcarRepositoryIntegrationTest extends CarlosTestBase {
    @Autowired private FormBCAR2020Dao versions;
    @Autowired private FormBCAR2020DataDao data;
    @Autowired private FormBCAR2020TextDao text;
    @Autowired private SecurityInfoManager security;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private BCAR2020FormSaveService legacy;

    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;

    @Test void legacySaveCannotReplaceANewerNativeRevision() {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        var repository = new BcarRepository(versions, data, text, security);
        var address = new Key(new Coordinate(0, "t_patientAddress"), false);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            status.setRollbackOnly();
            int patient = 6125;
            em.createNativeQuery("""
                    INSERT INTO demographic (demographic_no, first_name, last_name, sex)
                    VALUES (6125, 'BC-AR', 'Synthetic', 'F')
                    """).executeUpdate();
            int opened = repository.append(patient, "999997",
                    Map.of(address, new Stored("999997", Instant.EPOCH, "Previous")));
            int latest = repository.append(patient, "999998",
                    Map.of(address, new Stored("999998", Instant.EPOCH, "Native edit")));
            em.flush();
            em.clear();
            for (int source : List.of(opened, 0)) {
                assertThatThrownBy(() -> legacy.saveVersion(actor, source, patient, 1,
                        Map.of("t_patientAddress", "Stale edit"), true)).isInstanceOf(RehabSubmission.Stale.class);
            }
            assertThat(versions.getLatestActiveFormIdByDemographic(patient)).isEqualTo(latest);
            assertThat(repository.rows(latest).get(address).text()).isEqualTo("Native edit");
        });
    }

    @Test void appendingAClearKeepsTheUndatedSourceAndBothKindsOfUnmappedChildren() {
        var repository = new BcarRepository(versions, data, text, security);
        var address = new Coordinate(0, "t_patientAddress");
        var field = new Field("t_patientAddress_2", Kind.TEXT, 2, false, null, List.of());
        var layout = new BcarLayout(Map.of(field.key(), new BcarLayout.Binding(field, address)),
                Map.of(2, List.of()), new BcarWorkflow(List.of(), Map.of(), Map.of(), Map.of(2, Map.of()), Map.of()));
        var edited = Instant.parse("2020-02-02T12:00:00Z");
        var prose = "  É\r\n" + "Imported text ".repeat(30);
        var original = Map.of(
                new Key(address, false), new Stored("999997", edited, "Original address"),
                new Key(new Coordinate(2, "t_legacy"), false), new Stored("", edited, ""),
                new Key(new Coordinate(6, "mt_legacy"), true), new Stored("999996", edited, prose));
        int patient = 6124;
        var chart = new Properties();
        chart.setProperty("demographic_no", Integer.toString(patient));
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            status.setRollbackOnly();
            int source = repository.append(patient, "999997", original);
            // Imported parent creation dates may be SQL NULL even though new rows receive a date.
            versions.find(source).setFormCreated(null);
            em.flush();
            em.clear();
            var snapshot = BcarSnapshot.project(layout, patient, source, source, "", "999997", original, chart);
            var updated = snapshot.apply(layout, 2, Map.of(field.key(), ""), "999998");
            int next = repository.append(patient, "999998", updated);
            assertThat(next).isNotEqualTo(source);
            em.clear();
            assertThat(versions.find(source).getFormCreated()).isNull();
            assertThat(versions.find(next).getFormCreated()).isNotNull();
            for (int id : List.of(source, next)) {
                assertThat(data.findFields(id)).hasSize(2);
                var global = data.findFieldForPage(id, 2, address.name());
                assertThat(global.getPageNo()).isZero();
                assertThat(global.getValue()).isEqualTo(id == source ? "Original address" : "");
                assertThat(global.getProviderNo()).isEqualTo(id == source ? "999997" : "999998");
                var blank = data.findFieldForPage(id, 2, "t_legacy");
                assertThat(blank.getValue()).isEmpty();
                assertThat(blank.getProviderNo()).isEmpty();
                assertThat(blank.getFieldEdited().toInstant()).isEqualTo(edited);
                assertThat(text.findFields(id)).singleElement().satisfies(row -> {
                    assertThat(row.getValue()).isEqualTo(prose);
                    assertThat(row.getProviderNo()).isEqualTo("999996");
                    assertThat(row.getFieldEdited().toInstant()).isEqualTo(edited);
                });
            }
        });
    }

    @Test void undatedAnswersCopyExactlyUntilTheSpecificAnswerIsEdited() {
        var repository = new BcarRepository(versions, data, text, security);
        var ordinary = new Key(new Coordinate(2, "t_legacy"), false);
        var narrative = new Key(new Coordinate(6, "mt_legacy"), true);
        var old = new Stored("999997", Instant.parse("2020-02-02T12:00:00Z"), "  Original  ");
        int patient = 6125;
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            status.setRollbackOnly();
            int source = repository.append(patient, "999997", Map.of(ordinary, old, narrative, old));
            // The H2 fixture models a MariaDB zero TIMESTAMP as the null exposed by its JDBC driver.
            for (String table : List.of("formBCAR2020Data", "formBCAR2020Text")) {
                assertThat(em.createNativeQuery("UPDATE " + table + " SET field_edited = NULL WHERE form_id = :id")
                        .setParameter("id", source).executeUpdate()).isOne();
            }
            em.clear();
            var rows = repository.rows(source);
            assertThat(rows).hasSize(2);
            var undated = new Stored("999997", null, old.text(), source);
            assertThat(rows.values()).containsOnly(undated);
            var props = new Properties();
            props.setProperty("demographic_no", Integer.toString(patient));
            var field = new Field("t_legacy", Kind.TEXT, 2, false, null, List.of());
            var layout = new BcarLayout(Map.of(field.key(), new BcarLayout.Binding(field, ordinary.at())),
                    Map.of(2, List.of()), new BcarWorkflow(List.of(), Map.of(), Map.of(), Map.of(2, Map.of()), Map.of()));
            var snapshot = BcarSnapshot.project(layout, patient, source, source, "", "999997", rows, props);
            assertThat(snapshot.fingerprint(2)).isNotBlank();
            int next = repository.append(patient, "999998", rows);
            assertThat(repository.rows(next).values()).containsOnly(new Stored("999997", null, old.text(), next));
            int changed = repository.append(patient, "999998", snapshot.apply(layout, 2, Map.of("t_legacy", "Edit"), "999998"));
            var updated = repository.rows(changed);
            assertThat(updated.get(ordinary).edited()).isNotNull();
            assertThat(updated.get(ordinary).text()).isEqualTo("Edit");
            assertThat(updated).containsEntry(narrative, new Stored("999997", null, old.text(), changed));
            assertThat(repository.rows(source)).isEqualTo(rows);
            int otherChart = repository.append(patient + 1, "999998", Map.of());
            assertThatThrownBy(() -> versions.copyUndatedField(patient, source, otherChart, 2, "t_legacy", false))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(repository.rows(otherChart)).isEmpty();
        });
    }

    @Test void rollsBackBothChildTablesAfterAReceiptFailure() {
        var tx = new TransactionTemplate(transactions);
        var repository = new BcarRepository(versions, data, text, security);
        int patient = 6123;
        Integer before = tx.execute(status -> versions.getLatestActiveFormIdByDemographic(patient));
        var candidate = new HashMap<Key, Stored>();
        for (int i = 1; i <= 55; i++) {
            var original = new Stored("999997", Instant.parse("2020-02-02T12:00:00Z"), "  original  " + i);
            candidate.put(new Key(new Coordinate(2, "t_saved" + i), false), original);
            candidate.put(new Key(new Coordinate(6, "mt_saved" + i), true), original);
        }
        var attempted = new AtomicInteger();
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            int id = repository.append(patient, "999998", candidate);
            attempted.set(id);
            assertThat(versions.getLatestActiveFormIdByDemographic(patient)).isEqualTo(id);
            assertThat(data.findFields(id)).hasSize(55);
            assertThat(text.findFields(id)).hasSize(55);
            throw new IllegalStateException("Simulated receipt failure");
        })).isInstanceOf(IllegalStateException.class).hasMessage("Simulated receipt failure");

        tx.executeWithoutResult(status -> {
            assertThat(versions.getLatestActiveFormIdByDemographic(patient)).isEqualTo(before);
            assertThat(versions.find(attempted.get())).isNull();
            assertThat(data.findFields(attempted.get())).isEmpty();
            assertThat(text.findFields(attempted.get())).isEmpty();
        });
    }
}
