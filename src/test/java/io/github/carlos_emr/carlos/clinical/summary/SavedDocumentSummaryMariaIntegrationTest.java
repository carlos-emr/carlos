/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.DefaultPersistenceUnitManager;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.support.PersistenceAnnotationBeanPostProcessor;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Saved document summaries (S2) on real MariaDB rows: the native SQL of both DAOs, the unique key, the row lock the
 * save takes on the document, the CHECK constraints, and withdrawal and opt-out as they commit. Documents, links and
 * files are FAKE and made here; there are no patient rows (the notice language falls back to English).
 *
 * <p>Runs only against an owned scratch schema named by {@code -Dclinical.summary.test.credentials} (JSON: url,
 * username, password, schema) that has the baseline plus the S2 migration; otherwise it is skipped. It deletes only
 * the rows it made, and drops nothing.</p>
 *
 * @since 2026-12-03
 */
@Tag("integration")
class SavedDocumentSummaryMariaIntegrationTest {
    private static final String SCHEMA = "claude_scratch_s2_summary_it_20261203";
    private static final String FILE_PREFIX = "s2-it-fake-";
    private static final int PATIENT = 990001;
    private static final int OTHER_PATIENT = 990002;
    private static final ObjectMapper JSON = new ObjectMapper();
    static DriverManagerDataSource source;
    static AnnotationConfigApplicationContext context;
    static String previousDocumentDir;
    @TempDir static Path documentDir;

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo viewer = mock(LoggedInInfo.class);
    private final List<String> withdrawals = new ArrayList<>();
    private MockedStatic<LogAction> log;
    private SavedDocumentSummaryService service;
    private SavedSummaryDocumentDao documents;
    private int documentNo;

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class TestContext {
        @Bean static PersistenceAnnotationBeanPostProcessor injection() { return new PersistenceAnnotationBeanPostProcessor(); }

        @Bean DataSource dataSource() { return source; }

        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource ds) {
            var unit = new DefaultPersistenceUnitManager();
            unit.setPersistenceXmlLocations(new String[0]);
            unit.setMappingResources(new String[0]);
            unit.setDefaultPersistenceUnitName("entityManagerFactory");
            unit.setManagedTypes(PersistenceManagedTypes.of());
            unit.setDefaultDataSource(ds);
            unit.setPersistenceUnitPostProcessors(info -> {
                info.setTransactionType(jakarta.persistence.PersistenceUnitTransactionType.RESOURCE_LOCAL);
                info.setExcludeUnlistedClasses(true);
            });
            unit.afterPropertiesSet();
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setPersistenceUnitManager(unit);
            factory.setPersistenceUnitName("entityManagerFactory");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.dialect", "org.hibernate.dialect.MariaDBDialect",
                    "hibernate.boot.allow_jdbc_metadata_access", "true", "hibernate.hbm2ddl.auto", "none",
                    "jakarta.persistence.schema-generation.database.action", "none"));
            return factory;
        }

        @Bean JpaTransactionManager transactionManager(EntityManagerFactory f) { return new JpaTransactionManager(f); }

        @Bean SavedDocumentSummaryDao summaries() { return new SavedDocumentSummaryDao(); }

        @Bean SavedSummaryDocumentDaoImpl documents() { return new SavedSummaryDocumentDaoImpl(); }
    }

    @BeforeAll
    static void start() throws Exception {
        String path = System.getProperty("clinical.summary.test.credentials");
        Assumptions.assumeTrue(path != null, "owned scratch MariaDB schema credentials required");
        JsonNode credentials = JSON.readTree(Files.readAllBytes(Path.of(path)));
        assertThat(credentials.get("schema").textValue()).isEqualTo(SCHEMA);
        source = new DriverManagerDataSource(credentials.get("url").textValue(), credentials.get("username").textValue(),
                credentials.get("password").textValue());
        try (var c = source.getConnection(); var q = c.createStatement(); var r = q.executeQuery("SELECT DATABASE()")) {
            assertThat(r.next()).isTrue();
            assertThat(r.getString(1)).isEqualTo(SCHEMA);
        }
        Assumptions.assumeTrue(tableExists("clinical_saved_summary") && tableExists("clinical_saved_summary_opt_out"),
                "the scratch schema needs the S2 migration");
        previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        context = new AnnotationConfigApplicationContext(TestContext.class);
    }

    @AfterAll
    static void close() {
        if (context != null) context.close();
        if (previousDocumentDir != null) CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
    }

    private static boolean tableExists(String table) throws SQLException {
        try (var c = source.getConnection();
             var q = c.prepareStatement("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?")) {
            q.setString(1, table);
            try (var r = q.executeQuery()) {
                r.next();
                return r.getInt(1) == 1;
            }
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        log = Mockito.mockStatic(LogAction.class);
        cleanUp();
        when(viewer.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(viewer), anyString(), anyString(), isNull(String.class))).thenReturn(true);
        when(security.hasPrivilege(eq(viewer), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(viewer), any())).thenReturn(true);
        byte[] material = new byte[32];
        Arrays.fill(material, (byte) 7);
        var keyring = SavedSummaryKeyringParser.parse(("format=1\ncurrent=1\nkey.1="
                + Base64.getEncoder().encodeToString(material) + "\n").getBytes(StandardCharsets.US_ASCII));
        documents = context.getBean(SavedSummaryDocumentDao.class);
        // The bean is proxied for @Transactional; the package-private constructor is the unit tests' and this one's.
        service = new SavedDocumentSummaryService(context.getBean(SavedDocumentSummaryDao.class), documents, security,
                () -> keyring, () -> List.of((document, patient, reason) -> withdrawals.add(document + "/" + patient + "/" + reason)),
                Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC),
                record -> new java.util.TreeSet<>(java.util.Set.of(record)));
        documentNo = fakeDocument(PATIENT, "FAKE referral letter, version one.");
    }

    @AfterEach
    void tearDown() throws Exception {
        try {
            cleanUp();
        } finally {
            log.close();
        }
    }

    /** Removes only what this class made: its FAKE patients' summaries and opt-outs, and its FAKE documents. */
    private static void cleanUp() throws SQLException {
        try (var c = source.getConnection()) {
            for (int patient : new int[] {PATIENT, OTHER_PATIENT}) {
                try (var q = c.prepareStatement("DELETE FROM clinical_saved_summary WHERE demographic_no = ?")) {
                    q.setInt(1, patient);
                    q.executeUpdate();
                }
                try (var q = c.prepareStatement("DELETE FROM clinical_saved_summary_opt_out WHERE demographic_no = ?")) {
                    q.setInt(1, patient);
                    q.executeUpdate();
                }
            }
            try (var q = c.prepareStatement(
                    "DELETE FROM ctl_document WHERE document_no IN (SELECT document_no FROM document WHERE docfilename LIKE ?)")) {
                q.setString(1, FILE_PREFIX + "%");
                q.executeUpdate();
            }
            try (var q = c.prepareStatement("DELETE FROM document WHERE docfilename LIKE ?")) {
                q.setString(1, FILE_PREFIX + "%");
                q.executeUpdate();
            }
        }
    }

    private int fakeDocument(int patient, String text) throws Exception {
        String filename = FILE_PREFIX + System.nanoTime() + ".txt";
        Files.writeString(documentDir.resolve(filename), text);
        try (var c = source.getConnection()) {
            int id;
            try (var q = c.prepareStatement(
                    "INSERT INTO document (doctype, docdesc, docfilename, contenttype, status, restrictToProgram) VALUES ('lab', 'FAKE', ?, 'text/plain', 'A', 0)",
                    java.sql.Statement.RETURN_GENERATED_KEYS)) {
                q.setString(1, filename);
                q.executeUpdate();
                try (var keys = q.getGeneratedKeys()) {
                    keys.next();
                    id = keys.getInt(1);
                }
            }
            try (var q = c.prepareStatement(
                    "INSERT INTO ctl_document (module, module_id, document_no, status) VALUES ('demographic', ?, ?, 'A')")) {
                q.setInt(1, patient);
                q.setInt(2, id);
                q.executeUpdate();
            }
            return id;
        }
    }

    private String filenameOf(int document) throws SQLException {
        try (var c = source.getConnection(); var q = c.prepareStatement("SELECT docfilename FROM document WHERE document_no = ?")) {
            q.setInt(1, document);
            try (var r = q.executeQuery()) {
                r.next();
                return r.getString(1);
            }
        }
    }

    private int update(String sql, Object... values) throws SQLException {
        try (var c = source.getConnection(); var q = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) q.setObject(i + 1, values[i]);
            return q.executeUpdate();
        }
    }

    private int rows(int patient) throws SQLException {
        try (var c = source.getConnection();
             var q = c.prepareStatement("SELECT COUNT(*) FROM clinical_saved_summary WHERE demographic_no = ?")) {
            q.setInt(1, patient);
            try (var r = q.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        }
    }

    private DocumentSummaryKey currentKey() throws java.io.IOException {
        var current = documents.read(documentNo).orElseThrow();
        return DocumentSummaryKey.of(documentNo, current.originalSha256(), new SavedSummaryTestAgent("ollama/fake@sha256:01"),
                current.noticeLanguage()).orElseThrow();
    }

    private static DraftPayload payload(String overview) {
        return DraftPayload.of(DocumentSummaryTestFactory.of(overview));
    }

    private DocumentSummarySaveResult save(DocumentSummaryKey key, int patient, String overview) {
        return service.saveDraft(key, patient, Origin.INTERACTIVE, "999998", payload(overview), TraceCounts.NONE);
    }

    @Test
    void shouldStoreOneSealedRowAndReadItBack_whenTheSameKeyIsSavedTwice() throws Exception {
        var key = currentKey();
        assertThat(key.noticeLanguage()).isEqualTo("en");
        assertThat(save(key, PATIENT, "FAKE first").outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.SAVED);
        assertThat(save(key, PATIENT, "FAKE second").outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.EXISTING);
        assertThat(rows(PATIENT)).isEqualTo(1);
        try (var c = source.getConnection(); var q = c.prepareStatement(
                "SELECT sealed_draft FROM clinical_saved_summary WHERE demographic_no = ?")) {
            q.setInt(1, PATIENT);
            try (var r = q.executeQuery()) {
                r.next();
                assertThat(new String(r.getBytes(1), StandardCharsets.ISO_8859_1)).doesNotContain("FAKE first");
            }
        }
        var shown = service.findCurrent(viewer, key).orElseThrow();
        assertThat(shown.shown().toSummary().overview()).isEqualTo("FAKE first");
        assertThat(service.currentOrigin(key)).isPresent();
    }

    @Test
    void shouldRefuseTheSave_whenTheFileChangedAfterTheKeyWasRead() throws Exception {
        var key = currentKey();
        Files.writeString(documentDir.resolve(filenameOf(documentNo)), "FAKE referral letter, version two.");
        assertThat(save(key, PATIENT, "FAKE").outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED);
        assertThat(rows(PATIENT)).isZero();
        assertThat(currentKey().sourceSha256()).isNotEqualTo(key.sourceSha256());
    }

    @Test
    void shouldHideAndWithdraw_whenTheDocumentIsSoftDeletedOrMoved() throws Exception {
        var key = currentKey();
        save(key, PATIENT, "FAKE");
        // Soft delete: the summary is no longer current, and the hook removes it.
        update("UPDATE document SET status = 'D' WHERE document_no = ?", documentNo);
        assertThat(service.findCurrent(viewer, key)).isEmpty();
        assertThat(service.withdrawForDocument(documentNo, PATIENT, SavedSummaryWithdrawalListener.Reason.DOCUMENT_DELETED))
                .isEqualTo(1);
        assertThat(rows(PATIENT)).isZero();
        // Moved: a summary saved for the first patient is never shown once the link names another.
        update("UPDATE document SET status = 'A' WHERE document_no = ?", documentNo);
        save(key, PATIENT, "FAKE again");
        update("UPDATE ctl_document SET module_id = ? WHERE document_no = ? AND module = 'demographic'", OTHER_PATIENT, documentNo);
        assertThat(service.findCurrent(viewer, key)).isEmpty();
        assertThat(save(key, PATIENT, "FAKE stale").outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED);
        assertThat(service.withdrawForDocument(documentNo, PATIENT, SavedSummaryWithdrawalListener.Reason.DOCUMENT_MOVED)).isEqualTo(1);
        assertThat(rows(PATIENT)).isZero();
        assertThat(withdrawals).containsExactly(documentNo + "/" + PATIENT + "/DOCUMENT_DELETED",
                documentNo + "/" + PATIENT + "/DOCUMENT_MOVED");
    }

    @Test
    void shouldDeleteInTheSameTransactionAndRefuseSaves_whenThePatientOptsOut() throws Exception {
        var key = currentKey();
        save(key, PATIENT, "FAKE");
        service.setOptedOut(viewer, PATIENT, true);
        assertThat(rows(PATIENT)).isZero();
        assertThat(service.optedOut(PATIENT)).isTrue();
        assertThat(save(key, PATIENT, "FAKE").outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.REFUSED_OPTED_OUT);
        service.setOptedOut(viewer, PATIENT, false);
        assertThat(save(key, PATIENT, "FAKE").outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.SAVED);
    }

    @Test
    void shouldRefuseAStaleApproval_whenTheRowVersionMoved() throws Exception {
        var saved = save(currentKey(), PATIENT, "FAKE draft").summary().orElseThrow();
        var approved = service.approve(viewer, saved.id(), saved.rowVersion(), payload("FAKE reviewed"));
        assertThat(approved.approved()).isTrue();
        assertThat(approved.shown().toSummary().overview()).isEqualTo("FAKE reviewed");
        assertThatThrownBy(() -> service.approve(viewer, saved.id(), saved.rowVersion(), payload("FAKE late")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldHoldTheDocumentRow_whileASaveHasItLocked() throws Exception {
        var template = new TransactionTemplate(context.getBean(JpaTransactionManager.class));
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var holder = CompletableFuture.runAsync(() -> template.executeWithoutResult(status -> {
            documents.lockAndRead(documentNo).orElseThrow();
            locked.countDown();
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }));
        try {
            assertThat(locked.await(30, TimeUnit.SECONDS)).isTrue();
            try (Connection c = source.getConnection(); var q = c.createStatement()) {
                q.execute("SET SESSION innodb_lock_wait_timeout = 1");
                try (var move = c.prepareStatement("UPDATE ctl_document SET module_id = ? WHERE document_no = ? AND module = 'demographic'")) {
                    move.setInt(1, OTHER_PATIENT);
                    move.setInt(2, documentNo);
                    assertThatThrownBy(move::executeUpdate).isInstanceOf(SQLException.class)
                            .hasMessageContaining("Lock wait timeout");
                }
            }
        } finally {
            release.countDown();
            holder.get(30, TimeUnit.SECONDS);
        }
    }

    @Test
    void shouldEnforceTheChecks_whenARowIsWrittenAroundTheService() throws Exception {
        var key = currentKey();
        var saved = save(key, PATIENT, "FAKE").summary().orElseThrow();
        // origin compares case-sensitively (utf8mb4_bin), so the CHECK cannot be met by another spelling.
        assertThatThrownBy(() -> update("UPDATE clinical_saved_summary SET origin = 'interactive' WHERE summary_id = ?", saved.id()))
                .isInstanceOf(SQLException.class);
        assertThatThrownBy(() -> update("UPDATE clinical_saved_summary SET trace_counts = 'not json' WHERE summary_id = ?", saved.id()))
                .isInstanceOf(SQLException.class);
        // The review triple is all or nothing.
        assertThatThrownBy(() -> update("UPDATE clinical_saved_summary SET reviewed_by = '999998' WHERE summary_id = ?", saved.id()))
                .isInstanceOf(SQLException.class);
        assertThat(service.findCurrent(viewer, key)).isPresent();
    }
}
