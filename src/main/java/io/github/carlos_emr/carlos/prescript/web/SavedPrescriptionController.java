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
package io.github.carlos_emr.carlos.prescript.web;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.service.PrescriptionReprintService;
import io.github.carlos_emr.carlos.prescript.service.PrintedPrescriptionLoader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * What can still change on a prescription after it was saved: it is printed again, signed, or gets notes for the
 * pharmacy. Drugs, doses and directions stay.
 *
 * <p>Signature and notes stand above the name of the prescriber, so only the prescriber can change them. The right to
 * the patient alone is not enough.</p>
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public class SavedPrescriptionController {

    private final SecurityInfoManager securityInfoManager;
    private final PrescriptionDao prescriptions;
    private final PrintedPrescriptionLoader printedPrescriptions;
    private final PrescriptionReprintService reprints;
    private final PrescriptionManager prescriptionManager;
    private final DigitalSignatureManager signatures;
    private final RxSourceVersionValidator versions;

    public SavedPrescriptionController(SecurityInfoManager securityInfoManager, PrescriptionDao prescriptions,
            PrintedPrescriptionLoader printedPrescriptions, PrescriptionReprintService reprints,
            PrescriptionManager prescriptionManager, DigitalSignatureManager signatures,
            RxSourceVersionValidator versions) {
        this.securityInfoManager = securityInfoManager;
        this.prescriptions = prescriptions;
        this.printedPrescriptions = printedPrescriptions;
        this.reprints = reprints;
        this.prescriptionManager = prescriptionManager;
        this.signatures = signatures;
        this.versions = versions;
    }

    /**
     * Records that a prescription is printed again, and keeps it for the window that the page opens next. CARLOS Rx
     * only shows a prescription with a voided or replaced drug: that is no print, and the list of prints stays.
     */
    @PostMapping({"/rx/reprintPrescription", "/carlosrx/reprintPrescription"})
    public void reprint(@RequestParam int scriptNo, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) {
        int patient = requireOpenPatient(request);
        RxPreviewSnapshot prescription = printedPrescriptions.load(patient, scriptNo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        RxPrescriptionData.Prescription[] drugs = prescription.bean().getStash();
        boolean onlyShown = CarlosRxFilter.isWorkspace(request)
                && Arrays.stream(drugs).anyMatch(RxPrescriptionData.Prescription::isVoidedOrSuperseded);
        if (!onlyShown) {
            reprints.recordReprint(scriptNo, user.getLoggedInProviderNo());
            // The page takes the number of prints from the first line, and this print counts too.
            drugs[0].setNumPrints(drugs[0].getNumPrints() + 1);
        }
        RxReprintWorkspace.store(request.getSession(), prescription.bean(), prescription.comment());
        // Names and directions of the drugs are clinical content and stay out of the audit log.
        String drugIds = Arrays.stream(drugs).map(drug -> Integer.toString(drug.getDrugId()))
                .collect(Collectors.joining(",", "drugIds=", ""));
        LogAction.addLog(user.getLoggedInProviderNo(), onlyShown ? LogConst.READ : LogConst.REPRINT,
                LogConst.CON_PRESCRIPTION, Integer.toString(scriptNo), request.getRemoteAddr(),
                Integer.toString(patient), drugIds);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    /**
     * Signs a prescription with a signature that the pad has stored. Without a number the prescription is unsigned
     * again.
     *
     * <p>The page enables the fax only after an answer with the header {@code X-Carlos-Signature-Write}. A redirect to
     * the sign-in ends with a page and status 200 as well.</p>
     */
    @PostMapping({"/rx/saveDigitalSignature", "/carlosrx/saveDigitalSignature"})
    public void sign(@RequestParam int scriptId, @RequestParam(required = false) Integer digitalSignatureId,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) {
        int patient = requireOpenPatient(request);
        if (digitalSignatureId == null && request.getParameter("digitalSignatureId") != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Prescription prescription = requireStored(prescriptionManager.getPrescription(user, scriptId));
        if (prescription.getDemographicId() != patient) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        requirePrescriber(prescription, user);
        if (digitalSignatureId != null) {
            requireSignatureFor(prescription, digitalSignatureId);
        }
        if (!prescriptionManager.setPrescriptionSignature(user, scriptId, digitalSignatureId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.REPRINT, LogConst.CON_PRESCRIPTION,
                Integer.toString(scriptId), request.getRemoteAddr(), Integer.toString(patient));
        response.setHeader("X-Carlos-Signature-Write", "written");
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    /**
     * Stores the notes. The page sends the digest of the notes that the prescriber has read: if others are stored
     * meanwhile, the answer is 409 and nothing changes.
     */
    @PostMapping({"/rx/ViewAddRxComment", "/carlosrx/ViewAddRxComment"})
    public void saveNotes(@RequestParam int scriptNo, @RequestParam String comment,
            @RequestParam String originalCommentHash, LoggedInInfo user, HttpServletResponse response) {
        Prescription prescription = requireStored(prescriptions.find(scriptNo));
        int patient = prescription.getDemographicId();
        requirePrescriber(prescription, user);
        if (!securityInfoManager.hasPrivilege(user, "_rx", SecurityInfoManager.WRITE, String.valueOf(patient))) {
            throw refusal();
        }
        try {
            versions.updateComment(user.getLoggedInProviderNo(), patient, scriptNo, originalCommentHash, comment);
        } catch (RxSourceVersionValidator.Conflict _) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        } catch (IllegalArgumentException _) {
            // What the page has sent is no digest.
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        response.setHeader("X-Carlos-Rx-Comment-Hash", RxSourceVersionValidator.commentDigest(comment));
        response.setHeader("X-Carlos-Rx-Comment", "written");
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    /** The patient of the window that asks, after the right to this patient was checked. */
    private int requireOpenPatient(HttpServletRequest request) {
        RxSessionBean open = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (open == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return open.getDemographicNo();
    }

    private static Prescription requireStored(Prescription prescription) {
        if (prescription == null || prescription.getDemographicId() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return prescription;
    }

    private static void requirePrescriber(Prescription prescription, LoggedInInfo user) {
        if (!Objects.equals(user.getLoggedInProviderNo(), prescription.getProviderNo())) {
            throw refusal();
        }
    }

    /** The number comes from the request, so it could be the signature for another patient or by another provider. */
    private void requireSignatureFor(Prescription prescription, int signatureId) {
        DigitalSignature signature = signatures.getDigitalSignatureMetadata(signatureId);
        if (signature == null || signature.getModuleType() != ModuleType.PRESCRIPTION
                || !Objects.equals(signature.getDemographicId(), prescription.getDemographicId())
                || !Objects.equals(signature.getProviderNo(), prescription.getProviderNo())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static SecurityException refusal() {
        return new SecurityException("missing required sec object (_rx)");
    }
}
