/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.store;

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** {@code scripts/native-forms-check}, run as an administrator runs it, on records that the engine has saved. */
@Tag("integration")
@DisplayName("Check of stored forms after a restore")
class StoredFormsCheckIntegrationTest {
    private static final Path PROGRAM = Path.of("scripts/native-forms-check/StoredForms.java");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 1, 1, 30);
    private static final String ZONE = "America/Toronto";

    private record Outcome(int exit, String text) {
        String digest() {
            var digest = Pattern.compile("(?m)^SHA-256 (\\p{XDigit}{64})$").matcher(text);
            assertThat(digest.find()).as(text).isTrue();
            return digest.group(1);
        }
    }

    /** Compiled once. The program needs a few seconds for that every time it is started from its source. */
    @TempDir
    static Path classes;
    @TempDir
    Path packages;
    @TempDir
    Path proofs;
    private StoreDatabase database;
    private int old;
    private int untouched;
    private int first;
    private int second;

    @BeforeAll
    static void compile() {
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none", "-d", classes.toString(), PROGRAM.toString())).isZero();
    }

    /** A row that is continued, one that is not, and one record with two revisions. */
    @BeforeEach
    void open() {
        database = new StoreDatabase(StoreDatabase.PACKAGED);
        database.script("/native-forms/samples/tables.sql");
        old = row("FAKE first");
        untouched = row("FAKE second");
        database.grant(SamplePackage.parse("""
                {'format':1,'sources':[{'key':'fakeShapes','label':'FAKE','names':['FakeShapes'],'write':'frozen','relations':{
                 'record':{'table':'formFakeShapes','id':'ID','patient':'demographic_no','created':'formCreated','edited':'formEdited','author':'provider_no'},
                 'marks':{'table':'formFakeShapeMarks','owner':'shape_id','match':{'form_class':'FakeShapes'}},'cells':{'table':'formFakeShapeCells','owner':'shape_id'}}}]}"""));
        database.sql("INSERT INTO native_form_source SELECT 'fakeOlder', label, form_names, origin, REPLACE(relations, 'formFake', 'formGone'), access_policy, counts, listed, 'none', NULL, NULL, lastUpdateUser, lastUpdateDate"
                + " FROM native_form_source WHERE source_key = 'fakeShapes'");
        FormPlan shapes = FakePlans.compile(SamplePackage.of("shape-map").continued(), packages);
        var base = database.continued.read(shapes, PATIENT, new RecordRef("fakeShapes", old)).orElseThrow();
        var values = new LinkedHashMap<>(base.answers().values());
        values.put("remark", Answer.of("FAKE edited"));
        database.save(database.continued, shapes, StoreDatabase.revision(base, new Answers(values, Map.of()), Map.of(), NOW));

        FormPlan visits = SamplePackage.plan("visit-check");
        var one = database.save(database.generic, visits, StoreDatabase.revision(null, new Answers(Map.of("changeNote", Answer.of("FAKE note"), "totalScore", Answer.NULL), Map.of()), Map.of(), NOW));
        var two = database.save(database.generic, visits, StoreDatabase.revision(one, new Answers(Map.of("changeNote", Answer.of("FAKE other"), "totalScore", Answer.NULL), Map.of()), Map.of(), NOW));
        first = one.ref().id();
        second = two.ref().id();
        // As a damaged restore would leave the tables.
        database.sql("SET SESSION foreign_key_checks = 0, check_constraint_checks = 0");
    }

    @AfterEach
    void close() throws Exception {
        if (database != null) database.close();
    }

    private int row(String remark) {
        return database.sql("INSERT INTO formFakeShapes (demographic_no, provider_no, formCreated, formEdited, remark, area) VALUES (?, '7', '2014-01-01', '2015-01-02 10:00:00', ?, NULL)", PATIENT, remark);
    }

    private static Outcome run(String... arguments) throws Exception {
        var driver = Path.of(org.mariadb.jdbc.Driver.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        return start(System.getProperty(StoreDatabase.PROPERTY), List.of("-cp", driver + File.pathSeparator + classes, "StoredForms"), arguments);
    }

    private static Outcome start(String database, List<String> program, String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx256m", "-XX:TieredStopAtLevel=1"));
        command.addAll(program);
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).redirectErrorStream(true);
        process.environment().put("CARLOS_CHECK_JDBC", database);
        var running = process.start();
        String text = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Outcome(running.waitFor(), text);
    }

    private Outcome proof(Path file) throws Exception {
        var recorded = run("record", ZONE, file.toString());
        assertThat(recorded.exit()).as(recorded.text()).isZero();
        return recorded;
    }

    private List<Path> files() throws IOException {
        try (Stream<Path> files = Files.list(proofs)) {
            return files.toList();
        }
    }

    @Test
    void shouldAcceptSameRows_andWriteNothing() throws Exception {
        String tables = "CHECKSUM TABLE native_form_source, native_form_release, native_form_instance, native_form_revision, native_form_answer, native_form_ledger, formFakeShapes, formFakeShapeMarks";
        var before = database.rows(tables);
        var file = proofs.resolve("forms.txt");

        var recorded = proof(file);

        assertThat(recorded.text()).contains("Source fakeShapes: 2 rows, 1 revisions, frozen after " + untouched + ", next " + (untouched + 2)).contains("Table formFakeShapeCells: 0 rows").contains("Source fakeOlder: not in this database")
                .doesNotContain("FAKE").doesNotContain(Integer.toString(PATIENT));
        assertThat(Files.getPosixFilePermissions(file)).isEqualTo(PosixFilePermissions.fromString("rw-------"));
        assertThat(Files.readString(file)).doesNotContain("FAKE").doesNotContain(Integer.toString(PATIENT)).contains("\n" + second + " ");
        assertThat(run("compare", ZONE, file.toString(), recorded.digest())).returns(0, Outcome::exit);
        assertThat(database.rows(tables)).isEqualTo(before);
        assertThat(files()).containsExactly(file);
    }

    @Test
    void shouldRefuseWrongProof_andNeverReplaceOne() throws Exception {
        var file = proofs.resolve("forms.txt");
        String digest = proof(file).digest();
        byte[] kept = Files.readAllBytes(file);

        assertThat(run("record", ZONE, file.toString())).returns(1, Outcome::exit).extracting(Outcome::text).asString().contains("the file exists");
        assertThat(Files.readAllBytes(file)).isEqualTo(kept);
        assertThat(run("compare", ZONE, file.toString(), "ab".repeat(32))).returns(1, Outcome::exit).extracting(Outcome::text).asString().contains("does not have this digest");
        assertThat(run("compare", "America/Vancouver", file.toString(), digest)).returns(1, Outcome::exit).extracting(Outcome::text).asString().contains("another time zone");
        assertThat(run("compare", ZONE, file.toString())).returns(2, Outcome::exit);
        assertThat(files()).containsExactly(file);
    }

    /** Damage that only a comparison with the original can show. */
    static Stream<Arguments> changes() {
        return Stream.of(Arguments.of("UPDATE native_form_answer SET answer_state = 'BLANK', value_text = '' WHERE link_id = 'totalScore' AND revision_id = :second", "native_form_answer: 1 rows changed"),
                Arguments.of("DELETE FROM native_form_answer WHERE link_id = 'totalScore' AND revision_id = :second", "native_form_answer: 1 rows missing"),
                Arguments.of("UPDATE formFakeShapes SET area = '' WHERE ID = :untouched", "formFakeShapes: 1 rows changed, such as :untouched"),
                Arguments.of("UPDATE native_form_ledger SET source_id = 0 WHERE record_id = :second AND native_table = 'native_form_revision'", "native_form_ledger: 1 rows changed"),
                Arguments.of("DELETE FROM formFakeShapes WHERE ID = :untouched", "formFakeShapes: 1 rows missing, such as :untouched"),
                Arguments.of("INSERT INTO formFakeShapeMarks (shape_id, form_class, field_name, val) VALUES (:old, 'FakeShapes', 'circle', 1)", "formFakeShapeMarks: 1 rows added"),
                Arguments.of("ALTER TABLE formFakeShapes MODIFY remark TEXT AFTER ID", "formFakeShapes: the columns are not the same"),
                Arguments.of("DROP TABLE formFakeShapeCells", "formFakeShapeCells: the table is missing"));
    }

    /** Damage that shows in the tables themselves, so that a backup of them is not trusted either. */
    static Stream<Arguments> torn() {
        return Stream.of(Arguments.of("DELETE FROM formFakeShapes WHERE ID = :old", "source fakeShapes: records that continue a missing row: 1"),
                Arguments.of("DELETE FROM formFakeShapes WHERE ID = :old", "receipts for formFakeShapes whose record was made from a missing one: 1"),
                Arguments.of("DELETE FROM native_form_revision WHERE revision_id = :second", "receipts for native_form_revision without their record: 1"),
                Arguments.of("DELETE FROM native_form_revision WHERE revision_id = :second", "answers without their revision: "),
                Arguments.of("DELETE FROM native_form_revision WHERE revision_id = :first", "revisions without the one before: 1"),
                Arguments.of("UPDATE native_form_revision SET previous_no = NULL WHERE revision_id = :second", "revisions without the one before: 1"),
                Arguments.of("UPDATE native_form_revision SET snapshot = REPLACE(snapshot, 'FAKE other', 'FAKE false') WHERE revision_id = :second", "revisions whose snapshot does not have its digest: 1"),
                Arguments.of("DELETE i FROM native_form_instance i JOIN native_form_revision r USING (instance_id) WHERE r.revision_id = :first", "revisions without their record of the same patient: 2"),
                Arguments.of("DELETE l FROM native_form_release l JOIN native_form_revision r USING (release_id) WHERE r.revision_id = :first", "revisions without their release: 2"),
                Arguments.of("DELETE FROM native_form_ledger WHERE record_id = :second AND native_table = 'native_form_revision'", "revisions without a receipt: 1"),
                Arguments.of("UPDATE native_form_source SET next_id = high_water_id + 1 WHERE source_key = 'fakeShapes'", "revisions outside the numbers of their source: 1"),
                Arguments.of("INSERT INTO formFakeShapes (ID, demographic_no, formEdited) VALUES (:untouched + 1, 1, '2026-01-01')", "source fakeShapes: rows after it was frozen: 1"),
                Arguments.of("DROP TABLE formFakeShapes", "source fakeShapes: its relation is missing"),
                Arguments.of("DROP TABLE formFakeShapeCells", "source fakeShapes: its relation formFakeShapeCells is missing"));
    }

    private String numbered(String text) {
        return text.replace(":second", Integer.toString(second)).replace(":first", Integer.toString(first)).replace(":old", Integer.toString(old)).replace(":untouched", Integer.toString(untouched));
    }

    @ParameterizedTest
    @MethodSource("changes")
    void shouldNoticeChange_afterTheRestore(String damage, String problem) throws Exception {
        var file = proofs.resolve("forms.txt");
        String digest = proof(file).digest();
        database.sql(numbered(damage));
        assertThat(run("compare", ZONE, file.toString(), digest)).returns(1, Outcome::exit).extracting(Outcome::text).asString().contains("Problem: " + numbered(problem)).doesNotContain("FAKE");
    }

    @ParameterizedTest
    @MethodSource("torn")
    void shouldWriteNoProof_whenRecordsAreTornApart(String damage, String problem) throws Exception {
        database.sql(numbered(damage));
        assertThat(run("record", ZONE, proofs.resolve("forms.txt").toString())).returns(1, Outcome::exit).extracting(Outcome::text).asString()
                .contains("Problem: " + numbered(problem)).contains("No file was written").doesNotContain("FAKE");
        assertThat(files()).isEmpty();
    }

    @Test
    void shouldLeaveNoFile_whenTheDatabaseCannotBeRead() throws Exception {
        // From the source, as the instructions say.
        assertThat(start("jdbc:mariadb://127.0.0.1:1/none", List.of(PROGRAM.toString()), "record", ZONE, proofs.resolve("forms.txt").toString()))
                .returns(1, Outcome::exit).extracting(Outcome::text).asString().contains("Check stopped: the database refused");
        assertThat(files()).isEmpty();
    }
}
