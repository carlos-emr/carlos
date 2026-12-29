/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Admin action for uploading a new flowsheet XML definition.
 *
 * <p>Requires any of {@code _admin w}, {@code _admin.misc w}, or {@code _admin.flowsheet w}
 * privilege and POST method. Uploaded XML is supplied by the Struts upload interceptor,
 * validated as a temporary upload, persisted, then redirected to the flowsheet list
 * (PRG pattern).</p>
 *
 * @since 2026-04-05
 */
@PageController
public class ManageFlowsheetsUploadController extends PageSupport implements UploadReceiver {

    private static final String MANAGE_FLOWSHEETS_ACTION = "ManageFlowsheets";
    private static final String FLASH_ERROR_ATTRIBUTE = "flashError";
    private static final String FLOWSHEET_UPLOAD_FAILED_MESSAGE =
            "Flowsheet upload failed. Please contact support.";
    private static final String INVALID_FLOWSHEET_MESSAGE =
            "Flowsheet upload failed: invalid flowsheet definition.";

    private File uploadedFile;
    private String uploadValidationError;

    @PostMapping("/admin/ManageFlowsheetsUpload")
    @RequiresPrivilege(value = {"_admin", "_admin.misc", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    @Outcome(name = "input", view = "/WEB-INF/jsp/common/uploadRejected.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (uploadValidationError != null) {
            request.getSession().setAttribute(FLASH_ERROR_ATTRIBUTE, uploadValidationError);
            response.sendRedirect(MANAGE_FLOWSHEETS_ACTION);
            return NONE;
        }

        if (uploadedFile != null) {
            try {
                String contents = Files.readString(uploadedFile.toPath(), StandardCharsets.UTF_8);
                saveUpload(contents, request.getSession());
            } catch (Exception e) {
                MiscUtils.getLogger().error("Failed to upload flowsheet definition", e);
                request.getSession().setAttribute(FLASH_ERROR_ATTRIBUTE, FLOWSHEET_UPLOAD_FAILED_MESSAGE);
            }
        }

        response.sendRedirect(MANAGE_FLOWSHEETS_ACTION);
        return NONE;
    }

    private static void saveUpload(String contents, HttpSession session) {
        String message = switch (MeasurementTemplateFlowSheetConfig.getInstance().saveUpload(contents)) {
            case INVALID -> INVALID_FLOWSHEET_MESSAGE;
            case STORAGE_MISMATCH -> "The stored flowsheet could not be verified. Check the saved definition before using it.";
            case REFRESH_PENDING -> "The flowsheet was saved. The system will retry loading it automatically. Do not upload it again.";
            case SAVED -> null;
        };
        if (message != null) {
            session.setAttribute(FLASH_ERROR_ATTRIBUTE, message);
        }
    }

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            UploadedFile uploaded = uploadedFiles.get(0);
            this.uploadedFile = PathValidationUtils.validateUploadContent(uploaded.getContent());
            try {
                PathValidationUtils.validateStrictFileName(uploaded.getOriginalName());
            } catch (FileValidationException e) {
                this.uploadValidationError = PathValidationUtils.INVALID_FILENAME_MESSAGE;
            }
        }
    }
}
