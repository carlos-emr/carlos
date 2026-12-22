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

import static io.github.carlos_emr.carlos.form.structured.WalkFixture.TYPE;
import static io.github.carlos_emr.carlos.form.structured.WalkFixture.blank;
import static io.github.carlos_emr.carlos.form.structured.WalkFixture.definition;
import static io.github.carlos_emr.carlos.form.structured.WalkFixture.post;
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

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.forms.RehabStudyFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.model.rehab.Form2MinWalk;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyAssessment;
import io.github.carlos_emr.carlos.form.structured.assembler.NativeFormPageAssembler;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@Tag("form")
class NativeRehabFormUnitTest {
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final RehabStudyFormDao dao = mock(RehabStudyFormDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicManager demographics = mock(DemographicManager.class);
    private final RehabStudyFormService service = new RehabStudyFormService(dao, demographics, security, mock(RecordDirectory.class));
    private final Form2MinWalk history = new Form2MinWalk();

    @BeforeEach
    void setup() {
        when(actor.getLoggedInProviderNo()).thenReturn("4001");
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 12)).thenReturn(true);
        when(dao.latestId(Form2MinWalk.class, 12)).thenReturn(8);
        when(dao.findForPatient(Form2MinWalk.class, 12, 6)).thenReturn(history);
        ReflectionTestUtils.setField(history, "id", 6);
        history.setDemographicNo(12);
        history.setStudyId("fixed");
        ReflectionTestUtils.setField(history, "distance", "imported");
        ReflectionTestUtils.setField(history, "q1Cmt", "  raw\r\ntext  ");
        ReflectionTestUtils.setField(history, "q1tried", (byte) 1);
        ReflectionTestUtils.setField(history, "q1FullTandem10", (byte) 1);
        ReflectionTestUtils.setField(history, "q3Unable", (byte) 7);
    }

    @Test
    void keepsNullsRawValuesAndHistoricalConflictsInTheNewVersion() {
        var snapshot = service.openStructured(actor, definition(), 12, 6);
        var fields = post(snapshot);
        fields.put("Q3Cmt", "changed");
        doAnswer(invocation -> {
            var copy = invocation.getArgument(0, RehabStudyAssessment.class);
            ReflectionTestUtils.setField(copy, "id", 9);
            assertThat(copy.getProviderNo()).isEqualTo(4001);
            assertThat(copy.getStudyId()).isEqualTo("fixed");
            assertThat(copy.getFormCreated()).isNull();
            assertThat(ReflectionTestUtils.getField(copy, "q1Cmt")).isEqualTo("  raw\r\ntext  ");
            assertThat(ReflectionTestUtils.getField(copy, "distance")).isEqualTo("imported");
            assertThat(ReflectionTestUtils.getField(copy, "q3Cmt")).isEqualTo("changed");
            assertThat(ReflectionTestUtils.getField(copy, "q2Cmt")).isNull();
            assertThat(ReflectionTestUtils.getField(copy, "q1SideBySide10")).isNull();
            assertThat(ReflectionTestUtils.getField(copy, "q1tried")).isEqualTo((byte) 1);
            assertThat(ReflectionTestUtils.getField(copy, "q1FullTandem10")).isEqualTo((byte) 1);
            assertThat(ReflectionTestUtils.getField(copy, "q3Unable")).isEqualTo((byte) 7);
            return null;
        }).when(dao).persist(any());
        assertThat(service.saveStructured(actor, definition(), 12, 6,
                new RehabSubmission(snapshot.fingerprint(), fields))).isEqualTo(9);
        verify(dao).flush();
        assertThat(ReflectionTestUtils.getField(history, "q3Cmt")).isNull();
        assertThat(history.getId()).isEqualTo(6);
    }

    @Test
    void keepsTheOriginalDayOfANewQuestionnaireAfterMidnight() {
        when(demographics.getDemographic(actor, 12)).thenReturn(new Demographic());
        var day = LocalDate.of(2024, Month.FEBRUARY, 29);
        var form = definition();
        var opening = service.openStructured(actor, form, 12, 0).openedOn(day);
        var fields = post(opening);
        fields.put("distance", "55.0");
        var submission = new RehabSubmission(opening.fingerprint(), fields);
        doAnswer(invocation -> {
            var copy = invocation.getArgument(0, RehabStudyAssessment.class);
            assertThat(copy.getFormCreated()).isEqualTo(java.sql.Date.valueOf(day));
            ReflectionTestUtils.setField(copy, "id", 9);
            return null;
        }).when(dao).persist(any());
        assertThat(service.saveStructured(actor, form, 12, 0, submission)).isEqualTo(9);
    }

    @Test
    void crossingMidnightDoesNotAcceptAChangedHeaderStudyOrConcurrentRevision() {
        when(demographics.getDemographic(actor, 12)).thenReturn(new Demographic());
        var form = definition();
        var opening = service.openStructured(actor, form, 12, 0).openedOn(LocalDate.of(2024, Month.FEBRUARY, 29));
        var fields = post(opening);
        fields.put("distance", "55.0");
        var original = new RehabSubmission(opening.fingerprint(), fields);
        fields.put("formCreated", "2024/03/01");
        var wrongDate = new RehabSubmission(opening.fingerprint(), fields);
        assertThatThrownBy(() -> service.saveStructured(actor, form, 12, 0, wrongDate))
                .isInstanceOf(IllegalArgumentException.class);
        when(dao.findStudyId(12)).thenReturn(Optional.of("new-study"));
        assertThatThrownBy(() -> service.saveStructured(actor, form, 12, 0, original))
                .isInstanceOf(RehabSubmission.Stale.class);
        when(dao.findStudyId(12)).thenReturn(Optional.empty());
        when(dao.latestId(Form2MinWalk.class, 12)).thenReturn(9);
        assertThatThrownBy(() -> service.saveStructured(actor, form, 12, 0, original))
                .isInstanceOf(RehabSubmission.Stale.class);
        verify(dao, never()).persist(any());
    }

    @Test
    void earlierEditorTicketsStillRequireTheFullDigestOfTheCurrentDefaults() {
        var snapshot = blank();
        var fields = post(snapshot);
        fields.put("distance", "55.0");
        String token = snapshot.fingerprint();
        var original = new RehabSubmission(token.substring(token.indexOf(':') + 1), fields);
        var sameDay = original.atOpening(snapshot);
        assertThat(original.validate(sameDay, definition().bindings()).columns()).containsEntry("distance", "55.0");
        var tomorrow = original.atOpening(snapshot.openedOn(LocalDate.of(2026, Month.MARCH, 2)));
        var bindings = definition().bindings();
        assertThatThrownBy(() -> original.validate(tomorrow, bindings)).isInstanceOf(RehabSubmission.Stale.class);
        var malformed = new RehabSubmission("invalid", fields);
        assertThatThrownBy(() -> malformed.atOpening(snapshot)).isInstanceOf(RehabSubmission.Stale.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"on", "off"})
    void aReviewedUnrecognizedAnswerCanBeConfirmedEitherWayWithoutChangingTheOriginal(String choice) {
        var snapshot = service.openStructured(actor, definition(), 12, 6);
        var fields = post(snapshot);
        fields.put("Q3Unable", choice);
        var candidate = new RehabSubmission(snapshot.fingerprint(), fields).validate(snapshot, definition());
        var next = snapshot.version(TYPE, candidate);
        assertThat(ReflectionTestUtils.getField(next, "q3Unable")).isEqualTo((byte) ("on".equals(choice) ? 1 : 0));
        assertThat(ReflectionTestUtils.getField(history, "q3Unable")).isEqualTo((byte) 7);
        assertThat(ReflectionTestUtils.getField(next, "q1SideBySide10")).isNull();
    }

    @Test
    void rejectsUncheckedConfirmationsForNewOrRecognizedAnswers() {
        var fresh = post(blank());
        fresh.put("distance", "55.0");
        fresh.put("Q3Unable", "off");
        assertThatThrownBy(() -> validate(fresh)).isInstanceOf(IllegalArgumentException.class);
        var snapshot = service.openStructured(actor, definition(), 12, 6);
        var form = definition();
        for (String name : List.of("Q1tried", "Q1SideBySide10")) {
            var fields = post(snapshot);
            fields.put(name, "off");
            var forged = new RehabSubmission(snapshot.fingerprint(), fields);
            assertThatThrownBy(() -> forged.validate(snapshot, form)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void concurrentNewerVersionInvalidatesThePage() {
        var snapshot = service.openStructured(actor, definition(), 12, 6);
        when(dao.latestId(Form2MinWalk.class, 12)).thenReturn(9);
        assertThatThrownBy(() -> service.saveStructured(actor, definition(), 12, 6,
                new RehabSubmission(snapshot.fingerprint(), post(snapshot)))).isInstanceOf(RehabSubmission.Stale.class);
        verify(dao).lockAndFindEditsSince(eq(Form2MinWalk.class), eq(12), any());
        verify(dao, never()).persist(any());
    }

    @Test
    void unavailableOrWrongPatientSourceAndRevokedPrivilegesBlockWrites() {
        var snapshot = service.openStructured(actor, definition(), 12, 6);
        var submission = new RehabSubmission(snapshot.fingerprint(), post(snapshot));
        var form = definition();
        assertThatThrownBy(() -> service.saveStructured(actor, form, 12, 7, submission))
                .isInstanceOf(SecurityException.class);
        when(security.hasPrivilege(any(), anyString(), eq("w"), anyString())).thenReturn(false);
        assertThatThrownBy(() -> service.saveStructured(actor, form, 12, 6, submission))
                .isInstanceOf(SecurityException.class);
        verify(dao, never()).persist(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "2.15", "42", "12345.0", "-5.0", "text"})
    void firstSaveRequiresAValidDistanceEvenAfterConfirmation(String value) {
        var fields = post(blank());
        fields.put("distance", value);
        assertThatThrownBy(() -> validate(fields)).isInstanceOf(FormSubmissionValidator.Rejected.class);
    }

    @Test
    void enforcesNativeCompletenessConfirmationGroupsAndHeaderIntegrity() {
        var fields = post(blank());
        fields.put("distance", "55.0");
        validate(fields);
        fields.put("confirmedIncomplete", "");
        assertThatThrownBy(() -> validate(fields)).isInstanceOf(FormSubmissionValidator.Rejected.class);
        fields.put("Q1tried", "on");
        validate(fields);
        fields.put("Q1FullTandem10", "on");
        assertThatThrownBy(() -> validate(fields)).isInstanceOf(FormSubmissionValidator.Rejected.class);
        fields.put("Q1FullTandem10", "yes");
        assertThatThrownBy(() -> validate(fields)).isInstanceOf(IllegalArgumentException.class);
        fields.remove("Q1FullTandem10");
        fields.put("studyID", "spoofed");
        assertThatThrownBy(() -> validate(fields)).isInstanceOf(IllegalArgumentException.class);
        fields.put("studyID", "N/A");
        fields.remove("Q3Cmt");
        assertThatThrownBy(() -> validate(fields)).isInstanceOf(IllegalArgumentException.class);
    }

    private static void validate(Map<String, String> fields) {
        new RehabSubmission(blank().fingerprint(), fields).validate(blank(), definition().bindings());
    }

    @Test
    void scriptPayloadRoundTripsRawDataAndUsesTheExistingFrenchLabels() throws Exception {
        String value = "</script><img src=x>&\"\u2028";
        ReflectionTestUtils.setField(history, "q1Cmt", value);
        var snapshot = service.openStructured(actor, definition(), 12, 6);
        var page = new NativeFormPageAssembler().assemble(definition(), snapshot, "", Locale.CANADA_FRENCH);
        assertThat(page.scriptData()).doesNotContain("<", ">", "&", "\u2028");
        var data = new ObjectMapper().readTree(page.scriptData());
        assertThat(data.at("/record/Q1Cmt").textValue()).isEqualTo(value);
        assertThat(data.at("/record/Q2Cmt").isNull()).isTrue();
        assertThat(data.at("/issues/Q3Unable").textValue()).isEqualTo("unrecognized");
        assertThat(data.at("/context/nonstandardFlags/0").textValue()).isEqualTo("Q3Unable");
        assertThat(data.at("/context/nonstandardFlags").size()).isOne();
        assertThat(data.at("/context/rehab").isObject()).isTrue();
        assertThat(data.at("/readOnly").booleanValue()).isTrue();
        assertThat(data.at("/definition/pages/0/items/0").textValue()).isEqualTo("Équilibre");
        assertThat(page.title()).isEqualTo("Test de marche de 2 minutes");
        assertThat(page.toString()).doesNotContain(value);
    }

    @Test
    void invalidConfiguredPackagesNeverSilentlyFallBack(@TempDir Path root) throws IOException {
        var registry = new NativeFormRegistry();
        assertThat(registry.lookup("form2minwalk", null)).isEmpty();
        assertThat(registry.lookup("form2minwalk", root.toString())).isEmpty();
        assertThatThrownBy(() -> registry.lookup("form2minwalk", root.resolve("missing").toString()))
                .isInstanceOf(IOException.class);
        Files.createDirectory(root.resolve("2minwalk"));
        assertThatThrownBy(() -> registry.lookup("form2minwalk", root.toString())).isInstanceOf(IOException.class);
        assertThat(registry.lookup("other", root.toString())).isEmpty();
        RehabAdapter.verifyColumns(TYPE, definition().bindings());
        assertThatThrownBy(() -> RehabAdapter.verifyColumns(TYPE,
                new FormBindings("2minwalk", "legacy", List.of(), List.of()))).isInstanceOf(IOException.class);
    }

    @Test
    void historicalRehabReportsRequireAnExplicitPrintCapability() {
        var adapter = new RehabAdapter();
        var form = definition();
        assertThat(adapter.supportsPrint(form.view(), "printall")).isFalse();
        assertThatThrownBy(() -> adapter.savedReport(actor, form, 12, 51, true))
                .isInstanceOf(UnsupportedOperationException.class).hasMessage("Complete report unavailable");
        assertThatThrownBy(() -> adapter.savedReport(actor, form, 12, 51, false))
                .isInstanceOf(UnsupportedOperationException.class).hasMessage("Native report unavailable");
    }
}
