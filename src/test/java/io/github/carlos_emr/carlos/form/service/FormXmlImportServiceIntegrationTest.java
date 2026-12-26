/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.service;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import javax.sql.DataSource;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.util.JDBCUtil.XmlImportException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;

/** Real service proxy commits/rollbacks; also runs against the opt-in physical MariaDB harness. */
@Tag("integration")
@Tag("dao")
@Tag("encounter")
@ContextConfiguration(locations = "classpath:test-form-xml-import-context.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FormXmlImportServiceIntegrationTest extends CarlosTestBase {
    private final String table = "formIssue5547_" + UUID.randomUUID().toString().replace("-", "");
    @Autowired private FormXmlImportService service;
    @Autowired private EncounterFormDao forms;
    @Autowired private EFormValueDao apValues;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired @Qualifier("dataSource") private DataSource dataSource;
    @TempDir Path temporary;
    private JdbcTemplate jdbc;
    private EncounterForm registration;

    @BeforeEach
    void createOwnedTable() {
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE " + table + " (ID INT AUTO_INCREMENT PRIMARY KEY, demographic_no INT NOT NULL,"
                + " formCreated DATE DEFAULT '2026-01-02', formEdited DATETIME(6), notes VARCHAR(255),"
                + " rawHistory VARCHAR(255), blankScore INT, zeroScore INT,"
                + " blankCost DOUBLE, zeroCost DOUBLE, decimalCost DECIMAL(8,2),"
                + " blankDate DATE, filledDate DATE, `24UAValue` VARCHAR(8), `24UAComments` VARCHAR(255))");
        registration = new EncounterForm();
        registration.setFormName(table);
        registration.setFormTable(table);
        registration.setFormValue("../form/SetupForm.do?formName=Issue5547");
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> forms.persist(registration));
    }

    @AfterEach
    void removeOwnedTable() {
        if (jdbc != null) jdbc.execute("DROP TABLE IF EXISTS " + table);
        if (registration != null && registration.getId() != null) {
            new TransactionTemplate(transactionManager).executeWithoutResult(tx -> forms.remove(registration.getId()));
        }
    }

    private String name(String timestamp) { return table + "_101_" + timestamp + ".xml"; }
    private ByteArrayInputStream input(String body) {
        return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
    }
    private String body(String notes) {
        return "<Results><Row><ID>99999</ID><demographic_no>202</demographic_no><formEdited>wrong</formEdited>"
                + "<notes>" + notes + "</notes></Row></Results>";
    }
    private int count() { return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class); }

    private ZipFile archive(Map<String, String> entries) throws Exception {
        Path file = Files.createTempFile(temporary, "form-import-", ".zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("notes/"));
            zip.closeEntry();
            for (var entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return new ZipFile(file.toFile());
    }

    @Test
    void shouldUseTheArchiveIdentityAndRejectUnknownPhysicalFieldsAtInsert() {
        var transaction = new TransactionTemplate(transactionManager);
        var values = Map.of("ID", "829", "demographic_no", "202", "formEdited", "20260405000000", "notes", "FAKE");
        long id = transaction.execute(status -> forms.insertImportedRow(table, "101", "2026-10-31T12:34:56", values));
        assertThat(id).isPositive().isNotEqualTo(829);
        assertThat(forms.findPatientRecord(table, Math.toIntExact(id), 101)).containsEntry("notes", "FAKE");
        assertThat(forms.findPatientRecord(table, Math.toIntExact(id), 202)).isNull();
        assertThatThrownBy(() -> transaction.execute(status ->
                forms.insertImportedRow(table, "101", "2026-10-31T12:34:57", Map.of("unknownColumn", "FAKE"))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).isOne();
    }

    @Test
    void shouldCommitGeneratedIdAndTrustedTarget_whenArchiveContainsConflictingBodyIdentity() throws Exception {
        Long id = service.importEntry(input(body("  O&apos;Brien &amp; FAKE  ")), name("2026-10-31T12:34:56"));
        assertThat(id).isPositive().isNotEqualTo(99999L);
        assertThat(count()).isEqualTo(1);
        var row = forms.findPatientRecord(table, id.intValue(), 101);
        var values = new io.github.carlos_emr.carlos.commn.dao.ClinicalDataRow(row);
        assertThat(values.raw("notes")).isEqualTo("  O'Brien & FAKE  ");
        assertThat(values.raw("rawHistory")).isNull();
        assertThat(values.raw("formCreated")).isEqualTo("2026-01-02");
        assertThat(forms.findNewestPatientHistory(table, "101").id()).isEqualTo(id.intValue());
        assertThat(forms.findNewestPatientHistory(table, "202")).isNull();
        assertThat(forms.importedRowExists(table, "101", "2026-10-31T12:34:56")).isTrue();
        assertThat(forms.importedRowExists(table, "202", "2026-10-31T12:34:56")).isFalse();
        assertThat(forms.findPatientRecord(table, id.intValue(), 202)).isNull();
        assertThat(service.importEntry(input(body("  O&apos;Brien &amp; FAKE  ")), name("2026-10-31T12:34:56"))).isNull();
        var replacement = input(body("replacement"));
        var fileName = name("2026-10-31T12:34:56");
        assertThatThrownBy(() -> service.importEntry(replacement, fileName))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("conflicts");
        assertThat(count()).isEqualTo(1);
    }

    @Test
    void shouldRestoreBlankIntegerAnswers_asNullWithoutLosingZeroOrBlankText() throws Exception {
        String xml = "<Results><Row><blankScore/><zeroScore>0</zeroScore>"
                + "<blankCost>  </blankCost><zeroCost>0</zeroCost><decimalCost>12.50</decimalCost>"
                + "<Column name=\"24UAValue\">0</Column><Column name=\"24UAComments\">FAKE &amp; &lt;5</Column>"
                + "<blankDate/><filledDate>2026-03-15</filledDate><notes/></Row></Results>";
        Long id = service.importEntry(input(xml), name("2026-10-31T12:34:56"));

        var values = new io.github.carlos_emr.carlos.commn.dao.ClinicalDataRow(
                forms.findPatientRecord(table, id.intValue(), 101));
        assertThat(values.raw("24UAValue")).isEqualTo("0");
        assertThat(values.raw("24UAComments")).isEqualTo("FAKE & <5");
        assertThat(values.raw("blankScore")).isNull();
        assertThat(values.raw("zeroScore")).isEqualTo("0");
        assertThat(values.raw("blankCost")).isNull();
        assertThat(Double.parseDouble(values.raw("zeroCost"))).isZero();
        assertThat(values.raw("decimalCost")).isEqualTo("12.50");
        assertThat(service.importEntry(input(xml), name("2026-10-31T12:34:56"))).isNull();
        assertThat(count()).isEqualTo(1);
        assertThat(values.raw("blankDate")).isNull();
        assertThat(values.raw("filledDate")).isEqualTo("2026-03-15");
        assertThat(values.raw("notes")).isEmpty();
    }

    @ParameterizedTest
    // A dotless-I field must not masquerade as the ASCII ID field and bypass column validation.
    @ValueSource(strings = {"unknownColumn", "\u0131D"})
    void shouldRollbackEarlierWrite_whenLaterEntryHasAnUnknownPhysicalColumn(String column) throws Exception {
        Map<String, String> entries = new java.util.LinkedHashMap<>();
        entries.put(name("2026-10-31T12:34:56"), body("first"));
        entries.put(name("2026-10-31T12:34:57"), "<Results><Row><" + column + ">bad</" + column + "></Row></Results>");
        try (ZipFile archive = archive(entries)) {
            assertThatThrownBy(() -> service.importArchive(archive)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(count()).isZero();
    }

    @Test
    void shouldRollbackEarlierWrite_whenLaterEntryFailsCheckedValidation() throws Exception {
        Map<String, String> entries = new java.util.LinkedHashMap<>();
        entries.put(name("2026-10-31T12:34:56"), body("first"));
        entries.put("bad.xml", "<Results/>");
        try (ZipFile archive = archive(entries)) {
            assertThatThrownBy(() -> service.importArchive(archive))
                    .isInstanceOf(XmlImportException.class);
        }
        assertThat(count()).isZero();
    }

    @Test
    void shouldJoinAndRollbackCallerTransaction_whenFailureFollowsReadAndSecondWrite() {
        assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            try {
                service.importEntry(input(body("first")), name("2026-10-31T12:34:56"));
                assertThat(forms.findPatientHistory(table, "101", false)).hasSize(1);
                service.importEntry(input(body("second")), name("2026-10-31T12:34:57"));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            throw new IllegalStateException("synthetic failure after two writes");
        })).isInstanceOf(IllegalStateException.class).hasMessage("synthetic failure after two writes");
        assertThat(count()).isZero();
    }

    @Test
    void shouldRejectWriteStatement_whenDatabaseApSuppliesSqlStructure() throws Exception {
        service.importEntry(input(body("FAKE retained")), name("2026-10-31T12:34:56"));
        var query = new ParameterizedSql("DELETE FROM " + table + " WHERE demographic_no=?", java.util.List.of(101));
        assertThatThrownBy(() -> apValues.findDatabaseApValues(query)).isInstanceOf(SecurityException.class);
        assertThat(count()).isEqualTo(1);
    }

    @Test
    void shouldRetainPhysicalDateStringsAndNulls_whenApReadsNativeColumns() throws Exception {
        Long id = service.importEntry(input(body("  FAKE  ")), name("2026-10-31T12:34:56"));
        var row = apValues.findDatabaseApValues(new ParameterizedSql("SELECT * FROM " + table + " WHERE ID=?", java.util.List.of(id))).get(0);
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement("SELECT * FROM " + table + " WHERE ID=?")) {
            statement.setLong(1, id);
            try (var physical = statement.executeQuery()) {
                assertThat(physical.next()).isTrue();
                var metadata = physical.getMetaData();
                for (int i = 1; i <= metadata.getColumnCount(); i++) {
                    assertThat(row.raw(metadata.getColumnName(i))).isEqualTo(physical.getString(i));
                }
            }
        }
        assertThat(row.text("NOTES")).isEqualTo("FAKE");
        assertThat(row.raw("rawHistory")).isNull();
    }

    private String snapshotXml() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement();
                var rows = statement.executeQuery("SELECT * FROM " + table)) {
            var snapshot = JDBCUtil.toDocument(rows);
            io.github.carlos_emr.carlos.utility.XmlUtils.createSecureTransformerFactory().newTransformer()
                    .transform(new javax.xml.transform.dom.DOMSource(snapshot), new javax.xml.transform.stream.StreamResult(bytes));
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    @Test
    void shouldRejectRemovedFieldBeforeInsertOrDuplicateCheck_whenSourceIsVersioned() throws Exception {
        String stamp = "2026-05-11T11:29:00";
        jdbc.update("INSERT INTO " + table + " (demographic_no,formEdited,notes,rawHistory) VALUES (101,?,?,?)",
                stamp, "first", "second");
        String complete = snapshotXml();
        String partial = complete.replaceFirst("(?i)<rawHistory>second</rawHistory>", "");
        assertThat(partial).doesNotContain("second").contains("first", "sourceSha256=");
        assertThat(service.importEntry(input(complete), name(stamp))).isNull();
        assertThatThrownBy(() -> service.importEntry(input(partial), name(stamp)))
                .isInstanceOf(XmlImportException.class).hasMessageContaining("Incomplete");
        assertThat(jdbc.queryForObject("SELECT rawHistory FROM " + table, String.class)).isEqualTo("second");
        jdbc.update("DELETE FROM " + table);
        try (var zip = archive(Map.of(name(stamp), partial, name("2026-05-11T10:29:00"), body("earlier")))) {
            assertThatThrownBy(() -> service.importArchive(zip))
                    .isInstanceOf(XmlImportException.class).hasMessageContaining("Incomplete");
        }
        assertThatThrownBy(() -> service.importEntry(input(partial), name(stamp)))
                .isInstanceOf(XmlImportException.class).hasMessageContaining("Incomplete");
        String missingProof = complete.replaceFirst(" sourceSha256=\"[a-f0-9]+\"", "");
        assertThatThrownBy(() -> service.importEntry(input(missingProof), name(stamp)))
                .isInstanceOf(XmlImportException.class).hasMessageContaining("Missing source checksum");
        assertThat(count()).isZero();
    }

    @Test
    void shouldUseTheSourceInventory_whenTargetHasGainedANewColumn() throws Exception {
        String stamp = "2026-05-11T11:29:00";
        jdbc.update("INSERT INTO " + table + " (demographic_no,formEdited,notes,rawHistory) VALUES (101,?,?,?)",
                stamp, "first", "second");
        String source = snapshotXml();
        jdbc.update("DELETE FROM " + table);
        jdbc.execute("ALTER TABLE " + table + " ADD COLUMN addedLater VARCHAR(20)");
        assertThat(service.importEntry(input(source), name(stamp))).isPositive();
        assertThat(service.importEntry(input(source), name(stamp))).isNull();
        var restored = jdbc.queryForMap("SELECT * FROM " + table);
        assertThat(restored).containsEntry("notes", "first")
                .containsEntry("rawHistory", "second");
        assertThat(restored.get("addedLater")).isNull();
    }

    @Test
    void shouldPreserveNullEmptyZeroAndLineBreaks_whenReplayingGeneratedXml() throws Exception {
        String stamp = "2026-05-11T11:29:00";
        jdbc.update("INSERT INTO " + table + " (demographic_no,formEdited,notes,rawHistory,zeroScore,`24UAComments`)"
                + " VALUES (?, ?, ?, ?, ?, ?)", 101, stamp, "", null, 0, "FAKE & é\r\nsecond");
        String xml = snapshotXml();
        jdbc.update("DELETE FROM " + table);
        assertThat(xml).contains("sqlNull=\"true\"").contains("carlosNulls=\"1\"");
        try (var archive = archive(Map.of(name(stamp), xml))) {
            assertThat(service.importArchive(archive)).isEqualTo(1);
            assertThat(service.importArchive(archive)).isEqualTo(1);
        }
        assertThat(count()).isEqualTo(1);
        var row = jdbc.queryForMap("SELECT * FROM " + table);
        assertThat(row).containsEntry("notes", "");
        assertThat(row.get("rawHistory")).isNull();
        assertThat(row).containsEntry("zeroScore", 0)
                .containsEntry("24UAComments", "FAKE & é\r\nsecond");
        try (var archive = archive(Map.of(name(stamp), xml.replace("FAKE", "CHANGED"),
                name("2026-05-11T11:28:00"), body("earlier")))) {
            assertThatThrownBy(() -> service.importArchive(archive))
                    .isInstanceOf(XmlImportException.class).hasMessageContaining("altered");
        }
        assertThat(count()).isEqualTo(1);
    }

    @Test
    void shouldRefuseAmbiguousRepeatedAndMissingHours_evenWhenTheNominalOffsetMatches() {
        var toronto = java.time.ZoneId.of("America/Toronto");
        var vancouver = java.time.ZoneId.of("America/Vancouver");
        assertThatThrownBy(() -> FormXmlImportService.requireUnambiguousTime("20261101013000", toronto))
                .hasMessageContaining("Ambiguous");
        assertThatThrownBy(() -> FormXmlImportService.requireUnambiguousTime("20251102013000", vancouver))
                .hasMessageContaining("Ambiguous");
        assertThatThrownBy(() -> FormXmlImportService.requireUnambiguousTime("2026-03-08T02:45:00", toronto))
                .hasMessageContaining("missing");
        assertThatThrownBy(() -> FormXmlImportService.requireUnambiguousTime("20260230081500", toronto))
                .hasMessageContaining("Invalid");
        assertThatCode(() -> FormXmlImportService.requireUnambiguousTime("20261101023000", toronto)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<Row><notes sqlNull='true'>hidden</notes></Row>",
            "<Row><notes sqlNull='false'/></Row>",
            "<Row><notes/><NOTES/></Row>",
            "<Row/><Row/>",
            "<Row><notes><nested/></notes></Row>",
            "<Row/>", "answer", "<Row><ID>1</ID></Row>", "<Other/>", "<Row>answer</Row>"
    })
    void shouldRejectContradictoryOrMalformedVersionedAnswers_beforeAnyInsert(String data) {
        String xml = "<Results carlosNulls='1'>" + data.replace("<Row>", "<Row sourceSha256='0'>") + "</Results>";
        assertThatThrownBy(() -> service.importEntry(input(xml), name("2026-10-31T12:34:56")))
                .isInstanceOf(XmlImportException.class);
        assertThat(count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<Results/>", "<Results><Row><ID>1</ID></Row></Results>",
            "<Results><Row><notes>A</notes></Row><Row><zeroCost>1</zeroCost></Row></Results>",
            "<Results carlosNulls='2'/>", "<Other carlosNulls='1'/>",
            "<Results><Row><notes sqlNull='true'/></Row></Results>",
            "<Results><Row carlosNulls='1'/></Results>",
            "<Results><Row><notes>A</notes><notes>B</notes></Row></Results>"
    })
    void shouldRejectUnknownOrUnmarkedNullEncodings(String xml) {
        assertThatThrownBy(() -> service.importEntry(input(xml), name("2026-10-31T12:34:56")))
                .isInstanceOf(XmlImportException.class);
        assertThat(count()).isZero();
    }

    @Test
    void shouldKeepXmlWhitespaceAndCdataAndRefuseConflictingVersions() throws Exception {
        String stamp = "2026-10-31T12:34:56";
        jdbc.update("INSERT INTO " + table + " (demographic_no,formEdited,notes) VALUES (101,?,?)", stamp, " FAKE ");
        String xml = snapshotXml().replace("> FAKE <", "> <![CDATA[FAKE]]> <");
        assertThat(xml).contains("<![CDATA[FAKE]]>");
        jdbc.update("DELETE FROM " + table);
        service.importEntry(input(xml), name(stamp));
        assertThat(jdbc.queryForObject("SELECT notes FROM " + table, String.class)).isEqualTo(" FAKE ");
        assertThatThrownBy(() -> service.importEntry(input(body(" FAKE <NOTES/>")), name(stamp)))
                .isInstanceOf(XmlImportException.class);
        String conflicting = "<Results><Row><notes> FAKE </notes><NOTES>other</NOTES></Row></Results>";
        assertThatThrownBy(() -> service.importEntry(input(conflicting), name(stamp)))
                .isInstanceOf(XmlImportException.class);
        jdbc.update("INSERT INTO " + table + " (demographic_no,formEdited,notes) VALUES (101,?,?)", stamp, " FAKE ");
        var replayed = input(xml);
        var fileName = name(stamp);
        assertThatThrownBy(() -> service.importEntry(replayed, fileName)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldTreatEmptyLegacyNumbersAsNullOnReplay() throws Exception {
        String stamp = "2026-10-31T12:34:56";
        String xml = "<Results><Row><blankScore/><notes/></Row></Results>";
        service.importEntry(input(xml), name(stamp));
        assertThat(service.importEntry(input(xml), name(stamp))).isNull();
        assertThat(count()).isEqualTo(1);
    }
    @Test
    void shouldRejectAliasesOfTheSamePatientAndTimeBeforeEitherWrite() throws Exception {
        try (var zip = archive(Map.of(name("2026-10-31T12:34:56"), body("test"),
                table + "_0101_20261031123456.xml", body("test")))) {
            assertThatThrownBy(() -> service.importArchive(zip)).hasMessageContaining("Duplicate form XML identity");
        }
        assertThat(count()).isZero();
    }
}
