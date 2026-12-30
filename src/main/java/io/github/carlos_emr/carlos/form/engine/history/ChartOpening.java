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
package io.github.carlos_emr.carlos.form.engine.history;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Scheduler;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory.SourceRecords;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * The two requests that open a chart. Refreshes, exports and single-form reads always go to storage.
 *
 * @since 2026-12-29
 */
public enum ChartOpening {
    TIMELINE, SIDEBAR;

    private record Request(ChartOpening panel, UUID opening) { }
    private static final ScopedValue<Request> CURRENT = ScopedValue.newInstance();

    /** The page nonce only pairs reads. It conveys no access to any patient or form. */
    public <T> T read(String nonce, Supplier<T> work) {
        if (nonce == null || nonce.length() != 36) return work.get();
        UUID opening;
        try {
            opening = UUID.fromString(nonce);
        } catch (IllegalArgumentException _) {
            return work.get();
        }
        return ScopedValue.where(CURRENT, new Request(this, opening)).call(work::get);
    }

    /**
     * Share historical row summaries only. Each panel independently resolves the inventory, merged charts,
     * patient and source rights, individual record restrictions, latest links and presentation.
     */
    static final class Scans {
        private record Key(UUID opening, String session, String provider, int patient, int chart, List<HistorySource> sources) { }
        private record Scan(ChartOpening panel, CompletableFuture<Map<String, SourceRecords>> rows) { }

        // A hidden panel may never ask. Bound abandoned pairs by both size and time.
        private final Cache<Key, Scan> pending = Caffeine.newBuilder()
                .maximumSize(128).expireAfterWrite(Duration.ofSeconds(15)).scheduler(Scheduler.systemScheduler()).build();

        Map<String, SourceRecords> read(LoggedInInfo user, int patient, int chart, List<HistorySource> sources,
                                        RecordDirectory directory) {
            if (!CURRENT.isBound() || user.getSession() == null || user.getLoggedInProviderNo() == null) {
                return directory.chartRecords(sources, chart);
            }
            Request request = CURRENT.get();
            Key key = new Key(request.opening(), user.getSession().getId(), user.getLoggedInProviderNo(), patient, chart, sources);
            Scan mine = new Scan(request.panel(), new CompletableFuture<>());
            Scan first = pending.asMap().putIfAbsent(key, mine);
            if (first != null) {
                if (first.panel() != request.panel() && pending.asMap().remove(key, first)) {
                    return first.rows().join();
                }
                return directory.chartRecords(sources, chart);
            }

            // No database access under the cache lock. A failed read must never look like an empty history.
            try {
                var rows = directory.chartRecords(sources, chart);
                // Missing optional tables are normal. Preserve per-source failures too, so each
                // panel can report its own gaps without scanning all healthy tables again.
                mine.rows().complete(rows);
                return rows;
            } catch (RuntimeException | Error failure) {
                pending.asMap().remove(key, mine);
                mine.rows().completeExceptionally(failure);
                throw failure;
            }
        }
    }
}
