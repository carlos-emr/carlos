/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.OTHER;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.THIRD;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.TODAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleDayDataLoader.ScheduleDayData;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleDayDataLoader.TicklerKey;

/**
 * The patient data of a Schedule Workspace range (#7452). Demographics are read 500 patients a
 * query and a failure there fails the range; a failure in an auxiliary source (alerts and notes,
 * ticklers, prevention warnings, MRP colours) drops only that source and adds its
 * warning token, while the other sources still load. Ticklers are read only under the caller's
 * global and per-patient tickler privilege.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleDayDataLoader")
class ScheduleDayDataLoaderUnitTest {

    private static final int ANNA = 6001;
    private static final int BOB = 6002;
    private static final LocalDate TOMORROW = TODAY.plusDays(1);

    private DemographicDao demographicDao;
    private DemographicCustDao customDao;
    private TicklerDao ticklerDao;
    private UserPropertyDAO userPropertyDao;
    private PreventionManager preventionManager;
    private SecurityInfoManager.PrivilegeSnapshot access;
    private final Map<String, List<UserProperty>> colourRows = new HashMap<>();
    private ScheduleDayDataLoader loader;

    @BeforeEach
    void setUp() {
        demographicDao = mock(DemographicDao.class);
        customDao = mock(DemographicCustDao.class);
        ticklerDao = mock(TicklerDao.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        preventionManager = mock(PreventionManager.class);
        access = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        loader = new ScheduleDayDataLoader(demographicDao, customDao, ticklerDao, userPropertyDao, preventionManager);

        when(demographicDao.getDemographics(anyList())).thenAnswer(call -> {
            List<Demographic> rows = new ArrayList<>();
            for (Integer id : call.<List<Integer>>getArgument(0)) {
                rows.add(demographic(id, id == ANNA ? SELF : OTHER));
            }
            return rows;
        });
        when(customDao.findByDemographicNos(any())).thenReturn(Map.of(ANNA, custom(ANNA)));
        for (String object : List.of("_tickler", "_prevention")) {
            when(access.hasPrivilegeOrThrow(eq(object), eq("r"), isNull())).thenReturn(true);
            when(access.hasPrivilegeOrThrow(eq(object), eq("r"), anyString())).thenReturn(true);
        }
        when(ticklerDao.findActiveByDemographicNosAndDate(any(), any())).thenAnswer(call -> {
            Map<Integer, List<Tickler>> found = new HashMap<>();
            // The message names the date asked for, so a date's ticklers cannot pass for another's.
            LocalDate asked = ScheduleWallClock.localDate(call.getArgument(1));
            for (Integer patient : call.<List<Integer>>getArgument(0)) {
                found.put(patient, List.of(tickler("FAKE tickler " + patient + " " + asked), tickler(null)));
            }
            return found;
        });
        when(preventionManager.isDisabled()).thenReturn(false);
        when(preventionManager.getWarningsForPatients(any())).thenReturn(Map.of(
                ANNA, Optional.of("[flu=FAKE flu due]"), BOB, Optional.of("  ")));
        colourRows.put(SELF, List.of(colour(SELF, 7, "#112233")));
        when(userPropertyDao.getAllProperties(eq(UserPropertyDAO.COLOR_PROPERTY), anyList())).thenAnswer(call -> {
            List<UserProperty> rows = new ArrayList<>();
            for (String provider : call.<List<String>>getArgument(1)) {
                rows.addAll(colourRows.getOrDefault(provider, List.of()));
            }
            return rows;
        });
    }

    private void verifyOnlyPreventionsFor(int patient) {
        verify(preventionManager).getWarningsForPatients(argThat(rows ->
                rows.size() == 1 && rows.iterator().next().getDemographicNo() == patient));
    }

    private static Demographic demographic(int id, String mrp) {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(id);
        demographic.setLastName("FAKE-Patient" + id);
        demographic.setProviderNo(mrp);
        return demographic;
    }

    private static DemographicCust custom(int id) {
        DemographicCust custom = new DemographicCust();
        custom.setId(id);
        custom.setAlert("FAKE alert");
        return custom;
    }

    private static Tickler tickler(String message) {
        // A mock, so a row whose message column is null can be served as it is read.
        Tickler tickler = mock(Tickler.class);
        when(tickler.getMessage()).thenReturn(message);
        return tickler;
    }

    private static UserProperty colour(String provider, Integer id, String value) {
        UserProperty property = new UserProperty();
        property.setId(id);
        property.setProviderNo(provider);
        property.setName(UserPropertyDAO.COLOR_PROPERTY);
        property.setValue(value);
        return property;
    }

    private static Map<Integer, Set<LocalDate>> dates(Object... patientsAndDates) {
        Map<Integer, Set<LocalDate>> dates = new HashMap<>();
        for (int i = 0; i < patientsAndDates.length; i += 2) {
            dates.computeIfAbsent((Integer) patientsAndDates[i], patient -> new TreeSet<>())
                    .add((LocalDate) patientsAndDates[i + 1]);
        }
        return dates;
    }

    private ScheduleDayData loadBoth(boolean doctorColour) {
        return loader.load(access, List.of(ANNA, BOB), dates(ANNA, TODAY, BOB, TODAY), doctorColour);
    }

    @Test
    @DisplayName("every source loads for readable patients and there is no warning")
    void shouldLoadEverySource_whenNothingFails() {
        ScheduleDayData data = loadBoth(true);

        assertThat(data.demographics()).containsOnlyKeys(ANNA, BOB);
        assertThat(data.custom()).containsOnlyKeys(ANNA);
        assertThat(data.ticklers()).containsEntry(new TicklerKey(ANNA, TODAY), List.of("FAKE tickler 6001 " + TODAY))
                .containsEntry(new TicklerKey(BOB, TODAY), List.of("FAKE tickler 6002 " + TODAY));
        assertThat(data.preventions()).containsExactly(Map.entry(ANNA, "[flu=FAKE flu due]"));
        assertThat(data.doctorColours()).containsExactly(Map.entry(SELF, "#112233"));
        assertThat(data.warnings()).isEmpty();
    }

    @Test
    @DisplayName("demographics are read at most 500 patients a query, once per patient")
    void shouldBatchDemographics_byFiveHundred() {
        List<Integer> patients = new ArrayList<>(IntStream.rangeClosed(1, 1001).boxed().toList());
        patients.add(1);

        ScheduleDayData data = loader.load(access, patients, Map.of(), false);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Integer>> batches = ArgumentCaptor.forClass(List.class);
        verify(demographicDao, times(3)).getDemographics(batches.capture());
        assertThat(batches.getAllValues()).extracting(List::size).containsExactly(500, 500, 1);
        assertThat(data.demographics()).hasSize(1001);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 8, 32, 64, 501})
    @DisplayName("each range sends the distinct patients together, even across the manager's batch boundary")
    void shouldRequestWarningsOncePerRange_whenAppointmentsRepeat(int count) {
        List<Integer> ids = IntStream.rangeClosed(1, count).boxed().toList();
        List<Integer> appointments = new ArrayList<>(ids);
        appointments.addAll(ids);
        Map<Integer, Optional<String>> results = new HashMap<>();
        ids.forEach(id -> results.put(id, Optional.of("")));
        when(preventionManager.getWarningsForPatients(any())).thenReturn(results);

        ScheduleDayData data = loader.load(access, appointments, Map.of(), false);

        assertThat(data.warnings()).isEmpty();
        assertThat(data.preventions()).isEmpty();
        ArgumentCaptor<Collection<Demographic>> batch = ArgumentCaptor.captor();
        verify(preventionManager).getWarningsForPatients(batch.capture());
        assertThat(batch.getValue()).extracting(Demographic::getDemographicNo)
                .containsExactlyInAnyOrderElementsOf(ids);
        verify(preventionManager, never()).getWarnings(any());
    }

    @Test
    @DisplayName("a refresh reads current warnings and reports an omitted result without dropping a successful one")
    void shouldRefreshWarnings_whenResultsChange() {
        when(preventionManager.getWarningsForPatients(any()))
                .thenReturn(Map.of(ANNA, Optional.of("[flu=FAKE flu due]"), BOB, Optional.of("")))
                .thenReturn(Map.of(BOB, Optional.of("[Inf=FAKE due]")));

        assertThat(loadBoth(false).preventions()).containsOnlyKeys(ANNA);
        ScheduleDayData refreshed = loadBoth(false);

        assertThat(refreshed.preventions()).containsExactly(Map.entry(BOB, "[Inf=FAKE due]"));
        assertThat(refreshed.warnings()).containsExactly("preventions");
    }

    @Test
    @DisplayName("a null entry is unavailable and extra patients cannot contribute warnings")
    void shouldKeepOnlyRequestedWarnings_whenBatchHasUnexpectedEntries() {
        Map<Integer, Optional<String>> results = new HashMap<>();
        results.put(ANNA, Optional.of("[Inf=FAKE due]"));
        results.put(BOB, null);
        results.put(9999, Optional.of("[Inf=FAKE other patient]"));
        when(preventionManager.getWarningsForPatients(any())).thenReturn(results);

        ScheduleDayData data = loadBoth(false);

        assertThat(data.preventions()).containsExactly(Map.entry(ANNA, "[Inf=FAKE due]"));
        assertThat(data.warnings()).containsExactly("preventions");
    }

    @Test
    @DisplayName("an unavailable batch and a refused patient give separate notices")
    void shouldKeepBothNotices_whenBatchIsMissingAndOneRightRefused() {
        when(access.hasPrivilegeOrThrow("_prevention", "r", String.valueOf(BOB))).thenReturn(false);
        when(preventionManager.getWarningsForPatients(any())).thenReturn(null);

        ScheduleDayData data = loadBoth(false);

        assertThat(data.preventions()).isEmpty();
        assertThat(data.warnings()).containsExactly("preventions", "preventionsHidden");
        verifyOnlyPreventionsFor(ANNA);
    }

    @Test
    @DisplayName("a demographics failure fails the range: it is the schedule itself")
    void shouldPropagate_whenDemographicsFail() {
        doThrow(new IllegalStateException("FAKE database down")).when(demographicDao).getDemographics(anyList());

        assertThatThrownBy(() -> loadBoth(false)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("no patient: nothing patient-specific is read and there is no warning")
    void shouldReadNothing_forNoPatients() {
        ScheduleDayData data = loader.load(access, List.of(), Map.of(), true);

        assertThat(data.demographics()).isEmpty();
        assertThat(data.warnings()).isEmpty();
        verifyNoInteractions(demographicDao, ticklerDao, userPropertyDao);
        verify(preventionManager, never()).getWarningsForPatients(any());
    }

    /** No right on the object: neither the general one nor one for a patient. */
    private void refuse(String object) {
        when(access.hasPrivilegeOrThrow(eq(object), eq("r"), isNull())).thenReturn(false);
        when(access.hasPrivilegeOrThrow(eq(object), eq("r"), anyString())).thenReturn(false);
    }

    @Nested
    @DisplayName("a failing auxiliary source")
    class Failures {

        @Test
        @DisplayName("alerts and notes: warns patientAlerts and loads the rest")
        void shouldWarnPatientAlerts_whenCustomFails() {
            when(customDao.findByDemographicNos(any())).thenThrow(new IllegalStateException("FAKE failure"));

            ScheduleDayData data = loadBoth(true);

            assertThat(data.warnings()).containsExactly("patientAlerts");
            assertThat(data.custom()).isEmpty();
            assertThat(data.demographics()).hasSize(2);
            assertThat(data.ticklers()).hasSize(2);
            assertThat(data.preventions()).hasSize(1);
        }

        @Test
        @DisplayName("ticklers: warns ticklers, drops every tickler and loads the rest")
        void shouldWarnTicklers_whenTicklerReadFails() {
            doThrow(new IllegalStateException("FAKE failure")).when(ticklerDao)
                    .findActiveByDemographicNosAndDate(any(), any());

            ScheduleDayData data = loadBoth(true);

            assertThat(data.warnings()).containsExactly("ticklers");
            assertThat(data.ticklers()).isEmpty();
            assertThat(data.custom()).hasSize(1);
            assertThat(data.preventions()).hasSize(1);
        }

        @Test
        @DisplayName("ticklers: a later date that cannot be read drops the earlier date's as well")
        void shouldDropEveryTickler_whenALaterDateFails() {
            Tickler first = tickler("FAKE tickler of the first date");
            // doReturn, not when(...): calling the mock here would run the answer setUp gave it.
            doReturn(Map.of(ANNA, List.of(first))).doThrow(new IllegalStateException("FAKE failure"))
                    .when(ticklerDao).findActiveByDemographicNosAndDate(any(), any());

            ScheduleDayData data = loader.load(access, List.of(ANNA, BOB),
                    dates(ANNA, TODAY, ANNA, TOMORROW), true);

            verify(ticklerDao, times(2)).findActiveByDemographicNosAndDate(any(), any());
            assertThat(data.warnings()).containsExactly("ticklers");
            assertThat(data.ticklers()).isEmpty();
            assertThat(data.demographics()).containsOnlyKeys(ANNA, BOB);
        }

        @Test
        @DisplayName("preventions: warns preventions once and keeps the other patients' warnings")
        void shouldWarnPreventions_whenOnePatientFails() {
            when(preventionManager.getWarningsForPatients(any())).thenReturn(Map.of(
                    ANNA, Optional.of("[flu=FAKE flu due]"), BOB, Optional.empty()));

            ScheduleDayData data = loadBoth(true);

            assertThat(data.warnings()).containsExactly("preventions");
            assertThat(data.preventions()).containsOnlyKeys(ANNA);
        }

        @Test
        @DisplayName("MRP colours: warns doctorColours and shows none rather than some")
        void shouldWarnDoctorColours_whenColourReadFails() {
            when(userPropertyDao.getAllProperties(eq(UserPropertyDAO.COLOR_PROPERTY), anyList()))
                    .thenThrow(new IllegalStateException("FAKE failure"));

            ScheduleDayData data = loader.load(access, List.of(ANNA, BOB), Map.of(), true);

            assertThat(data.warnings()).containsExactly("doctorColours");
            assertThat(data.doctorColours()).isEmpty();
        }

        @Test
        @DisplayName("preventions: a prevention setting that cannot be read warns preventions")
        void shouldWarnPreventions_whenSettingReadFails() {
            when(preventionManager.isDisabled()).thenThrow(new IllegalStateException("FAKE failure"));

            ScheduleDayData data = loadBoth(false);

            assertThat(data.warnings()).containsExactly("preventions");
            assertThat(data.preventions()).isEmpty();
            assertThat(data.demographics()).hasSize(2);
            verify(preventionManager, never()).getWarningsForPatients(any());
        }

        @Test
        @DisplayName("ticklers: a tickler right that cannot be answered warns ticklers")
        void shouldWarnTicklers_whenRightCheckFails() {
            when(access.hasPrivilegeOrThrow(eq("_tickler"), eq("r"), anyString()))
                    .thenThrow(new IllegalStateException("FAKE failure"));

            ScheduleDayData data = loadBoth(false);

            assertThat(data.warnings()).containsExactly("ticklers");
            assertThat(data.ticklers()).isEmpty();
            verifyNoInteractions(ticklerDao);
        }

        @Test
        @DisplayName("prevention warnings: a prevention right that cannot be read warns preventions, for all or for one patient")
        void shouldWarnPreventions_whenRightCheckFails() {
            when(access.hasPrivilegeOrThrow(eq("_prevention"), eq("r"), eq(String.valueOf(ANNA))))
                    .thenThrow(new IllegalStateException("FAKE failure"));

            assertThat(loadBoth(false).warnings()).containsExactly("preventions");

            when(access.hasPrivilegeOrThrow(eq("_prevention"), eq("r"), anyString()))
                    .thenThrow(new IllegalStateException("FAKE failure"));
            ScheduleDayData data = loadBoth(false);

            assertThat(data.warnings()).containsExactly("preventions");
            assertThat(data.preventions()).isEmpty();
            assertThat(data.demographics()).hasSize(2);
            verify(preventionManager, never()).getWarningsForPatients(any());
            // The question that answers a failed read as a refusal is not the one asked.
            verify(access, never()).hasPrivilege(any(), any(), any());
        }

        @Test
        @DisplayName("several failures give sorted, distinct tokens and the demographics still load")
        void shouldSortWarnings_whenSeveralSourcesFail() {
            when(customDao.findByDemographicNos(any())).thenThrow(new IllegalStateException("FAKE failure"));
            doThrow(new IllegalStateException("FAKE failure")).when(ticklerDao)
                    .findActiveByDemographicNosAndDate(any(), any());
            when(preventionManager.getWarningsForPatients(any())).thenThrow(new IllegalStateException("FAKE failure"));

            ScheduleDayData data = loadBoth(false);

            assertThat(data.warnings()).containsExactly("patientAlerts", "preventions", "ticklers");
            assertThat(data.demographics()).hasSize(2);
        }
    }

    @Nested
    @DisplayName("ticklers")
    class Ticklers {

        @Test
        @DisplayName("without the tickler read right no tickler is read")
        void shouldSkipTicklers_withoutAnyRight() {
            refuse("_tickler");

            ScheduleDayData data = loadBoth(false);

            assertThat(data.ticklers()).isEmpty();
            assertThat(data.warnings()).isEmpty();
            verifyNoInteractions(ticklerDao);
        }

        @Test
        @DisplayName("a tickler right given for one patient alone reads that patient's ticklers")
        void shouldReadTicklers_forPatientRightAlone() {
            refuse("_tickler");
            when(access.hasPrivilegeOrThrow(eq("_tickler"), eq("r"), eq(String.valueOf(BOB)))).thenReturn(true);

            assertThat(loadBoth(false).ticklers()).containsOnlyKeys(new TicklerKey(BOB, TODAY));
        }

        @Test
        @DisplayName("a patient the tickler right refuses is left out of the tickler query")
        void shouldSkipPatient_whenPatientTicklerRightRefused() {
            when(access.hasPrivilegeOrThrow(eq("_tickler"), eq("r"), eq(String.valueOf(BOB)))).thenReturn(false);

            ScheduleDayData data = loadBoth(false);

            assertThat(data.ticklers()).containsOnlyKeys(new TicklerKey(ANNA, TODAY));
            verify(ticklerDao).findActiveByDemographicNosAndDate(eq(List.of(ANNA)), eq(ScheduleWallClock.date(TODAY)));
        }

        @Test
        @DisplayName("ticklers are read once per date, keyed by patient and appointment date")
        void shouldQueryOncePerDate_forSeveralDates() {
            ScheduleDayData data = loader.load(access, List.of(ANNA, BOB),
                    dates(ANNA, TODAY, ANNA, TOMORROW, BOB, TOMORROW), false);

            verify(ticklerDao, times(2)).findActiveByDemographicNosAndDate(any(), any());
            verify(ticklerDao).findActiveByDemographicNosAndDate(eq(List.of(ANNA)), eq(ScheduleWallClock.date(TODAY)));
            verify(ticklerDao).findActiveByDemographicNosAndDate(
                    argThat(patients -> patients.size() == 2 && patients.containsAll(List.of(ANNA, BOB))),
                    eq(ScheduleWallClock.date(TOMORROW)));
            assertThat(data.ticklers()).containsOnlyKeys(new TicklerKey(ANNA, TODAY), new TicklerKey(ANNA, TOMORROW),
                    new TicklerKey(BOB, TOMORROW));
            assertThat(data.ticklers()).containsEntry(new TicklerKey(ANNA, TODAY), List.of("FAKE tickler 6001 " + TODAY))
                    .containsEntry(new TicklerKey(ANNA, TOMORROW), List.of("FAKE tickler 6001 " + TOMORROW))
                    .containsEntry(new TicklerKey(BOB, TOMORROW), List.of("FAKE tickler 6002 " + TOMORROW));
        }
    }

    @Test
    @DisplayName("without the prevention read right no prevention warning is read, and the page is told they are hidden")
    void shouldNameHiddenPreventions_withoutAnyRight() {
        refuse("_prevention");

        ScheduleDayData data = loadBoth(false);

        assertThat(data.preventions()).isEmpty();
        assertThat(data.warnings()).containsExactly("preventionsHidden");
        verify(preventionManager, never()).getWarningsForPatients(any());
    }

    @Test
    @DisplayName("a clinic without preventions hides none, so a missing prevention right is not named")
    void shouldNameNothing_whenPreventionsDisabled() {
        refuse("_prevention");
        when(preventionManager.isDisabled()).thenReturn(true);

        assertThat(loadBoth(false).warnings()).isEmpty();
    }

    @Test
    @DisplayName("a prevention right given for one patient alone shows that patient's warning")
    void shouldReadPreventions_forPatientRightAlone() {
        refuse("_prevention");
        when(access.hasPrivilegeOrThrow(eq("_prevention"), eq("r"), eq(String.valueOf(ANNA)))).thenReturn(true);

        ScheduleDayData data = loadBoth(false);

        assertThat(data.preventions()).containsOnlyKeys(ANNA);
        assertThat(data.warnings()).containsExactly("preventionsHidden");
        verifyOnlyPreventionsFor(ANNA);
    }

    @Test
    @DisplayName("a patient the prevention right refuses has no prevention warning read")
    void shouldSkipPatient_whenPatientPreventionRightRefused() {
        when(access.hasPrivilegeOrThrow(eq("_prevention"), eq("r"), eq(String.valueOf(ANNA)))).thenReturn(false);

        ScheduleDayData data = loadBoth(false);

        assertThat(data.preventions()).isEmpty();
        assertThat(data.warnings()).containsExactly("preventionsHidden");
        verifyOnlyPreventionsFor(BOB);
    }

    @Test
    @DisplayName("a source that answers nothing at all is an empty one, not a missing one")
    void shouldTreatNullAnswers_asNoRows() {
        when(customDao.findByDemographicNos(any())).thenReturn(null);
        when(userPropertyDao.getAllProperties(eq(UserPropertyDAO.COLOR_PROPERTY), anyList())).thenReturn(null);
        doReturn(null).when(ticklerDao).findActiveByDemographicNosAndDate(any(), any());

        ScheduleDayData data = loadBoth(true);

        assertThat(data.custom()).isEmpty();
        assertThat(data.ticklers()).isEmpty();
        assertThat(data.doctorColours()).isEmpty();
        assertThat(data.warnings()).isEmpty();
    }

    @Test
    @DisplayName("prevention warnings are not read when preventions are disabled")
    void shouldSkipPreventions_whenDisabled() {
        when(preventionManager.isDisabled()).thenReturn(true);

        ScheduleDayData data = loadBoth(false);

        assertThat(data.preventions()).isEmpty();
        verify(preventionManager, never()).getWarningsForPatients(any());
    }

    @Test
    @DisplayName("MRP colours are read in one query naming each provider once, and only when asked for")
    void shouldReadColoursOncePerProvider_whenAsked() {
        doReturn(List.of(demographic(ANNA, THIRD), demographic(BOB, THIRD))).when(demographicDao)
                .getDemographics(anyList());
        colourRows.put(THIRD, List.of(colour(THIRD, 3, "#abcdef")));

        ScheduleDayData without = loadBoth(false);
        ScheduleDayData with = loadBoth(true);

        assertThat(without.doctorColours()).isEmpty();
        assertThat(with.doctorColours()).containsExactly(Map.entry(THIRD, "#abcdef"));
        verify(userPropertyDao, times(1)).getAllProperties(UserPropertyDAO.COLOR_PROPERTY, List.of(THIRD));
        verify(userPropertyDao, never()).getProp(anyString(), anyString());
    }

    @Test
    @DisplayName("MRP colours ignore null rows and providers outside the requested range")
    void shouldKeepOnlyRequestedColours_whenBatchHasUnexpectedRows() {
        List<UserProperty> rows = new ArrayList<>();
        rows.add(null);
        rows.add(colour(THIRD, 3, "#abcdef"));
        rows.add(colour(SELF, 7, "#112233"));
        when(userPropertyDao.getAllProperties(eq(UserPropertyDAO.COLOR_PROPERTY), anyList())).thenReturn(rows);

        ScheduleDayData data = loadBoth(true);

        assertThat(data.doctorColours()).containsExactly(Map.entry(SELF, "#112233"));
        assertThat(data.warnings()).isEmpty();
    }

    @Test
    @DisplayName("MRP colours: of a provider's duplicate rows the oldest wins, and a provider without one has none")
    void shouldTakeOldestColour_whenRowsDuplicated() {
        colourRows.put(SELF, List.of(colour(SELF, 9, "#999999"), colour(SELF, 4, "#444444"),
                colour(SELF, 6, null)));

        ScheduleDayData data = loadBoth(true);

        assertThat(data.doctorColours()).containsExactly(Map.entry(SELF, "#444444"));
        verify(userPropertyDao).getAllProperties(UserPropertyDAO.COLOR_PROPERTY, List.of(SELF, OTHER));
    }

    @Test
    @DisplayName("MRP colours: a row with a number wins over one without, whichever comes first")
    void shouldTakeNumberedColour_whenAnotherRowHasNoId() {
        colourRows.put(SELF, List.of(colour(SELF, null, "#999999"), colour(SELF, 4, "#444444")));
        colourRows.put(OTHER, List.of(colour(OTHER, 5, "#555555"), colour(OTHER, null, "#999999")));

        assertThat(loadBoth(true).doctorColours())
                .containsOnly(Map.entry(SELF, "#444444"), Map.entry(OTHER, "#555555"));
    }

    @Test
    @DisplayName("MRP colours: a patient without an MRP, or whose MRP has an empty colour, has none")
    void shouldLeaveColourOut_whenMrpOrValueMissing() {
        when(demographicDao.getDemographics(anyList()))
                .thenReturn(List.of(demographic(ANNA, null), demographic(BOB, " "), demographic(6003, OTHER)));
        colourRows.put(OTHER, List.of(colour(OTHER, 5, null)));

        assertThat(loadBoth(true).doctorColours()).isEmpty();
        verify(userPropertyDao).getAllProperties(UserPropertyDAO.COLOR_PROPERTY, List.of(OTHER));
    }
}
