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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSettingException;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.SmartLifecycle;

/**
 * Eager Ontario-guarded {@link SmartLifecycle} bootstrapper starting {@link EReferralRetryScheduler}
 * automatically on Ontario ({@code billregion=ON}) deployments while remaining a zero-DB, zero-DAO,
 * zero-thread no-op on BC and generic installations.
 *
 * @since 2026-12-21
 */
public class EReferralRetryBootstrap implements SmartLifecycle, ApplicationContextAware {

    /** Bean name of the lazily initialized {@link EReferralRetryScheduler}. */
    public static final String SCHEDULER_BEAN_NAME = "eReferralRetryScheduler";

    private static final Logger logger = MiscUtils.getLogger();

    private final SmartFeatureAvailability availability;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicReference<ApplicationContext> applicationContext = new AtomicReference<>();
    private final AtomicReference<EReferralRetryScheduler> startedScheduler = new AtomicReference<>();

    /**
     * Constructs the bootstrapper with only the property-based Ontario region guard
     * (zero database or DAO dependencies).
     *
     * @param availability SmartFeatureAvailability Ontario region guard
     */
    public EReferralRetryBootstrap(SmartFeatureAvailability availability) {
        this.availability = Objects.requireNonNull(availability, "availability");
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        this.applicationContext.set(applicationContext);
    }

    @Override
    public synchronized void start() {
        if (!availability.isOntarioBillingRegion()) {
            return;
        }
        ApplicationContext ctx = this.applicationContext.get();
        if (ctx == null || !running.compareAndSet(false, true)) {
            return;
        }
        try {
            EReferralRetryScheduler scheduler = ctx.getBean(SCHEDULER_BEAN_NAME, EReferralRetryScheduler.class);
            scheduler.start();
            this.startedScheduler.set(scheduler);
        } catch (RuntimeException e) {
            // Referrals go out through ONE ID. A wrong ONE ID setting must not keep CARLOS from starting.
            running.set(false);
            logger.error("eReferral messages are not sent again until this is corrected and CARLOS is restarted: {}",
                    OneIdSettingException.describe(e));
        }
    }

    @Override
    public synchronized void stop() {
        running.set(false);
        EReferralRetryScheduler scheduler = this.startedScheduler.getAndSet(null);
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
        return Integer.MAX_VALUE - 100;
    }
}
