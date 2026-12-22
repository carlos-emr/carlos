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
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@DisplayName("Prevention operations")
class PreventionOperationsTest {
    private static final Map<String, String> VACCINE = Map.of("name", "Inf", "desc", "FAKE influenza vaccine", "headingName", "Immunizations",
            "layout", "injection", "healthCanadaType", "Inf");
    /** As CARLOS writes a recorded name for which the vaccine catalogue has no unique code: no type of Health Canada, and a warning as its description. */
    private static final Map<String, String> UNCERTAIN = Map.of("name", "FAKE generic influenza", "desc", "Catalogue match uncertain. Check the original record.",
            "layout", "injection", "resultDesc", "", "showIfMinRecordNum", "1", "catalogueUncertain", "true");
    private static final Map<String, String> SCREENING = Map.of("name", "PAP", "desc", "FAKE cervical screening", "headingName", "Screenings", "layout", "PAPMAM");
    private static final Map<String, String> HISTORY = Map.of("name", "FAKE-smoking", "desc", "FAKE use of tobacco", "headingName", "Screenings", "layout", "history");

    private final OperationFixture fixture = new OperationFixture();
    private final PreventionDao stored = mock(PreventionDao.class);
    private final PreventionManager manager = mock(PreventionManager.class);
    private final PreventionCatalogue catalogue = mock(PreventionCatalogue.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final WorkFlowDao episodes = mock(WorkFlowDao.class);
    private final PartialDateDao partialDates = mock(PartialDateDao.class);
    private final ChartDetailLoader details = mock(ChartDetailLoader.class);
    private final io.github.carlos_emr.carlos.provider.model.PreventionManager warnings = mock(io.github.carlos_emr.carlos.provider.model.PreventionManager.class);
    private final FormOperation list = new PreventionListOperation(fixture.security, stored, catalogue, providers, details);
    private final FormOperation append = new PreventionAppendOperation(fixture.security, manager, catalogue, providers, episodes, partialDates, warnings);
    private final FormOperation retire = new PreventionRetireOperation(fixture.security, stored, episodes, warnings);
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void open() {
        audit = mockStatic(LogAction.class);
        when(catalogue.find(any())).thenReturn(null);
        when(catalogue.find("Inf")).thenReturn(VACCINE);
        when(catalogue.find("Flu")).thenReturn(VACCINE);
        when(catalogue.find("PAP")).thenReturn(SCREENING);
        when(catalogue.find("FAKE-smoking")).thenReturn(HISTORY);
        when(catalogue.find("FAKE generic influenza")).thenReturn(UNCERTAIN);
        var doctor = OperationFixture.provider("202", "FAKE-Jones", "Dana", null);
        when(providers.getProvidersByIds(anyList())).thenReturn(List.of(doctor));
        when(providers.getProvider("101")).thenReturn(OperationFixture.provider("101", "FAKE-Userson", "Una", null));
        when(providers.getProvider("202")).thenReturn(doctor);
        doAnswer(OperationFixture.stores(77)).when(manager).addPreventionWithExts(any(), any());
    }

    @AfterEach
    void close() {
        audit.close();
    }

    private static Prevention prevention(int id, String type, LocalDate date, String provider, String... extensions) {
        var prevention = new Prevention();
        ReflectionTestUtils.setField(prevention, "id", id);
        prevention.setDemographicId(OperationFixture.PATIENT);
        prevention.setPreventionType(type);
        prevention.setPreventionDate(Row.stored(date));
        prevention.setProviderNo(provider);
        for (int i = 0; i < extensions.length; i += 2) {
            var extension = new PreventionExt();
            extension.setKeyval(extensions[i]);
            extension.setVal(extensions[i + 1]);
            prevention.getPreventionExts().add(extension);
        }
        return prevention;
    }

    private void chart(Prevention... all) {
        when(stored.findNotDeletedByDemographicId(OperationFixture.PATIENT)).thenReturn(List.of(all));
        for (var one : all) when(stored.find(one.getId())).thenReturn(one);
    }

    private List<Object> read(String output, Map<String, Object> input) throws Exception {
        var result = list.execute(fixture.reading(), input);
        assertThat(result.state()).isEqualTo(OperationResult.State.OK);
        return result.rows().stream().map(row -> row.get(output)).toList();
    }

    @Test
    void shouldDescribePrevention_withItsDetails() throws Exception {
        var flu = prevention(5, "Flu", LocalDate.of(2025, 10, 1), "202", "lot", "FAKE-L1", "comments", " ");
        flu.setNextDate(Row.stored(LocalDate.of(2026, 10, 1)));
        chart(flu);

        assertThat(list.execute(fixture.reading(), Map.of()).rows()).containsExactly(Map.ofEntries(Map.entry("id", "5"), Map.entry("type", "Inf"),
                Map.entry("name", "FAKE influenza vaccine"), Map.entry("category", "immunization"), Map.entry("date", LocalDate.of(2025, 10, 1)),
                Map.entry("dateText", "2025-10-01"), Map.entry("status", "given"), Map.entry("providerNumber", "202"),
                Map.entry("provider", "FAKE-Jones, Dana"), Map.entry("nextDate", LocalDate.of(2026, 10, 1)), Map.entry("never", false),
                Map.entry("extension.lot", "FAKE-L1")));
    }

    @Test
    void shouldFilterAndOrder_byInput() throws Exception {
        var refused = prevention(3, "Inf", LocalDate.of(2024, 1, 1), "202");
        refused.setRefused(true);
        chart(prevention(1, "Flu", LocalDate.of(2025, 1, 1), "202"), prevention(2, "PAP", LocalDate.of(2023, 1, 1), "202"), refused,
                prevention(4, "FAKE-unknown", null, "-1", "providerName", "FAKE Nurse"));

        assertThat(read("id", Map.of())).containsExactly("2", "3", "1", "4");
        assertThat(read("id", Map.of("order", "newest"))).containsExactly("4", "1", "3", "2");
        assertThat(read("id", Map.of("types", List.of("Flu")))).containsExactly("3", "1");
        assertThat(read("id", Map.of("types", List.of()))).isEmpty();
        assertThat(read("id", Map.of("status", "refused"))).containsExactly("3");
        assertThat(read("id", Map.of("category", "screening"))).containsExactly("2");
        assertThat(read("category", Map.of("types", List.of("FAKE-unknown")))).containsExactly((Object) null);
        assertThat(read("provider", Map.of("types", List.of("FAKE-unknown")))).containsExactly("FAKE Nurse");
    }

    private static void store(Prevention one, String field, char code) {
        ReflectionTestUtils.setField(one, field, code);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"0, given, none", "1, refused, none", "2, ineligible, none", "3, external, none", "4, unknown, 4", "y, unknown, y",
            "'', unknown, none", "' ', unknown, none"})
    void shouldNameState_neverTheUsualOneForAnUnknown(String code, String state, String text) throws Exception {
        var one = prevention(1, "Inf", LocalDate.of(2025, 1, 1), "202");
        store(one, "refused", code.isEmpty() ? '\0' : code.charAt(0));
        chart(one);

        assertThat(read("status", Map.of())).containsExactly(state);
        assertThat(read("statusText", Map.of())).containsExactly(text);
        for (var filter : List.of("given", "refused", "ineligible", "external", "unknown")) {
            assertThat(read("id", Map.of("status", filter))).as(filter).hasSize(filter.equals(state) ? 1 : 0);
        }
    }

    @ParameterizedTest
    @CsvSource({"0, yes", "1, no", "2, previous", "3, unknown"})
    void shouldNameAnswer_ofAHistory(char code, String answer) throws Exception {
        var smoking = prevention(1, "FAKE-smoking", LocalDate.of(2025, 1, 1), "202");
        store(smoking, "refused", code);
        chart(smoking);
        assertThat(read("status", Map.of())).containsExactly(answer);
        assertThat(read("id", Map.of("status", answer))).containsExactly("1");
        assertThat(read("id", Map.of("status", "given"))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"0, false", "1, true", "N, none"})
    void shouldLeaveOutReminder_whenNobodyKnowsTheCode(char code, Boolean never) throws Exception {
        var one = prevention(1, "Inf", LocalDate.of(2025, 1, 1), "202");
        store(one, "never", code);
        chart(one);
        assertThat(read("never", Map.of())).containsExactly(never);
    }

    @Test
    void shouldReadOnlyThoseOfOneEpisode_whenAsked() throws Exception {
        chart(prevention(1, "RH", LocalDate.of(2025, 1, 1), "202", "workflowId", "9"), prevention(2, "RH", LocalDate.of(2025, 1, 1), "202", "workflowId", "10"),
                prevention(3, "RH", LocalDate.of(2025, 1, 1), "202"));

        assertThat(read("id", Map.of("withExtension", "workflowId", "extensionValue", "9"))).containsExactly("1");
    }

    @Test
    void shouldNotInventDay_whenOnlyTheYearIsKnown() throws Exception {
        chart(prevention(1, "Inf", LocalDate.of(1999, 1, 1), null));
        when(details.partialDates(PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE, List.of(1))).thenReturn(Map.of(1, PartialDate.YEARONLY));
        assertThat(read("date", Map.of())).containsExactly((Object) null);
        assertThat(read("dateText", Map.of())).containsExactly("1999");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
        "Immunizations, injection, Inf, X, immunization", "Screenings, injection, Inf, X, -", "Immunizations, PAPMAM, Inf, X, -",
        "Screenings, history, -, X, screening", "Screenings, -, -, X, -", "Other, injection, -, OtherA, immunization", "Other, PAPMAM, -, OtherB, screening",
        "Other, injection, -, OtherB, -", "-, injection, -, X, -"})
    void shouldNameCategory_onlyWhenTheListSaysIt(String heading, String layout, String canada, String name, String category) {
        var item = new HashMap<String, String>();
        item.put("headingName", heading);
        item.put("layout", layout);
        item.put("healthCanadaType", canada);
        item.put("name", name);
        assertThat(PreventionCatalogue.category(item)).isEqualTo(category);
    }

    @Test
    void shouldListVaccineUnderItsRecordedName_whenTheCatalogueMatchIsUncertain() throws Exception {
        chart(prevention(1, "FAKE generic influenza", LocalDate.of(2023, 10, 1), "202"), prevention(2, "Inf", LocalDate.of(2024, 10, 1), "202"),
                prevention(3, "FAKE generic influenza", LocalDate.of(2025, 10, 1), "202"), prevention(4, "PAP", LocalDate.of(2025, 11, 1), "202"));
        var vaccines = Map.<String, Object>of("category", "immunization");

        assertThat(read("id", vaccines)).containsExactly("1", "2", "3");
        assertThat(read("type", vaccines)).containsExactly("FAKE generic influenza", "Inf", "FAKE generic influenza");
        assertThat(read("name", vaccines)).containsExactly("FAKE generic influenza", "FAKE influenza vaccine", "FAKE generic influenza");
        assertThat(read("status", vaccines)).containsExactly("given", "given", "given");
    }

    @Test
    void shouldSayThatTheMatchIsUncertain_onceForEachName() throws Exception {
        var others = new Prevention[] {prevention(2, "Inf", LocalDate.of(2024, 10, 1), "202"), prevention(4, "FAKE not in the list", LocalDate.of(2025, 11, 1), "202")};
        chart(others);
        assertThat(list.execute(fixture.reading(), Map.of()).message()).isNull();
        chart(prevention(1, "FAKE generic influenza", LocalDate.of(2023, 10, 1), "202"), others[0], prevention(3, "FAKE generic influenza", LocalDate.of(2025, 10, 1), "202"), others[1]);

        assertThat(list.execute(fixture.reading(), Map.of()).message()).isEqualTo("FAKE generic influenza: Catalogue match uncertain. Check the original record.");
        assertThat(read("uncertain", Map.of())).containsExactly(true, null, true, null);
        assertThat(list.execute(fixture.reading(), Map.of("types", List.of("Inf"))).message()).as("only what the form reads").isNull();
    }

    private Prevention added() {
        var added = ArgumentCaptor.forClass(Prevention.class);
        verify(manager).addPreventionWithExts(added.capture(), any());
        return added.getValue();
    }

    @Test
    void shouldAddVaccine_fromAnAnnualVisit() throws Exception {
        var input = Map.<String, Object>of("type", "Inf", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101", "extension.lot", "FAKE-L2", "extension.route", " ");

        assertThat(fixture.write(append, input).rows()).containsExactly(Map.of("id", "77"));

        var added = added();
        assertThat(added.getDemographicId()).isEqualTo(OperationFixture.PATIENT);
        assertThat(added.getProviderNo()).isEqualTo(OperationFixture.USER);
        assertThat(added.getCreatorProviderNo()).isEqualTo(OperationFixture.USER);
        assertThat(Row.day(added.getPreventionDate())).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(PreventionListOperation.status(added, VACCINE)).isEqualTo("given");
        verify(manager).addPreventionWithExts(added, new HashMap<>(Map.of("lot", "FAKE-L2")));
        audit.verify(() -> LogAction.addLogStrict(eq("101"), eq(LogConst.ADD), eq(LogConst.CON_PREVENTION), eq("77"), any(), eq("4711"), isNull()));
        verify(warnings).removePrevention("4711");
    }

    /** As the screens of the chart do. Whoever reads the prevention sees that nobody is named. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"FAKE Nurse, FAKE Nurse", "' ', none", "none, none"})
    void shouldAddPrevention_ofSomebodyOutsideTheClinic(String name, String stored) throws Exception {
        var input = new HashMap<String, Object>(Map.of("type", "Inf", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "-1"));
        input.put("extension.providerName", name);

        fixture.write(append, input);

        assertThat(added().getProviderNo()).isEqualTo("-1");
        verify(manager).addPreventionWithExts(any(), eq(stored == null ? new HashMap<>() : new HashMap<>(Map.of("providerName", stored))));
    }

    @Test
    void shouldAddRefusedScreening_fromAScreeningProgramme() throws Exception {
        fixture.write(append, Map.of("type", "PAP", "date", LocalDate.of(2026, 3, 1), "status", "refused", "provider", "202", "never", true,
                "nextDate", LocalDate.of(2027, 3, 1), "extension.neverReason", "FAKE declined"));
        var added = added();
        assertThat(added.isRefused()).isTrue();
        assertThat(added.isNever()).isTrue();
        assertThat(added.getProviderNo()).isEqualTo("202");
        assertThat(Row.day(added.getNextDate())).isEqualTo(LocalDate.of(2027, 3, 1));
    }

    private void addWith(String name, Object date) throws Exception {
        fixture.write(append, Map.of("type", "PAP", "status", "external", "provider", "101", name, date));
    }

    /** The rows of AddPreventionData for the same texts. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"2015, 2015-01-01, YYYY", "2015-03, 2015-03-01, YYYY-MM", "' 2015-12 ', 2015-12-01, YYYY-MM", "1900, 1900-01-01, YYYY",
        "2015-03-01, 2015-03-01, none", "2016-02-29, 2016-02-29, none"})
    void shouldStoreWhatIsKnown_ofTheDate(String text, LocalDate day, String format) throws Exception {
        addWith("dateText", text);

        assertThat(Row.day(added().getPreventionDate())).isEqualTo(day);
        if (format == null) {
            verifyNoInteractions(partialDates);
        } else {
            var stored = ArgumentCaptor.forClass(PartialDate.class);
            verify(partialDates).persist(stored.capture());
            assertThat(stored.getValue()).extracting(PartialDate::getTableName, PartialDate::getTableId, PartialDate::getFieldName, PartialDate::getFormat)
                    .containsExactly(4, 77, 7, format);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"2015-3", "2015/03", "2015-13", "2015-00", "2015-02-29", "2015-03-1", "2015-03-01 10:00", "15-03", "03/2015", "1899", "0015", "+201", "-015-03", "soon", "2015-"})
    void shouldRefuseDate_whichTheOriginalRefuses(String text) {
        assertThatThrownBy(() -> addWith("dateText", text)).isInstanceOf(OperationFailure.class).hasMessageContaining("date of a prevention").hasMessageNotContaining(text);
        verifyNoInteractions(manager, partialDates);
    }

    @Test
    void shouldTakeOneDate_neverTwoOrAnEmptyOne() {
        assertThatThrownBy(() -> addWith("dateText", " ")).isInstanceOf(OperationFailure.class).hasMessageContaining("dateText has no value");
        assertThatThrownBy(() -> fixture.write(append, Map.of("type", "PAP", "status", "given", "provider", "101", "date", LocalDate.of(2015, 3, 1), "dateText", "2015")))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(manager, partialDates);
    }

    @Test
    void shouldAcceptUnlistedType_onlyWhenThePackageSaysSo() throws Exception {
        var input = new HashMap<String, Object>(Map.of("type", "FAKE-special", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101"));
        assertThatThrownBy(() -> fixture.write(append, input)).isInstanceOf(OperationFailure.class).hasMessageContaining("list");
        input.put("unlisted", true);
        assertThat(fixture.write(append, input).state()).isEqualTo(OperationResult.State.OK);
    }

    @ParameterizedTest
    @CsvSource({"status, perhaps, given or refused", "provider, 999, directory"})
    void shouldRefusePrevention_whenAnswersAreIncomplete(String name, String value, String message) {
        var input = new HashMap<String, Object>(Map.of("type", "Inf", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101"));
        input.put(name, value);
        assertThatThrownBy(() -> fixture.write(append, input))
                .isInstanceOf(OperationFailure.class).hasMessageContaining(message);
        verifyNoInteractions(manager);
    }

    @Test
    void shouldAddNothing_withoutPrivilegeOrSave() {
        var input = Map.<String, Object>of("type", "Inf", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101");
        assertThatThrownBy(() -> append.execute(fixture.saved(), input)).isInstanceOf(IllegalStateException.class);
        fixture.deny("_prevention", "w");
        assertThatThrownBy(() -> fixture.write(append, input)).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_prevention)");
        verifyNoInteractions(manager);
    }

    @Test
    void shouldRetireOwnTypeOnly_inThisChart() throws Exception {
        var mine = prevention(1, "RH", LocalDate.of(2025, 1, 1), "202", "workflowId", "9");
        var foreign = prevention(2, "RH", LocalDate.of(2025, 1, 1), "202");
        foreign.setDemographicId(1);
        chart(mine, foreign, prevention(3, "Inf", LocalDate.of(2025, 1, 1), "202"));

        for (var id : List.of("2", "3", "4", "x", "0", " ")) {
            assertThatThrownBy(() -> fixture.write(retire, Map.of("id", id, "types", List.of("RH")))).isInstanceOf(OperationFailure.class);
        }
        assertThatThrownBy(() -> fixture.write(retire, Map.of("id", "1", "types", List.of("RH"), "withExtension", "workflowId", "extensionValue", "8")))
                .isInstanceOf(OperationFailure.class);
        verify(stored, never()).merge(any());

        assertThat(fixture.write(retire, Map.of("id", "1", "types", List.of("RH"), "withExtension", "workflowId", "extensionValue", "9")).rows())
                .containsExactly(Map.of("id", "1"));
        assertThat(mine.isDeleted()).isTrue();
        verify(stored).merge(mine);
        audit.verify(() -> LogAction.addLogStrict(anyString(), eq(LogConst.DELETE), eq(LogConst.CON_PREVENTION), eq("1"), any(), eq("4711"), isNull()));
        assertThatThrownBy(() -> fixture.write(retire, Map.of("id", "1", "types", List.of("RH")))).isInstanceOf(OperationFailure.class);
    }

    private void episode(int id, String type, int patient, String state) {
        var episode = new WorkFlow();
        episode.setWorkflowType(type);
        episode.setDemographicNo(Integer.toString(patient));
        episode.setCurrentState(state);
        when(episodes.findFreshForUpdate(id)).thenReturn(episode);
    }

    /** Another package has other words for the detail and for the kind of episode. */
    @ParameterizedTest
    @CsvSource({"RH, workflowId, RH", "FAKE-exercise, FAKE-programme, FAKE-rehab"})
    void shouldRetirePrevention_ofAnEpisodeOfThisPatientOnly(String type, String detail, String kind) throws Exception {
        episode(9, kind, OperationFixture.PATIENT, "2");
        episode(8, kind, OperationFixture.PATIENT, "C");
        episode(7, kind, 1, "2");
        episode(6, "FAKE-other", OperationFixture.PATIENT, "2");
        var ids = List.of("9", "8", "7", "6", "5", "FAKE");
        chart(java.util.stream.IntStream.range(0, ids.size()).mapToObj(index -> prevention(index + 1, type, LocalDate.of(2025, 1, 1), "202", detail, ids.get(index)))
                .toArray(Prevention[]::new));
        var input = new HashMap<String, Object>(Map.of("types", List.of(type), "withExtension", detail, "episodeType", kind));
        for (int index = 2; index < ids.size(); index++) {
            input.putAll(Map.of("id", Integer.toString(index + 1), "extensionValue", ids.get(index)));
            assertThatThrownBy(() -> fixture.write(retire, input)).as(ids.get(index)).isInstanceOf(OperationFailure.class);
        }
        verify(stored, never()).merge(any());

        // A mistake can still be corrected when the episode is closed. Nobody else changes the episode meanwhile.
        for (var id : List.of("1", "2")) {
            input.putAll(Map.of("id", id, "extensionValue", ids.get(Integer.parseInt(id) - 1)));
            assertThat(fixture.write(retire, input).rows()).containsExactly(Map.of("id", id));
        }
        verify(episodes).findFreshForUpdate(8);
        verify(episodes, never()).find(any());
    }

    @ParameterizedTest
    @CsvSource({"RH, workflowId, RH", "FAKE-exercise, FAKE-programme, FAKE-rehab"})
    void shouldAddPrevention_toAnOpenEpisodeOnly(String type, String detail, String kind) throws Exception {
        episode(9, kind, OperationFixture.PATIENT, "2");
        episode(8, kind, OperationFixture.PATIENT, "C");
        episode(7, kind, 1, "2");
        episode(6, "FAKE-other", OperationFixture.PATIENT, "2");
        var input = new HashMap<String, Object>(Map.of("type", type, "unlisted", true, "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101",
                "withExtension", detail, "episodeType", kind));
        assertThatThrownBy(() -> fixture.write(append, input)).isInstanceOf(OperationFailure.class).hasMessageContaining("extension." + detail + " has no value");
        for (var id : List.of("8", "7", "6", "5", "FAKE", " ")) {
            input.put("extension." + detail, id);
            assertThatThrownBy(() -> fixture.write(append, input)).as(id).isInstanceOf(OperationFailure.class);
        }
        verifyNoInteractions(manager);

        input.put("extension." + detail, "9");
        fixture.write(append, input);
        verify(manager).addPreventionWithExts(any(), eq(new HashMap<>(Map.of(detail, "9"))));
    }

    @Test
    void shouldRefusePackage_whichNamesNoDetailForItsEpisode() {
        chart(prevention(1, "RH", LocalDate.of(2025, 1, 1), "202", "workflowId", "9"));
        assertThatThrownBy(() -> fixture.write(retire, Map.of("id", "1", "types", List.of("RH"), "episodeType", "RH"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> fixture.write(append, Map.of("type", "Inf", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101", "episodeType", "RH")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(stored, never()).merge(any());
        verifyNoInteractions(manager);
    }

    /** The runner refuses a value of the browser for a fixed input. */
    @Test
    void shouldLeaveTypeAndEpisode_toThePackage() {
        assertThat(append.input().entrySet()).filteredOn(port -> port.getValue().fixed()).extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder("type", "unlisted", "withExtension", "episodeType");
        assertThat(retire.input().entrySet()).filteredOn(port -> port.getValue().fixed()).extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder("types", "withExtension", "episodeType");
    }

    @Test
    void shouldRetireVaccine_byItsFormerName() throws Exception {
        var flu = prevention(1, "Flu", LocalDate.of(2025, 1, 1), "202");
        chart(flu);
        fixture.write(retire, Map.of("id", "1", "types", List.of("Inf")));
        assertThat(flu.isDeleted()).isTrue();
    }

    @Test
    void shouldGiveNoPrevention_withoutPrivilege() throws Exception {
        fixture.deny("_prevention", "r");
        assertThat(list.execute(fixture.reading(), Map.of()).state()).isEqualTo(OperationResult.State.DENIED);
        verify(stored, never()).findNotDeletedByDemographicId(anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"status", "provider", "date"})
    void shouldRefusePrevention_whenAStatementIsMissing(String name) {
        var input = new HashMap<String, Object>(Map.of("type", "Inf", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101"));
        input.remove(name);
        assertThatThrownBy(() -> fixture.write(append, input)).isInstanceOf(OperationFailure.class).hasMessageContaining(name + " has no value");
        input.put(name, null);
        assertThatThrownBy(() -> fixture.write(append, input)).isInstanceOf(OperationFailure.class).hasMessageContaining(name + " has no value");
        verifyNoInteractions(manager);
    }

    @Test
    void shouldNotReadUnfiltered_whenBoundTypesOrEpisodeHaveNoValue() {
        chart(prevention(1, "Inf", LocalDate.of(2025, 1, 1), "202"));
        for (var name : List.of("types", "extensionValue")) {
            var input = new HashMap<String, Object>(Map.of("withExtension", "workflowId"));
            input.put(name, null);
            assertThatThrownBy(() -> list.execute(fixture.reading(), input)).isInstanceOf(OperationFailure.class).hasMessageContaining(name + " has no value");
        }
        verifyNoInteractions(stored);
    }

    @Test
    void shouldAcceptUnansweredDetails_ofAPrevention() throws Exception {
        var input = new HashMap<String, Object>(Map.of("type", "Inf", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101"));
        for (var name : List.of("extension.lot", "nextDate", "never")) input.put(name, null);
        assertThat(fixture.write(append, input).rows()).containsExactly(Map.of("id", "77"));
        verify(manager).addPreventionWithExts(any(), eq(new HashMap<>()));
    }
}
