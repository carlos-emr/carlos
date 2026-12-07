/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ScratchPad;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * JPA implementation of {@link ScratchPadDao} enforcing UTF-8 byte bounds and using a
 * single-pass covering-index window query for paginated lightweight version history
 * without loading {@code scratch_text} LOBs (source #6805).
 *
 * @since 2022-12-16
 */
@Repository
public class ScratchPadDaoImpl extends AbstractDaoImpl<ScratchPad> implements ScratchPadDao {

    private static final String PROVIDER_NO_PARAMETER = "providerNo";

    public ScratchPadDaoImpl() {
        super(ScratchPad.class);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public SaveResult saveIfCurrent(String providerNo, int expectedId, String text) {
        if (expectedId < 0 || text == null) {
            throw new IllegalArgumentException("Invalid scratchpad save");
        }
        if (ScratchPad.exceedsMaxTextBytes(text)) {
            throw new IllegalArgumentException(
                    "Scratchpad text exceeds maximum size of " + ScratchPad.MAX_TEXT_UTF8_BYTES + " UTF-8 bytes");
        }
        // Lock the stable owner row, including the first save when no scratchpad
        // row exists. Keep the revision check and insert in this transaction.
        Provider owner = entityManager.find(Provider.class, providerNo, LockModeType.PESSIMISTIC_WRITE);
        if (owner == null) {
            throw new IllegalArgumentException("Scratchpad provider does not exist");
        }
        Query latest = createQuery("sp", "sp.providerNo = :providerNo AND sp.status=true order by sp.id DESC");
        latest.setParameter(PROVIDER_NO_PARAMETER, providerNo);
        // A locking read observes the latest committed revision even when an
        // outer transaction has already established a repeatable-read snapshot.
        latest.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        ScratchPad current = getSingleResultOrNull(latest);
        int currentId = current == null ? 0 : current.getId();
        // A lost response can be retried with the old revision. If the intended
        // text is already current, acknowledge it without a duplicate or conflict.
        if (current != null && currentId >= expectedId && Objects.equals(current.getText(), text)) {
            return new SaveResult(current, false);
        }
        if (currentId != expectedId) {
            return new SaveResult(current, true);
        }
        ScratchPad saved = new ScratchPad();
        saved.setProviderNo(providerNo);
        saved.setText(text);
        saved.setDateTime(new Date());
        persist(saved);
        return new SaveResult(saved, false);
    }

    @Override
    public boolean isScratchFilled(String providerNo) {
        String sSQL = "SELECT s FROM ScratchPad s WHERE s.providerNo = ?1 AND s.status = true ORDER BY s.id DESC";
        Query query = entityManager.createQuery(sSQL);
        query.setParameter(1, providerNo);
        query.setMaxResults(1);

        @SuppressWarnings("unchecked")
        List<ScratchPad> results = query.getResultList();
        return !results.isEmpty() && results.get(0).getText() != null && !results.get(0).getText().isBlank();
    }

    @Override
    public ScratchPad findByProviderNo(String providerNo) {
        Query query = createQuery("sp", "sp.providerNo = :providerNo AND sp.status=true order by sp.id DESC");
        query.setMaxResults(1);
        query.setParameter(PROVIDER_NO_PARAMETER, providerNo);
        return getSingleResultOrNull(query);
    }

    /** {@inheritDoc} */
    @Override
    public List<ScratchPadVersionSummary> findDateSummariesByProviderNo(String providerNo, int offset, int limit) {
        return queryDateSummaries(providerNo, offset, Math.max(1, Math.min(limit, MAX_HISTORY_PAGE_SIZE)), LocalDate.now());
    }

    /** {@inheritDoc} */
    @Override
    public ScratchPadHistoryPage findDateSummaryPageByProviderNo(String providerNo, int offset, int limit) {
        return findDateSummaryPageByProviderNo(providerNo, offset, limit, null);
    }

    @Override
    public ScratchPadHistoryPage findDateSummaryPageByProviderNo(String providerNo, int offset, int limit, String historyDay) {
        LocalDate today = LocalDate.now();
        String currentDay = today.toString();
        int start = historyDay == null || currentDay.equals(historyDay) ? offset : 0;
        int safeLimit = Math.max(1, Math.min(limit, MAX_HISTORY_PAGE_SIZE));
        List<ScratchPadVersionSummary> fetched = queryDateSummaries(providerNo, start, safeLimit + 1, today);
        boolean hasMore = fetched.size() > safeLimit;
        List<ScratchPadVersionSummary> page = hasMore
                ? Collections.unmodifiableList(new ArrayList<>(fetched.subList(0, safeLimit)))
                : Collections.unmodifiableList(fetched);
        return new ScratchPadHistoryPage(page, hasMore, currentDay);
    }

    private List<ScratchPadVersionSummary> queryDateSummaries(String providerNo, int offset, int maxRows, LocalDate today) {
        if (providerNo == null || providerNo.isBlank()) {
            return List.of();
        }
        int safeOffset = Math.max(0, offset);
        Timestamp todayStart = Timestamp.valueOf(today.atStartOfDay());
        Timestamp tomorrowStart = Timestamp.valueOf(today.plusDays(1).atStartOfDay());

        // Single-pass covering-index window query projecting only id and date_time (never scratch_text).
        String nativeSql = "SELECT ranked.id, ranked.date_time FROM ("
                + "SELECT sp.id, sp.date_time, "
                + "CASE WHEN sp.date_time >= :todayStart AND sp.date_time < :tomorrowStart THEN 1 "
                + "ELSE ROW_NUMBER() OVER (PARTITION BY CAST(sp.date_time AS DATE) ORDER BY sp.date_time DESC, sp.id DESC) "
                + "END AS rn "
                + "FROM scratch_pad sp "
                + "WHERE sp.provider_no = :providerNo AND sp.status = true"
                + ") ranked "
                + "WHERE ranked.rn = 1 "
                + "ORDER BY ranked.date_time DESC, ranked.id DESC";

        Query query = entityManager.createNativeQuery(nativeSql);
        query.setParameter("providerNo", providerNo);
        query.setParameter("todayStart", todayStart);
        query.setParameter("tomorrowStart", tomorrowStart);
        query.setFirstResult(safeOffset);
        query.setMaxResults(maxRows);

        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        List<ScratchPadVersionSummary> summaries = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            Integer id = row[0] instanceof Number num ? num.intValue() : Integer.valueOf(row[0].toString());
            Date dt = switch (row[1]) {
                case LocalDateTime timestamp -> Timestamp.valueOf(timestamp);
                case Date date -> date;
                case null, default -> null;
            };
            summaries.add(new ScratchPadVersionSummary(id, dt));
        }
        return summaries;
    }

    @Override
    public List<ScratchPad> findAllDatesByProviderNo(String providerNo) {
        List<ScratchPadVersionSummary> summaries = findDateSummariesByProviderNo(providerNo, 0, MAX_HISTORY_PAGE_SIZE);
        List<ScratchPad> stubs = new ArrayList<>(summaries.size());
        for (ScratchPadVersionSummary summary : summaries) {
            ScratchPad stub = new ScratchPad();
            stub.setId(summary.id());
            stub.setDateTime(summary.dateTime());
            stub.setProviderNo(providerNo);
            stubs.add(stub);
        }
        return stubs;
    }
}
