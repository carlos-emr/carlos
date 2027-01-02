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
 *
 * Modifications by CARLOS Contributors, 2026. Derived from FrmCustomedPDFServlet.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.IOException;
import java.util.Optional;

import org.apache.logging.log4j.Logger;
import org.openpdf.text.Image;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpSession;

/**
 * Finds the prescriber's signature for a print or a fax.
 *
 * <p>Whose signature it is follows from the prescription alone. Neither the patient's number nor the picture that the request
 * names leads to the signature of another patient or prescriber.</p>
 */
@Component
public class RxSignatureResolver {

    private static final Logger log = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final DigitalSignatureManager signatures;

    public RxSignatureResolver(SecurityInfoManager rights, DigitalSignatureManager signatures) {
        this.rights = rights;
        this.signatures = signatures;
    }

    /**
     * @return the picture that the prescriber drew in this session, or else the one that is stored with the prescription;
     *         nothing if there is none, if it is no readable picture, or if the user may not use it
     */
    Optional<byte[]> find(Prescription prescription, RxPrescriptionPdfForm form, LoggedInInfo user, HttpSession session) {
        if (prescription == null || user == null || !mayUse(prescription.getDemographicId(), form, user)) {
            return Optional.empty();
        }
        return drawn(prescription, form.imgFile(), user, session).or(() -> stored(prescription));
    }

    /** A fax writes, so it needs the right to write prescriptions of the patient. */
    private boolean mayUse(Integer patientNo, RxPrescriptionPdfForm form, LoggedInInfo user) {
        String right = form.fax() ? SecurityInfoManager.WRITE : SecurityInfoManager.READ;
        boolean permitted;
        try {
            permitted = patientNo != null && rights.hasPrivilege(user, "_rx", right, String.valueOf(patientNo));
        } catch (RuntimeException failure) {
            // A right that cannot be established is not there. Without the signature a print is an unsigned copy.
            log.warn("Privilege check failed while resolving a prescription signature; withholding it ({})",
                    failure.getClass().getSimpleName());
            permitted = false;
        }
        if (!permitted) {
            log.debug("Denied prescription signature render: caller lacks _rx {} for its patient", right);
            return false;
        }
        // The request never decides about the patient, but it must not contradict. A fax has to name the patient.
        int named = form.patient();
        if (named != patientNo && (form.fax() || named > 0)) {
            log.debug("Denied prescription signature render: demographic_no missing or does not match its patient");
            return false;
        }
        return true;
    }

    /**
     * Only for the prescriber: the name below the signature is that of the prescriber, and a picture by somebody else must never
     * stand above it.
     */
    private Optional<byte[]> drawn(Prescription prescription, String key, LoggedInInfo user, HttpSession session) {
        String signer = user.getLoggedInProviderNo();
        if (key == null || key.isBlank() || signer == null || signer.isBlank() || !signer.equals(prescription.getProviderNo())) {
            return Optional.empty();
        }
        var capture = DigitalSignatureUtils.find(session, signer, key);
        if (capture == null || capture.module() != ModuleType.PRESCRIPTION
                || capture.patient() != prescription.getDemographicId() || !capture.writable(user, rights)) {
            return Optional.empty();
        }
        try {
            return readable(capture.take());
        } catch (IOException _) {
            log.warn("Unable to read prescription capture");
            return Optional.empty();
        } finally {
            capture.discard();
        }
    }

    private Optional<byte[]> stored(Prescription prescription) {
        Integer id = prescription.getDigitalSignatureId();
        if (id == null) {
            return Optional.empty();
        }
        String prescriber = prescription.getProviderNo();
        DigitalSignature metadata = signatures.getDigitalSignatureMetadata(id);
        if (metadata == null || metadata.getModuleType() != ModuleType.PRESCRIPTION
                || !prescription.getDemographicId().equals(metadata.getDemographicId())
                || prescriber == null || prescriber.isBlank() || !prescriber.equals(metadata.getProviderNo())) {
            log.debug("Stored signature does not belong to the prescription; not rendering it");
            return Optional.empty();
        }
        DigitalSignature signature = signatures.getDigitalSignature(id);
        if (signature == null || signature.getSignatureImage() == null || signature.getSignatureImage().length == 0) {
            return Optional.empty();
        }
        Optional<byte[]> picture = readable(signature.getSignatureImage());
        if (picture.isEmpty()) {
            log.warn("Stored prescription signature is not a readable image; treating the script as unsigned");
        }
        return picture;
    }

    /** What cannot be drawn is no signature. Otherwise a fax would count as signed and have an empty signature line. */
    private static Optional<byte[]> readable(byte[] picture) {
        if (picture == null) {
            return Optional.empty();
        }
        try {
            Image.getInstance(picture);
            return Optional.of(picture);
        } catch (Exception _) {
            return Optional.empty();
        }
    }
}
