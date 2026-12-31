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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.catalog.InstalledForms;
import io.github.carlos_emr.carlos.form.engine.catalog.SampleGeneration;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.lifecycle.CapturedReportService;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.MessageComposer;
import io.github.carlos_emr.carlos.form.engine.lifecycle.QuestionnaireResponseComposer;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.report.PdfReportRenderer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Reopen the synthetic generation or an approved local release generation on a disposable stock schema. */
@Tag("integration")
class PackageStorageMatrixIntegrationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 10, 10, 0);

    @TempDir
    Path sample;

    @Test
    void shouldSaveAndReplayEachPackage_onStockSchema() throws Exception {
        String root = System.getProperty("native.forms.matrix");
        String province = root == null ? "ON" : System.getProperty("native.forms.province");
        assertThat(province).isIn("ON", "BC");
        var contracts = new DeclaredContracts();
        var compiler = root == null ? SamplePackage.compiler()
                : new DefaultPackageCompiler(new DefaultExpressionCompiler(), contracts, contracts);
        Path site = root == null ? sample : Path.of(root);
        if (root == null) {
            var generation = new SampleGeneration(site, 1);
            // Bindings outlive the test patients. Other fixtures use visit-check with a continued writer.
            generation.add(SamplePackage.of("visit-check")
                    .edit("manifest.json", manifest -> manifest.put("id", "matrix-visit"))
                    .edit(SamplePackage.QUESTIONNAIRE, form -> form.put("url", "https://carlos-emr.github.io/native-forms/Questionnaire/matrix-visit"))
                    .edit("assets/storage.json", storage -> storage.remove("backend")), "active", _ -> { });
            generation.useWithoutInventory();
        }
        var failures = new ArrayList<String>();
        try (var database = new StoreDatabase(StoreDatabase.PACKAGED)) {
            var installed = SampleGeneration.open(site, compiler, database.inventory, province);
            var plans = installed.active().values();
            assertThat(installed.problems()).isEmpty();
            assertThat(plans).isNotEmpty();
            var bindings = database.inventory.writers(List.of(), null, List.of(), true);
            var cli = InstalledForms.readOnly(compiler, database.inventory, site.toString(), province);
            var reports = new CapturedReportService(null, null, null, new PdfReportRenderer(HtmlPdfTestServices.newService()),
                    new MessageComposer(), null, null);
            for (var plan : plans) {
                try {
                    assertThat(bindings.get(plan.id())).isEqualTo(new WriterBindings.Decision(true, null));
                    String mode = exercise(database, plan, reports, cli);
                    if (root != null) System.out.println("MATRIX " + province + " " + plan.id() + " " + plan.manifest() + " GENERIC " +
                            (plan.reports().reports().isEmpty() ? "answers" : "layout") + " PDF JSON XML " + mode);
                } catch (Exception | AssertionError failure) {
                    failures.add(plan.id() + ": " + failure);
                }
            }
        }
        assertThat(failures).isEmpty();
    }

    private static String exercise(StoreDatabase database, FormPlan plan, CapturedReportService reports, InstalledForms cli) throws Exception {
        var question = plan.questions().values().stream().filter(q -> q.group() == null && q.isEditable()
                && (q.type() == Question.Type.BOOLEAN || q.type() == Question.Type.TEXT || q.type() == Question.Type.STRING)).findFirst();
        StoredRecord previous = null;
        boolean separate = false;
        var user = new LoggedInInfo();
        user.setLocale(Locale.ENGLISH);
        for (int version = 1; version <= 2; version++) {
            String text = Integer.toString(version);
            var answers = question.map(q -> new Answers(Map.of(q.linkId(), Answer.of(q.type() == Question.Type.BOOLEAN
                    ? Boolean.toString(text.equals("2")) : text)), Map.of())).orElse(Answers.EMPTY);
            if (previous != null && previous.readOnly()) {
                var correction = StoreDatabase.revision(previous, answers, Map.of(), NOW.plusMinutes(version));
                assertThatThrownBy(() -> database.save(database.generic, plan, correction))
                        .isInstanceOf(StoreRefusal.class).hasMessageContaining("read-only");
                separate = true;
            }
            var saved = database.save(database.generic, plan, StoreDatabase.revision(separate ? null : previous, answers, Map.of(), NOW.plusMinutes(version)));
            var pinned = cli.release(saved.manifest()).orElseThrow();
            assertThat(pinned.numbering()).isEqualTo(plan.id());
            var reopened = database.generic.read(pinned, PATIENT, saved.ref()).orElseThrow();
            assertThat(reopened.manifest()).isEqualTo(plan.manifest());
            assertThat(reopened.answers()).isEqualTo(answers);
            var captured = replay(database, pinned, saved.ref().id());
            assertThat(captured.answers()).isEqualTo(answers);
            assertThat(captured.author()).isEqualTo(reopened.author());
            assertThat(captured.created()).isEqualTo(reopened.created());
            assertThat(captured.edited()).isEqualTo(reopened.edited());
            assertThat(captured.manifest()).isEqualTo(plan.manifest());
            var exported = new ExportedForm(pinned, captured, ZoneOffset.UTC);
            assertThat(new String(QuestionnaireResponseComposer.captured(exported), StandardCharsets.UTF_8)).contains(plan.manifest());
            assertThat(new String(QuestionnaireResponseComposer.capturedXml(exported), StandardCharsets.UTF_8)).contains(plan.manifest());
            assertThat(reports.paper(user, exported)).startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
            if (previous != null) {
                assertThat(replay(database, plan, previous.ref().id()).answers()).isEqualTo(previous.answers());
                assertThat(reopened.ref()).isNotEqualTo(previous.ref());
            }
            previous = reopened;
        }
        assertThat(database.one("""
                SELECT CONCAT(COUNT(*), '/', COUNT(DISTINCT instance_id)) FROM native_form_revision r JOIN native_form_instance i USING (instance_id, demographic_no)
                WHERE i.form_key = ? AND i.demographic_no = ?""", plan.id(), PATIENT)).isEqualTo(separate ? "2/2" : "2/1");
        return separate ? "read-only" : "revised";
    }

    /** Replicate CDS binary-column hashing without loading any answers from the editor. */
    private static StoredRecord replay(StoreDatabase database, FormPlan plan, int revision) throws StorageMismatch {
        var row = database.rows("""
                SELECT r.revision_id, r.demographic_no, r.provider_no, r.recorded_at, r.is_complete, r.snapshot,
                       CONCAT('sha256:', SHA2(r.snapshot_sha256, 256)) AS snapshot_sha256, r.source_key, r.source_record_id,
                       i.created_at, LOWER(HEX(s.manifest_sha256)) AS manifest
                FROM native_form_revision r JOIN native_form_instance i USING (instance_id, demographic_no)
                JOIN native_form_release s ON s.release_id = r.release_id
                WHERE r.revision_id = ? AND r.demographic_no = ?""", revision, PATIENT).getFirst();
        var captured = new CapturedRecord(FormLedgerDao.REVISIONS, row.get("manifest"), row, Map.of(), true, row.get("created_at"), Map.of());
        return new CapturedRecordReader(database.tables).read(plan, null, PATIENT, revision, captured);
    }
}
