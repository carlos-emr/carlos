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
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSettingException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.SmartLifecycle;

/**
 * Eager Ontario-guarded {@link SmartLifecycle} bootstrapper that starts
 * {@link OlisPollingScheduler} automatically on Ontario ({@code billregion=ON}) deployments
 * while remaining a zero-DB, zero-DAO, zero-thread no-op on BC and generic installations.
 * It is the same no-op in Ontario while {@link OlisFeatureAvailability#isHl7TransportOffered()}
 * says that polling is not offered.
 *
 * @since 2026-12-20
 */
public class OlisPollingBootstrap implements SmartLifecycle, ApplicationContextAware {

    /** Bean name of the lazily initialized {@link OlisPollingScheduler}. */
    public static final String SCHEDULER_BEAN_NAME = "olisPollingScheduler";

    private static final Logger logger = MiscUtils.getLogger();

    private final OlisFeatureAvailability featureAvailability;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final java.util.concurrent.atomic.AtomicReference<ApplicationContext> applicationContextRef =
            new java.util.concurrent.atomic.AtomicReference<>();
    private final java.util.concurrent.atomic.AtomicReference<OlisPollingScheduler> startedSchedulerRef =
            new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * Constructs the bootstrapper with only the property-based Ontario region guard
     * (zero database or DAO dependencies).
     *
     * @param featureAvailability OlisFeatureAvailability Ontario region guard
     */
    public OlisPollingBootstrap(OlisFeatureAvailability featureAvailability) {
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        this.applicationContextRef.set(applicationContext);
    }

    @Override
    public synchronized void start() {
        if (!featureAvailability.isAvailable() || !featureAvailability.isHl7TransportOffered()) {
            return;
        }
        ApplicationContext ctx = this.applicationContextRef.get();
        if (ctx == null || !running.compareAndSet(false, true)) {
            return;
        }
        try {
            OlisPollingScheduler scheduler = ctx.getBean(SCHEDULER_BEAN_NAME, OlisPollingScheduler.class);
            scheduler.start();
            this.startedSchedulerRef.set(scheduler);
        } catch (RuntimeException e) {
            // The OLIS services also need ONE ID. A wrong ONE ID setting must not keep CARLOS from starting.
            running.set(false);
            logger.error("OLIS is not polled until this is corrected and CARLOS is restarted: {}",
                    OneIdSettingException.describe(e));
        }
    }

    @Override
    public synchronized void stop() {
        running.set(false);
        OlisPollingScheduler scheduler = this.startedSchedulerRef.getAndSet(null);
        if (scheduler != null) {
            scheduler.stop();
        }
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public boolean isAutoStartup() {
        return true;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }
}
