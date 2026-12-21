/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.ScratchPad;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

/**
 * Integration tests for {@link ScratchPadDao} paginated lightweight version history projection,
 * calendar-day deduplication, provider isolation, soft-delete exclusion, and UTF-8 byte ceiling
 * enforcement (source #6805, consolidated in #6882).
 *
 * @since 2026-12-06
 */
@DisplayName("ScratchPad paginated lightweight history and UTF-8 bounds integration tests")
@Tag("integration")
@Tag("dao")
@Tag("security")
@Transactional
class ScratchPadHistoryAndBoundsIntegrationTest extends CarlosTestBase {

    @Autowired
    private ScratchPadDao scratchPadDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private ScratchPad persistEntry(String providerNo, Timestamp ts, String text, boolean active) {
        ScratchPad pad = new ScratchPad();
        pad.setProviderNo(providerNo);
        pad.setDateTime(ts);
        pad.setText(text);
        pad.setStatus(active);
        scratchPadDao.persist(pad);
        entityManager.flush();
        return pad;
    }

    @Test
    @DisplayName("should return all today entries plus latest active entry per prior day, paginated and provider-scoped")
    void shouldPaginateDeduplicatedSummaries_forOwningProviderOnly() {
        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);
        LocalDate twoDaysAgo = today.minusDays(2);

        // Two active entries today -> both must appear
        ScratchPad today1 = persistEntry("900001", Timestamp.valueOf(today.atTime(9, 0)), "today morning", true);
        ScratchPad today2 = persistEntry("900001", Timestamp.valueOf(today.atTime(14, 30)), "today afternoon", true);
        // Soft-deleted entry today -> excluded
        persistEntry("900001", Timestamp.valueOf(today.atTime(15, 0)), "deleted today", false);
        // Two active entries yesterday -> only the latest must appear
        persistEntry("900001", Timestamp.valueOf(yesterday.atTime(10, 0)), "yesterday early", true);
        ScratchPad yestLatest = persistEntry("900001", Timestamp.valueOf(yesterday.atTime(18, 0)), "yesterday latest", true);
        // One active entry two days ago -> appears
        ScratchPad older = persistEntry("900001", Timestamp.valueOf(twoDaysAgo.atTime(11, 0)), "two days ago", true);
        // Another provider's entry -> never returned
        persistEntry("900002", Timestamp.valueOf(today.atTime(16, 0)), "other provider note", true);

        ScratchPadDao.ScratchPadHistoryPage page1 = scratchPadDao.findDateSummaryPageByProviderNo("900001", 0, 2);
        assertThat(page1.hasMore()).isTrue();
        assertThat(page1.versions()).extracting(ScratchPadDao.ScratchPadVersionSummary::id)
                .containsExactly(today2.getId(), today1.getId());
        assertThat(page1.versions()).extracting(ScratchPadDao.ScratchPadVersionSummary::dateTime)
                .containsExactly(today2.getDateTime(), today1.getDateTime());

        ScratchPadDao.ScratchPadHistoryPage page2 = scratchPadDao.findDateSummaryPageByProviderNo("900001", 2, 2);
        assertThat(page2.hasMore()).isFalse();
        assertThat(page2.versions()).extracting(ScratchPadDao.ScratchPadVersionSummary::id)
                .containsExactly(yestLatest.getId(), older.getId());
        assertThat(page2.versions()).extracting(ScratchPadDao.ScratchPadVersionSummary::dateTime)
                .containsExactly(yestLatest.getDateTime(), older.getDateTime());

        ScratchPadDao.ScratchPadHistoryPage afterDayChange =
                scratchPadDao.findDateSummaryPageByProviderNo("900001", 50, 2, yesterday.toString());
        assertThat(afterDayChange.historyDay()).isEqualTo(today.toString());
        assertThat(afterDayChange.versions()).isEqualTo(page1.versions());

        // Legacy findAllDatesByProviderNo returns lightweight stubs without loading scratch_text
        List<ScratchPad> stubs = scratchPadDao.findAllDatesByProviderNo("900001");
        assertThat(stubs).extracting(ScratchPad::getId)
                .containsExactly(today2.getId(), today1.getId(), yestLatest.getId(), older.getId());
        assertThat(stubs).allSatisfy(stub -> assertThat(stub.getText()).isNull());
    }

    @Test
    @DisplayName("should inspect latest active revision in isScratchFilled")
    void shouldCheckLatestRevision_inIsScratchFilled() {
        LocalDate today = LocalDate.now();
        persistEntry("900003", Timestamp.valueOf(today.atTime(9, 0)), "earlier non-empty", true);
        persistEntry("900003", Timestamp.valueOf(today.atTime(10, 0)), "   ", true);

        assertThat(scratchPadDao.isScratchFilled("900003")).isFalse();

        persistEntry("900003", Timestamp.valueOf(today.atTime(11, 0)), "refilled", true);
        assertThat(scratchPadDao.isScratchFilled("900003")).isTrue();
    }

    @Test
    @DisplayName("should enforce MAX_TEXT_UTF8_BYTES ceiling for ASCII and multi-byte UTF-8 payloads")
    void shouldRejectOversizedUtf8Payloads_beforeDatabaseLockOrInsert() {
        String exactAscii = "a".repeat(ScratchPad.MAX_TEXT_UTF8_BYTES);
        String overAscii = "a".repeat(ScratchPad.MAX_TEXT_UTF8_BYTES + 1);
        // 5,592,406 3-byte UTF-8 characters = 16,777,218 UTF-8 bytes (> 16,777,215) though far fewer chars
        String overMultibyte = "\u65e5".repeat(5_592_406);

        assertThat(ScratchPad.exceedsMaxTextBytes(exactAscii)).isFalse();
        assertThat(ScratchPad.exceedsMaxTextBytes(overAscii)).isTrue();
        assertThat(ScratchPad.exceedsMaxTextBytes(overMultibyte)).isTrue();

        assertThatThrownBy(() -> scratchPadDao.saveIfCurrent("900001", 0, overAscii))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("16777215");
        assertThatThrownBy(() -> scratchPadDao.saveIfCurrent("900001", 0, overMultibyte))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("16777215");
    }
}
