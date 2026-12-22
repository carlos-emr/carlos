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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Command;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Conflict;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.ImportSource;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.ImportedRow;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Release;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Exercises the production migration and Spring proxies with independent commits. The default
 * database is in-memory H2. To run against a disposable MariaDB container, publish its port on
 * loopback, supply -Dnative.forms.test.mariadb.port and set NATIVE_FORMS_TEST_PASSWORD.
 * Each test uses its own synthetic schema. Remove the disposable container after the suite.
 */
@Tag("integration")
@Tag("dao")
@Tag("form")
class NativeFormLedgerIntegrationTest {
    private static final String TABLE = "formExample";
    private static final Release RELEASE = new Release("example", "legacy", "1f".repeat(32));
    private static final Release REPLACEMENT = new Release("example", "legacy", "2e".repeat(32));
    private static final Map<String, String> POST = Map.of("action", "Save", "answer", "  é\n👋  ");
    private final Command command = new Command(UUID.randomUUID(), TABLE, 11, 0, RELEASE, POST);
    private final SecurityInfoManager privileges = mock(SecurityInfoManager.class);
    private final LoggedInInfo actor = actor(78, "124");
    private final String mariaDbPort = System.getProperty("native.forms.test.mariadb.port");
    private final DataSource dataSource = database();
    private final JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    private AnnotationConfigApplicationContext context;
    private NativeFormLedger ledger;
    private OriginalFormTable originals;

    @EnableTransactionManagement
    static class Transactions {}

    private DataSource database() {
        String schema = "ledger" + UUID.randomUUID().toString().replace("-", "");
        if (mariaDbPort == null) {
            return new DriverManagerDataSource("jdbc:h2:mem:" + schema + ";DB_CLOSE_DELAY=-1;MODE=MariaDB");
        }
        int port = Integer.parseInt(mariaDbPort);
        return new DriverManagerDataSource("jdbc:mariadb://127.0.0.1:" + port + "/" + schema
                + "?createDatabaseIfNotExist=true", "root", System.getenv("NATIVE_FORMS_TEST_PASSWORD"));
    }

    @BeforeEach
    void start() {
        when(privileges.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(privileges.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        new ResourceDatabasePopulator(new FileSystemResource(
                "database/mysql/migration/common/V1.0.59.100__native_form_ledger.sql")).execute(dataSource);
        jdbc.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)");
        jdbc.update("INSERT INTO demographic VALUES (11), (12)");
        jdbc.execute("CREATE TABLE formExample (id INT PRIMARY KEY, demographic_no INT NOT NULL)");
        openContext();
    }

    private void openContext() {
        context = new AnnotationConfigApplicationContext();
        context.register(Transactions.class, NativeFormLedger.class, NativeFormLedgerDao.class);
        context.registerBean(SecurityInfoManager.class, () -> privileges);
        originals = mock(OriginalFormTable.class);
        context.registerBean(OriginalFormTable.class, () -> originals);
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
        ledger = context.getBean(NativeFormLedger.class);
    }

    @AfterEach
    void close() {
        if (context != null) context.close();
        if (mariaDbPort == null) jdbc.execute("SHUTDOWN");
    }

    @Test
    void repeatingTheMigrationPreservesTheReceiptAndCompletesMissingNoteStorage() {
        ledger.save(actor, command, () -> append(51));
        jdbc.execute("DROP TABLE native_form_note");
        var migration = new ResourceDatabasePopulator(new FileSystemResource(
                "database/mysql/migration/common/V1.0.59.100__native_form_ledger.sql"));
        migration.execute(dataSource);
        migration.execute(dataSource);
        assertThat(ledger.provenance(actor, TABLE, 11, 51)).contains(RELEASE);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM native_form_note", Integer.class)).isZero();
    }

    @Test
    void installationSafeguardIncludesPinnedTablesAfterRestartAndFailsClosedOnLookupFailure() {
        assertThat(ledger.hasReferences(TABLE)).isFalse();
        ledger.save(actor, command, () -> append(51));
        context.close();
        openContext();
        assertThat(ledger.hasReferences(TABLE)).isTrue();
        assertThat(ledger.hasReferences("formOther")).isFalse();
        assertThat(ledger.hasReferences(TABLE, 11, 51)).isTrue();
        assertThat(ledger.hasReferences(TABLE, 11, 0)).isTrue();
        assertThat(ledger.hasReferences(TABLE, 11, 50)).isFalse();
        assertThat(ledger.hasReferences(TABLE, 12, 0)).isFalse();
        assertThat(ledger.hasReferences(TABLE, 12, 51)).isFalse();
        assertThatThrownBy(() -> ledger.hasReferences(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ledger.hasReferences("invalid table")).isInstanceOf(IllegalArgumentException.class);
        jdbc.execute("ALTER TABLE native_form_ledger RENAME TO unavailable_ledger");
        assertThatThrownBy(() -> ledger.hasReferences(TABLE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void lostResponseAfterRestartRecoversExactSaveWithoutAdapterOrPackage() {
        assertThat(ledger.replay(actor, command.editor(), 11, 0, POST)).isEmpty();
        assertThat(ledger.save(actor, command, () -> append(51))).isEqualTo(51);
        context.close();
        openContext();
        var copy = Map.of("answer", "  é\n👋  ", "action", "Save");
        assertThat(ledger.replay(actor, command.editor(), 11, 0, copy)).hasValue(51);
        assertThat(ledger.save(actor, command, () -> append(52))).isEqualTo(51);
        assertThat(ledger.provenance(actor, TABLE, 11, 51)).contains(RELEASE);
        assertThat(ledger.provenance(actor, TABLE, 12, 51)).isEmpty();
        assertThat(ledger.provenance(actor, "formOther", 11, 51)).isEmpty();
        assertThat(formCount()).isOne();
        assertThat(command.toString()).doesNotContain(POST.get("answer"), command.editor().toString());
    }

    @Test
    void shouldAppendNothing_whenTheFormsEngineKeepsTheTable() {
        ledger.save(actor, command, () -> append(51));
        doThrow(new io.github.carlos_emr.carlos.form.structured.service.RehabSubmission.Stale()).when(originals).requireWritable(TABLE);
        var next = new Command(UUID.randomUUID(), TABLE, 11, 51, RELEASE, POST);

        assertThatThrownBy(() -> ledger.save(actor, next, () -> append(52)))
                .isInstanceOf(io.github.carlos_emr.carlos.form.structured.service.RehabSubmission.Stale.class);

        assertThat(formCount()).isOne();
        assertThat(ledger.save(actor, command, () -> append(53))).as("the answer to a repeated request of an earlier save").isEqualTo(51);
    }

    @Test
    void rejectsReusedEditorWithChangedPayloadOperationSourceRouteOrManifest() {
        ledger.save(actor, command, () -> append(51));
        var editor = command.editor();
        for (var edit : java.util.List.of(Map.of("action", "Save", "answer", "é\n👋"),
                Map.of("action", "Print", "answer", POST.get("answer")), Map.of("action", "Save"))) {
            assertThatThrownBy(() -> ledger.replay(actor, editor, 11, 0, edit))
                    .isInstanceOf(Conflict.class).hasMessageNotContaining(POST.get("answer"));
        }
        assertThatThrownBy(() -> ledger.replay(actor, editor, 11, 51, POST)).isInstanceOf(Conflict.class);
        var other = new Command(editor, "formOther", 11, 0, RELEASE, POST);
        var replacement = new Command(editor, TABLE, 11, 0, REPLACEMENT, POST);
        assertThatThrownBy(() -> ledger.save(actor, other, () -> append(52))).isInstanceOf(Conflict.class);
        assertThatThrownBy(() -> ledger.save(actor, replacement, () -> append(52))).isInstanceOf(Conflict.class);
        jdbc.update("UPDATE native_form_ledger SET manifest_sha256 = ?", new byte[32]);
        assertThatThrownBy(() -> ledger.replay(actor, editor, 11, 0, POST)).isInstanceOf(Conflict.class);
        assertThat(formCount()).isOne();
    }

    @Test
    void deniesSwappedAccountProviderChartAndRevokedAccessOnRecovery() {
        ledger.save(actor, command, () -> append(51));
        var editor = command.editor();
        for (var other : java.util.List.of(actor(79, "124"), actor(78, "999"))) {
            assertThatThrownBy(() -> ledger.replay(other, editor, 11, 0, POST))
                    .isInstanceOf(SecurityException.class);
        }
        assertThatThrownBy(() -> ledger.replay(actor, editor, 12, 0, POST))
                .isInstanceOf(SecurityException.class);
        when(privileges.hasPrivilege(actor, "_form", "w", "11")).thenReturn(false);
        assertThatThrownBy(() -> ledger.replay(actor, editor, 11, 0, POST))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> ledger.save(actor, command, () -> append(52))).isInstanceOf(SecurityException.class);
        when(privileges.isAllowedAccessToPatientRecord(actor, 11)).thenReturn(false);
        assertThatThrownBy(() -> ledger.provenance(actor, TABLE, 11, 51)).isInstanceOf(SecurityException.class);
        assertThat(formCount()).isOne();
    }

    @Test
    void rollbackAfterAdapterOrReceiptFailureAllowsRetryAndNeverReturnsFalseSuccess() {
        assertThatThrownBy(() -> ledger.save(actor, command, () -> {
            append(51);
            throw new IllegalStateException("Adapter failed");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(formCount()).isZero();
        assertThat(ledger.replay(actor, command.editor(), 11, 0, POST)).isEmpty();
        jdbc.execute("ALTER TABLE native_form_ledger ADD CONSTRAINT reject_receipt CHECK (record_id <> 51)");
        assertThatThrownBy(() -> ledger.save(actor, command, () -> append(51)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ledger SQL error");
        assertThat(formCount()).isZero();
        assertThat(ledger.replay(actor, command.editor(), 11, 0, POST)).isEmpty();
        assertThat(ledger.save(actor, command, () -> append(52))).isEqualTo(52);
        assertThat(formCount()).isOne();
    }

    @Test
    void bindsVerifiedImportsWithoutWritingTheOriginalOrSilentlyRepinning() {
        append(51);
        var original = new ImportedRow(TABLE, 11, 51, RELEASE, ImportSource.OSCAR19);
        assertThat(ledger.provenance(actor, TABLE, 11, 51)).isEmpty();
        assertThatThrownBy(() -> ledger.bindImported(actor, original, row -> false)).isInstanceOf(Conflict.class);
        assertThat(ledger.provenance(actor, TABLE, 11, 51)).isEmpty();
        assertThat(ledger.bindImported(actor, original, this::verified)).isTrue();
        assertThat(ledger.hasReferences(TABLE)).isTrue();
        assertThat(ledger.bindImported(actor, original, this::verified)).isFalse();
        var replacement = new ImportedRow(TABLE, 11, 51, REPLACEMENT, ImportSource.OSCAR19);
        assertThatThrownBy(() -> ledger.bindImported(actor, replacement, row -> true)).isInstanceOf(Conflict.class);
        var other = new Command(UUID.randomUUID(), TABLE, 11, 51, REPLACEMENT, POST);
        assertThatThrownBy(() -> ledger.save(actor, other, () -> append(52))).isInstanceOf(Conflict.class);
        assertThat(ledger.provenance(actor, TABLE, 11, 51)).contains(RELEASE);
        assertThat(formCount()).isOne();
        var valid = new Command(UUID.randomUUID(), TABLE, 11, 51, RELEASE, POST);
        assertThat(ledger.save(actor, valid, () -> append(52))).isEqualTo(52);
        assertThat(jdbc.queryForList("""
                SELECT lastUpdateUser FROM native_form_ledger WHERE lastUpdateDate IS NOT NULL ORDER BY record_id
                """, String.class)).containsExactly("124", "124");
        assertThat(ledger.provenance(actor, TABLE, 11, 52)).contains(RELEASE);
    }

    @Test
    void verifiesEveryParticipatingTableBeforeCallingTheWriter() {
        jdbc.execute("CREATE TABLE form_boolean_value (id INT PRIMARY KEY)");
        jdbc.execute("CREATE TABLE formBCAR2020Data (id INT PRIMARY KEY)");
        jdbc.execute("CREATE TABLE formBCAR2020Text (id INT PRIMARY KEY)");
        jdbc.execute("CREATE VIEW invalidArchive AS SELECT id FROM formExample");
        var participants = Set.of("form_boolean_value", "native_form_note", "formBCAR2020Data", "formBCAR2020Text");
        for (String invalid : Set.of("missingArchive", "invalidArchive")) {
            var withArchive = new java.util.HashSet<>(participants);
            withArchive.add(invalid);
            expectStorageRejection(withArchive);
        }
        var invalidTargets = Set.of("not a table");
        assertThatThrownBy(() -> ledger.save(actor, command, invalidTargets, () -> append(51)))
                .isInstanceOf(IllegalArgumentException.class);
        if (mariaDbPort != null) {
            jdbc.execute("ALTER TABLE form_boolean_value ENGINE=Aria");
            expectStorageRejection(participants);
            jdbc.execute("ALTER TABLE form_boolean_value ENGINE=InnoDB");
            jdbc.execute("ALTER TABLE formExample ENGINE=MyISAM");
            expectStorageRejection(participants);
            jdbc.execute("ALTER TABLE formExample ENGINE=InnoDB");
        }
        assertThat(ledger.save(actor, command, participants, () -> append(51))).isEqualTo(51);
        assertThat(formCount()).isOne();
    }

    private void expectStorageRejection(Set<String> participants) {
        assertThatThrownBy(() -> ledger.save(actor, command, participants, () -> {
            throw new AssertionError("Adapter reached with unavailable transactional storage");
        })).isInstanceOf(IllegalStateException.class).hasMessageContaining("transactional native form storage");
        assertThat(ledger.replay(actor, command.editor(), 11, 0, POST)).isEmpty();
    }

    @Test
    void competingIdenticalSavesAppendExactlyOnce() throws Exception {
        var started = new CountDownLatch(2);
        var calls = new AtomicInteger();
        try (var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            java.util.concurrent.Callable<Integer> save = () -> {
                started.countDown();
                if (!started.await(10, TimeUnit.SECONDS)) throw new AssertionError("No competitor");
                return ledger.save(actor, command, () -> append(50 + calls.incrementAndGet()));
            };
            var first = tasks.submit(save);
            var second = tasks.submit(save);
            assertThat(first.get(20, TimeUnit.SECONDS)).isEqualTo(51);
            assertThat(second.get(20, TimeUnit.SECONDS)).isEqualTo(51);
        }
        assertThat(calls).hasValue(1);
        assertThat(formCount()).isOne();
    }

    private boolean verified(ImportedRow row) {
        return row.release().equals(RELEASE) && row.origin() == ImportSource.OSCAR19 && row.table().equals(TABLE)
                && jdbc.queryForObject("SELECT COUNT(*) FROM formExample WHERE demographic_no = ? AND id = ?",
                        Integer.class, row.patient(), row.record()) == 1;
    }

    private int append(int id) {
        jdbc.update("INSERT INTO formExample VALUES (?, 11)", id);
        return id;
    }

    private int formCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM formExample", Integer.class);
    }

    private static LoggedInInfo actor(int account, String provider) {
        var security = new Security();
        security.setSecurityNo(account);
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInSecurity()).thenReturn(security);
        when(user.getLoggedInProviderNo()).thenReturn(provider);
        return user;
    }
}
