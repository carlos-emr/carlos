/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.appointment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ScheduleTemplateLoaderUnitTest {
    private final ScheduleDateDao dates = mock(ScheduleDateDao.class);
    private final ScheduleTemplateLoader templates = new ScheduleTemplateLoader(dates);

    @Test
    void shouldReadTemplatesOncePerProviderAndDate_includingEmptyResults() {
        var monday = ConversionUtils.fromDateString("2026-8-3");
        var tuesday = ConversionUtils.fromDateString("2026-8-4");
        List<Object[]> sharedThenProvider = List.of(new Object[] {"shared"}, new Object[] {"provider"});
        when(dates.search_appttimecode(monday, "001")).thenReturn(sharedThenProvider);
        when(dates.search_appttimecode(monday, "1")).thenReturn(List.of());
        when(dates.search_appttimecode(tuesday, "001")).thenReturn(List.of());

        for (int i = 0; i < 3; i++) {
            assertThat(templates.forColumn("001", "2026-8-3")).isSameAs(sharedThenProvider);
            assertThat(templates.forColumn("1", "2026-8-3")).isEmpty();
            assertThat(templates.forColumn("001", "2026-8-4")).isEmpty();
        }
        verify(dates).search_appttimecode(monday, "001");
        verify(dates).search_appttimecode(monday, "1");
        verify(dates).search_appttimecode(tuesday, "001");
        verifyNoMoreInteractions(dates);
    }

    @Test
    void shouldReadFreshTemplateValues_afterPropagatingAPriorLoadFailure() {
        var date = ConversionUtils.fromDateString("2026-8-3");
        var failure = new IllegalStateException("synthetic template lookup failure");
        List<Object[]> initial = List.<Object[]>of(new Object[] {"A"});
        List<Object[]> replacement = List.<Object[]>of(new Object[] {"B"});
        when(dates.search_appttimecode(date, "001")).thenThrow(failure).thenReturn(initial, replacement);

        assertThatThrownBy(() -> templates.forColumn("001", "2026-8-3")).isSameAs(failure);
        assertThat(templates.forColumn("001", "2026-8-3")).isSameAs(initial);
        assertThat(templates.forColumn("001", "2026-8-3")).isSameAs(initial);
        assertThat(new ScheduleTemplateLoader(dates).forColumn("001", "2026-8-3")).isSameAs(replacement);
        verify(dates, times(3)).search_appttimecode(date, "001");
    }

    @Test
    void shouldCountAndRenderTheSameAppointmentRows_inTheDayAndWeekJsp() throws Exception {
        String assembler = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/provider/web/ScheduleDayViewModelAssembler.java"));
        assertThat(assembler.indexOf("preloadedSchedule.visibleColumns().get(column.key())")).isPositive()
                .isLessThan(assembler.indexOf("if (columnTemplate == null) {"));
        assertThat(assembler.indexOf("if (columnTemplate == null) {")).isPositive()
                .isLessThan(assembler.indexOf("preloadedSchedule.appointments("));
        assertThat(assembler).containsOnlyOnce("legacyScheduleDayPreloader.preload(")
                .containsOnlyOnce("preloadedSchedule.appointments(")
                .containsOnlyOnce("scheduleTemplateCodeDao.findAll()")
                .contains("for (Appointment appointment : appointments)", "Iterator<Appointment> iterator = appointments.iterator()")
                .doesNotContain("appointmentDao.findByProvidersAndDateRange(")
                .contains("int depth = columnTemplate.depth()", "columnTemplate.codeAt(ih)")
                .doesNotContain("scheduleDateDao.search_appttimecode(", "scheduleTemplates.forColumn(");
    }
}
