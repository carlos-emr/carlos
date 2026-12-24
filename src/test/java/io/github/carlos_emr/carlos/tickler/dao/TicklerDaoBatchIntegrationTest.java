/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.tickler.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.model.Tickler;

/**
 * Integration tests of {@code TicklerDao#findActiveByDemographicNosAndDate}, the schedule
 * workspace's batch read of the ticklers shown beside appointments (issue #7452). It must answer
 * exactly what {@code search_tickler} answers for each patient. Every message is FAKE.
 *
 * @since 2026-12-21
 */
@DisplayName("TicklerDao batch read of active ticklers by patients and date")
@Tag("query")
@Tag("read")
class TicklerDaoBatchIntegrationTest extends TicklerDaoBaseIntegrationTest {

    @Test
    @DisplayName("should group active ticklers due on or before the date by patient, newest first")
    void shouldGroupActiveTicklersByPatient_whenDueOnOrBeforeDate() {
        Date scheduleDay = day(2026, Calendar.DECEMBER, 21);
        Tickler older = tickler(91001, "FAKE older", Tickler.STATUS.A, day(2026, Calendar.DECEMBER, 1));
        Tickler newer = tickler(91001, "FAKE newer", Tickler.STATUS.A, scheduleDay);
        tickler(91001, "FAKE future", Tickler.STATUS.A, day(2026, Calendar.DECEMBER, 22));
        tickler(91001, "FAKE completed", Tickler.STATUS.C, scheduleDay);
        Tickler other = tickler(91002, "FAKE other", Tickler.STATUS.A, scheduleDay);

        Map<Integer, List<Tickler>> found = ticklerDao.findActiveByDemographicNosAndDate(
                List.of(91001, 91002, 91003), scheduleDay);

        assertThat(found).containsOnlyKeys(91001, 91002);
        assertThat(found.get(91001)).extracting(Tickler::getId).containsExactly(newer.getId(), older.getId());
        assertThat(found.get(91002)).extracting(Tickler::getId).containsExactly(other.getId());
    }

    @Test
    @DisplayName("should answer what search_tickler answers for each patient")
    void shouldMatchSingleSearch_forEachPatient() {
        Date scheduleDay = day(2026, Calendar.DECEMBER, 21);
        tickler(91011, "FAKE a", Tickler.STATUS.A, day(2026, Calendar.NOVEMBER, 3));
        tickler(91011, "FAKE b", Tickler.STATUS.A, day(2026, Calendar.DECEMBER, 9));
        tickler(91012, "FAKE c", Tickler.STATUS.D, day(2026, Calendar.DECEMBER, 9));

        Map<Integer, List<Tickler>> found = ticklerDao.findActiveByDemographicNosAndDate(
                List.of(91011, 91012), scheduleDay);

        assertThat(found.get(91011)).extracting(Tickler::getId).containsExactlyElementsOf(
                ticklerDao.search_tickler(91011, scheduleDay).stream().map(Tickler::getId).toList());
        assertThat(found).doesNotContainKey(91012);
        assertThat(ticklerDao.search_tickler(91012, scheduleDay)).isEmpty();
    }

    @Test
    @DisplayName("should ignore invalid numbers and read every chunk")
    void shouldReadEveryChunk_whenListExceedsOneBatch() {
        Date scheduleDay = day(2026, Calendar.DECEMBER, 21);
        // The numbers are sorted before they are split: 59999 opens the first chunk and 91022
        // closes the last, so a skipped chunk at either end loses a patient.
        Tickler first = tickler(59999, "FAKE first", Tickler.STATUS.A, scheduleDay);
        tickler(91021, "FAKE middle", Tickler.STATUS.A, scheduleDay);
        Tickler last = tickler(91022, "FAKE last", Tickler.STATUS.A, scheduleDay);
        List<Integer> ids = new ArrayList<>(Arrays.asList(null, 0, -1, 91021, 91022));
        for (int i = 0; i < io.github.carlos_emr.carlos.commn.dao.TicklerDaoImpl.DEMOGRAPHIC_BATCH_SIZE + 2; i++) {
            ids.add(60000 + i);
        }
        ids.add(59999);

        Map<Integer, List<Tickler>> found = ticklerDao.findActiveByDemographicNosAndDate(ids, scheduleDay);

        assertThat(found).containsOnlyKeys(59999, 91021, 91022);
        assertThat(found.get(59999)).extracting(Tickler::getId).containsExactly(first.getId());
        assertThat(found.get(91022)).extracting(Tickler::getId).containsExactly(last.getId());
    }

    @Test
    @DisplayName("should return an empty map for no patients and refuse a missing date")
    void shouldReturnEmptyMapOrRefuse_forNoPatientsOrNoDate() {
        Date scheduleDay = day(2026, Calendar.DECEMBER, 21);
        assertThat(ticklerDao.findActiveByDemographicNosAndDate(List.of(), scheduleDay)).isEmpty();
        assertThat(ticklerDao.findActiveByDemographicNosAndDate(null, scheduleDay)).isEmpty();
        assertThatThrownBy(() -> ticklerDao.findActiveByDemographicNosAndDate(List.of(91001), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private Tickler tickler(int demographicNo, String message, Tickler.STATUS status, Date serviceDate) {
        Tickler tickler = createTickler(demographicNo, message, status);
        tickler.setServiceDate(serviceDate);
        entityManager.merge(tickler);
        entityManager.flush();
        return tickler;
    }

    private static Date day(int year, int month, int dayOfMonth) {
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(year, month, dayOfMonth, 0, 0, 0);
        return cal.getTime();
    }
}
