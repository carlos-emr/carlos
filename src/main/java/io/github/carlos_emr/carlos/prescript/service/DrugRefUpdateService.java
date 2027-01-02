/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * <p>
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.prescript.service;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Asks DrugRef for the version of its drug database and for the course of the last update, and starts an update.
 *
 * <p>Every prescribing page asks for the version when it opens, so a good answer is kept for a minute. The pages ask
 * once more after that time, so that a kept answer cannot hide an outage until somebody opens the page again.</p>
 *
 * @since 2026-12-29
 */
@Service
public class DrugRefUpdateService {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String LAST_UPDATE = "lastUpdate";
    private static final long CACHE_NANOS = TimeUnit.SECONDS.toNanos(60);

    /**
     * What DrugRef says about its database.
     *
     * @param values {@code lastUpdate}, {@code drugDatabase} and {@code version}. The last update is {@code updating}
     *               while one runs and {@code null} if there was none; all three are {@code null} if DrugRef does not answer
     * @param cached whether this is the answer to an earlier question
     */
    public record Version(Map<String, String> values, boolean cached) {
    }

    // Ordinary probes share a generation until a failure, rebuild or explicit refresh.
    // A late failure may invalidate a sibling's success, never a later admin refresh.
    private record CacheEntry(Map<String, String> payload, long expiresAtNanos,
                              int pendingRefreshes, Object generation) {
        private CacheEntry(int pendingRefreshes) {
            this(null, 0L, pendingRefreshes, new Object());
        }

        private CacheEntry verified(Map<String, String> result, long now) {
            // A healthy never-updated DrugRef returns a null lastUpdate.
            Map<String, String> snapshot = Collections.unmodifiableMap(new HashMap<>(result));
            return new CacheEntry(snapshot, now + CACHE_NANOS, 0, generation);
        }
    }

    private final AtomicReference<CacheEntry> cache = new AtomicReference<>(new CacheEntry(0));
    private final Supplier<RxDrugRef> drugRef;
    private final LongSupplier nanoTime;

    public DrugRefUpdateService() {
        this(RxDrugRef::new, System::nanoTime);
    }

    DrugRefUpdateService(Supplier<RxDrugRef> drugRef, LongSupplier nanoTime) {
        this.drugRef = drugRef;
        this.nanoTime = nanoTime;
    }

    /**
     * @return {@code running}, {@code updating} if an update was running already, or {@code null} if DrugRef did not
     *         confirm the start
     */
    public String startUpdate() {
        return askAndInvalidate("updateDB", () -> drugRef.get().updateDB(), null);
    }

    /**
     * @return the answer of {@link RxDrugRef#getUpdateStatus()}, with the state {@code UNAVAILABLE} if DrugRef does not
     *         answer or is too old for this question
     */
    public Map<String, String> updateStatus() {
        return askAndInvalidate("getUpdateStatus", () -> drugRef.get().getUpdateStatus(), RxDrugRef.unavailableStatus());
    }

    private <T> T askAndInvalidate(String operation, Callable<T> question, T fallback) {
        CacheEntry started = beginRefresh();
        try {
            return ask(operation, question, fallback);
        } finally {
            endRefresh(started, new CacheEntry(0));
        }
    }

    /** @param fresh whether DrugRef has to be asked even if an answer is kept */
    public Version version(boolean fresh) {
        CacheEntry started = fresh ? beginRefresh() : cache.get();
        if (started.payload() != null && nanoTime.getAsLong() - started.expiresAtNanos() < 0L) {
            return new Version(started.payload(), true);
        }

        Map<String, String> answer;
        CacheEntry completed = new CacheEntry(0);
        try {
            answer = ask("verify", () -> drugRef.get().verify(), null);
            if (answer != null && !"updating".equals(answer.get(LAST_UPDATE))) {
                completed = started.verified(answer, nanoTime.getAsLong());
            }
        } finally {
            if (fresh) {
                endRefresh(started, completed);
            } else {
                endOrdinaryProbe(started, completed);
            }
        }
        return new Version(answer == null ? noAnswer() : answer, false);
    }

    private static Map<String, String> noAnswer() {
        Map<String, String> values = new HashMap<>();
        values.put(LAST_UPDATE, null);
        values.put("drugDatabase", null);
        values.put("version", null);
        return values;
    }

    /** A new entry invalidates outstanding probes. The count tracks overlapping admin calls. */
    private CacheEntry beginRefresh() {
        return cache.updateAndGet(current -> new CacheEntry(current.pendingRefreshes() + 1));
    }

    private void endRefresh(CacheEntry started, CacheEntry completed) {
        // Only a refresh that ran alone can safely publish. Otherwise leave the next
        // ordinary request to probe once every overlapping refresh has finished.
        cache.updateAndGet(current -> current == started && current.pendingRefreshes() == 1
                ? completed : new CacheEntry(current.pendingRefreshes() - 1));
    }

    private void endOrdinaryProbe(CacheEntry started, CacheEntry completed) {
        if (completed.payload() == null) {
            // A prescriber may have started during an admin refresh. Invalidate that
            // generation whether or not the refresh has finished, keeping its count.
            cache.updateAndGet(current -> current.generation() == started.generation()
                    ? new CacheEntry(current.pendingRefreshes()) : current);
        } else if (started.pendingRefreshes() == 0) {
            cache.compareAndSet(started, completed);
        }
    }

    /** Logs the operation and the class of the exception only: its text can name the address of DrugRef or a password. */
    private static <T> T ask(String operation, Callable<T> question, T fallback) {
        try {
            return question.call();
        } catch (Exception e) {
            logger.warn("DrugRef {} failed; treating service as unavailable ({})", operation, e.getClass().getSimpleName());
            return fallback;
        }
    }
}
