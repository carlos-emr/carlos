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
 *
 * Modifications by CARLOS Contributors, 2026. Derived from ImageRenderingServlet.
 */
package io.github.carlos_emr.carlos.ui;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;

import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.dao.ClientImageDAO;
import io.github.carlos_emr.carlos.casemgmt.model.ClientImage;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ClinicLogoUtility;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Pictures that are no files of the application: the photo of a patient, a signature, the logo of the clinic.
 *
 * <p>The address with its parameters stands in saved eForms, so it stays as it is. A picture of another kind gets an address of
 * its own.</p>
 */
@Controller
public class ImageController {

    private static final String NO_PHOTO = "/images/defaultG_img.jpg";
    private static final String NOTHING_DRAWN = "/images/1x1.gif";

    private final SecurityInfoManager rights;
    private final ClientImageDAO photos;
    private final DigitalSignatureManager signatures;

    public ImageController(SecurityInfoManager rights, ClientImageDAO photos, DigitalSignatureManager signatures) {
        this.rights = rights;
        this.photos = photos;
        this.signatures = signatures;
    }

    private record Picture(byte[] data, String type) {

        /** @param data a picture whose format is told by its first bytes */
        static Picture of(byte[] data) {
            return new Picture(data, format(data));
        }
    }

    /** @param source which kind of picture, and with that which of the other parameters counts */
    @GetMapping("/imageRenderingServlet")
    @RequiresSignIn("asks _eChart for a photo, the right of its module for a signature; the logo of the clinic is for everybody")
    public void show(@RequestParam String source, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        Picture picture = switch (source) {
            case "local_client" -> photo(user, request);
            case "signature_stored" -> storedSignature(user, request.getParameter("digitalSignatureId"));
            case "signature_preview" -> drawnSignature(user, request, response);
            case "clinic_logo" -> clinicLogo();
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
        response.setContentType("image/" + picture.type());
        response.setContentLength(picture.data().length);
        response.getOutputStream().write(picture.data());
    }

    /** The photo of a patient, or the picture that stands for a missing one. */
    private Picture photo(LoggedInInfo user, HttpServletRequest request) throws IOException {
        int patientNo = patient(request.getParameterValues("clientId"));
        PatientRecordAccess.require(rights, user, String.valueOf(patientNo), "_eChart", SecurityInfoManager.READ);
        ClientImage photo = photos.getClientImage(patientNo);
        byte[] data = photo == null ? null : photo.getImage_data();
        String type = photo == null ? null : ClientImage.getRenderableImageType(photo.getImage_type());
        return data == null || data.length == 0 || type == null ? new Picture(file(request, NO_PHOTO), "jpeg")
                : new Picture(data, type);
    }

    /** @param clientIds several are the same patient, or it is unclear whose photo is meant */
    private static int patient(String[] clientIds) {
        int[] patients = clientIds == null ? new int[0]
                : Arrays.stream(clientIds).mapToInt(ImageController::number).distinct().toArray();
        if (patients.length != 1 || patients[0] <= 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return patients[0];
    }

    private static int number(String id) {
        return id.matches("[0-9]{1,10}") ? NumberUtils.toInt(id) : 0;
    }

    /** A signature that is stored with a referral, a prescription or an eForm. */
    private Picture storedSignature(LoggedInInfo user, String id) {
        int number = NumberUtils.toInt(id, -1);
        DigitalSignature about = number == -1 ? null : signatures.getDigitalSignatureMetadata(number);
        if (about == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!maySee(user, about)) {
            MiscUtils.getLogger().warn("Denied stored signature render: provider={} moduleType={} demographicNo={}",
                    LogSafe.sanitize(user.getLoggedInProviderNo()), LogSafe.sanitizeObject(about.getModuleType()),
                    LogSafe.sanitizeObject(about.getDemographicId()));
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        DigitalSignature signature = signatures.getDigitalSignature(number);
        if (signature == null || signature.getSignatureImage() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return Picture.of(signature.getSignatureImage());
    }

    private boolean maySee(LoggedInInfo user, DigitalSignature signature) {
        String right = right(signature.getModuleType());
        Integer patientNo = signature.getDemographicId();
        return right != null && patientNo != null && patientNo > 0
                && rights.hasPrivilege(user, right, SecurityInfoManager.READ, String.valueOf(patientNo))
                && rights.isAllowedAccessToPatientRecord(user, patientNo);
    }

    private static String right(ModuleType module) {
        return switch (module) {
            case CONSULTATION -> "_con";
            case PRESCRIPTION -> "_rx";
            case E_FORM -> "_eform";
            case null, default -> null;
        };
    }

    /** What this user has drawn on a signature pad of an open page, before it is saved. */
    private Picture drawnSignature(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        var drawing = DigitalSignatureUtils.find(request.getSession(), user.getLoggedInProviderNo(),
                request.getParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY));
        if (drawing == null || !drawing.writable(user, rights)) {
            MiscUtils.getLogger().warn("Signature preview unavailable");
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        response.setHeader("Cache-Control", "private, no-store");
        byte[] drawn = drawing.read();
        return Picture.of(drawn == null ? file(request, NOTHING_DRAWN) : drawn);
    }

    private static Picture clinicLogo() {
        File logo = ClinicLogoUtility.resolveAppointmentCardLogo();
        if (logo == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        try {
            return Picture.of(Files.readAllBytes(logo.toPath()));
        } catch (IOException _) {
            MiscUtils.getLogger().warn("Unable to read the configured appointment card logo");
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static byte[] file(HttpServletRequest request, String path) throws IOException {
        try (InputStream file = request.getServletContext().getResourceAsStream(path)) {
            if (file == null) {
                throw new FileNotFoundException(path);
            }
            return file.readAllBytes();
        }
    }

    /** Old signatures have no format of their own and were always sent as JPEG, so that is the answer in case of doubt. */
    static String format(byte[] picture) {
        if (startsWith(picture, 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a)) {
            return "png";
        }
        if (startsWith(picture, 'G', 'I', 'F', '8', '7', 'a') || startsWith(picture, 'G', 'I', 'F', '8', '9', 'a')) {
            return "gif";
        }
        return "jpeg";
    }

    private static boolean startsWith(byte[] picture, int... beginning) {
        if (picture.length < beginning.length) {
            return false;
        }
        for (int i = 0; i < beginning.length; i++) {
            if ((picture[i] & 0xff) != beginning[i]) {
                return false;
            }
        }
        return true;
    }
}
