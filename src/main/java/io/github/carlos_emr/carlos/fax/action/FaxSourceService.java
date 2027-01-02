/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Split off from FaxController.java.
 */
package io.github.carlos_emr.carlos.fax.action;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentPatientLink;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The eForm or document that a fax is made from. It can get another patient, and the user can lose a right, between
 * the preparation of a fax, a look at its preview and the moment it is sent; so each of them asks here again.
 *
 * @since 2026-12-31
 */
@Service
public class FaxSourceService {

    private static final String NOT_PERMITTED = "You are not permitted to send this document.";

    private final SecurityInfoManager rights;
    private final EFormDataDao eforms;
    private final CtlDocumentDao documentLinks;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final DocumentDao documentDao;
    private final QueueDocumentLinkDao queueDocumentLinkDao;
    private final ProgramManager2 programManager2;
    private final NioFileManager files;

    public FaxSourceService(SecurityInfoManager rights, EFormDataDao eforms, CtlDocumentDao documentLinks,
            PatientLabRoutingDao patientLabRoutingDao, DocumentDao documentDao,
            QueueDocumentLinkDao queueDocumentLinkDao, ProgramManager2 programManager2,
            NioFileManager files) {
        this.rights = rights;
        this.eforms = eforms;
        this.documentLinks = documentLinks;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.documentDao = documentDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.programManager2 = programManager2;
        this.files = files;
    }

    /** Whether the user may look at a staged file now. */
    boolean mayRead(LoggedInInfo user, FaxPreviewClaim claim) {
        if (claim.type() == TransactionType.DOCUMENT) {
            return whyNotToSend(user, claim).isEmpty();
        }
        return whyNotToSendEForm(user, claim).isEmpty();
    }

    /** @throws FaxRefusedException if the staged file may not be sent any more */
    void requireSendable(LoggedInInfo user, FaxPreviewClaim claim) {
        Optional<String> reason = claim.type() == TransactionType.DOCUMENT
                ? whyNotToSend(user, claim)
                : whyNotToSendEForm(user, claim);
        if (reason.isPresent()) {
            throw new FaxRefusedException(reason.get());
        }
    }

    private Optional<String> whyNotToSendEForm(LoggedInInfo user, FaxPreviewClaim claim) {
        if (!isStillOfPatient(claim)) {
            return Optional.of("The eForm no longer belongs to this patient");
        }
        return canReadEForm(user, claim.demographicNo()) ? Optional.empty() : Optional.of(NOT_PERMITTED);
    }

    private boolean canReadEForm(LoggedInInfo user, Integer demographicNo) {
        return rights.hasPrivilege(user, "_eform", SecurityInfoManager.READ, String.valueOf(demographicNo))
                && rights.isAllowedAccessToPatientRecord(user, demographicNo);
    }

    boolean isStillOfPatient(FaxPreviewClaim eformClaim) {
        int number = eformClaim.number();
        EFormData eform = eforms.find(number);
        return eform != null && eformClaim.demographicNo().equals(eform.getDemographicId());
    }

    private Optional<String> whyNotToSend(LoggedInInfo user, FaxPreviewClaim claim) {
        if (!rights.hasPrivilege(user, "_edoc", SecurityInfoManager.READ, null)) {
            return Optional.of(NOT_PERMITTED);
        }
        try {
            DocumentPatientLink.requireAccess(user, claim.number(), rights, documentLinks,
                    patientLabRoutingDao, documentDao, queueDocumentLinkDao, programManager2);
        } catch (SecurityException _) {
            return Optional.of(NOT_PERMITTED);
        }
        EDoc document = EDocUtil.getDoc(String.valueOf(claim.number()));
        if (!isStored(document)) {
            return Optional.of("This document is no longer available to send.");
        }
        int patient = DocumentPatientLink.demographicNoOf(document);
        if (claim.demographicNo() != patient) {
            return Optional.of("This document no longer belongs to this patient.");
        }
        return mayReadPatient(user, patient) ? Optional.empty() : Optional.of(NOT_PERMITTED);
    }

    /** For an unknown number {@link EDocUtil#getDoc} makes a document without a file. */
    private static boolean isStored(EDoc document) {
        return document != null && StringUtils.isNotBlank(document.getFileName());
    }

    /** The number 0 stands for a document that no patient is linked to. */
    private boolean mayReadPatient(LoggedInInfo user, int patient) {
        return patient == 0 || rights.isAllowedAccessToPatientRecord(user, patient);
    }

    /**
     * Copies a stored document, so that neither sending nor dropping the fax can reach the stored one.
     *
     * @param submittedPatient the patient that the request names; the document decides
     * @throws SecurityException       if the user may not read the document, or it belongs to another patient
     * @throws ResponseStatusException if there is no such document, or it is no PDF
     */
    StagedDocument stageDocument(LoggedInInfo user, int number, Integer submittedPatient) throws IOException {
        if (!rights.hasPrivilege(user, "_edoc", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        DocumentPatientLink.requireAccess(user, number, rights, documentLinks,
                patientLabRoutingDao, documentDao, queueDocumentLinkDao, programManager2);
        EDoc document = EDocUtil.getDoc(String.valueOf(number));
        if (!isStored(document) || !Strings.CI.equals(StringUtils.trim(document.getContentType()), "application/pdf")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        int patient = DocumentPatientLink.demographicNoOf(document);
        if (!mayReadPatient(user, patient)) {
            throw new FaxRefusedException(NOT_PERMITTED);
        }
        if (patient > 0 && submittedPatient != null && submittedPatient != patient) {
            throw new FaxRefusedException("The document does not belong to this patient.");
        }
        File directory = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getDocumentDirectory(), "DOCUMENT_DIR");
        File stored = PathValidationUtils.validateExistingPath(new File(directory, document.getFileName()), directory);
        return new StagedDocument(files.createTempFileFrom(document.getFileName(), stored.toPath()), patient);
    }

    record StagedDocument(Path file, int demographicNo) {
    }
}
