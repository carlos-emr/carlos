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

import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * {@code POST admin/olis/nomenclature/upload}: accepts an operator-uploaded Ontario Health OLIS
 * Test Request ({@code TR*}) or Test Result ({@code LOINC}) TSV/CSV file (&le; 10 MiB), imports
 * it idempotently via {@link OlisNomenclatureLoaderService}, and redirects via PRG ({@code 303}).
 *
 * @since 2026-12-20
 */
public class UploadOlisNomenclature2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final transient OlisNomenclatureLoaderService nomenclatureService;

    /**
     * Constructs the OLIS nomenclature upload action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param nomenclatureService OlisNomenclatureLoaderService runtime TSV/CSV loader
     */
    public UploadOlisNomenclature2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisNomenclatureLoaderService nomenclatureService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.nomenclatureService = Objects.requireNonNull(nomenclatureService, "nomenclatureService");
    }

    /**
     * Validates {@code _admin.olis w}, POST method, Ontario region, enforces the 10 MiB ceiling,
     * imports the uploaded nomenclature table, and redirects via PRG.
     *
     * @return String {@link #NONE}
     * @throws IOException if reading the upload or writing an HTTP error fails
     */
    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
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

        String tableType = request.getParameter("tableType");
        String version = request.getParameter("nomenclatureVersion");
        try {
            byte[] payload = readBoundedPayload(request);
            if ("RESULT".equalsIgnoreCase(tableType)) {
                nomenclatureService.importResultNomenclature(loggedInInfo, payload, version);
            } else if ("REQUEST".equalsIgnoreCase(tableType)) {
                nomenclatureService.importRequestNomenclature(loggedInInfo, payload, version);
            } else {
                throw new OlisValidationException("tableType must be REQUEST or RESULT");
            }
            OlisWebReplies.sendValidatedPrgRedirect(
                    request, response, "/admin/olis/settings?outcome=NOMENCLATURE_UPLOADED");
        } catch (OlisValidationException invalid) {
            LOGGER.warn("OLIS nomenclature upload rejected: {}", invalid.getMessage());
            OlisWebReplies.sendValidatedPrgRedirect(request, response, "/admin/olis/settings?outcome=INVALID");
        }
        return NONE;
    }

    private static byte[] readBoundedPayload(HttpServletRequest request) throws IOException {
        String contentType = request.getContentType();
        if (contentType != null && contentType.toLowerCase(java.util.Locale.ROOT).startsWith("multipart/")) {
            try {
                Part part = request.getPart("nomenclatureFile");
                if (part != null) {
                    try (InputStream in = part.getInputStream()) {
                        byte[] data = in.readNBytes(OlisNomenclatureLoaderService.MAX_UPLOAD_BYTES + 1);
                        if (data.length > OlisNomenclatureLoaderService.MAX_UPLOAD_BYTES) {
                            throw new OlisValidationException("Nomenclature upload exceeds 10 MiB limit");
                        }
                        return data;
                    }
                }
            } catch (ServletException ignored) {
                // Fall back to form field parameter below
            }
        }
        String text = request.getParameter("nomenclatureContent");
        if (text == null || text.isBlank()) {
            throw new OlisValidationException("Nomenclature file or content is required");
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > OlisNomenclatureLoaderService.MAX_UPLOAD_BYTES) {
            throw new OlisValidationException("Nomenclature upload exceeds 10 MiB limit");
        }
        return bytes;
    }
}
