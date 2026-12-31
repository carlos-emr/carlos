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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Opt-in release drill. Supply locally packed packages and approved inventories on a disposable stock schema only. */
@Tag("integration")
class PackageStorageMatrixIntegrationTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 10, 10, 0);

    @Test
    void shouldSaveAndReplayEachPackage_onStockSchema() throws Exception {
        String root = System.getProperty("native.forms.matrix");
        assumeTrue(root != null);
        String province = System.getProperty("native.forms.province");
        assertThat(province).isIn("ON", "BC");
        var contracts = new DeclaredContracts();
        var compiler = new DefaultPackageCompiler(new DefaultExpressionCompiler(), contracts, contracts);
        var plans = new ArrayList<FormPlan>();
        try (var files = Files.list(Path.of(root))) {
            for (Path path : files.filter(Files::isDirectory).sorted().toList()) plans.add(compiler.compile(path));
        }
        assertThat(plans).isNotEmpty();
        var inventory = JSON.readTree(Path.of(root, "inventory.json").toFile());
        var failures = new ArrayList<String>();
        try (var database = new StoreDatabase(StoreDatabase.PACKAGED)) {
            var problems = database.inventory.apply(inventory, province);
            var refused = problems.stream().map(SourceInventory.Problem::source).toList();
            var bindings = database.inventory.writers(plans, inventory, refused, false);
            var reports = new CapturedReportService(null, null, null, new PdfReportRenderer(HtmlPdfTestServices.newService()),
                    new MessageComposer(), null, null);
            for (var plan : plans) {
                try {
                    assertThat(bindings.get(plan.id())).isEqualTo(new WriterBindings.Decision(true, null));
                    exercise(database, plan.genericWriter(), reports);
                    System.out.println("MATRIX " + province + " " + plan.id() + " " + plan.manifest() + " GENERIC " +
                            (plan.reports().reports().isEmpty() ? "answers" : "layout") + " PDF JSON XML");
                } catch (Exception | AssertionError failure) {
                    failures.add(plan.id() + ": " + failure);
                }
            }
        }
        assertThat(failures).isEmpty();
    }

    private static void exercise(StoreDatabase database, FormPlan plan, CapturedReportService reports) throws Exception {
        var question = plan.questions().values().stream().filter(q -> q.group() == null && q.isEditable()
                && (q.type() == Question.Type.BOOLEAN || q.type() == Question.Type.TEXT || q.type() == Question.Type.STRING)).findFirst();
        StoredRecord previous = null;
        var user = new LoggedInInfo();
        user.setLocale(Locale.ENGLISH);
        for (int version = 1; version <= 2; version++) {
            String text = Integer.toString(version);
            var answers = question.map(q -> new Answers(Map.of(q.linkId(), Answer.of(q.type() == Question.Type.BOOLEAN
                    ? Boolean.toString(text.equals("2")) : text)), Map.of())).orElse(Answers.EMPTY);
            var saved = database.save(database.generic, plan, StoreDatabase.revision(previous, answers, Map.of(), NOW.plusMinutes(version)));
            var reopened = database.generic.read(plan, PATIENT, saved.ref()).orElseThrow();
            assertThat(reopened.manifest()).isEqualTo(plan.manifest());
            assertThat(reopened.answers()).isEqualTo(answers);
            var exported = new ExportedForm(plan, reopened, ZoneOffset.UTC);
            assertThat(new String(QuestionnaireResponseComposer.captured(exported), StandardCharsets.UTF_8)).contains(plan.manifest());
            assertThat(new String(QuestionnaireResponseComposer.capturedXml(exported), StandardCharsets.UTF_8)).contains(plan.manifest());
            assertThat(reports.paper(user, exported)).startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
            previous = reopened;
        }
    }
}
