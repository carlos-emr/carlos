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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OutsideFormExport;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
class XmlExportReviewUnitTest {
    private static final ResourceBundle MESSAGES = ResourceBundle.getBundle("cdsExportMessages", Locale.ENGLISH);
    private static final String MARKS = """
            {"name":"figure","firstTicked":[{"answer":"squareSeen","code":"SYNTHETIC square"},
                                             {"answer":"circleSeen","code":"SYNTHETIC circle"}]}
            """;
    private static final String SLOTS = """
            {"name":"pointA","answer":"remark","integerList":{"following":["pointB","pointC"],
                                                             "minimum":1,"maximum":99999}}
            """;
    @TempDir
    private Path folder;

    @Test
    void shouldGroupMissingElementsByReason_whenTheSameReasonRecurs() throws Exception {
        var form = saved("""
                {"name":"left","answer":"edgeLeft"},
                {"name":"subject","patient":"name"},
                {"name":"born","patient":"birthDate"},
                {"name":"top","answer":"edgeTop"},
                {"name":"finish","unassessed":"SYNTHETIC default"},
                {"name":"notes","answer":"remark"},
                {"name":"size","answer":"shapeSize","omitCode":"3"}
                """, Map.of("edgeTop", Answer.BLANK, "shapeSize", Answer.of("3")), Set.of("remark"));

        String withheld = review(form, false);
        assertThat(withheld).startsWith(MESSAGES.getString("forms.review.withheld") + "\n")
                .contains(MESSAGES.getString("forms.review.missing") + " (5)")
                .containsOnlyOnce("NOT_RECORDED (2)")
                .containsSubsequence("NOT_RECORDED (2)", "  left <- edgeLeft\n  top <- edgeTop\n",
                        "PATIENT_FACT_UNAVAILABLE (1)", "  born <- birthDate\n",
                        "UNREADABLE (1)", "  notes <- remark\n", "UNSET_CODE (1)", "  size <- shapeSize\n",
                        "NO_SOURCE_QUESTION (1)", "  finish\n")
                .doesNotContain("subject <-", "SYNTHETIC");
        assertThat(review(form, true)).isEqualTo(MESSAGES.getString("forms.review.included")
                + withheld.substring(withheld.indexOf('\n')));
    }

    @Test
    void shouldKeepUnusableAnswersPrivate_whenScalingOrChoiceTranslationFails() throws Exception {
        var form = saved("""
                {"name":"span","answer":"edgeTop","number":"wholeText","scale":{"factor":100,"below":20}},
                {"name":"size","answer":"shapeSize","omitCode":"3"},
                {"name":"notes","answer":"remark"}
                """, Map.of("edgeTop", Answer.of("87216"), "shapeSize", unrepresented(),
                "remark", Answer.of("SYNTHETIC written text")), Set.of());

        assertThat(review(form, true)).contains("RECORDED_NOT_USABLE (2)", "  span <- edgeTop\n  size <- shapeSize\n")
                .doesNotContain("87216", "SYNTHETIC", "UNSET_CODE", "notes <-");
    }

    @Test
    void shouldDistinguishConflictingMarks_fromNoSelection() throws Exception {
        var none = saved(MARKS, Map.of("circleSeen", Answer.NO), Set.of());
        var both = saved(MARKS, Map.of("squareSeen", Answer.YES, "circleSeen", Answer.YES), Set.of());

        assertThat(review(none, false)).contains("NO_SELECTION (1)", "  figure <- squareSeen, circleSeen\n")
                .doesNotContain("CONFLICTING_SELECTION");
        assertThat(review(both, false)).contains("CONFLICTING_SELECTION (1)", "  figure <- squareSeen, circleSeen\n")
                .doesNotContain("NO_SELECTION", "SYNTHETIC");
    }

    @Test
    void shouldIdentifyDamagedOrUnrepresentedMarks_withoutDisclosingTheirContents() throws Exception {
        var damaged = saved(MARKS, Map.of(), Set.of("circleSeen"));
        var unknown = saved(MARKS, Map.of("squareSeen", unrepresented()), Set.of());

        assertThat(review(damaged, false)).contains("UNREADABLE (1)").doesNotContain("SYNTHETIC", "NO_SELECTION");
        assertThat(review(unknown, false)).contains("RECORDED_NOT_USABLE (1)").doesNotContain("SYNTHETIC", "NO_SELECTION");
    }

    @Test
    void shouldListOnlyUnfilledSlots_whenSomeIntegersWereWritten() throws Exception {
        var form = saved(SLOTS, Map.of("remark", Answer.of("63891")), Set.of());

        assertThat(review(form, true)).contains("LIST_TOO_SHORT (2)", "  pointB <- remark\n  pointC <- remark\n")
                .doesNotContain("pointA", "63891", "LIST_NOT_USABLE");
    }

    @Test
    void shouldDistinguishARejectedList_fromAnAbsentList() throws Exception {
        var rejected = saved(SLOTS, Map.of("remark", Answer.of("42671,42671")), Set.of());
        var absent = saved(SLOTS, Map.of(), Set.of());

        assertThat(review(rejected, false)).contains("LIST_NOT_USABLE (3)",
                "  pointA <- remark\n  pointB <- remark\n  pointC <- remark\n").doesNotContain("LIST_TOO_SHORT", "42671");
        assertThat(review(absent, false)).contains("NOT_RECORDED (3)").doesNotContain("LIST_NOT_USABLE", "LIST_TOO_SHORT");
    }

    @Test
    void shouldReportOnlyExplicitDefaults_whenTheDocumentIsComplete() throws Exception {
        var form = saved("""
                {"name":"colour","unassessed":"SYNTHETIC default"},
                {"name":"border","firstTicked":[{"answer":"outline","code":"yes"}],"ifUnticked":"none"},
                {"name":"summary","textLines":["remark"]},
                {"name":"texture","unassessed":"SYNTHETIC default"}
                """, Map.of(), Set.of());

        String text = review(form, false);
        assertThat(text).startsWith(MESSAGES.getString("forms.review.scope"))
                .contains("NO_SOURCE_QUESTION (2)", "  colour\n  texture\n")
                .doesNotContain("SYNTHETIC", "  border", "  summary", MESSAGES.getString("forms.review.missing"));
        assertThat(review(form, true)).isEqualTo(text);
    }

    @Test
    void shouldReturnEmptyText_whenThereAreNoGapsOrDefaults() throws Exception {
        var form = saved(MARKS, Map.of("squareSeen", Answer.YES), Set.of());

        assertThat(review(form, false)).isEmpty();
        assertThat(review(form, true)).isEmpty();
    }

    private static Answer unrepresented() {
        return new Answer(Answer.State.UNREPRESENTED, "SYNTHETIC unknown code");
    }

    private static String review(ExportedForm form, boolean include) throws FormRefusal {
        var document = OutsideFormExport.write(form, "survey", Map.of("name", "SYNTHETIC name"));
        return XmlExportReview.describe(form, form.plan().exports().get("survey"), document.missing(), include, MESSAGES);
    }

    private ExportedForm saved(String fields, Map<String, Answer> values, Set<String> unreadable) throws Exception {
        String format = """
                {"format":1,"exports":{"survey":{"title":"Geometry survey","type":"xml","element":"drawing",
                 "records":"all","allFieldsRequired":true,"fields":[%s]}}}
                """.formatted(fields);
        SamplePackage.of("shape-map")
                .set("behaviour", "/choices", "[{'relation':'exclusive','members':['circleSeen','squareSeen']}]")
                .attachment(SamplePackage.QUESTIONNAIRE, data -> data.withObject("/companions").putObject("exports")
                        .put("path", "assets/exports.json").put("sha256", "0".repeat(64)))
                .file("assets/exports.json", format.getBytes(StandardCharsets.UTF_8))
                .write(folder);
        var plan = SamplePackage.compiler().compile(folder);
        var damaged = unreadable.stream().map(id -> new StoredRecord.Undisplayed(id, null, "SYNTHETIC damaged")).toList();
        var record = new StoredRecord(new RecordRef(plan.numbering(), 1), 7, "SYNTHETIC author", null, null,
                plan.manifest(), "unknown", new Answers(values, Map.of()), damaged, "SYNTHETIC fingerprint",
                true, true, true, null, null, unreadable);
        return new ExportedForm(plan, record, ZoneOffset.UTC);
    }
}
