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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrConfigDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads the single DHDR settings row as one immutable value.
 *
 * <p>A stored value this release cannot use never fails the read: an unknown query shape is
 * returned as {@code null}, which availability reports as "not set up", and a default search
 * period that cannot be turned into a period falls back to 120 days. The row is absent only on
 * an install whose migration has not seeded it; a database that cannot be read at all surfaces
 * as the data-access exception it is, for {@link DhdrAvailabilityResolver} to turn into "tables
 * not readable".</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
@Transactional(readOnly = true)
public class DhdrSettingsLoader {

    private final DhdrConfigDao configDao;

    /**
     * @param configDao DhdrConfigDao the settings row's DAO
     */
    public DhdrSettingsLoader(DhdrConfigDao configDao) {
        this.configDao = Objects.requireNonNull(configDao, "configDao");
    }

    /**
     * @return Optional&lt;DhdrSettings&gt; the settings, or empty when the row does not exist
     * @throws org.springframework.dao.DataAccessException when the settings table cannot be read
     */
    public Optional<DhdrSettings> load() {
        return configDao.findSingleton().map(DhdrSettingsLoader::toSettings);
    }

    /**
     * @param config DhdrConfig the settings row
     * @return DhdrSettings the row as an immutable value
     */
    static DhdrSettings toSettings(DhdrConfig config) {
        return new DhdrSettings(
                config.isEnabled(),
                textOr(config.getServiceLabel(), DhdrConfig.DEFAULT_SERVICE_LABEL),
                DhdrQueryProfile.fromCode(config.getQueryProfile()).orElse(null),
                blankToNull(config.getEndpointValue()),
                textOr(config.getFhirIssuerToolbarKey(), DhdrConfig.DEFAULT_FHIR_ISSUER_TOOLBAR_KEY),
                textOr(config.getPcoiToolbarKey(), DhdrConfig.DEFAULT_PCOI_TOOLBAR_KEY),
                textOr(config.getCmsToolbarKey(), DhdrConfig.DEFAULT_CMS_TOOLBAR_KEY),
                consentTargets(config.getConsentTarget()),
                defaultPeriod(config),
                config.getAllEventsFromDate() == null
                        ? DhdrConfig.DEFAULT_ALL_EVENTS_FROM_DATE : config.getAllEventsFromDate(),
                config.getPageSize(),
                config.getMaxEvents(),
                config.getSearchDeadlineSeconds(),
                config.getMinTokenSecondsForOverride(),
                blankToNull(config.getDisclaimerInfoUrl()),
                blankToNull(config.getOdbFormularyUrl()),
                blankToNull(config.getEapUrl()),
                config.getVersion() == null ? 0L : config.getVersion());
    }

    /** The stored list is comma-separated, as the context management guide defines the value. */
    private static List<String> consentTargets(String stored) {
        List<String> targets = new ArrayList<>();
        if (stored != null) {
            for (String part : stored.split(",")) {
                String target = part.trim();
                if (!target.isEmpty() && !targets.contains(target)) {
                    targets.add(target);
                }
            }
        }
        return targets;
    }

    private static DhdrSearchDefault defaultPeriod(DhdrConfig config) {
        Optional<DhdrSearchMode> mode = DhdrSearchMode.fromCode(config.getDefaultSearchMode());
        if (mode.isEmpty()) {
            return DhdrSearchDefault.STANDARD;
        }
        try {
            return new DhdrSearchDefault(
                    mode.get(),
                    config.getDefaultSearchDays(),
                    config.getDefaultRangeFromDaysAgo(),
                    config.getDefaultRangeToDaysAgo());
        } catch (IllegalArgumentException unusable) {
            return DhdrSearchDefault.STANDARD;
        }
    }

    private static String textOr(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
