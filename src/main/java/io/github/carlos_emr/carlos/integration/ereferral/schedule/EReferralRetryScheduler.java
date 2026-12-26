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
package io.github.carlos_emr.carlos.integration.ereferral.schedule;

import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralRetryWorkerService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Scheduled entry point for Ontario eReferral–eConsult outbound delivery retries.
 *
 * <p>Short-circuits immediately outside Ontario ({@code billregion != ON}) with zero database
 * queries and zero background threads.</p>
 *
 * @since 2026-12-21
 */
public class EReferralRetryScheduler {

    /** Default retry sweep cadence (60 seconds). */
    public static final Duration DEFAULT_SWEEP_INTERVAL = Duration.ofSeconds(60);

    private static final Logger LOG = LogManager.getLogger(EReferralRetryScheduler.class);

    private final SmartFeatureAvailability availability;
    private final EReferralRetryWorkerService workerService;
    private final Duration sweepInterval;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicReference<ScheduledExecutorService> executor = new AtomicReference<>();

    public EReferralRetryScheduler(
            SmartFeatureAvailability availability,
            EReferralRetryWorkerService workerService) {
        this(availability, workerService, DEFAULT_SWEEP_INTERVAL);
    }

    public EReferralRetryScheduler(
            SmartFeatureAvailability availability,
            EReferralRetryWorkerService workerService,
            Duration sweepInterval) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.workerService = Objects.requireNonNull(workerService, "workerService");
        this.sweepInterval = (sweepInterval == null || sweepInterval.isZero() || sweepInterval.isNegative())
                ? DEFAULT_SWEEP_INTERVAL
                : sweepInterval;
    }

    /** Starts the single-daemon retry scheduler exclusively on Ontario ({@code billregion=ON}) deployments. */
    public synchronized void start() {
        if (!availability.isOntarioBillingRegion() || !running.compareAndSet(false, true)) {
            return;
        }
        ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "carlos-ereferral-retry-scheduler");
            t.setDaemon(true);
            return t;
        });
        this.executor.set(exec);
        long delayMs = Math.max(1_000L, sweepInterval.toMillis());
        exec.scheduleWithFixedDelay(this::runScheduledSweepSafely, delayMs, delayMs, TimeUnit.MILLISECONDS);
    }

    /** Stops the background scheduler cleanly during Spring context shutdown. */
    public synchronized void stop() {
        running.set(false);
        ScheduledExecutorService exec = this.executor.getAndSet(null);
        if (exec != null) {
            exec.shutdownNow();
        }
    }

    /** Reports whether the background scheduler is currently active. */
    public boolean isRunning() {
        return running.get();
    }

    /** Executes one bounded retry sweep when running in Ontario. */
    public EReferralRetryWorkerService.RetrySweepSummary runScheduledSweep() {
        if (!availability.isOntarioBillingRegion()) {
            return new EReferralRetryWorkerService.RetrySweepSummary(0, 0, 0, 0);
        }
        return workerService.processDueRetries();
    }

    private void runScheduledSweepSafely() {
        try {
            runScheduledSweep();
        } catch (Throwable failure) {
            // Whatever leaves this method, a missing class for example, would end the schedule until the next restart.
            LOG.warn("Ontario eReferral scheduled retry sweep failed ({})", failure.getClass().getSimpleName());
        }
    }
}
