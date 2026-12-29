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
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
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
 * on Ontario ({@code billregion=ON}) deployments. Dynamically honors
 * {@code olis_config.poll_interval_minutes} for every tick, the first one after the default interval at
 * the latest, and remains completely inactive outside Ontario, and everywhere while {@link OlisFeatureAvailability#isHl7TransportOffered()}
 * says that polling is not offered.
 *
 * @since 2026-12-20
 */
public class OlisPollingScheduler {

    /** Default poll tick interval in minutes. */
    public static final Duration DEFAULT_POLL_INTERVAL = Duration.ofMinutes(30);

    private static final int MIN_INTERVAL_MINUTES = 1;
    private static final int MAX_INTERVAL_MINUTES = 1440;
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final OlisFeatureAvailability featureAvailability;
    private final OlisPollingOrchestrator orchestrator;
    private final OlisConfigDao configDao;
    private final Duration pollInterval;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final java.util.concurrent.atomic.AtomicReference<ScheduledExecutorService> executorRef =
            new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * Constructs the scheduler with the default 30-minute cadence.
     *
     * @param featureAvailability OlisFeatureAvailability Ontario guard
     * @param orchestrator        OlisPollingOrchestrator polling orchestrator
     */
    public OlisPollingScheduler(
            OlisFeatureAvailability featureAvailability,
            OlisPollingOrchestrator orchestrator) {
        this(featureAvailability, orchestrator, null, DEFAULT_POLL_INTERVAL);
    }

    /**
     * Constructs the scheduler reading {@code olis_config.poll_interval_minutes} dynamically.
     *
     * @param featureAvailability OlisFeatureAvailability Ontario guard
     * @param orchestrator        OlisPollingOrchestrator polling orchestrator
     * @param configDao           OlisConfigDao singleton configuration DAO
     */
    public OlisPollingScheduler(
            OlisFeatureAvailability featureAvailability,
            OlisPollingOrchestrator orchestrator,
            OlisConfigDao configDao) {
        this(featureAvailability, orchestrator, configDao, DEFAULT_POLL_INTERVAL);
    }

    /**
     * Constructs the scheduler with an explicit fallback interval.
     *
     * @param featureAvailability OlisFeatureAvailability Ontario guard
     * @param orchestrator        OlisPollingOrchestrator polling orchestrator
     * @param pollInterval        Duration positive fallback polling cadence
     */
    public OlisPollingScheduler(
            OlisFeatureAvailability featureAvailability,
            OlisPollingOrchestrator orchestrator,
            Duration pollInterval) {
        this(featureAvailability, orchestrator, null, pollInterval);
    }

    /**
     * Constructs the scheduler with dynamic config lookup and explicit fallback interval.
     *
     * @param featureAvailability OlisFeatureAvailability Ontario guard
     * @param orchestrator        OlisPollingOrchestrator polling orchestrator
     * @param configDao           OlisConfigDao optional configuration DAO (nullable)
     * @param pollInterval        Duration positive fallback polling cadence
     */
    public OlisPollingScheduler(
            OlisFeatureAvailability featureAvailability,
            OlisPollingOrchestrator orchestrator,
            OlisConfigDao configDao,
            Duration pollInterval) {
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.orchestrator = Objects.requireNonNull(orchestrator, "orchestrator");
        this.configDao = configDao;
        this.pollInterval = (pollInterval == null || pollInterval.isZero() || pollInterval.isNegative())
                ? DEFAULT_POLL_INTERVAL : pollInterval;
    }

    /**
     * Starts the daemon scheduler strictly on Ontario deployments, and only when polling is offered.
     */
    public synchronized void start() {
        if (!featureAvailability.isAvailable() || !featureAvailability.isHl7TransportOffered()) {
            return;
        }
        if (!running.compareAndSet(false, true)) {
            return;
        }
        ScheduledExecutorService exec = newExecutor();
        this.executorRef.set(exec);
        // A long interval must not put off the first poll: a server that restarts every night would never get to it.
        scheduleNext(exec, Math.min(resolvePollIntervalMillis(), Math.max(60_000L, pollInterval.toMillis())));
    }

    /** One daemon thread; a test puts its own in the place. */
    ScheduledExecutorService newExecutor() {
        return Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "olis-hl7-polling-scheduler");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Stops the daemon scheduler cleanly.
     */
    public synchronized void stop() {
        running.set(false);
        ScheduledExecutorService exec = this.executorRef.getAndSet(null);
        if (exec != null) {
            exec.shutdownNow();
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

    /**
     * Resolves the active poll interval in milliseconds from {@code olis_config.poll_interval_minutes},
     * clamped to {@code [1, 1440]} minutes, falling back to the configured default interval.
     *
     * @return long next delay in milliseconds
     */
    public long resolvePollIntervalMillis() {
        long fallbackMillis = Math.max(60_000L, pollInterval.toMillis());
        if (configDao == null || !featureAvailability.isAvailable()) {
            return fallbackMillis;
        }
        try {
            return configDao.findSingleton()
                    .map(OlisConfig::getPollIntervalMinutes)
                    .filter(minutes -> minutes != null && minutes >= MIN_INTERVAL_MINUTES)
                    .map(minutes -> Math.min(minutes, MAX_INTERVAL_MINUTES) * 60_000L)
                    .orElse(fallbackMillis);
        } catch (RuntimeException ex) {
            LOGGER.warn("OLIS poll interval lookup fell back to default: {}", ex.getClass().getSimpleName());
            return fallbackMillis;
        }
    }

    private void scheduleNext(ScheduledExecutorService exec, long delayMillis) {
        if (!running.get() || exec.isShutdown()) {
            return;
        }
        exec.schedule(this::executeTickAndReschedule, delayMillis, TimeUnit.MILLISECONDS);
    }

    private void executeTickAndReschedule() {
        try {
            orchestrator.runScheduledPoll();
        } catch (RuntimeException ex) {
            LOGGER.warn("OLIS scheduled poll tick encountered an error: {}", ex.getClass().getSimpleName());
        } finally {
            ScheduledExecutorService exec = this.executorRef.get();
            if (running.get() && exec != null && !exec.isShutdown()) {
                scheduleNext(exec, resolvePollIntervalMillis());
            }
        }
    }
}
