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

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.PersistenceException;
import org.apache.logging.log4j.Logger;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Says whether DHDR can be used on this install right now (plan section 4.1): not an Ontario
 * install, tables not readable, switched off, switched on but not set up (with what is
 * missing), or available.
 *
 * <p>It fails closed. Settings that cannot be read, or a settings row that is not there, count
 * as "tables not readable", which every clinical route treats as disabled; a ONE ID profile
 * that cannot be read counts as missing. The first unreadable read is logged as one error line
 * that names the migration, and nothing more is logged until a read has succeeded again.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrAvailabilityResolver {

    private static final Logger logger = MiscUtils.getLogger();

    /** The migration an unreadable settings table points at. */
    public static final String MIGRATION = "on/V1.0.59.87";

    private final OneIdFeatureAvailability oneIdAvailability;
    private final DhdrSettingsLoader settingsLoader;
    private final OneIdProfileRuntimeLoader profileLoader;
    private final AtomicBoolean unreadableLogged = new AtomicBoolean();

    /**
     * @param oneIdAvailability OneIdFeatureAvailability says whether this is an Ontario install
     * @param settingsLoader    DhdrSettingsLoader reads the DHDR settings
     * @param profileLoader     OneIdProfileRuntimeLoader reads the active ONE ID profile
     */
    public DhdrAvailabilityResolver(
            OneIdFeatureAvailability oneIdAvailability,
            DhdrSettingsLoader settingsLoader,
            OneIdProfileRuntimeLoader profileLoader) {
        this.oneIdAvailability = Objects.requireNonNull(oneIdAvailability, "oneIdAvailability");
        this.settingsLoader = Objects.requireNonNull(settingsLoader, "settingsLoader");
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
    }

    /**
     * @return DhdrAvailability the answer, with the settings it was worked out from
     */
    public DhdrAvailability resolve() {
        if (!oneIdAvailability.isOntarioBillingRegion()) {
            return DhdrAvailability.notOntario();
        }
        Optional<DhdrSettings> loaded;
        try {
            loaded = settingsLoader.load();
        } catch (DataAccessException | PersistenceException | TransactionException unreadable) {
            reportUnreadable(unreadable.getClass().getSimpleName());
            return DhdrAvailability.schemaNotReady();
        }
        if (loaded.isEmpty()) {
            reportUnreadable("the settings row is missing");
            return DhdrAvailability.schemaNotReady();
        }
        unreadableLogged.set(false);
        DhdrSettings settings = loaded.get();
        if (!settings.enabled()) {
            return DhdrAvailability.disabled(settings);
        }

        List<DhdrAvailability.Missing> missing = new ArrayList<>();
        if (!settings.hasEndpointValue()) {
            missing.add(DhdrAvailability.Missing.ENDPOINT_VALUE);
        }
        if (settings.queryProfile() == null) {
            missing.add(DhdrAvailability.Missing.QUERY_PROFILE);
        }
        Optional<OneIdProfileConfig> oneId = activeOneIdProfile();
        if (oneId.isEmpty()) {
            missing.add(DhdrAvailability.Missing.ONE_ID_PROFILE);
        } else {
            if (!oneId.get().isGatewayEnabled()) {
                missing.add(DhdrAvailability.Missing.ONE_ID_GATEWAY);
            }
            if (!oneId.get().isStepUpEnabled()) {
                missing.add(DhdrAvailability.Missing.ONE_ID_STEP_UP);
            }
        }
        return missing.isEmpty()
                ? DhdrAvailability.available(settings)
                : DhdrAvailability.notSetUp(missing, settings);
    }

    /** A profile that cannot be read or parsed is one DHDR cannot use, so it counts as missing. */
    private Optional<OneIdProfileConfig> activeOneIdProfile() {
        try {
            return profileLoader.loadActiveProfile().map(OneIdProfileRuntimeLoader.LoadedProfile::config);
        } catch (RuntimeException unreadable) {
            logger.warn("DHDR availability: the active ONE ID profile could not be read ({})",
                    unreadable.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private void reportUnreadable(String cause) {
        if (unreadableLogged.compareAndSet(false, true)) {
            logger.error("DHDR is treated as disabled: its settings could not be read ({}). "
                    + "Apply database migration {}.", cause, MIGRATION);
        }
    }
}
