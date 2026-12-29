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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureImportResult;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST admin/olis/nomenclature/upload}: accepts an operator-uploaded Ontario Health OLIS
 * Test Request ({@code TR*}) or Test Result ({@code LOINC}) TSV/CSV file (&le; 20 MiB) as an
 * upload (checked with {@code PathValidationUtils.validateUpload})
 * or {@code nomenclatureContent} fallback, imports it idempotently via
 * {@link OlisNomenclatureLoaderService}, and redirects via PRG ({@code 303}).
 *
 * @since 2026-12-20
 */
@PageController
public class UploadOlisNomenclatureController extends PageSupport implements UploadReceiver {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisNomenclatureLoaderService> nomenclatureService;

    private transient File uploadedNomenclatureFile;

    /**
     * Constructs the OLIS nomenclature upload action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param nomenclatureService OlisNomenclatureLoaderService runtime TSV/CSV loader
     */
    public UploadOlisNomenclatureController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisNomenclatureLoaderService> nomenclatureService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.nomenclatureService = Objects.requireNonNull(nomenclatureService, "nomenclatureService");
    }

    /**
     * Receives the uploaded files and validates the staged temporary file against
     * {@link PathValidationUtils}.
     *
     * @param uploadedFiles List&lt;UploadedFile&gt; uploaded multipart files
     */
    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        this.uploadedNomenclatureFile = null;
        if (uploadedFiles == null || uploadedFiles.isEmpty()) {
            return;
        }
        UploadedFile selected = null;
        for (UploadedFile candidate : uploadedFiles) {
            if (candidate != null && "nomenclatureFile".equals(candidate.getInputName())) {
                selected = candidate;
                break;
            }
        }
        if (selected == null) {
            selected = uploadedFiles.get(0);
        }
        if (selected != null && selected.getContent() != null) {
            File content = PathValidationUtils.validateUploadContent(selected.getContent());
            this.uploadedNomenclatureFile = PathValidationUtils.validateUpload(content);
        }
    }

    /**
     * Validates {@code _admin.olis w}, POST method, Ontario region, enforces the 20 MiB ceiling,
     * imports the uploaded nomenclature table, and redirects via PRG.
     *
     * @return String {@link #NONE}
     * @throws IOException if reading the upload or writing an HTTP error fails
     */
    @RequestMapping(path = "/admin/olis/nomenclature/upload", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/common/uploadRejected.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, "w", null)) {
            throw new SecurityException("missing required sec object (" + OlisPrivileges.ADMIN_OLIS + ")");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        String rawTableType = request.getParameter("tableType");
        String tableType = rawTableType == null ? "" : rawTableType.trim().toUpperCase(Locale.ROOT);
        String version = request.getParameter("nomenclatureVersion");
        try {
            byte[] payload = readBoundedPayload(request);
            OlisNomenclatureImportResult imported;
            if ("RESULT".equals(tableType)) {
                imported = nomenclatureService.getObject().importResultNomenclature(loggedInInfo, payload, version);
            } else if ("REQUEST".equals(tableType)) {
                imported = nomenclatureService.getObject().importRequestNomenclature(loggedInInfo, payload, version);
            } else {
                throw new OlisValidationException("tableType must be REQUEST or RESULT");
            }
            OlisWebReplies.sendValidatedPrgRedirect(
                    request, response, "/admin/olis/settings?outcome=NOMENCLATURE_UPLOADED&loaded="
                            + imported.rowsUpserted() + "&skipped=" + imported.rowsSkipped());
        } catch (OlisValidationException invalid) {
            LOGGER.warn("OLIS nomenclature upload rejected: {}", invalid.getClass().getSimpleName());
            OlisWebReplies.sendValidatedPrgRedirect(request, response, "/admin/olis/settings?outcome=NOMENCLATURE_ERROR");
        } catch (RuntimeException failure) {
            LOGGER.warn("OLIS nomenclature loader failed: {}", failure.getClass().getSimpleName());
            OlisWebReplies.sendValidatedPrgRedirect(request, response, "/admin/olis/settings?outcome=NOMENCLATURE_ERROR");
        }
        return NONE;
    }

    private byte[] readBoundedPayload(HttpServletRequest request) throws IOException {
        if (uploadedNomenclatureFile != null) {
            File validated = PathValidationUtils.validateUpload(uploadedNomenclatureFile);
            try (InputStream in = Files.newInputStream(validated.toPath())) {
                byte[] data = in.readNBytes(OlisNomenclatureLoaderService.MAX_UPLOAD_BYTES + 1);
                if (data.length == 0) {
                    throw new OlisValidationException("Uploaded nomenclature file is empty");
                }
                if (data.length > OlisNomenclatureLoaderService.MAX_UPLOAD_BYTES) {
                    throw new OlisValidationException("Nomenclature upload exceeds 20 MiB limit");
                }
                return data;
            }
        }
        String text = request.getParameter("nomenclatureContent");
        if (text == null || text.isBlank()) {
            throw new OlisValidationException("Nomenclature file or content is required");
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > OlisNomenclatureLoaderService.MAX_UPLOAD_BYTES) {
            throw new OlisValidationException("Nomenclature upload exceeds 20 MiB limit");
        }
        return bytes;
    }
}
