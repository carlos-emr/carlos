/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.schedule;

import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.logging.log4j.Logger;

/**
 * Background daemon scheduler for automated OntarioMD HRM SFTP polling.
 *
 * <p>Registered lazily in {@code applicationContextHrmSftp.xml}. On non-Ontario
 * ({@code billregion != ON}) deployments, {@link #start()} and {@link #tick()} return
 * immediately without spawning background threads or touching any {@code hrm_*} table.</p>
 *
 * @since 2026-12-20
 */
public class HrmSftpPollingScheduler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final long TICK_INTERVAL_SECONDS = 60L;

    private final HrmFeatureAvailability featureAvailability;
    private final HrmSftpPollingOrchestrator orchestrator;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicReference<Instant> lastRunAt = new AtomicReference<>();
    private ScheduledExecutorService executor;

    /**
     * Constructs the HRM SFTP background scheduler.
     *
     * @param featureAvailability HrmFeatureAvailability Ontario region guard
     * @param orchestrator        HrmSftpPollingOrchestrator polling orchestrator
     * @param clock               Clock UTC clock
     */
    public HrmSftpPollingScheduler(
            HrmFeatureAvailability featureAvailability,
            HrmSftpPollingOrchestrator orchestrator,
            Clock clock) {
        this.featureAvailability = Objects.requireNonNull(featureAvailability);
        this.orchestrator = Objects.requireNonNull(orchestrator);
        this.clock = Objects.requireNonNull(clock);
    }

    /**
     * Starts the single-threaded daemon polling scheduler on Ontario deployments.
     * No-op outside Ontario or when already running.
     */
    public synchronized void start() {
        if (!featureAvailability.isOntarioDeployment()) {
            return;
        }
        if (!running.compareAndSet(false, true)) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "carlos-hrm-sftp-poller");
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleWithFixedDelay(
                this::tick,
                TICK_INTERVAL_SECONDS,
                TICK_INTERVAL_SECONDS,
                TimeUnit.SECONDS);
    }

    /**
     * Stops the daemon scheduler cleanly on application shutdown.
     */
    public synchronized void stop() {
        running.set(false);
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    /**
     * Returns whether the background HRM polling daemon thread is currently active.
     *
     * @return boolean {@code true} when started and running
     */
    public boolean isRunning() {
        return running.get();
    }

    /**
     * Evaluates whether a scheduled HRM SFTP poll is due and executes it if enabled.
     * Never throws so the background executor thread stays healthy across transient faults.
     */
    public void tick() {
        if (!featureAvailability.isOntarioDeployment()) {
            return;
        }
        try {
            int intervalMinutes = orchestrator.getActivePollIntervalMinutes();
            if (intervalMinutes <= 0) {
                return;
            }
            Instant now = clock.instant();
            Instant previous = lastRunAt.get();
            // A server clock set back puts the last run in the future. Waiting for that time to come round
            // again could take days, so the poll runs now and the interval counts from the corrected time.
            boolean clockSetBack = previous != null && now.isBefore(previous);
            if (previous != null && !clockSetBack
                    && Duration.between(previous, now).toMinutes() < intervalMinutes) {
                return;
            }
            lastRunAt.set(now);
            orchestrator.runScheduledPoll();
        } catch (Throwable t) {
            logger.warn("Scheduled HRM SFTP poll tick encountered an unexpected error: {}",
                    t.getClass().getSimpleName());
        }
    }
}
