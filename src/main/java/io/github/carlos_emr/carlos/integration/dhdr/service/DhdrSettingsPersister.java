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

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSettingsUpdateCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrConfigDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettingsSaveOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Saves the DHDR settings an administrator changed (plan section 13), with its audit entry in the
 * same transaction: a change that cannot be audited is not made.
 *
 * <p>The save is refused when the form was rendered from an older version of the settings, so
 * that two administrators cannot overwrite each other's change without seeing it. The row's
 * {@code @Version} column also refuses a change that races this check; that refusal reaches the
 * caller as an optimistic locking exception when the transaction commits.</p>
 *
 * <p>The audit entry (content {@value LogConst#CON_DHDR}, content id {@value #AUDIT_CONTENT_ID})
 * names every changed field with its old and new value. The settings hold no patient data and no
 * secret, so the values are recorded as they are.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrSettingsPersister {

    /** The audit entry's content id, which tells a settings change from a patient's DHDR entry. */
    public static final String AUDIT_CONTENT_ID = "settings";

    private final DhdrConfigDao configDao;
    private final Clock clock;

    /**
     * @param configDao DhdrConfigDao reads and writes the settings row
     */
    @Autowired
    public DhdrSettingsPersister(DhdrConfigDao configDao) {
        this(configDao, Clock.systemUTC());
    }

    /**
     * @param configDao DhdrConfigDao reads and writes the settings row
     * @param clock     Clock the time of the change
     */
    DhdrSettingsPersister(DhdrConfigDao configDao, Clock clock) {
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Applies the settings, unless the stored row has moved on since the form was rendered.
     *
     * @param loggedInInfo LoggedInInfo the administrator, recorded on the row and in the audit entry
     * @param command      DhdrSettingsUpdateCommand the checked settings
     * @return DhdrSettingsSaveOutcome what was done
     * @throws RuntimeException when the audit entry cannot be written; the change is rolled back
     */
    @Transactional
    public DhdrSettingsSaveOutcome save(LoggedInInfo loggedInInfo, DhdrSettingsUpdateCommand command) {
        Objects.requireNonNull(loggedInInfo, "loggedInInfo");
        Objects.requireNonNull(command, "command");
        DhdrConfig config = configDao.findSingleton().orElse(null);
        if (config == null) {
            return DhdrSettingsSaveOutcome.NOT_FOUND;
        }
        long storedVersion = config.getVersion() == null ? 0L : config.getVersion();
        if (storedVersion != command.expectedVersion()) {
            return DhdrSettingsSaveOutcome.CONFLICT;
        }

        List<String> changes = new ArrayList<>();
        change(changes, "enabled", config.isEnabled(), command.enabled(), config::setEnabled);
        change(changes, "serviceLabel", config.getServiceLabel(), command.serviceLabel(), config::setServiceLabel);
        change(changes, "queryProfile", config.getQueryProfile(), command.queryProfile().name(), config::setQueryProfile);
        change(changes, "endpointValue", config.getEndpointValue(), command.endpointValue(), config::setEndpointValue);
        change(changes, "fhirIssuerToolbarKey", config.getFhirIssuerToolbarKey(), command.fhirIssuerToolbarKey(),
                config::setFhirIssuerToolbarKey);
        change(changes, "pcoiToolbarKey", config.getPcoiToolbarKey(), command.pcoiToolbarKey(), config::setPcoiToolbarKey);
        change(changes, "cmsToolbarKey", config.getCmsToolbarKey(), command.cmsToolbarKey(), config::setCmsToolbarKey);
        change(changes, "consentTarget", config.getConsentTarget(), String.join(",", command.consentTargets()),
                config::setConsentTarget);
        applyDefaultPeriod(changes, config, command.defaultPeriod());
        change(changes, "allEventsFromDate", config.getAllEventsFromDate(), command.allEventsFromDate(),
                config::setAllEventsFromDate);
        change(changes, "pageSize", config.getPageSize(), command.pageSize(), config::setPageSize);
        change(changes, "maxEvents", config.getMaxEvents(), command.maxEvents(), config::setMaxEvents);
        change(changes, "searchDeadlineSeconds", config.getSearchDeadlineSeconds(), command.searchDeadlineSeconds(),
                config::setSearchDeadlineSeconds);
        change(changes, "minTokenSecondsForOverride", config.getMinTokenSecondsForOverride(),
                command.minTokenSecondsForOverride(), config::setMinTokenSecondsForOverride);
        change(changes, "disclaimerInfoUrl", config.getDisclaimerInfoUrl(), command.disclaimerInfoUrl(),
                config::setDisclaimerInfoUrl);
        change(changes, "odbFormularyUrl", config.getOdbFormularyUrl(), command.odbFormularyUrl(),
                config::setOdbFormularyUrl);
        change(changes, "eapUrl", config.getEapUrl(), command.eapUrl(), config::setEapUrl);
        if (changes.isEmpty()) {
            return DhdrSettingsSaveOutcome.UNCHANGED;
        }

        config.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        config.setLastUpdateDate(Instant.now(clock));
        configDao.merge(config);
        LogAction.addLogStrict(loggedInInfo, LogConst.UPDATE, LogConst.CON_DHDR, AUDIT_CONTENT_ID, null,
                "DHDR settings changed: " + String.join("; ", changes));
        return DhdrSettingsSaveOutcome.SAVED;
    }

    /**
     * The mode is stored with the numbers it uses. A days-back default clears the range; a range
     * or "all events" leaves the stored number of days, which the column cannot hold empty, as it is.
     */
    private static void applyDefaultPeriod(List<String> changes, DhdrConfig config, DhdrSearchDefault period) {
        change(changes, "defaultSearchMode", config.getDefaultSearchMode(), period.mode().name(),
                config::setDefaultSearchMode);
        if (period.mode() == DhdrSearchMode.DAYS_BACK) {
            change(changes, "defaultSearchDays", config.getDefaultSearchDays(), period.days(),
                    config::setDefaultSearchDays);
        }
        Integer from = period.mode() == DhdrSearchMode.DATE_RANGE ? period.rangeFromDaysAgo() : null;
        Integer to = period.mode() == DhdrSearchMode.DATE_RANGE ? period.rangeToDaysAgo() : null;
        change(changes, "defaultRangeFromDaysAgo", config.getDefaultRangeFromDaysAgo(), from,
                config::setDefaultRangeFromDaysAgo);
        change(changes, "defaultRangeToDaysAgo", config.getDefaultRangeToDaysAgo(), to,
                config::setDefaultRangeToDaysAgo);
    }

    private static <T> void change(List<String> changes, String field, T stored, T wanted, Consumer<T> setter) {
        if (!Objects.equals(stored, wanted)) {
            setter.accept(wanted);
            changes.add(field + " " + stored + " -> " + wanted);
        }
    }
}
