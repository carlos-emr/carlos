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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisVaultStatus;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisRequestNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisResultNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET admin/olis/settings}: renders the OntarioMD OLIS administration dashboard
 * ({@code /WEB-INF/jsp/admin/olis/settings.jsp}) displaying endpoints, non-secret
 * {@link OlisVaultStatus} credential badges (never raw secrets or passphrases), provider/clinic
 * polling targets, active outage alerts, recent poll runs, and nomenclature table counts.
 * While {@link OlisFeatureAvailability#isHl7TransportOffered()} says that the HL7 connection and
 * polling are not offered, the page leaves both out and the polling tables are not read.
 *
 * <p>Requires {@code _admin.olis r} and Ontario region ({@code 404} outside Ontario); answers even
 * while OLIS is disabled so administrators can configure and enable the integration.</p>
 *
 * @since 2026-12-20
 */
@PageController
public class ViewOlisSettingsController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final int MAX_RECENT_RUNS = 20;
    private static final int MAX_ACTIVE_ALERTS = 25;
    private static final DateTimeFormatter CLINIC_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Set<String> VALID_OUTCOMES = Set.of(
            "SAVED", "POLLED", "POLLED_WITH_GAPS", "POLL_NO_TARGET", "POLL_NOT_OFFERED", "ALERT_ACKNOWLEDGED",
            "NOMENCLATURE_UPLOADED", "NOMENCLATURE_ERROR", "INVALID", "ERROR",
            "TARGET_INCOMPLETE", "TARGET_LICENSE_TYPE", "TARGET_FACILITY_NUMBER", "TARGET_PROVIDER_REQUIRED",
            "TARGET_PROVIDER_UNKNOWN", "TARGET_START_MISSING", "TARGET_START_INVALID");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisCredentialVaultService> vaultService;
    private final ObjectProvider<OlisProviderPollStateDao> pollStateDao;
    private final ObjectProvider<OlisPollRunDao> pollRunDao;
    private final ObjectProvider<OlisAlertEventDao> alertEventDao;
    private final ObjectProvider<OlisRequestNomenclatureDao> requestNomenclatureDao;
    private final ObjectProvider<OlisResultNomenclatureDao> resultNomenclatureDao;
    private final transient ProviderDao providerDao;

    /**
     * Constructs the OLIS admin settings view action.
     *
     * @param securityInfoManager    SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability    OlisFeatureAvailability Ontario-region guard
     * @param vaultService           OlisCredentialVaultService non-secret vault status service
     * @param pollStateDao           OlisProviderPollStateDao polling target DAO
     * @param pollRunDao             OlisPollRunDao poll run history DAO
     * @param alertEventDao          OlisAlertEventDao alert event DAO
     * @param requestNomenclatureDao OlisRequestNomenclatureDao request nomenclature DAO
     * @param resultNomenclatureDao  OlisResultNomenclatureDao result nomenclature DAO
     * @param providerDao            ProviderDao the providers whom a polling target can name
     */
    public ViewOlisSettingsController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisCredentialVaultService> vaultService,
            ObjectProvider<OlisProviderPollStateDao> pollStateDao,
            ObjectProvider<OlisPollRunDao> pollRunDao,
            ObjectProvider<OlisAlertEventDao> alertEventDao,
            ObjectProvider<OlisRequestNomenclatureDao> requestNomenclatureDao,
            ObjectProvider<OlisResultNomenclatureDao> resultNomenclatureDao,
            ProviderDao providerDao) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.vaultService = Objects.requireNonNull(vaultService, "vaultService");
        this.pollStateDao = Objects.requireNonNull(pollStateDao, "pollStateDao");
        this.pollRunDao = Objects.requireNonNull(pollRunDao, "pollRunDao");
        this.alertEventDao = Objects.requireNonNull(alertEventDao, "alertEventDao");
        this.requestNomenclatureDao = Objects.requireNonNull(requestNomenclatureDao, "requestNomenclatureDao");
        this.resultNomenclatureDao = Objects.requireNonNull(resultNomenclatureDao, "resultNomenclatureDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
    }

    /**
     * Loads non-secret OLIS operational status and forwards to the admin settings JSP.
     *
     * @return String Struts result
     * @throws IOException if writing an HTTP error fails
     */
    @RequestMapping(path = "/admin/olis/settings", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/olis/settings.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, "r", null)) {
            throw new SecurityException("missing required sec object (" + OlisPrivileges.ADMIN_OLIS + ")");
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        boolean canWrite = securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, "w", null);
        OlisVaultStatus status = vaultService.getObject().getStatus(loggedInInfo);
        String rawOutcome = request.getParameter("outcome");
        String outcome = (rawOutcome != null && VALID_OUTCOMES.contains(rawOutcome.trim())) ? rawOutcome.trim() : null;

        OlisWebReplies.applySensitiveHeaders(response);
        request.setAttribute("olisStatus", status);
        request.setAttribute("olisCanWrite", canWrite);
        request.setAttribute("olisOutcome", outcome);
        request.setAttribute("olisCodesLoaded", countParameter(request, "loaded"));
        request.setAttribute("olisRowsSkipped", countParameter(request, "skipped"));
        boolean hl7Offered = featureAvailability.isHl7TransportOffered();
        request.setAttribute("olisHl7Offered", hl7Offered);
        if (hl7Offered) {
            List<OlisProviderPollState> targets = pollStateDao.getObject().findAllTargets();
            request.setAttribute("olisPollTargets", targets);
            request.setAttribute("olisTargetStarts", clinicTimes(targets));
            if (canWrite) {
                Integer editId = OlisWebReplies.parsePositiveInt(request.getParameter("pollTarget"));
                request.setAttribute("olisEditTarget", targets.stream()
                        .filter(target -> editId != null && target.getId() == editId.longValue())
                        .findFirst().orElse(null));
            }
            request.setAttribute("olisActiveProviders", providerDao.getActiveProviders());
            request.setAttribute("olisRecentRuns", pollRunDao.getObject().findRecent(MAX_RECENT_RUNS));
            request.setAttribute("olisActiveAlerts", alertEventDao.getObject().findUnacknowledged(MAX_ACTIVE_ALERTS));
        }
        request.setAttribute("olisRequestNomenclatureCount", requestNomenclatureDao.getObject().countAll());
        request.setAttribute("olisResultNomenclatureCount", resultNomenclatureDao.getObject().countAll());
        // Reports reach a clinician by licence number and type; a number without a type counts as a physician's.
        request.setAttribute("olisUntypedProviders", providerDao.getActiveProviders().stream()
                .filter(provider -> StringUtils.isNotBlank(provider.getPractitionerNo())
                        && StringUtils.isBlank(provider.getPractitionerNoType())).toList());
        return SUCCESS;
    }

    /** The start of the next query of each target, in the time in which the page asks for it. */
    private static Map<Long, String> clinicTimes(List<OlisProviderPollState> targets) {
        return targets.stream().filter(target -> target.getLastPollTimestamp() != null).collect(Collectors.toMap(
                OlisProviderPollState::getId,
                target -> CLINIC_TIME.format(target.getLastPollTimestamp().atZone(ZoneId.systemDefault()))));
    }

    private static int countParameter(HttpServletRequest request, String name) {
        return Objects.requireNonNullElse(OlisWebReplies.parsePositiveInt(request.getParameter(name)), 0);
    }
}
