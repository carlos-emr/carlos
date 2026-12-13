/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import org.openpdf.text.DocumentException;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPDFCreator;
import io.github.carlos_emr.carlos.util.StringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


/**
 * Spring-managed implementation of the {@link LabManager} interface for managing
 * HL7 laboratory results in CARLOS EMR.
 *
 * <p>Provides operations for retrieving HL7 text messages and info records, and
 * rendering lab results as PDF documents using {@link LabPDFCreator}. PDF rendering
 * produces a temporary file, appends any embedded documents, and saves the result
 * via {@link NioFileManager}.
 *
 * <p>All operations are protected by {@link SecurityInfoManager} privilege checks
 * on the {@code _lab} security object.
 *
 * @see LabManager
 * @see LabPDFCreator
 * @since 2012 (McMaster University)
 */
@Service
public class LabManagerImpl implements LabManager {

    private static final String TEMP_PDF_DIRECTORY = "hl7PDF";
    private static final String DEFAULT_FILE_SUFFIX = ".pdf";

    @Autowired
    Hl7TextInfoDao hl7textInfoDao;

    @Autowired
    Hl7TextMessageDao hl7TextMessageDao;

    @Autowired
    private NioFileManager nioFileManager;

    @Autowired
    private PatientLabRoutingDao patientLabRoutingDao;

    @Autowired
    SecurityInfoManager securityInfoManager;

    /** {@inheritDoc} */
    public List<Hl7TextMessage> getHl7Messages(LoggedInInfo loggedInInfo, Integer demographicNo, int offset, int limit) {
        checkPrivilege(loggedInInfo, "r", demographicNo);

        LogAction.addLogSynchronous(loggedInInfo, "LabManager.getHl7Messages", "demographicNo=" + demographicNo);

        List<Hl7TextMessage> results = hl7TextMessageDao.findByDemographicNo(demographicNo, offset, limit);

        return results;
    }

    /** {@inheritDoc} */
    public List<Hl7TextInfo> getHl7TextInfo(LoggedInInfo loggedInInfo, int demographicNo) {
        checkPrivilege(loggedInInfo, "r", demographicNo);

        List<PatientLabRouting> patientLabRoutingList = patientLabRoutingDao.findByDemographicAndLabType(demographicNo, PatientLabRoutingDao.HL7);
        List<Integer> labIds = new ArrayList<Integer>();
        if (patientLabRoutingList != null) {
            for (PatientLabRouting patientLabRouting : patientLabRoutingList) {
                labIds.add(patientLabRouting.getLabNo());
            }
        }

        LogAction.addLogSynchronous(loggedInInfo, "LabManager.getHl7TextInfo", "demographicNo=" + demographicNo);

        return hl7textInfoDao.findByLabIdList(labIds);

    }

    /** {@inheritDoc} */
    public Hl7TextMessage getHl7Message(LoggedInInfo loggedInInfo, int labId) {
        requireLabRead(loggedInInfo, labId);

        LogAction.addLogSynchronous(loggedInInfo, "LabManager.getHl7Message", "labId=" + labId);

        Hl7TextMessage result = hl7TextMessageDao.find(labId);

        return result;
    }

    /**
     * Renders an HL7 lab result as a PDF document, including any embedded PDF attachments.
     *
     * <p>Creates a temporary PDF file via {@link LabPDFCreator#printPdf()}, appends
     * embedded documents via {@link LabPDFCreator#addEmbeddedDocuments}, and saves
     * the final result to a managed temporary file.
     *
     * @param loggedInInfo LoggedInInfo the current user's session info
     * @param segmentId Integer the HL7 message segment ID to render
     * @return Path to the generated temporary PDF file
     * @throws PDFGenerationException if an error occurs during PDF generation
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public Path renderLab(LoggedInInfo loggedInInfo, Integer segmentId) throws PDFGenerationException {
        requireLabRead(loggedInInfo, segmentId);
        LogAction.addLogSynchronous(loggedInInfo, "LabManager.getHl7MessageAsPDF", "labId=" + segmentId);

        Path path = null;
        try {
            String fileName = System.currentTimeMillis() + "_" + segmentId + "_LabReport";
            File tempPDF = PathValidationUtils.createSecureTempFile(PathValidationUtils.validateGeneratedFileName(fileName), ".pdf");
            try (FileOutputStream fileOutputStream = new FileOutputStream(PathValidationUtils.resolveTrustedPath(tempPDF));
                 ByteArrayOutputStream byteOutputStream = new ByteArrayOutputStream();) {
                LabPDFCreator labPDFCreator = new LabPDFCreator(fileOutputStream, String.valueOf(segmentId), null);
                labPDFCreator.printPdf();
                labPDFCreator.addEmbeddedDocuments(tempPDF, byteOutputStream);
                path = nioFileManager.saveTempFile("temporaryPDF" + new Date().getTime(), byteOutputStream);
            }
            tempPDF.delete();
        } catch (IOException | DocumentException e) {
            throw new PDFGenerationException("Error Details: Lab [" + getDisplayLabName(segmentId) + "] could not be converted into a PDF", e);
        }

        return path;
    }

    /**
     * Verifies the current user has the specified privilege on the lab security object ("_lab").
     *
     * @param loggedInInfo LoggedInInfo the current user session
     * @param segmentId identifier whose current patient routings must be readable
     */
    private void requireLabRead(LoggedInInfo loggedInInfo, Integer segmentId) {
        checkPrivilege(loggedInInfo, "r", null);
        if (segmentId == null || segmentId <= 0) throw new SecurityException("Invalid lab identifier");
        var owners = patientLabRoutingDao.findByLabNoAndLabType(segmentId, PatientLabRoutingDao.HL7);
        if (owners.isEmpty()) throw new SecurityException("Lab is not linked to a patient");
        for (PatientLabRouting owner : owners) {
            Integer patient = owner.getDemographicNo();
            if (patient == null || patient <= 0) throw new SecurityException("Lab is not linked to a patient");
            checkPrivilege(loggedInInfo, "r", patient);
        }
    }

    /**
     * Enforces {@code _lab} privilege for a specific demographic. Passing the demographic (rather than
     * {@code null}) is what lets {@code SecurityInfoManager} consult the per-patient
     * {@code _lab$<demographicNo>} override — without it, any holder of global {@code _lab} read could
     * retrieve any patient's HL7 messages.
     */
    private void checkPrivilege(LoggedInInfo loggedInInfo, String privilege, Integer demographicNo) {
        String target = demographicNo == null ? null : String.valueOf(demographicNo);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", privilege, target)
                || demographicNo != null && (demographicNo <= 0
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo))) {
            // SecurityException (not a bare RuntimeException) so an authorization failure is
            // recognizable as security-denied rather than surfacing as a generic 500.
            throw new SecurityException("missing required sec object (_lab)");
        }
    }

    /**
     * Returns a human-readable lab name for error messages. Defaults to "UNLABELLED"
     * when the discipline field is empty.
     *
     * @param segmentId Integer the HL7 segment ID
     * @return String the discipline name or "UNLABELLED"
     */
    private String getDisplayLabName(Integer segmentId) {
        Hl7TextInfo hl7TextInfo = hl7textInfoDao.findLabId(segmentId);
        return StringUtils.isNullOrEmpty(hl7TextInfo.getDiscipline()) ? "UNLABELLED" : hl7TextInfo.getDiscipline();
    }
}
