/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.schedule;

import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollingOrchestrator;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.logging.log4j.Logger;

/**
 * Single-daemon background scheduler invoking {@link OlisPollingOrchestrator#runScheduledPoll()}
 * on Ontario ({@code billregion=ON}) deployments. Remains completely inactive outside Ontario.
 *
 * @since 2026-12-20
 */
public class OlisPollingScheduler {

    /** Default poll tick interval in minutes. */
    public static final Duration DEFAULT_POLL_INTERVAL = Duration.ofMinutes(30);

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final OlisFeatureAvailability featureAvailability;
    private final OlisPollingOrchestrator orchestrator;
    private final Duration pollInterval;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile ScheduledExecutorService executor;

    /**
     * Constructs the scheduler with the default 30-minute cadence.
     *
     * @param featureAvailability OlisFeatureAvailability Ontario guard
     * @param orchestrator        OlisPollingOrchestrator polling orchestrator
     */
    public OlisPollingScheduler(
            OlisFeatureAvailability featureAvailability,
            OlisPollingOrchestrator orchestrator) {
        this(featureAvailability, orchestrator, DEFAULT_POLL_INTERVAL);
    }

    /**
     * Constructs the scheduler with an explicit interval.
     *
     * @param featureAvailability OlisFeatureAvailability Ontario guard
     * @param orchestrator        OlisPollingOrchestrator polling orchestrator
     * @param pollInterval        Duration positive polling cadence
     */
    public OlisPollingScheduler(
            OlisFeatureAvailability featureAvailability,
            OlisPollingOrchestrator orchestrator,
            Duration pollInterval) {
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.orchestrator = Objects.requireNonNull(orchestrator, "orchestrator");
        this.pollInterval = (pollInterval == null || pollInterval.isZero() || pollInterval.isNegative())
                ? DEFAULT_POLL_INTERVAL : pollInterval;
    }

    /**
     * Starts the daemon scheduler strictly on Ontario deployments.
     */
    public synchronized void start() {
        if (!featureAvailability.isAvailable()) {
            return;
        }
        if (!running.compareAndSet(false, true)) {
            return;
        }
        ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "olis-hl7-polling-scheduler");
            t.setDaemon(true);
            return t;
        });
        long periodMillis = Math.max(60_000L, pollInterval.toMillis());
        exec.scheduleWithFixedDelay(this::executeTickSafely, periodMillis, periodMillis, TimeUnit.MILLISECONDS);
        this.executor = exec;
    }

    /**
     * Stops the daemon scheduler cleanly.
     */
    public synchronized void stop() {
        running.set(false);
        ScheduledExecutorService exec = this.executor;
        if (exec != null) {
            exec.shutdownNow();
            this.executor = null;
        }
    }

    /**
     * Returns whether the background polling scheduler is running.
     *
     * @return boolean {@code true} if active
     */
    public boolean isRunning() {
        return running.get();
    }

    private void executeTickSafely() {
        try {
            orchestrator.runScheduledPoll();
        } catch (RuntimeException ex) {
            LOGGER.warn("OLIS scheduled poll tick encountered an error: {}", ex.getClass().getSimpleName());
        }
    }
}
