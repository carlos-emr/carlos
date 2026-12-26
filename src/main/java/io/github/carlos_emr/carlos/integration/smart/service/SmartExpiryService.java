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
package io.github.carlos_emr.carlos.integration.smart.service;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.transaction.annotation.Transactional;

/** Retains the existing expiry windows even when eReferral retries are disabled. */
public class SmartExpiryService {

    private final SmartJtiReplayDao jtiReplayDao;
    private final SmartLaunchContextDao launchContextDao;
    private final SmartAuthorizationDao authorizationDao;
    private final CdsImportMaintenanceService maintenance;
    private final Clock clock;

    public SmartExpiryService(SmartJtiReplayDao jtiReplayDao, SmartLaunchContextDao launchContextDao,
            SmartAuthorizationDao authorizationDao, CdsImportMaintenanceService maintenance, Clock clock) {
        this.jtiReplayDao = jtiReplayDao;
        this.launchContextDao = launchContextDao;
        this.authorizationDao = authorizationDao;
        this.maintenance = maintenance;
        this.clock = clock;
    }

    @Transactional
    public void removeExpired() {
        if (maintenance.isClinicalAccessBlocked()) {
            return;
        }
        Instant now = clock.instant();
        jtiReplayDao.deleteExpiredBefore(now);
        launchContextDao.deleteExpiredBefore(now.minus(Duration.ofHours(1)));
        authorizationDao.deleteExpiredBefore(now.minus(Duration.ofDays(7)));
    }
}
