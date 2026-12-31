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

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultException;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureImportResult;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollingOrchestrator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * The administration page of OLIS: the connection, the polling with its alerts, and the code lists of the province.
 *
 * @since 2026-12-20
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class OlisSettingsController {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private static final String CODE_LIST_REFUSED = "NOMENCLATURE_ERROR";

    /** What the page can say about the last change; the address names one of them. */
    private static final Set<String> OUTCOMES = Set.of(
            "SAVED", "POLLED", "POLLED_WITH_GAPS", "POLL_NO_TARGET", "POLL_NOT_OFFERED", "ALERT_ACKNOWLEDGED",
            "NOMENCLATURE_UPLOADED", CODE_LIST_REFUSED, "INVALID", "ERROR",
            "TARGET_INCOMPLETE", "TARGET_LICENSE_TYPE", "TARGET_FACILITY_NUMBER", "TARGET_PROVIDER_REQUIRED",
            "TARGET_PROVIDER_UNKNOWN", "TARGET_START_MISSING", "TARGET_START_INVALID");

    private final SecurityInfoManager rights;
    private final OlisFeatureAvailability availability;
    // Created on first use, because not every clinic has OLIS: each is asked for by the request that needs it.
    private final ObjectProvider<OlisSettingsLoader> settings;
    private final ObjectProvider<OlisSettingsService> changes;
    private final ObjectProvider<OlisNomenclatureLoaderService> codeLists;
    private final ObjectProvider<OlisPollingOrchestrator> polling;

    public OlisSettingsController(SecurityInfoManager rights, OlisFeatureAvailability availability,
            ObjectProvider<OlisSettingsLoader> settings, ObjectProvider<OlisSettingsService> changes,
            ObjectProvider<OlisNomenclatureLoaderService> codeLists, ObjectProvider<OlisPollingOrchestrator> polling) {
        this.rights = rights;
        this.availability = availability;
        this.settings = settings;
        this.changes = changes;
        this.codeLists = codeLists;
        this.polling = polling;
    }

    /**
     * Shows the settings, the target to change only to a user who may change it.
     *
     * @param outcome what became of the last change; anything else is ignored
     * @param loaded  how many codes the last upload has stored, {@code skipped} how many lines it has left out
     */
    @GetMapping("/admin/olis/settings")
    @RequiresPrivilege(OlisPrivileges.ADMIN_OLIS)
    public String show(HttpServletResponse response, LoggedInInfo user, @RequestParam(required = false) String outcome,
            @RequestParam(defaultValue = "0") int loaded, @RequestParam(defaultValue = "0") int skipped,
            @RequestParam(required = false) Long pollTarget, Model model) {
        boolean canWrite = rights.hasPrivilege(user, OlisPrivileges.ADMIN_OLIS, "w", null);
        OlisWebReplies.applySensitiveHeaders(response);
        model.addAllAttributes(settings.getObject().load(user, canWrite ? pollTarget : null));
        model.addAttribute("olisCanWrite", canWrite);
        model.addAttribute("olisOutcome", outcome != null && OUTCOMES.contains(outcome.trim()) ? outcome.trim() : null);
        model.addAttribute("olisCodesLoaded", loaded);
        model.addAttribute("olisRowsSkipped", skipped);
        return "admin/olis/settings";
    }

    @PostMapping("/admin/olis/settings/save")
    @RequiresPrivilege(value = OlisPrivileges.ADMIN_OLIS, level = SecurityInfoManager.WRITE)
    public String save(LoggedInInfo user, @ModelAttribute OlisSettingsForm form,
            @ModelAttribute OlisPollTargetForm pollTarget) {
        try {
            changes.getObject().save(user, form, pollTarget);
            return settingsWith("SAVED");
        } catch (OlisPollTargetRefusedException refused) {
            return settingsWith(refused.outcome());
        } catch (OlisValidationException | OlisCredentialVaultException invalid) {
            LOGGER.warn("OLIS settings validation rejected: {}", LogSafe.exceptionTrace(invalid));
            return settingsWith("INVALID");
        }
    }

    /** Asks OLIS at once for the reports of every polling target, where polling is offered. */
    @PostMapping("/admin/olis/pollNow")
    @RequiresPrivilege(value = OlisPrivileges.ADMIN_OLIS, level = SecurityInfoManager.WRITE)
    public String poll(LoggedInInfo user) {
        return settingsWith(availability.isHl7TransportOffered()
                ? outcomeOf(polling.getObject().runManualPoll(user)) : "POLL_NOT_OFFERED");
    }

    private static String outcomeOf(OlisPollRun run) {
        if (OlisPollingOrchestrator.NO_POLLING_TARGET.equals(run.getErrorCategory())) {
            return "POLL_NO_TARGET";
        }
        if (!OlisPollRun.RunStatus.SUCCESS.name().equals(run.getStatus())) {
            return "ERROR";
        }
        // A run whose connection worked is a success, also when it had to leave a report out.
        return run.getErrorCategory() == null ? "POLLED" : "POLLED_WITH_GAPS";
    }

    /** Records who has seen an alert of the polling. */
    @PostMapping("/admin/olis/alert/acknowledge")
    @RequiresPrivilege(value = OlisPrivileges.ADMIN_OLIS, level = SecurityInfoManager.WRITE)
    public String acknowledgeAlert(LoggedInInfo user, @RequestParam long alertId) {
        if (!availability.isHl7TransportOffered()
                || !changes.getObject().acknowledgeAlert(alertId, user.getLoggedInProviderNo())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return settingsWith("ALERT_ACKNOWLEDGED");
    }

    /**
     * Stores a code list that the province has published.
     *
     * @param tableType {@code REQUEST} or {@code RESULT}
     */
    @PostMapping("/admin/olis/nomenclature/upload")
    @RequiresPrivilege(value = OlisPrivileges.ADMIN_OLIS, level = SecurityInfoManager.WRITE)
    public String uploadCodeList(LoggedInInfo user, @RequestParam(defaultValue = "") String tableType,
            @RequestParam(required = false) String nomenclatureVersion,
            @RequestParam(required = false) MultipartFile nomenclatureFile) throws IOException {
        byte[] list = nomenclatureFile == null ? new byte[0] : nomenclatureFile.getBytes();
        if (list.length == 0 || list.length > OlisNomenclatureLoaderService.MAX_UPLOAD_BYTES) {
            LOGGER.warn("OLIS code list refused: {} bytes", list.length);
            return settingsWith(CODE_LIST_REFUSED);
        }
        try {
            OlisNomenclatureImportResult stored = switch (tableType.trim().toUpperCase(Locale.ROOT)) {
                case "RESULT" -> codeLists.getObject().importResultNomenclature(user, list, nomenclatureVersion);
                case "REQUEST" -> codeLists.getObject().importRequestNomenclature(user, list, nomenclatureVersion);
                default -> throw new OlisValidationException("tableType must be REQUEST or RESULT");
            };
            return "redirect:" + LocalAddress.of("/admin/olis/settings").with("outcome", "NOMENCLATURE_UPLOADED")
                    .with("loaded", stored.rowsUpserted()).with("skipped", stored.rowsSkipped());
        } catch (SecurityException refused) {
            throw refused;
        } catch (RuntimeException failure) {
            LOGGER.warn("OLIS code list could not be stored: {}", LogSafe.exceptionTrace(failure));
            return settingsWith(CODE_LIST_REFUSED);
        }
    }

    private static String settingsWith(String outcome) {
        return "redirect:" + LocalAddress.of("/admin/olis/settings").with("outcome", outcome);
    }
}
