/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationListProviderScopeResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

@Tag("unit")
@Tag("appointment")
@DisplayName("Appointments of a day sheet")
class DaySheetLoaderUnitTest {
    private static final String DAY = "2026-11-06";

    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final MyGroupDao groups = mock(MyGroupDao.class);
    private final ConsultationListProviderScopeResolver privacy = mock(ConsultationListProviderScopeResolver.class);
    private final DaySheetLoader loader = new DaySheetLoader(appointments, groups, privacy);
    private final LoggedInInfo user = new LoggedInInfo();
    private final List<AppointmentDaySheetRow> rows = List.of(row(1, "P1", "NR"), row(2, "P2", "NR"),
            row(3, "P1", "ro"), row(4, "P3", null));

    @BeforeEach
    void findAppointments() {
        when(privacy.resolveAllowedProviderNos(user)).thenReturn(Optional.empty());
        when(appointments.findDaySheet(anyString(), anyString(), anyString(), anyString(), nullable(String.class),
                anyBoolean(), anyString())).thenReturn(rows);
    }

    @Test
    void shouldShowOnlyWhatTheUserMaySee_whenGroupPrivacyAndRosterFiltersOverlap() {
        when(groups.getGroupByGroupNo("FAKE-group")).thenReturn(List.of(member("P1"), member("P2")));
        when(privacy.resolveAllowedProviderNos(user)).thenReturn(Optional.of(Set.of("P1", "P3")));

        assertThat(loader.load(query("_grp_FAKE-group", true), user)).containsExactly(rows.getFirst());

        verify(appointments).findDaySheet(DAY, "", "00:00:00", "24:00:00", null, true, "start_time");
        verifyNoMoreInteractions(appointments);
    }

    @Test
    void shouldShowNothing_whenTheGroupIsEmpty() {
        assertThat(loader.load(query("_grp_FAKE-group", false), user)).isEmpty();
    }

    @Test
    void shouldShowNothing_whenTheUserIsBoundToNoProvider() {
        when(privacy.resolveAllowedProviderNos(user)).thenReturn(Optional.of(Set.of()));

        assertThat(loader.load(query("*", false), user)).isEmpty();
    }

    @Test
    void shouldAskForOneProvider_whenANumberIsChosen() {
        var query = new DaySheetQuery("P1", DAY, "2026-11-07", "8", "20", "hin", false, false);

        assertThat(loader.load(query, user)).containsExactlyElementsOf(rows);

        verify(appointments).findDaySheet(DAY, "2026-11-07", "8:00:00", "20:00:00", "P1", false, "hin");
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "appointment_no", "name DESC", "name, hin"})
    void shouldSortByTime_whenTheColumnIsNotOneOfThePage(String sort) {
        assertThat(new DaySheetQuery("*", DAY, null, null, null, sort, false, true).sort()).isEqualTo("start_time");
    }

    @Test
    void shouldShowTomorrow_whenNoDayIsGiven() {
        LocalDate today = LocalDate.now();

        String day = new DaySheetQuery("*", null, null, null, null, null, false, true).start();

        assertThat(day).isIn(today.plusDays(1).toString(), LocalDate.now().plusDays(1).toString());
    }

    private static DaySheetQuery query(String provider, boolean nonRosteredOnly) {
        return new DaySheetQuery(provider, DAY, null, null, null, null, nonRosteredOnly, true);
    }

    private static MyGroup member(String provider) {
        return new MyGroup(new MyGroupPrimaryKey("FAKE-group", provider), "FAKE", "Member");
    }

    private static AppointmentDaySheetRow row(int id, String provider, String roster) {
        return new AppointmentDaySheetRow(null, null, DAY, provider, null, null, null, null, null,
                null, null, null, null, null, null, null, roster, null, null, null, id, "1000");
    }
}
