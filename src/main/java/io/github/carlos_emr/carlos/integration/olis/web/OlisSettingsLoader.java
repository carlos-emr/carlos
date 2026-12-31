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
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/** Collects what the administration page of OLIS shows. No password and no key is among it. */
@Component
@Lazy
public class OlisSettingsLoader {

    private static final int MAX_RECENT_RUNS = 20;
    private static final int MAX_ACTIVE_ALERTS = 25;
    private static final DateTimeFormatter CLINIC_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final OlisFeatureAvailability availability;
    private final OlisProviderPollStateDao pollTargets;
    private final OlisPollRunDao pollRuns;
    private final OlisAlertEventDao alerts;
    private final OlisNomenclatureLoaderService codeLists;
    private final ProviderDao providers;
    // Needs the key of the ONE ID store, so it is created with the first request that uses it.
    private final ObjectProvider<OlisCredentialVaultService> vault;

    public OlisSettingsLoader(OlisFeatureAvailability availability, OlisProviderPollStateDao pollTargets,
            OlisPollRunDao pollRuns, OlisAlertEventDao alerts,
            OlisNomenclatureLoaderService codeLists, ProviderDao providers,
            ObjectProvider<OlisCredentialVaultService> vault) {
        this.availability = availability;
        this.pollTargets = pollTargets;
        this.pollRuns = pollRuns;
        this.alerts = alerts;
        this.codeLists = codeLists;
        this.providers = providers;
        this.vault = vault;
    }

    /**
     * The state of the connection, the code lists and, where polling is offered, its targets, runs and alerts.
     *
     * @param editedTarget the polling target that the user wants to change, or {@code null}
     * @return what the page reads, by name
     */
    Map<String, Object> load(LoggedInInfo user, Long editedTarget) {
        Map<String, Object> page = new LinkedHashMap<>();
        page.put("olisStatus", vault.getObject().getStatus(user));
        boolean pollingOffered = availability.isHl7TransportOffered();
        page.put("olisHl7Offered", pollingOffered);
        List<Provider> active = providers.getActiveProviders();
        if (pollingOffered) {
            List<OlisProviderPollState> targets = pollTargets.findAllTargets();
            page.put("olisPollTargets", targets);
            page.put("olisTargetStarts", clinicTimes(targets));
            page.put("olisEditTarget", targets.stream()
                    .filter(target -> target.getId().equals(editedTarget)).findFirst().orElse(null));
            page.put("olisActiveProviders", active);
            page.put("olisRecentRuns", pollRuns.findRecent(MAX_RECENT_RUNS));
            page.put("olisActiveAlerts", alerts.findUnacknowledged(MAX_ACTIVE_ALERTS));
        }
        page.put("olisRequestNomenclatureCount", codeLists.countRequestCodes());
        page.put("olisResultNomenclatureCount", codeLists.countResultCodes());
        // Reports reach a clinician by licence number and type; a number without a type counts as a physician's.
        page.put("olisUntypedProviders", active.stream()
                .filter(provider -> StringUtils.isNotBlank(provider.getPractitionerNo())
                        && StringUtils.isBlank(provider.getPractitionerNoType())).toList());
        return page;
    }

    /** The start of the next query of each target, in the time in which the page asks for it. */
    private static Map<Long, String> clinicTimes(List<OlisProviderPollState> targets) {
        return targets.stream().filter(target -> target.getLastPollTimestamp() != null).collect(Collectors.toMap(
                OlisProviderPollState::getId,
                target -> CLINIC_TIME.format(target.getLastPollTimestamp().atZone(ZoneId.systemDefault()))));
    }
}
