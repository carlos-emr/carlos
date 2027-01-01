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
 * Modifications by CARLOS Contributors, 2026. Derived from ContentRenderingServlet.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.IOException;

import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The QR code of a prescription: an HL7 message with the patient's identity and medications, as a picture.
 *
 * <p>A prescription of a patient whom the user may not see is answered like one that does not exist, with 404.</p>
 */
@Controller
public class RxPrescriptionQrController {

    private static final String QR_CODE = "prescriptionQrCode";

    private final SecurityInfoManager rights;
    private final PrescriptionDao prescriptions;

    public RxPrescriptionQrController(SecurityInfoManager rights, PrescriptionDao prescriptions) {
        this.rights = rights;
        this.prescriptions = prescriptions;
    }

    /** @param download any value: the browser saves the picture */
    @GetMapping("/contentRenderingServlet/**")
    @RequiresPrivilege("_rx")
    public void show(@RequestParam(required = false) String source, @RequestParam(required = false) String prescriptionId,
                     @RequestParam(required = false) String download, LoggedInInfo user, HttpServletRequest request,
                     HttpServletResponse response) throws IOException {
        // Stands for the notes that the preview shows. Another window can have changed them since; such a picture would not
        // belong to the preview, so there is none.
        String reviewed = request.getHeader("X-Carlos-Rx-Comment-Hash");
        Prescription prescription = QR_CODE.equals(source) ? find(user, prescriptionId) : null;
        if (prescription == null
                || reviewed != null && !RxSourceVersionValidator.commentDigest(prescription.getComments()).equals(reviewed)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        int number = Integer.parseInt(prescriptionId);
        byte[] picture = reviewed == null ? PrescriptionQrCodeUIBean.getPrescriptionHl7QrCodeImage(number)
                : PrescriptionQrCodeUIBean.getReviewedQrCodeImage(prescription);
        if (picture == null) {
            // The log has the reason already, without the clinical values of the message.
            throw new IllegalStateException("Prescription QR code generation failed");
        }
        LogAction.addLog(user.getLoggedInProviderNo(), "ContentRenderingServlet", "getPrescriptionQrCodeContent",
                "prescriptionId=" + number);
        response.setHeader("Cache-Control", "no-store");
        response.setContentType(download == null ? "image/png" : "application/octet-stream");
        response.setContentLength(picture.length);
        response.getOutputStream().write(picture);
    }

    /** @return the prescription; {@code null} if there is none that this user may see */
    private Prescription find(LoggedInInfo user, String prescriptionId) {
        int number = NumberUtils.toInt(prescriptionId, -1);
        Prescription prescription = number == -1 ? null : prescriptions.find(number);
        return prescription != null && maySee(user, prescription.getDemographicId()) ? prescription : null;
    }

    /** The question that the preview and the printed prescription ask too. */
    private boolean maySee(LoggedInInfo user, Integer patientNo) {
        if (patientNo == null || patientNo <= 0) {
            return false;
        }
        try {
            return rights.hasPrivilege(user, "_rx", SecurityInfoManager.READ, String.valueOf(patientNo))
                    && rights.isAllowedAccessToPatientRecord(user, patientNo);
        } catch (PatientDirectiveException refused) {
            return false;
        }
    }
}
