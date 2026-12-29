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
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultException;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultService;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 POST-only action serving {@code POST admin/SaveHrmConfig}.
 *
 * <p>Rejects non-POST requests with HTTP {@code 405} and {@code Allow: POST}, enforces
 * {@code _hrm.administrator} / {@code _admin.hrm} write privilege and Ontario deployment
 * availability, delegates validation and AES-GCM encryption strictly to
 * {@link HrmCredentialVaultService}, and never echoes submitted secrets back on validation errors.</p>
 *
 * @since 2026-12-20
 */
@PageController
public class SaveHrmConfigController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HrmFeatureAvailability featureAvailability;
    private final transient HrmCredentialVaultService credentialVaultService;
    private final transient HrmPollRunDao pollRunDao;
    private final transient HrmAlertEventDao alertEventDao;

    /**
     * Public no-argument constructor resolving Spring-managed collaborators lazily.
     */
    public SaveHrmConfigController() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                HrmAdminSupport.optionalBean(HrmFeatureAvailability.class),
                HrmAdminSupport.optionalBean(HrmCredentialVaultService.class),
                HrmAdminSupport.optionalBean(HrmPollRunDao.class),
                HrmAdminSupport.optionalBean(HrmAlertEventDao.class));
    }

    /**
     * Explicit constructor for dependency injection and unit testing.
     */
    public SaveHrmConfigController(
            SecurityInfoManager securityInfoManager,
            HrmFeatureAvailability featureAvailability,
            HrmCredentialVaultService credentialVaultService,
            HrmPollRunDao pollRunDao,
            HrmAlertEventDao alertEventDao) {
        this.securityInfoManager = securityInfoManager;
        this.featureAvailability = featureAvailability != null ? featureAvailability : new HrmFeatureAvailability();
        this.credentialVaultService = credentialVaultService;
        this.pollRunDao = pollRunDao;
        this.alertEventDao = alertEventDao;
    }

    @RequestMapping(path = "/admin/SaveHrmConfig", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/hospitalReportManager/adminHrmConfig.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!HrmAdminSupport.requirePost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = HrmAdminSupport.requireAdminPrivilege(
                securityInfoManager, request, SecurityInfoManager.WRITE);
        if (!featureAvailability.isOntarioDeployment()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        List<String> errors = new ArrayList<>();
        HrmConfigUpdateRequest updateRequest = buildUpdateRequest(request, errors);

        if (errors.isEmpty()) {
            try {
                if (credentialVaultService == null) {
                    errors.add("HRM credential vault service is unavailable");
                } else {
                    credentialVaultService.saveConfig(loggedInInfo, updateRequest);
                    HrmAdminSupport.redirectSeeOther(request, response, "/admin/ViewHrmConfig?outcome=SAVED");
                    return NONE;
                }
            } catch (HrmCredentialVaultException e) {
                errors.add(e.getMessage() != null ? e.getMessage() : "Unable to save HRM configuration");
            }
        }

        // Re-render configuration page with safe non-secret model and validation errors.
        ViewHrmConfigController viewAction = new ViewHrmConfigController(
                securityInfoManager, featureAvailability, credentialVaultService, pollRunDao, alertEventDao);
        HrmAdminConfigViewModel model = viewAction.assembleModel(loggedInInfo, true, "", "", errors, null);
        HrmAdminSupport.applyNoStoreHeaders(response);
        request.setAttribute(ViewHrmConfigController.VIEW_MODEL_ATTR, model);
        return INPUT;
    }

    private static HrmConfigUpdateRequest buildUpdateRequest(HttpServletRequest request, List<String> errors) {
        HrmConfigUpdateRequest req = new HrmConfigUpdateRequest();
        req.setEnabled("true".equalsIgnoreCase(HrmAdminSupport.trimToEmpty(request.getParameter("enabled"))));
        req.setSftpHost(HrmAdminSupport.trimToNull(request.getParameter("sftpHost")));

        Integer port = parseOrDefault(request.getParameter("sftpPort"), HrmSftpConfig.DEFAULT_SFTP_PORT,
                "SFTP port must be a valid integer", errors);
        req.setSftpPort(port);

        req.setSftpUsername(HrmAdminSupport.trimToNull(request.getParameter("sftpUsername")));
        String remoteDir = HrmAdminSupport.trimToNull(request.getParameter("remoteDirectory"));
        req.setRemoteDirectory(remoteDir != null ? remoteDir : HrmSftpConfig.DEFAULT_REMOTE_DIRECTORY);

        Integer pollInterval = parseOrDefault(request.getParameter("pollIntervalMinutes"),
                HrmSftpConfig.DEFAULT_POLL_INTERVAL_MINUTES,
                "Polling interval must be a valid integer", errors);
        req.setPollIntervalMinutes(pollInterval);

        Integer maxSize = parseOrDefault(request.getParameter("maxFileSizeBytes"),
                HrmSftpConfig.DEFAULT_MAX_FILE_SIZE_BYTES,
                "Maximum file size must be a valid integer", errors);
        req.setMaxFileSizeBytes(maxSize);

        req.setKnownHostsEntry(HrmAdminSupport.trimToNull(request.getParameter("knownHostsEntry")));
        req.setClearKnownHosts(
                "true".equalsIgnoreCase(HrmAdminSupport.trimToEmpty(request.getParameter("clearKnownHosts"))));
        req.setHostKeyFingerprint(HrmAdminSupport.trimToNull(request.getParameter("hostKeyFingerprint")));
        req.setDeleteRemoteAfterCommit(
                "true".equalsIgnoreCase(HrmAdminSupport.trimToEmpty(request.getParameter("deleteRemoteAfterCommit"))));

        Integer threshold = parseOrDefault(request.getParameter("outageAlertThreshold"),
                HrmSftpConfig.DEFAULT_OUTAGE_ALERT_THRESHOLD,
                "Outage alert threshold must be a valid integer", errors);
        req.setOutageAlertThreshold(threshold);

        String matchingMode = HrmAdminSupport.trimToNull(request.getParameter("demoMatchingMode"));
        req.setDemoMatchingMode(matchingMode != null ? matchingMode : HrmSftpConfig.DEFAULT_DEMO_MATCHING_MODE);

        // Write-only secret inputs: blank submissions preserve stored encrypted secrets in vault.
        req.setSshPrivateKeyPem(HrmAdminSupport.trimToNull(request.getParameter("sshPrivateKeyPem")));
        req.setSshPassphrase(HrmAdminSupport.trimToNull(request.getParameter("sshPassphrase")));
        req.setClearSshPassphrase(
                "true".equalsIgnoreCase(HrmAdminSupport.trimToEmpty(request.getParameter("clearSshPassphrase"))));
        req.setAesDecryptionKeyHex(HrmAdminSupport.trimToNull(request.getParameter("aesDecryptionKeyHex")));
        return req;
    }

    private static int parseOrDefault(String raw, int fallback, String errorMessage, List<String> errors) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        Integer parsed = HrmAdminSupport.parseInteger(raw);
        if (parsed == null) {
            errors.add(errorMessage);
            return fallback;
        }
        return parsed.intValue();
    }
}
