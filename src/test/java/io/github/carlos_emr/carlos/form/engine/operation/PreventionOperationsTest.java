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
package io.github.carlos_emr.carlos.form.engine.operation;

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertRefused;
import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertUnanswered;
import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.told;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.form.engine.operation.StoredPreventionDao.Stored;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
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

@Tag("unit")
@DisplayName("Prevention operations")
class PreventionOperationsTest {
    private static final Map<String, String> VACCINE = Map.of("name", "Inf", "desc", "FAKE influenza vaccine", "headingName", "Immunizations",
            "layout", "injection", "healthCanadaType", "Inf");
    private static final Map<String, String> SCREENING = Map.of("name", "PAP", "desc", "FAKE cervical screening", "headingName", "Screenings", "layout", "PAPMAM");
    private static final Map<String, String> HISTORY = Map.of("name", "FAKE-smoking", "desc", "FAKE use of tobacco", "headingName", "Screenings", "layout", "history");

    private final OperationFixture fixture = new OperationFixture();
    private final StoredPreventionDao stored = mock(StoredPreventionDao.class);
    private final PreventionManager manager = mock(PreventionManager.class);
    private final PreventionCatalogue catalogue = mock(PreventionCatalogue.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final WorkFlowDao episodes = mock(WorkFlowDao.class);
    private final PartialDateDao partialDates = mock(PartialDateDao.class);
    private final ChartDetailLoader details = mock(ChartDetailLoader.class);
    private final io.github.carlos_emr.carlos.provider.model.PreventionManager warnings = mock(io.github.carlos_emr.carlos.provider.model.PreventionManager.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final FormOperation list = new PreventionListOperation(fixture.security, stored, catalogue, providers, details);
    private final FormOperation append = new PreventionAppendOperation(fixture.security, manager, catalogue, providers, episodes, partialDates, warnings, patients);
    private final FormOperation retire = new PreventionRetireOperation(fixture.security, stored, catalogue, episodes, warnings);
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void open() {
        audit = mockStatic(LogAction.class);
        when(catalogue.find(any())).thenReturn(null);
        when(catalogue.find("Inf")).thenReturn(VACCINE);
        when(catalogue.find("Flu")).thenReturn(VACCINE);
        when(catalogue.find("PAP")).thenReturn(SCREENING);
        when(catalogue.find("FAKE-smoking")).thenReturn(HISTORY);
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

    private static Stored prevention(int id, String type, LocalDate date, String provider, String... extensions) {
        var details = new HashMap<String, String>();
        for (int i = 0; i < extensions.length; i += 2) details.put(extensions[i], extensions[i + 1]);
        return new Stored(id, type, null, Row.stored(date), null, provider, "0", "0", details);
    }

    private static Stored coded(Stored one, String refused, String never) {
        return new Stored(one.id(), one.type(), one.snomedCode(), one.date(), one.nextDate(), one.provider(), refused, never, one.extensions());
    }

    private void chart(Stored... all) {
        when(stored.ofPatient(OperationFixture.PATIENT)).thenReturn(List.of(all));
        for (var one : all) when(stored.retire(OperationFixture.PATIENT, one.id())).thenReturn(true);
    }

    private List<Object> read(String output, Map<String, Object> input) throws Exception {
        var result = list.execute(fixture.reading(), input);
        assertThat(result.state()).isEqualTo(OperationResult.State.OK);
        return result.rows().stream().map(row -> row.get(output)).toList();
    }

    @Test
    void shouldDescribePrevention_withItsDetails() throws Exception {
        chart(new Stored(5, "Flu", null, Row.stored(LocalDate.of(2025, 10, 1)), Row.stored(LocalDate.of(2026, 10, 1)), "202", "0", "0", Map.of("lot", "FAKE-L1")));

        assertThat(list.execute(fixture.reading(), Map.of()).rows()).containsExactly(Map.ofEntries(Map.entry("id", "5"), Map.entry("type", "Inf"),
                Map.entry("name", "FAKE influenza vaccine"), Map.entry("category", "immunization"), Map.entry("date", LocalDate.of(2025, 10, 1)),
                Map.entry("dateText", "2025-10-01"), Map.entry("status", "given"), Map.entry("providerNumber", "202"),
                Map.entry("provider", "FAKE-Jones, Dana"), Map.entry("nextDate", LocalDate.of(2026, 10, 1)), Map.entry("never", false),
                Map.entry("extension.lot", "FAKE-L1")));
    }

    /** As {@code PreventionDisplayConfig} describes a vaccine that the catalogue has under one name with several codes. */
    @Test
    void shouldKeepRecordedVaccine_whenItsCatalogueCodeIsUncertain() throws Exception {
        when(catalogue.find("FAKE-DTaP")).thenReturn(Map.of("name", "FAKE-DTaP", "desc", PreventionDisplayConfig.CATALOGUE_WARNING, "layout", "injection",
                "resultDesc", "", "showIfMinRecordNum", "1", "catalogueUncertain", "true"));
        chart(prevention(1, "FAKE-DTaP", LocalDate.of(2025, 1, 1), "202"));

        assertThat(read("name", Map.of("category", "immunization"))).containsExactly("FAKE-DTaP");
        assertThat(read("status", Map.of())).containsExactly("given");
        assertThat(read("id", Map.of("category", "screening"))).isEmpty();
    }

    @Test
    void shouldSayThatTheMatchIsUncertain_onceForEachName() throws Exception {
        when(catalogue.find("FAKE-DTaP")).thenReturn(Map.of("name", "FAKE-DTaP", "desc", PreventionDisplayConfig.CATALOGUE_WARNING, "layout", "injection",
                "resultDesc", "", "showIfMinRecordNum", "1", "catalogueUncertain", "true"));
        var others = new Stored[] {prevention(2, "Inf", LocalDate.of(2024, 10, 1), "202"), prevention(4, "FAKE not in the list", LocalDate.of(2025, 11, 1), "202")};
        chart(others);
        assertThat(told(list.execute(fixture.reading(), Map.of()))).isNull();
        chart(prevention(1, "FAKE-DTaP", LocalDate.of(2023, 10, 1), "202"), others[0], prevention(3, "FAKE-DTaP", LocalDate.of(2025, 10, 1), "202"), others[1]);

        assertThat(told(list.execute(fixture.reading(), Map.of()))).isEqualTo("FAKE-DTaP: Catalogue match uncertain. Check the original record.");
        assertThat(read("uncertain", Map.of())).containsExactly(true, null, true, null);
        assertThat(told(list.execute(fixture.reading(), Map.of("types", List.of("Inf"))))).as("only what the form reads").isNull();
    }

    @Test
    void shouldFilterAndOrder_byInput() throws Exception {
        chart(prevention(1, "Flu", LocalDate.of(2025, 1, 1), "202"), prevention(2, "PAP", LocalDate.of(2023, 1, 1), "202"),
                coded(prevention(3, "Inf", LocalDate.of(2024, 1, 1), "202"), "1", "0"),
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

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"0, given, none", "1, refused, none", "2, ineligible, none", "3, external, none", "4, unknown, 4", "y, unknown, y",
            "'', unknown, none", "' ', unknown, none", "none, unknown, none"})
    void shouldNameState_neverTheUsualOneForAnUnknown(String code, String state, String text) throws Exception {
        chart(coded(prevention(1, "Inf", LocalDate.of(2025, 1, 1), "202"), code, "0"));

        assertThat(read("status", Map.of())).containsExactly(state);
        assertThat(read("statusText", Map.of())).containsExactly(text);
        for (var filter : List.of("given", "refused", "ineligible", "external", "unknown")) {
            assertThat(read("id", Map.of("status", filter))).as(filter).hasSize(filter.equals(state) ? 1 : 0);
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"0, yes", "1, no", "2, previous", "3, unknown", "none, unknown"})
    void shouldNameAnswer_ofAHistory(String code, String answer) throws Exception {
        chart(coded(prevention(1, "FAKE-smoking", LocalDate.of(2025, 1, 1), "202"), code, "0"));
        assertThat(read("status", Map.of())).containsExactly(answer);
        assertThat(read("id", Map.of("status", answer))).containsExactly("1");
        assertThat(read("id", Map.of("status", "given"))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"0, false", "1, true", "N, none", "'', none", "none, none"})
    void shouldLeaveOutReminder_whenNobodyKnowsTheCode(String code, Boolean never) throws Exception {
        chart(coded(prevention(1, "Inf", LocalDate.of(2025, 1, 1), "202"), "0", code));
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

    @Test
    void shouldNotInventDayOrCrash_whenPartialDateFormatIsMonthLowercaseOrUnrecognized() throws Exception {
        chart(prevention(1, "Inf", LocalDate.of(2020, 4, 1), null),
                prevention(2, "Inf", LocalDate.of(2021, 5, 1), null),
                prevention(3, "Inf", LocalDate.of(2022, 6, 1), null),
                prevention(4, "Inf", LocalDate.of(2023, 7, 15), null));
        when(details.partialDates(PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE, List.of(1, 2, 3, 4)))
                .thenReturn(Map.of(1, PartialDate.YEARMONTH, 2, " yyyy-mm ", 3, "INVALID"));

        assertThat(read("date", Map.of())).containsExactly(null, null, null, LocalDate.of(2023, 7, 15));
        assertThat(read("dateText", Map.of())).containsExactly("2020-04", "2021-05", null, "2023-07-15");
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
        assertThat(added.getRefusedRawValue()).as("given").isZero();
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
    @CsvSource({"2015-3, PartialDate", "2015/03, PartialDate", "2015-13, PartialDate", "2015-00, PartialDate", "2015-02-29, PartialDate", "2015-03-1, PartialDate",
        "2015-03-01 10:00, PartialDate", "15-03, PartialDate", "03/2015, PartialDate", "1899, Date", "0015, Date", "+201, PartialDate", "-015-03, PartialDate",
        "soon, PartialDate", "2015-, PartialDate"})
    void shouldRefuseDate_whichTheOriginalRefuses(String text, String key) {
        assertRefused(() -> addWith("dateText", text), "prevention" + key);
        verifyNoInteractions(manager, partialDates);
    }

    @Test
    void shouldTakeOneDate_neverTwoOrAnEmptyOne() {
        assertUnanswered(() -> addWith("dateText", " "), "dateText");
        assertThatThrownBy(() -> fixture.write(append, Map.of("type", "PAP", "status", "given", "provider", "101", "date", LocalDate.of(2015, 3, 1), "dateText", "2015")))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(manager, partialDates);
    }

    @Test
    void shouldAcceptUnlistedType_onlyWhenThePackageSaysSo() throws Exception {
        var input = new HashMap<String, Object>(Map.of("type", "FAKE-special", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101"));
        assertRefused(() -> fixture.write(append, input), "preventionUnlisted");
        input.put("unlisted", true);
        assertThat(fixture.write(append, input).state()).isEqualTo(OperationResult.State.OK);
    }

    @ParameterizedTest
    @CsvSource({"status, perhaps, preventionStatus", "provider, 999, preventionProvider"})
    void shouldRefusePrevention_whenAnswersAreIncomplete(String name, String value, String key) {
        var input = new HashMap<String, Object>(Map.of("type", "Inf", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101"));
        input.put(name, value);
        assertRefused(() -> fixture.write(append, input), key);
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
        chart(prevention(1, "RH", LocalDate.of(2025, 1, 1), "202", "workflowId", "9"), prevention(3, "Inf", LocalDate.of(2025, 1, 1), "202"));

        for (var id : List.of("2", "3", "4", "x", "0")) {
            assertRefused(() -> fixture.write(retire, Map.of("id", id, "types", List.of("RH"))), "entry.gone");
        }
        assertUnanswered(() -> fixture.write(retire, Map.of("id", " ", "types", List.of("RH"))), "id");
        assertRefused(() -> fixture.write(retire, Map.of("id", "1", "types", List.of("RH"), "withExtension", "workflowId", "extensionValue", "8")), "entry.gone");
        verify(stored, never()).retire(anyInt(), anyInt());

        assertThat(fixture.write(retire, Map.of("id", "1", "types", List.of("RH"), "withExtension", "workflowId", "extensionValue", "9")).rows())
                .containsExactly(Map.of("id", "1"));
        verify(stored).retire(OperationFixture.PATIENT, 1);
        audit.verify(() -> LogAction.addLogStrict(anyString(), eq(LogConst.DELETE), eq(LogConst.CON_PREVENTION), eq("1"), any(), eq("4711"), isNull()));
        // Somebody else was faster.
        when(stored.retire(OperationFixture.PATIENT, 1)).thenReturn(false);
        assertRefused(() -> fixture.write(retire, Map.of("id", "1", "types", List.of("RH"))), "entry.gone");
        audit.verify(() -> LogAction.addLogStrict(any(), any(), any(), any(), any(), any(), any()), times(1));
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
                .toArray(Stored[]::new));
        var input = new HashMap<String, Object>(Map.of("types", List.of(type), "withExtension", detail, "episodeType", kind));
        for (int index = 2; index < ids.size(); index++) {
            input.putAll(Map.of("id", Integer.toString(index + 1), "extensionValue", ids.get(index)));
            assertRefused(() -> fixture.write(retire, input), "ownerMissing");
        }
        verify(stored, never()).retire(anyInt(), anyInt());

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
        assertUnanswered(() -> fixture.write(append, input), "extension." + detail);
        for (var id : List.of("8", "7", "6", "5", "FAKE")) {
            input.put("extension." + detail, id);
            assertRefused(() -> fixture.write(append, input), id.equals("8") ? "ownerClosed" : "ownerMissing");
        }
        input.put("extension." + detail, " ");
        assertUnanswered(() -> fixture.write(append, input), "extension." + detail);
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
        verify(stored, never()).retire(anyInt(), anyInt());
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
        chart(prevention(1, "Flu", LocalDate.of(2025, 1, 1), "202"));
        fixture.write(retire, Map.of("id", "1", "types", List.of("Inf")));
        verify(stored).retire(OperationFixture.PATIENT, 1);
    }

    @Test
    void shouldGiveNoPrevention_withoutPrivilege() throws Exception {
        fixture.deny("_prevention", "r");
        assertThat(list.execute(fixture.reading(), Map.of()).state()).isEqualTo(OperationResult.State.DENIED);
        verify(stored, never()).ofPatient(anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"status", "provider", "date"})
    void shouldRefusePrevention_whenAStatementIsMissing(String name) {
        var input = new HashMap<String, Object>(Map.of("type", "Inf", "date", LocalDate.of(2026, 3, 1), "status", "given", "provider", "101"));
        input.remove(name);
        assertUnanswered(() -> fixture.write(append, input), name);
        input.put(name, null);
        assertUnanswered(() -> fixture.write(append, input), name);
        verifyNoInteractions(manager);
    }

    @Test
    void shouldNotReadUnfiltered_whenBoundTypesOrEpisodeHaveNoValue() {
        chart(prevention(1, "Inf", LocalDate.of(2025, 1, 1), "202"));
        for (var name : List.of("types", "extensionValue")) {
            var input = new HashMap<String, Object>(Map.of("withExtension", "workflowId"));
            input.put(name, null);
            assertUnanswered(() -> list.execute(fixture.reading(), input), name);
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

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {
            "date, 2026-03-09, none", "date, 2026-03-10, preventionFuture", "date, 2020-06-15, none", "date, 2020-06-14, preventionBeforeBirth",
            "dateText, 2026-03-09, none", "dateText, 2026-03-10, preventionFuture",
            "dateText, 2026-03, none", "dateText, 2026-04, preventionFuture",
            "dateText, 2026, none", "dateText, 2027, preventionFuture",
            "dateText, 2020-06-15, none", "dateText, 2020-06-14, preventionBeforeBirth",
            "dateText, 2020-06, none", "dateText, 2020-05, preventionBeforeBirth",
            "dateText, 2020, none", "dateText, 2019, preventionBeforeBirth"})
    void shouldBoundPreventionDate_betweenBirthAndToday(String field, String value, String refusal) throws Exception {
        var patient = new Demographic();
        patient.setYearOfBirth("2020");
        patient.setMonthOfBirth("06");
        patient.setDateOfBirth("15");
        when(patients.getDemographicById(OperationFixture.PATIENT)).thenReturn(patient);
        Object given = "date".equals(field) ? LocalDate.parse(value) : value;
        var input = Map.<String, Object>of("type", "Inf", "status", "given", "provider", "101", field, given, "nextDate", LocalDate.of(2027, 6, 1));

        if (refusal == null) {
            assertThat(fixture.write(append, input).rows()).containsExactly(Map.of("id", "77"));
        } else {
            assertRefused(() -> fixture.write(append, input), refusal);
            verifyNoInteractions(manager, partialDates);
        }
    }

    @Test
    void shouldSkipBeforeBirthCheck_whenChartBirthDateIsIncomplete() throws Exception {
        var patient = new Demographic();
        patient.setYearOfBirth("2020");
        patient.setMonthOfBirth("06");
        patient.setDateOfBirth("");
        when(patients.getDemographicById(OperationFixture.PATIENT)).thenReturn(patient);

        assertThat(fixture.write(append, Map.of("type", "Inf", "status", "given", "provider", "101", "date", LocalDate.of(2019, 1, 1))).rows())
                .containsExactly(Map.of("id", "77"));
    }
}
