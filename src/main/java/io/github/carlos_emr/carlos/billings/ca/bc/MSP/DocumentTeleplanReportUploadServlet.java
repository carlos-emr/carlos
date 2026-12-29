/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada

 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Properties;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.DocumentBean;
import io.github.carlos_emr.CarlosProperties;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class DocumentTeleplanReportUploadServlet extends HttpServlet {

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public void service(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        // The upload form posts, and only a billing administrator may place files in the document
        // directory, so both checks run before any part is read.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        if (!hasUploadPrivilege(loggedInInfo)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        Properties properties = CarlosProperties.getInstance();
        String forwardTo = properties.getProperty("TA_FORWARD");
        String directory = properties.getProperty("DOCUMENT_DIR");
        if (forwardTo == null || forwardTo.isBlank() || directory == null || directory.isBlank()) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Teleplan upload is not configured.");
            return;
        }
        RequestDispatcher dispatch = getServletContext().getRequestDispatcher(forwardTo);
        if (dispatch == null) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Teleplan upload is unavailable.");
            return;
        }

        List<Part> files;
        try {
            files = request.getParts().stream()
                    .filter(part -> part.getSubmittedFileName() != null && !part.getSubmittedFileName().isBlank())
                    .toList();
        } catch (ServletException failure) {
            if (failure.getRootCause() instanceof UploadRefusedException) {
                RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                        "upload.refused.form", "The form was not accepted");
                return;
            }
            throw failure;
        }
        if (files.size() != 1 || files.getFirst().getSize() == 0) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.teleplanSelection", "Choose one nonempty Teleplan file.");
            return;
        }
        Part part = files.getFirst();
        Path saved;
        try {
            saved = PathValidationUtils.validatePath(part.getSubmittedFileName(), new File(directory)).toPath();
            storeUpload(part, saved);
        } catch (SecurityException invalid) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.teleplanFileName", "Invalid Teleplan filename.");
            return;
        } catch (FileAlreadyExistsException duplicate) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_CONFLICT,
                    "error.refusal.teleplanDuplicate", "A file with this name already exists. No file was imported.");
            return;
        }

        DocumentBean documentBean = new DocumentBean();
        documentBean.setFilename(saved.getFileName().toString());
        request.setAttribute("documentBean", documentBean);
        dispatch.forward(request, response);
    }

    /** Only remove a partial file that this request created. Never forward an older upload. */
    private static void storeUpload(Part part, Path saved) throws IOException {
        var output = Files.newOutputStream(saved, StandardOpenOption.CREATE_NEW);
        try (output; InputStream input = part.getInputStream()) {
            input.transferTo(output);
        } catch (IOException | RuntimeException failure) {
            Files.deleteIfExists(saved);
            throw failure;
        }
    }

    /** Match ProcessRemittance before reading or storing any part. */
    private boolean hasUploadPrivilege(LoggedInInfo loggedInInfo) {
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        return securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null);
    }
}
