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

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.ContentType;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.casemgmt.model.ClientImage;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * Saves and clears a patient's photo for the Client Image Manager popup ({@code uploadimage.jsp}).
 *
 * <p>The patient is the one {@code demographicNo} that the forms of the popup post, never a value of the session: with
 * the popups of two patients open, a photo has to go to the patient whose popup sends it (issue #4546).</p>
 */
@Controller
@RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
public class ClientImageController {
    private static final Logger LOG = MiscUtils.getLogger();
    private static final String PAGE = "casemgmt/uploadimage";
    private static final String NO_PATIENT = "No client selected.";
    private static final String WRONG_IMAGE_TYPE = "Only GIF and JPG image types are allowed for the client photo.";
    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/gif");

    private final ClientImageManager clientImageManager;
    private final SecurityInfoManager securityInfoManager;

    public ClientImageController(ClientImageManager clientImageManager, SecurityInfoManager securityInfoManager) {
        this.clientImageManager = clientImageManager;
        this.securityInfoManager = securityInfoManager;
    }

    @PostMapping("/ClientImageSave")
    public String save(@RequestParam(required = false) List<String> demographicNo,
            @RequestParam(required = false) MultipartFile clientImage, LoggedInInfo user, PageMessages messages,
            HttpServletResponse response, Model model) {
        model.addAttribute("photoDemographicNo", ClientPhotoTarget.validPatientNo(demographicNo));
        String patient = patient(demographicNo, user);
        if (patient == null) {
            return refuse(NO_PATIENT, HttpServletResponse.SC_BAD_REQUEST, messages, response);
        }
        if (clientImage == null) {
            return refuse("Please select an image to upload.", HttpServletResponse.SC_BAD_REQUEST, messages, response);
        }
        String type = imageType(clientImage);
        if (type == null) {
            return refuse(WRONG_IMAGE_TYPE, HttpServletResponse.SC_BAD_REQUEST, messages, response);
        }
        try {
            clientImageManager.saveClientImage(patient, clientImage.getBytes(), type);
        } catch (IOException | DataAccessException | PersistenceException failure) {
            LOG.error("Error saving image: {}", LogSafe.exceptionTrace(failure));
            return refuse("Error saving image.", HttpServletResponse.SC_INTERNAL_SERVER_ERROR, messages, response);
        }
        model.addAttribute("success", true);
        return PAGE;
    }

    @PostMapping("/ClientImageDelete")
    public String delete(@RequestParam(required = false) List<String> demographicNo, LoggedInInfo user,
            PageMessages messages, HttpServletResponse response, Model model) {
        model.addAttribute("photoDemographicNo", ClientPhotoTarget.validPatientNo(demographicNo));
        String patient = patient(demographicNo, user);
        if (patient == null) {
            return refuse(NO_PATIENT, HttpServletResponse.SC_BAD_REQUEST, messages, response);
        }
        try {
            clientImageManager.deleteClientImage(Integer.valueOf(patient));
        } catch (DataAccessException | PersistenceException failure) {
            LOG.error("Error deleting image: {}", LogSafe.exceptionTrace(failure));
            return refuse("Error deleting image.", HttpServletResponse.SC_INTERNAL_SERVER_ERROR, messages, response);
        }
        // A failure of the audit is not caught: the photo is gone, so the page must not say that it could not be deleted.
        // The name of the operation is the one that older entries of the audit log have.
        LogAction.addLogSynchronous(user, "ClientImage2Action.deleteImage", "clientId=" + patient);
        model.addAttribute("success", true);
        return PAGE;
    }

    /** A file that is empty, too large or did not arrive whole. The page stays with its patient. */
    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages, HttpServletRequest request,
            HttpServletResponse response) {
        request.setAttribute("photoDemographicNo",
                ClientPhotoTarget.validPatientNo(request.getParameterValues("demographicNo")));
        messages.addErrors(refused);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return PAGE;
    }

    private static String refuse(String message, int status, PageMessages messages, HttpServletResponse response) {
        messages.addErrorText(message);
        response.setStatus(status);
        return PAGE;
    }

    /** The one patient that the form names, whose record the user may change, or null if it names none or several. */
    private String patient(List<String> sent, LoggedInInfo user) {
        String patient = ClientPhotoTarget.validPatientNo(sent);
        if (patient != null) {
            PatientRecordAccess.require(securityInfoManager, user, patient, "_demographic", SecurityInfoManager.WRITE);
        }
        return patient;
    }

    /** The kind of picture, by the content type and the name that the browser sent, or null for another file. */
    private static String imageType(MultipartFile file) {
        String name = file.getOriginalFilename();
        int dot = name == null ? -1 : name.lastIndexOf('.');
        return dot < 0 || !ContentType.isOneOf(file.getContentType(), IMAGE_TYPES) ? null
                : ClientImage.getRenderableImageType(name.substring(dot + 1));
    }
}
