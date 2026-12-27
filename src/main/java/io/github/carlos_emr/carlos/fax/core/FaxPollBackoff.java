/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.fax.core;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import io.github.carlos_emr.carlos.fax.core.FaxImporter.PollingFailure;

/**
 * Process-local retry state for inbound fax polling. No credentials or provider response
 * text are retained. The importer serializes polls; synchronized access also gives admin
 * requests a consistent, immutable snapshot without waiting for a provider network call.
 *
 * @since 2026-11-04
 */
final class FaxPollBackoff {
    private static final long MAX_DELAY_MINUTES = 60;
    private final Clock clock;
    private final Map<Integer, PollingFailure> failures = new HashMap<>();
    private final Map<Integer, Long> resets = new HashMap<>();
    private final Map<Integer, Integer> activeProbes = new HashMap<>();
    /** Next try of a single fax, by account. How often it was tried is kept with its row in Manage Faxes. */
    private final Map<Integer, Map<String, Instant>> heldFaxes = new HashMap<>();
    private long resetSequence;

    FaxPollBackoff(Clock clock) {
        this.clock = clock;
    }

    synchronized boolean isDue(Integer accountId, long checkpoint) {
        PollingFailure failure = failures.get(accountId);
        return isCurrent(accountId, checkpoint) && (failure == null || !clock.instant().isBefore(failure.nextRetry()));
    }

    /** Capture before reading configurations so a reset also invalidates a stale configuration snapshot. */
    synchronized long checkpoint() {
        return resetSequence;
    }

    synchronized boolean isCurrent(Integer accountId, long checkpoint) {
        return resets.getOrDefault(accountId, 0L) <= checkpoint;
    }

    synchronized boolean failed(Integer accountId, long checkpoint) {
        if (!isCurrent(accountId, checkpoint)) {
            return false;
        }
        return failed(accountId);
    }

    /** Clear the deadline and invalidate failures from cycles that started before this reset. */
    synchronized void reset(Integer accountId) {
        resets.put(accountId, ++resetSequence);
        heldFaxes.remove(accountId);
        recovered(accountId);
    }

    synchronized boolean isFaxDue(Integer accountId, String fax) {
        Instant next = heldFaxes.getOrDefault(accountId, Map.of()).get(fax);
        return next == null || !clock.instant().isBefore(next);
    }

    /** Spaces out the tries of one fax like those of a failing account. A reset during the poll wins. */
    synchronized void holdFax(Integer accountId, String fax, int attempts, long checkpoint) {
        if (isCurrent(accountId, checkpoint)) {
            heldFaxes.computeIfAbsent(accountId, id -> new HashMap<>())
                    .put(fax, clock.instant().plus(delayAfter(attempts)));
        }
    }

    /** Forgets faxes that have left the unread inbox. */
    synchronized void retainFaxes(Integer accountId, Set<String> unread) {
        Map<String, Instant> held = heldFaxes.get(accountId);
        if (held != null) {
            held.keySet().retainAll(unread);
        }
    }

    synchronized long beginProbe(Integer accountId) {
        activeProbes.merge(accountId, 1, Integer::sum);
        return resetSequence;
    }

    synchronized void endProbe(Integer accountId) {
        activeProbes.computeIfPresent(accountId, (id, count) -> count == 1 ? null : count - 1);
    }

    synchronized void resetAfterProbe(Integer accountId, long checkpoint) {
        if (isCurrent(accountId, checkpoint)) {
            reset(accountId);
        }
    }

    synchronized boolean failed(Integer accountId) {
        PollingFailure previous = failures.get(accountId);
        Instant now = clock.instant();
        // Saturate the counter as well as the delay for indefinitely unavailable accounts.
        int count = previous == null ? 1 : (int) Math.min(Integer.MAX_VALUE, (long) previous.attempts() + 1);
        failures.put(accountId, new PollingFailure(count, previous == null ? now : previous.firstFailure(),
                now.plus(delayAfter(count))));
        return previous == null;
    }

    private static Duration delayAfter(int attempts) {
        return Duration.ofMinutes(Math.min(MAX_DELAY_MINUTES, 1L << Math.min(attempts - 1, 6)));
    }

    synchronized boolean recovered(Integer accountId) {
        return failures.remove(accountId) != null;
    }

    synchronized void retainAccounts(Set<Integer> accountIds) {
        failures.keySet().retainAll(accountIds);
        heldFaxes.keySet().retainAll(accountIds);
        resets.keySet().removeIf(id -> !accountIds.contains(id) && !activeProbes.containsKey(id));
    }

    synchronized Map<Integer, PollingFailure> snapshot() {
        return Map.copyOf(failures);
    }
}
