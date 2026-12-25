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
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSettingException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.SmartLifecycle;

import java.util.Objects;

/**
 * Starts {@link OneIdCleanupScheduler} on Ontario installs once the application context is up.
 *
 * <p>The scheduler is the only ONE ID bean that is needed at start-up, and it reads the address
 * lists and the key file. A mistake in one of them must cost the clinic ONE ID, not CARLOS: it is
 * logged with the name of the setting, and every ONE ID bean goes on refusing to be created until
 * the setting is corrected. Outside Ontario no ONE ID setting is read.</p>
 */
public class OneIdCleanupBootstrap implements SmartLifecycle, ApplicationContextAware {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String SCHEDULER_BEAN_NAME = "oneIdCleanupScheduler";

    private final OneIdFeatureAvailability availability;
    private volatile ApplicationContext applicationContext;
    private volatile OneIdCleanupScheduler scheduler;

    /**
     * @param availability OneIdFeatureAvailability Ontario region guard, which needs no other bean
     */
    public OneIdCleanupBootstrap(OneIdFeatureAvailability availability) {
        this.availability = Objects.requireNonNull(availability, "availability");
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    public synchronized void start() {
        if (scheduler != null || !availability.isOntarioBillingRegion()) {
            return;
        }
        try {
            OneIdCleanupScheduler created = applicationContext.getBean(
                    SCHEDULER_BEAN_NAME, OneIdCleanupScheduler.class);
            // Creating the bean has started it already; this starts it again after a stop().
            created.start();
            scheduler = created;
        } catch (RuntimeException e) {
            logger.error("ONE ID and the services that use it are unavailable until this is corrected and "
                    + "CARLOS is restarted: {}", OneIdSettingException.describe(e));
        }
    }

    @Override
    public synchronized void stop() {
        if (scheduler != null) {
            scheduler.stop();
            scheduler = null;
        }
    }

    @Override
    public boolean isRunning() {
        return scheduler != null;
    }
}
