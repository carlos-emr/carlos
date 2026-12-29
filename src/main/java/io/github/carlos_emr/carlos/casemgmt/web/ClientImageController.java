/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.casemgmt.web;


import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.app.mvc.upload.ContentType;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.casemgmt.model.ClientImage;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.persistence.PersistenceException;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

/**
 * Saves and clears a patient's photo for the Client Image Manager popup ({@code uploadimage.jsp}).
 *
 * <p>The patient is the {@code demographicNo} the popup's forms post, and the login's write access to
 * that patient is checked before anything else touches it. The session's {@code clientId} is never
 * read: it held whichever popup was opened last, so with two patients' popups open Clear Photo in the
 * first cleared the second patient's photo (issue #4546).</p>
 */
@PageController
public class ClientImageController extends PageSupport implements UploadReceiver {
    private static final String PHOTO_ERROR = "photoError";
    private static final String WRONG_IMAGE_TYPE = "Only GIF and JPG image types are allowed for the client photo.";
    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/gif");

    private File clientImage;
    @FormField
    private String clientImageFileName;
    private boolean frameworkUpload;

    private static Logger log = MiscUtils.getLogger();

    private final ClientImageManager clientImageManager;
    private final SecurityInfoManager securityInfoManager;

    public ClientImageController(ClientImageManager clientImageManager, SecurityInfoManager securityInfoManager) {
        this.clientImageManager = clientImageManager;
        this.securityInfoManager = securityInfoManager;
    }

    // Execute on struts action call — routes to saveImage or deleteImage based on method parameter
    @RequestMapping(path = "/ClientImage", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "photoError", view = "/WEB-INF/jsp/casemgmt/uploadimage.jsp")
    @Outcome(name = "input", view = "/WEB-INF/jsp/casemgmt/uploadimage.jsp")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/uploadimage.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        validateWritePrivilege(request);
        if (!isPostRequest(request, response)) return NONE;

        String method = request.getParameter("method");
        if ("deleteImage".equals(method)) {
            return doDeleteImage(request, response);
        }
        return doSaveImage(request, response);
    }

    public String saveImage(HttpServletRequest request, HttpServletResponse response) {
        validateWritePrivilege(request);
        if (!isPostRequest(request, response)) return NONE;
        return doSaveImage(request, response);
    }

    private String doSaveImage(HttpServletRequest request, HttpServletResponse response) {
        Integer demographicNo = postedDemographicNo(request);

        log.info("client image upload requested");

        if (demographicNo == null) {
            return imageError(response, "No client selected.", HttpServletResponse.SC_BAD_REQUEST);
        }
        validatePatientWriteAccess(request, demographicNo);

        if (clientImage == null || clientImageFileName == null || clientImageFileName.isBlank()) {
            return imageError(response, "Please select an image to upload.", HttpServletResponse.SC_BAD_REQUEST);
        }

        // Get file extension from original filename
        String type = null;
        if (clientImageFileName.contains(".")) {
            type = ClientImage.getRenderableImageType(clientImageFileName.substring(clientImageFileName.lastIndexOf('.') + 1));
        }

        log.info("extension = " + type);

        if (!"jpeg".equals(type) && !"gif".equals(type)) {
            return imageError(response, WRONG_IMAGE_TYPE, HttpServletResponse.SC_BAD_REQUEST);
        }

        File validatedImage;
        try {
            if (!PathValidationUtils.isInAllowedTempDirectory(clientImage)) {
                return uploadPathError(response);
            }
            validatedImage = PathValidationUtils.validateUpload(clientImage);
        } catch (SecurityException e) {
            return uploadPathError(response);
        }

        try {
            byte[] imageData = Files.readAllBytes(validatedImage.toPath());

            ClientImage clientImageObj = new ClientImage();
            clientImageObj.setDemographic_no(demographicNo);
            clientImageObj.setImage_data(imageData);
            clientImageObj.setImage_type(type);

            clientImageManager.saveClientImage(clientImageObj);

        } catch (IOException | DataAccessException | PersistenceException e) {
            log.error("Error saving image", e);
            return imageError(response, "Error saving image.", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }

        request.setAttribute("success", true);
        return SUCCESS;
    }

    public String deleteImage(HttpServletRequest request, HttpServletResponse response) {
        validateWritePrivilege(request);
        if (!isPostRequest(request, response)) return NONE;
        return doDeleteImage(request, response);
    }

    private String doDeleteImage(HttpServletRequest request, HttpServletResponse response) {
        Integer demographicNo = postedDemographicNo(request);

        log.info("client image delete requested");

        if (demographicNo == null) {
            log.warn("client image delete requested without a valid patient number");
            return imageError(response, "No client selected.", HttpServletResponse.SC_BAD_REQUEST);
        }
        validatePatientWriteAccess(request, demographicNo);

        try {
            clientImageManager.deleteClientImage(demographicNo);
        } catch (DataAccessException | PersistenceException e) {
            log.error("Error deleting image", e);
            return imageError(response, "Error deleting image.", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }

        // An unexpected audit failure belongs on the standard incident page, rather than
        // reporting that storage failed after the photo has already been deleted.
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        LogAction.addLogSynchronous(loggedInInfo, "ClientImage2Action.deleteImage", "clientId=" + demographicNo);

        request.setAttribute("success", true);
        return SUCCESS;
    }

    /** Renders the photo manager's error message with the appropriate HTTP failure status. */
    private String imageError(HttpServletResponse response, String message, int status) {
        addActionError(message);
        response.setStatus(status);
        return PHOTO_ERROR;
    }

    /** A framework-created upload outside the configured temp roots is a server failure. */
    private String uploadPathError(HttpServletResponse response) {
        if (frameworkUpload) {
            log.error("framework client image upload failed temp-file validation; check upload temp configuration");
            return imageError(response, "Error saving image.", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        log.warn("client image upload rejected by path validation");
        return imageError(response, "Invalid image upload.", HttpServletResponse.SC_BAD_REQUEST);
    }

    /** Refuses photo mutations from safe-method requests, including direct action entry points. */
    private boolean isPostRequest(HttpServletRequest request, HttpServletResponse response) {
        if ("POST".equals(request.getMethod())) return true;
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return false;
    }

    /**
     * Validates that the current session has demographic write access before
     * allowing client photo changes.
     *
     * @throws SecurityException if the user session is invalid or lacks
     *                           {@code _demographic} write privileges
     */
    private void validateWritePrivilege(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("User session is not valid");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    /**
     * Reads the patient the Client Image Manager was opened for, which both of its forms post as
     * {@code demographicNo}. A missing, repeated or non-numeric value names no patient: the action
     * must not guess one, and the session's {@code clientId} is deliberately not a fallback.
     *
     * @return the posted demographic number, or {@code null} when the request does not name exactly
     *         one positive integer patient number
     */
    private Integer postedDemographicNo(HttpServletRequest request) {
        String[] values = request.getParameterValues("demographicNo");
        if (values == null || values.length != 1 || values[0] == null || !values[0].matches("[1-9]\\d{0,9}")) {
            return null;
        }
        try {
            return Integer.valueOf(values[0]);
        } catch (NumberFormatException _) {
            // Ten digits above Integer.MAX_VALUE.
            return null;
        }
    }

    /**
     * Checks the login may change this patient's record: {@code _demographic} write evaluated for the
     * patient (a patient-specific override takes priority over the role's general right) and the
     * patient-record access check that honours patient locks. Runs before the photo is read or written.
     *
     * @param demographicNo the posted patient number
     * @throws SecurityException if either check refuses
     */
    private void validatePatientWriteAccess(HttpServletRequest request, Integer demographicNo) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", String.valueOf(demographicNo))) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("Unauthorized access to patient record");
        }
    }

    /**
     * Receives uploaded files from the Struts 7 multipart upload lifecycle and
     * stores the first uploaded file reference for later validation and processing.
     *
     * @param uploadedFiles List<UploadedFile> the uploaded files supplied by Struts
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            if (!uploadedFiles.stream().allMatch(file -> ContentType.isOneOf(file.getContentType(), IMAGE_TYPES))) {
                addActionError(WRONG_IMAGE_TYPE);
                return;
            }
            UploadedFile uploaded = uploadedFiles.get(0);
            this.clientImage = new File(uploaded.getAbsolutePath());
            this.clientImageFileName = uploaded.getOriginalName();
            this.frameworkUpload = true;
        }
    }

    public void setClientImage(File clientImage) {
        this.clientImage = clientImage; 
        // Parameter binding must not retain the provenance of a framework-created file.
        this.frameworkUpload = false;
    }

    public void setClientImageFileName(String name) { 
        this.clientImageFileName = name; 
    }
}
