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
package io.github.carlos_emr.carlos.form.structured.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.dao.forms.RehabStudyFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.model.rehab.FormCESD;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("form")
@Tag("integration")
@EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
class NativeRehabWorkflowIntegrationTest {
    private static final String WORKFLOW = "assets/workflow.json";
    private static final String SCORING = "assets/scoring.json";

    private static Definition definition(String name) throws IOException {
        Path root = Path.of(System.getProperty("carlos.forms.test.root"), name);
        var routes = new ObjectMapper().readTree(Files.readString(root.resolve("assets/routes.json")));
        var type = RehabStudyForms.forFormClass(routes.required("formClass").textValue()).orElseThrow();
        try (var stream = Files.newInputStream(root.resolve("form.json"))) {
            var assets = new HashMap<String, String>();
            var workflow = Files.readString(root.resolve(WORKFLOW));
            assets.put(WORKFLOW, workflow);
            var scoring = root.resolve(SCORING);
            if (Files.isRegularFile(scoring)) assets.put(SCORING, Files.readString(scoring));
            for (var variant : new ObjectMapper().readTree(workflow).path("sourceSpecificHistory")) {
                assets.put(variant.textValue(), Files.readString(root.resolve(variant.textValue())));
            }
            var definition = new Definition("rehab", type.view(), type.formClass(), type.table(),
                    new FormBindingParser().load(stream), "test", name, Files.readString(root.resolve("form.json")),
                    assets, null, List.of(type.view()));
            new RehabAdapter().verify(definition);
            return definition;
        }
    }

    private static Definition variant(Definition form, String layout, Map<String, String> assets) {
        return new Definition(form.family(), form.view(), form.formClass(), form.table(), form.bindings(),
                form.digest(), form.title(), layout, assets, null, form.views());
    }

    private static RehabSnapshot fresh(Definition definition) {
        var chart = new Properties();
        chart.setProperty("demographic_no", "42");
        chart.setProperty("studyID", "Example");
        chart.setProperty("formCreated", "2026/02/01");
        return RehabSnapshot.initial(RehabAdapter.type(definition), 42, 0, chart);
    }

    private static LegacyFormValues save(Definition definition, RehabSnapshot baseline, Map<String, String> edits) {
        var values = new HashMap<String, String>();
        baseline.values().columns().forEach((key, value) -> values.put(key, value == null ? "" : value));
        baseline.values().flags().forEach((key, value) -> {
            if (Boolean.TRUE.equals(value)) values.put(key, "on");
        });
        values.put("formCreated", baseline.created());
        values.put("studyID", baseline.studyId());
        values.put("confirmedIncomplete", "");
        values.put("submit", "save");
        values.putAll(edits);
        return new RehabSubmission(baseline.fingerprint(), values).validate(baseline, definition);
    }

    @ParameterizedTest
    @ValueSource(strings = {"caregiver", "cost-questionnaire", "grip-strength", "intake-information",
            "self-efficacy", "self-management", "fdi-function", "fdi-disability"})
    void verifiesWorkflowAndKeepsUntouchedBlankFields(String name) throws Exception {
        var form = definition(name);
        var source = fresh(form);
        assertThat(RehabWorkflow.read(form).context()).containsKey("rehab");
        assertThat(save(form, source, Map.of())).isEqualTo(source.values());
    }

    @Test void verifiesTheConfiguredCesdScoreUnderThePatientLockBeforeWriting() throws IOException {
        var form = definition("cesd");
        var actor = mock(LoggedInInfo.class);
        var forms = mock(RehabStudyFormDao.class);
        var demographics = mock(DemographicManager.class);
        var security = mock(SecurityInfoManager.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        when(demographics.getDemographic(actor, 42)).thenReturn(new Demographic());
        var service = new RehabStudyFormService(forms, demographics, security, mock(RecordDirectory.class));
        var opening = service.openStructured(actor, form, 42, 0);
        var fields = new HashMap<>(Map.of("studyID", opening.studyId(), "formCreated", opening.created(),
                "submit", "save", "confirmedIncomplete", "", "Q1Most", "on", "Q4Rare", "on", "score", "5"));
        var incorrect = new RehabSubmission(opening.fingerprint(), fields);
        assertThatThrownBy(() -> service.saveStructured(actor, form, 42, 0, incorrect))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Incorrect calculated score");
        verify(forms).lockAndFindEditsSince(eq(FormCESD.class), eq(42), any());
        verify(forms, never()).persist(any());

        // The first item scores three for Most. The fourth is reverse coded and scores three for Rare.
        fields.put("score", "6");
        var retry = new RehabSubmission(opening.fingerprint(), fields);
        doAnswer(call -> {
            var row = call.getArgument(0, FormCESD.class);
            assertThat(ReflectionTestUtils.getField(row, "score")).isEqualTo("6");
            assertThat(ReflectionTestUtils.getField(row, "q1Most")).isEqualTo((byte) 1);
            assertThat(ReflectionTestUtils.getField(row, "q4Rare")).isEqualTo((byte) 1);
            ReflectionTestUtils.setField(row, "id", 17);
            return null;
        }).when(forms).persist(any());
        assertThat(service.saveStructured(actor, form, 42, 0, retry)).isEqualTo(17);
        verify(forms).flush();
    }

    @Test void requiresTheCalculateButtonAndItsMatchingScoreDefinition() throws IOException {
        var form = definition("cesd");
        assertThat(NativeFormScore.configured(form)).isPresent();
        var display = new ObjectMapper().readTree(form.json());
        var buttons = display.findParents("target").stream()
                .filter(node -> "calculate".equals(node.path("kind").textValue())).toList();
        assertThat(buttons).hasSize(1);
        var button = (ObjectNode) buttons.getFirst();
        button.put("target", "Q1Most");
        var misdirected = variant(form, display.toString(), form.assets());
        assertThatThrownBy(() -> NativeFormScore.verify(misdirected)).isInstanceOf(IllegalArgumentException.class);
        button.put("kind", "span");
        var missing = variant(form, display.toString(), form.assets());
        assertThatThrownBy(() -> NativeFormScore.verify(missing)).isInstanceOf(IllegalArgumentException.class);
        var unconfigured = variant(form, form.json(), Map.of());
        assertThatThrownBy(() -> NativeFormScore.verify(unconfigured)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void rejectsUnknownCalculationsBeforeAnyQuestionnaireIsOpened() throws IOException {
        var form = definition("grip-strength");
        var workflow = form.asset(WORKFLOW);
        var calculation = (ObjectNode) workflow.at("/calculations/0");
        calculation.put("operation", "median");
        var unsupported = variant(form, form.json(), Map.of(WORKFLOW, workflow.toString()));
        assertThatThrownBy(() -> RehabWorkflow.read(unsupported)).isInstanceOf(IOException.class)
                .hasRootCauseMessage("Unknown calculation");
    }

    @ParameterizedTest
    @ValueSource(strings = {"NaN", "1e2", "."})
    void rejectsNonDecimalReadingsInsteadOfCountingThemAsMissing(String entered) throws IOException {
        var form = definition("grip-strength");
        var source = fresh(form);
        var incomplete = Map.of("dom1", entered, "dom2", "2", "domAvg", "");
        assertThatThrownBy(() -> save(form, source, incomplete)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Expected a finite decimal");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-2147483649", "2147483648"})
    void rejectsScoresThatWouldOverflowTheNativeIntegerColumn(String entered) throws IOException {
        var form = definition("caregiver");
        var source = fresh(form);
        var input = Map.of("SRBScore", entered);
        assertThatThrownBy(() -> save(form, source, input)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Expected a whole number");
    }

    @Test void independentlyChecksRoundedMeansAndUntouchedHistoricalScores() throws Exception {
        var form = definition("grip-strength");
        var base = fresh(form);
        var readings = Map.of("dom1", "1", "dom2", "2", "dom3", "4", "domAvg", "2.33");
        assertThat(save(form, base, readings).columns()).containsAllEntriesOf(readings);
        for (String invalid : List.of("2.34", "", "0")) {
            var edited = new HashMap<>(readings);
            edited.put("domAvg", invalid);
            assertThatThrownBy(() -> save(form, base, edited)).isInstanceOf(IllegalArgumentException.class);
        }
        var averageOnly = Map.of("domAvg", "1");
        assertThatThrownBy(() -> save(form, base, averageOnly))
                .isInstanceOf(IllegalArgumentException.class);
        var incorrectAverage = Map.of("dom1", "100", "dom2", "100", "dom3", "101", "domAvg", "100.33");
        assertThatThrownBy(() -> save(form, base, incorrectAverage))
                .isInstanceOf(IllegalArgumentException.class);
        var old = new HashMap<>(base.values().columns());
        old.putAll(readings);
        old.put("domAvg", "2.3");
        old.put("nonDomAvg", null);
        var history = new RehabSnapshot(42, 7, 7, base.created(), base.studyId(),
                new LegacyFormValues(old, Map.of(), Map.of()), Map.of());
        assertThat(save(form, history, Map.of("nonDom1", "0")).columns())
                .containsEntry("domAvg", "2.3").containsEntry("nonDomAvg", null);
        assertThat(save(form, history, Map.of("dom2", "", "domAvg", "")).columns()).containsEntry("domAvg", "");
    }

    @Test void matchesWorkflowIdentityAgainstTheContainingPackageAndChecksHistoricalStorage() throws Exception {
        var current = definition("2minwalk");
        var root = Path.of(System.getProperty("carlos.forms.test.root"), "2minwalk");
        var history = Files.readString(root.resolve("assets/history-5036.json"));
        var parser = new FormBindingParser();
        var variant = parser.project(new ObjectMapper().readTree(history));
        var workflow = (ObjectNode) current.asset(WORKFLOW);
        workflow.put("form", current.bindings().id()).put("edition", current.bindings().edition());
        var assets = new HashMap<>(current.assets());
        assets.put(WORKFLOW, workflow.toString());
        assertThat(assets).containsEntry("assets/history-5036.json", history)
                .containsKey("assets/history-unmarked.json");
        var packageForm = new Definition(current.family(), current.view(), current.formClass(), current.table(),
                current.bindings(), current.digest(), current.title(), current.json(), assets, null, current.views());
        var historical = new Definition(current.family(), current.view(), current.formClass(), current.table(),
                variant, current.digest(), current.title(), history, assets, null, current.views());
        var adapter = new RehabAdapter();
        adapter.verify(packageForm);
        adapter.verifyHistorical(historical);
        assertThatThrownBy(() -> adapter.verify(historical)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> adapter.verifyHistorical(packageForm)).isInstanceOf(IOException.class);
    }

    @Test void rejectsUnreachableGuideStepsAndMissingTemporaryScoreSlots() throws Exception {
        var form = definition("fdi-function");
        var workflow = form.asset(WORKFLOW);
        var pages = (com.fasterxml.jackson.databind.node.ArrayNode) workflow.at("/guide/sections/0/pages");
        var second = pages.get(1);
        pages.set(1, pages.get(2));
        pages.set(2, second);
        var reordered = new Definition(form.family(), form.view(), form.formClass(), form.table(), form.bindings(),
                form.digest(), form.title(), form.json(), Map.of(WORKFLOW, workflow.toString()),
                null, form.views());
        assertThatThrownBy(() -> new RehabAdapter().verify(reordered)).isInstanceOf(IOException.class);
        var missing = new Definition(form.family(), form.view(), form.formClass(), form.table(), form.bindings(),
                form.digest(), form.title(), form.json().replace("\"data\"", "\"compact\""), form.assets(),
                null, form.views());
        assertThatThrownBy(() -> new RehabAdapter().verify(missing)).isInstanceOf(IOException.class);
    }

    @Test void rejectsFractionalIntegerColumnsAndIncorrectScoresOnEitherSideOfAChoice() throws Exception {
        var form = definition("caregiver");
        var source = fresh(form);
        assertThat(save(form, source, Map.of("Q1Y", "on", "Q2N", "on", "score1", "1")).columns()).containsEntry("score1", "1");
        assertThat(save(form, source, Map.of("Q1N", "on", "score1", "0")).columns()).containsEntry("score1", "0");
        for (var edits : List.of(Map.of("Q1Y", "on", "score1", "0"), Map.of("Q1N", "on", "score1", "1"),
                Map.of("dobMonth", "13"), Map.of("SRBScore", "101"), Map.of("score1", "12"))) {
            assertThatThrownBy(() -> save(form, source, edits)).isInstanceOf(IllegalArgumentException.class);
        }
        var cost = definition("cost-questionnaire");
        assertThat(save(cost, fresh(cost), Map.of("paidServiceCost1", "13")).columns()).containsEntry("paidServiceCost1", "13");
        assertThat(save(cost, fresh(cost), Map.of("itemCost1", "0.0000001")).columns()).containsEntry("itemCost1", "0.0000001");
        for (var edits : List.of(Map.of("paidServiceCost1", "12.5"), Map.of("paidServiceCost1", "10000"),
                Map.of("itemCost1", "1.0000000000000001"), Map.of("paidServiceHour1", "1.00000000000000001"),
                Map.of("paidServiceHour1", "4.2"), Map.of("paidServiceHour1", "2147483648"))) {
            var opening = fresh(cost);
            assertThatThrownBy(() -> save(cost, opening, edits)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test void requiresAReviewedNegativeBeforeCountingAStoredUnrecognizedAnswerAsUnchecked() throws Exception {
        var form = definition("caregiver");
        var source = fresh(form);
        var text = new HashMap<>(source.values().columns());
        text.put("score1", "9");
        var old = new RehabSnapshot(42, 3, 3, source.created(), source.studyId(),
                new LegacyFormValues(text, source.values().flags(), Map.of()), Map.of("Q1Y", (byte) 7));
        var resolved = save(form, old, Map.of("Q1Y", "off", "Q2Y", "on", "score1", "1"));
        assertThat(resolved.flags()).containsEntry("Q1Y", false).containsEntry("Q2Y", true);
        assertThat(resolved.columns()).containsEntry("score1", "1");
        assertThat(save(form, old, Map.of("Q1Y", "off", "score1", "0")).columns()).containsEntry("score1", "0");
        Map<String, String> stale = Map.of("Q1Y", "off", "score1", "9");
        assertThatThrownBy(() -> save(form, old, stale)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void preservesAmbiguousHistoricalAnswersButNeverUsesThemForANewTotal() throws Exception {
        var form = definition("caregiver");
        var source = fresh(form);
        var text = new HashMap<>(source.values().columns());
        text.put("score1", "9");
        for (boolean conflicting : List.of(true, false)) {
            var flags = new HashMap<>(source.values().flags());
            flags.put("Q1Y", conflicting);
            flags.put("Q1N", conflicting);
            var old = new RehabSnapshot(42, 3, 3, source.created(), source.studyId(),
                    new LegacyFormValues(text, flags, Map.of()), conflicting ? Map.of() : Map.of("Q1Y", (byte) 7));
            var unrelated = save(form, old, Map.of("dobMonth", "3"));
            assertThat(unrelated.flags()).isEqualTo(flags);
            assertThat(unrelated.columns()).containsEntry("score1", "9");
            var newTotal = Map.of("Q2Y", "on", "score1", conflicting ? "2" : "1");
            assertThatThrownBy(() -> save(form, old, newTotal)).isInstanceOf(IllegalArgumentException.class);
            if (!conflicting) {
                assertThat(save(form, old, Map.of("Q1Y", "on", "score1", "1")).columns()).containsEntry("score1", "1");
            }
        }
    }

    @Test void advisoryOverridesMustIdentifyTheExactChangedFields() throws Exception {
        var form = definition("intake-information");
        var source = fresh(form);
        for (var edits : List.of(Map.of("nbpplInHousehold", "-1"), Map.of("nbpplInHousehold", "7"),
                Map.of("nbpplInHousehold", "7", "confirmedRanges", "ActPaidWk"), Map.of("phone", "999"))) {
            assertThatThrownBy(() -> save(form, source, edits)).isInstanceOf(IllegalArgumentException.class);
        }
        var high = Map.of("nbpplInHousehold", "7", "ActPaidWk", "60", "confirmedRanges", "ActPaidWk,nbpplInHousehold");
        assertThat(save(form, source, high).columns()).containsEntry("ActPaidWk", "60");
    }

    @Test void uncheckingEducationAppliesTheFallbackEvenForAnUntouchedHistoricalString() throws Exception {
        var form = definition("self-management");
        var source = fresh(form);
        var old = new HashMap<>(source.values().columns());
        old.put("healthEducationHours", "n/a");
        old.put("healthEducationScore", "3");
        var flags = new HashMap<>(source.values().flags());
        flags.put("healthEducationY", true);
        var history = new RehabSnapshot(42, 7, 7, source.created(), source.studyId(),
                new LegacyFormValues(old, flags, Map.of()), Map.of());
        var values = new HashMap<String, String>();
        old.forEach((key, value) -> values.put(key, value == null ? "" : value));
        values.putAll(Map.of("formCreated", source.created(), "studyID", source.studyId(), "submit", "save",
                "confirmedIncomplete", "", "healthEducationScore", "1"));
        var saved = new RehabSubmission(history.fingerprint(), values).validate(history, form);
        assertThat(saved.columns()).containsEntry("healthEducationHours", "n/a").containsEntry("healthEducationScore", "1");
        assertThat(saved.flags()).containsEntry("healthEducationY", false);
    }

    @Test void onlyExplicitRehabilitationActionsCanTriggerCompletion() throws Exception {
        var form = definition("self-management");
        var source = fresh(form);
        var unknownAction = Map.of("submit", "unknown");
        assertThatThrownBy(() -> save(form, source, unknownAction))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("action");
        var emptySubmission = new RehabSubmission(source.fingerprint(), Map.of());
        assertThatThrownBy(() -> emptySubmission.validate(source, form))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("action");
    }

    @Test void missingMeansUseAnEmptyLegacyValueAndNeverAnOversizedMarker() throws Exception {
        var form = definition("self-efficacy");
        var source = fresh(form);
        assertThat(save(form, source, Map.of("ex1", "2")).columns()).containsEntry("exerScore", "");
        assertThat(save(form, source, Map.of("ex1", "2", "ex3", "8", "exerScore", "3.33")).columns())
                .containsEntry("exerScore", "3.33");
        var inconsistentScore = Map.of("ex1", "2", "exerScore", "missing");
        assertThatThrownBy(() -> save(form, source, inconsistentScore))
                .isInstanceOf(IllegalArgumentException.class);
        var management = definition("self-management");
        var values = Map.of("ex1", "4", "exTime1", "180", "ex2", "1", "ex3", "3", "exTime2To6", "135",
                "healthEducationY", "on", "healthEducationHours", "6", "healthEducationScore", "3");
        assertThat(save(management, fresh(management), values).columns()).containsEntry("healthEducationScore", "3");
        var opening = fresh(management);
        var invalidExercise = Map.of("ex1", "5", "exTime1", "0");
        assertThatThrownBy(() -> save(management, opening, invalidExercise))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
