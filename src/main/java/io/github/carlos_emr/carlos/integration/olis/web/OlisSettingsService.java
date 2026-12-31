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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7RequestingHic;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores what an administrator sets for OLIS: the connection with its keys, the target of the polling, and that an
 * alert was seen.
 *
 * @since 2026-12-20
 */
@Service
@Lazy
public class OlisSettingsService {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** The first version of the OLIS interface specification is of August 2005. */
    private static final int FIRST_OLIS_YEAR = 2005;

    private final OlisFeatureAvailability availability;
    private final OlisProviderPollStateDao pollTargets;
    private final OlisAlertEventDao alerts;
    private final ProviderDao providers;
    private final Clock clock;
    // Needs the key of the ONE ID store, so it is created with the first request that uses it.
    private final ObjectProvider<OlisCredentialVaultService> vault;

    public OlisSettingsService(OlisFeatureAvailability availability, OlisProviderPollStateDao pollTargets,
            OlisAlertEventDao alerts, ProviderDao providers, @Qualifier("olisClock") Clock clock,
            ObjectProvider<OlisCredentialVaultService> vault) {
        this.availability = availability;
        this.pollTargets = pollTargets;
        this.alerts = alerts;
        this.providers = providers;
        this.clock = clock;
        this.vault = vault;
    }

    /**
     * Stores the settings and, where polling is offered, its target. Both are stored or neither.
     *
     * @throws OlisPollTargetRefusedException if OLIS could not be asked for the reports of the target
     * @throws OlisValidationException        if a setting is not one that OLIS can work with
     */
    @Transactional
    public void save(LoggedInInfo administrator, OlisSettingsForm form, OlisPollTargetForm targetForm) {
        OlisConfigUpdateRequest update = form.toUpdate();
        OlisProviderPollState target = availability.isHl7TransportOffered() ? readPollTarget(targetForm) : null;
        vault.getObject().saveConfig(administrator, update);
        if (target != null) {
            target.setLastUpdateUser(administrator.getLoggedInProviderNo());
            target.setLastUpdateDate(clock.instant());
            pollTargets.saveOrUpdate(target);
        }
    }

    /**
     * Records who has seen an alert. The first one stays.
     *
     * @return {@code false} if there is no such alert
     */
    @Transactional
    public boolean acknowledgeAlert(long alertId, String providerNo) {
        return alerts.acknowledge(alertId, providerNo, clock.instant()).isPresent();
    }

    /**
     * Reads the polling target of the form, a new one or one that is stored already, and checks that OLIS can be asked
     * for its reports. A stored target can always be switched off, whatever an earlier version accepted for it.
     *
     * @return OlisProviderPollState the target to store, or {@code null} when the form has none
     */
    private OlisProviderPollState readPollTarget(OlisPollTargetForm form) {
        String providerNo = StringUtils.trimToNull(form.pollTargetProviderNo());
        String start = StringUtils.trimToNull(form.pollTargetStart());
        boolean enabled = form.pollTargetEnabled();
        String storedId = StringUtils.trimToNull(form.pollTargetId());
        OlisProviderPollState target = storedId != null
                ? storedTarget(storedId) : enteredTarget(form, providerNo == null && start == null);
        if (target == null) {
            return null;
        }
        boolean facility = OlisProviderPollState.SCOPE_FACILITY_Z06.equals(target.getScopeType());
        boolean polled = enabled || target.getId() == null;
        // OLIS refuses every query with a type that it does not define, so such a target would only raise alerts.
        if (polled && !facility && OlisHl7RequestingHic.publishedLicenceType(target.getLicenseType()).isEmpty()) {
            throw new OlisPollTargetRefusedException("TARGET_LICENSE_TYPE");
        }
        if (polled && facility && !OlisHl7RequestingHic.isOrganizationIdentifier(target.getLicenseNumber())) {
            throw new OlisPollTargetRefusedException("TARGET_FACILITY_NUMBER");
        }
        if (polled || !Objects.equals(providerNo, target.getProviderNo())) {
            requireProvider(providerNo, facility ? null : target.getLicenseNumber());
        }
        if (start != null) {
            target.setLastPollTimestamp(parseStart(start));
            // The pointer continues an answer to the query with the earlier start.
            target.setContinuationPointer(null);
        } else if (polled && target.getLastPollTimestamp() == null) {
            throw new OlisPollTargetRefusedException("TARGET_START_MISSING");
        }
        target.setProviderNo(providerNo);
        target.setEnabled(enabled);
        return target;
    }

    private OlisProviderPollState storedTarget(String rawId) {
        Integer id = OlisWebReplies.parsePositiveInt(rawId);
        OlisProviderPollState stored = id == null ? null : pollTargets.find(Long.valueOf(id));
        if (stored == null) {
            throw new OlisValidationException("The polling target of the form does not exist");
        }
        return pollTargets.lockForUpdate(stored);
    }

    /** The target that scope, licence type and number describe; the scope alone does not describe one. */
    private OlisProviderPollState enteredTarget(OlisPollTargetForm form, boolean nothingElseEntered) {
        String scopeType = StringUtils.trimToNull(form.pollTargetScopeType());
        String licenseType = StringUtils.trimToNull(form.pollTargetLicenseType());
        String licenseNumber = StringUtils.trimToNull(form.pollTargetLicenseNumber());
        if (licenseType == null && licenseNumber == null && nothingElseEntered) {
            return null;
        }
        boolean facility = OlisProviderPollState.SCOPE_FACILITY_Z06.equals(scopeType);
        if (scopeType == null || licenseNumber == null || (licenseType == null && !facility)) {
            throw new OlisPollTargetRefusedException("TARGET_INCOMPLETE");
        }
        if (!facility && !OlisProviderPollState.SCOPE_PROVIDER_Z04.equals(scopeType)) {
            throw new OlisValidationException("Unsupported polling target scope type");
        }
        if (licenseNumber.length() > 64) {
            throw new OlisValidationException("Polling target identifier exceeds maximum column length");
        }
        String storedType = facility
                ? OlisProviderPollState.LICENSE_TYPE_FACILITY : OlisHl7RequestingHic.publishedLicenceType(licenseType);
        return pollTargets.findByTargetKey(scopeType, storedType, licenseNumber)
                .map(pollTargets::lockForUpdate).orElseGet(() -> {
            OlisProviderPollState entered = new OlisProviderPollState();
            entered.setScopeType(scopeType);
            entered.setLicenseType(storedType);
            entered.setLicenseNumber(licenseNumber);
            return entered;
        });
    }

    /** A mistyped year would make every poll ask for centuries, month by month. */
    private Instant parseStart(String raw) {
        try {
            LocalDateTime clinicTime = LocalDateTime.parse(raw);
            Instant start = clinicTime.atZone(ZoneId.systemDefault()).toInstant();
            if (clinicTime.getYear() >= FIRST_OLIS_YEAR && !start.isAfter(clock.instant())) {
                return start;
            }
        } catch (DateTimeParseException _) {
            LOGGER.debug("The start of the polling target is not a date and time");
        }
        throw new OlisPollTargetRefusedException("TARGET_START_INVALID");
    }

    /**
     * Every query names a person. An automatic one has nobody at the keyboard, so it takes the provider of the target,
     * or the one provider who has the licence number; without either, the query is never sent.
     */
    private void requireProvider(String providerNo, String licenseNumber) {
        if (providerNo != null) {
            if (providers.getActiveProviders().stream()
                    .noneMatch(active -> providerNo.equals(active.getProviderNo()))) {
                throw new OlisPollTargetRefusedException("TARGET_PROVIDER_UNKNOWN");
            }
        } else if (licenseNumber == null || providers.getProviderByPractitionerNo(licenseNumber) == null) {
            throw new OlisPollTargetRefusedException("TARGET_PROVIDER_REQUIRED");
        }
    }
}
