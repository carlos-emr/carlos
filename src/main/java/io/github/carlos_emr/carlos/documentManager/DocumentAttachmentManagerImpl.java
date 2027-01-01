/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2023. Magenta Health. All Rights Reserved.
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
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;

import io.github.carlos_emr.carlos.managers.*;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.metrics.LongCounter;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.data.AttachmentLabResultData;
import io.github.carlos_emr.carlos.utility.DateUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.openpdf.text.DocumentException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApproval;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationLabsNotIncluded;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationAttachmentsNotIncluded;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.util.StringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.util.*;
import java.util.function.UnaryOperator;

/**
 * Implementation of the DocumentAttachmentManager interface providing comprehensive document attachment
 * and rendering services for OpenO EMR healthcare documents.
 *
 * This service manages the lifecycle of document attachments across multiple healthcare document types
 * including consultation requests, electronic forms (eForms), electronic documents (eDocs), laboratory
 * results, hospital reports (HRMs), and clinical encounter forms. It provides functionality for:
 *
 * <ul>
 *   <li>Attaching and retrieving documents from consultation requests and eForms</li>
 *   <li>Rendering individual documents and composite documents with all attachments as PDF</li>
 *   <li>Converting documents to Base64 encoding for electronic transmission</li>
 *   <li>Concatenating multiple PDF documents with proper form field flattening</li>
 *   <li>Managing version-controlled laboratory results</li>
 *   <li>Supporting OceanMD eReferral integration for external consultation workflows</li>
 * </ul>
 *
 * All operations enforce security through privilege checks using SecurityInfoManager to ensure
 * healthcare providers have appropriate read/write access to patient health information (PHI).
 * The service integrates with multiple healthcare standards including HL7 for lab results and
 * supports Canadian provincial healthcare workflows (BC, ON).
 *
 * @see DocumentAttachmentManager
 * @see DocumentType
 * @see ConsultationManager
 * @see EformDataManager
 * @see SecurityInfoManager
 * @since 2026-01-24
 */
@Service
public class DocumentAttachmentManagerImpl implements DocumentAttachmentManager {
    private static final org.apache.logging.log4j.Logger logger =
            io.github.carlos_emr.carlos.utility.MiscUtils.getLogger();
    private static final String MISSING_CONSULT_SECURITY_OBJECT = "missing required sec object (_con)";
    private static final LongCounter TEMP_CLEANUP_FAILURES = GlobalOpenTelemetry.getMeter(
                    "io.github.carlos_emr.carlos.documentManager")
            .counterBuilder("carlos.eform.render.temp_cleanup.failures")
            .setDescription("Failed deletions of intermediate eForm renderer temp files")
            .build();

    @Autowired
    private ConsultDocsDao consultDocsDao;
    @Autowired
    private EFormDocsDao eFormDocsDao;
    @Autowired
    private EFormDataDao eFormDataDao;

    @Autowired
    private ConsultationManager consultationManager;
    @Autowired
    private DocumentManager documentManager;
    @Autowired
    private EformDataManager eformDataManager;
    @Autowired
    private FormsManager formsManager;
    @Autowired
    private LabManager labManager;
    @Autowired
    private NioFileManager nioFileManager;
    @Autowired
    private SecurityInfoManager securityInfoManager;
    @Autowired
    private AttachmentOwnershipService attachmentOwnershipService;
    @Autowired
    private AttachmentSelectionAccess attachmentSelectionAccess;
    @Autowired
    private DemographicDao demographicDao;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private ConsultationRequestDao consultationRequestDao;
    @Autowired
    private PatientLabRoutingDao patientLabRoutingDao;
    @Autowired
    private EReferAttachmentDao eReferAttachmentDao;
    @Autowired
    private EReferAttachmentDataDao eReferAttachmentDataDao;

    private DocumentAttach.Collaborators documentAttachCollaborators() {
        return new DocumentAttach.Collaborators(
                consultDocsDao, eFormDocsDao, attachmentSelectionAccess, demographicDao,
                transactionManager, consultationRequestDao, consultationManager, securityInfoManager,
                eFormDataDao, patientLabRoutingDao, eReferAttachmentDao, eReferAttachmentDataDao);
    }

    // @Autowired
    // public void setEformDataManager(EformDataManager eformDataManager) {
    //     this.eformDataManager = eformDataManager;
    // }

    /**
     * Retrieves a list of document IDs attached to a specific consultation request.
     *
     * This method queries the consultation documents database to find all documents of a specified type
     * that are attached to a given consultation request. Security checks ensure the user has read access
     * to consultation data for the specified patient.
     *
     * @param loggedInInfo LoggedInInfo the current user's session information
     * @param requestId Integer the unique identifier of the consultation request
     * <p>LAB identifiers are source-qualified (for example {@code HL7:123}); legacy rows
     * whose source cannot be inferred use {@code UNRESOLVED:123}. Other types use numeric IDs.</p>
     *
     * @param documentType DocumentType the type of documents to retrieve (e.g., DOC, LAB, EFORM, HRM, FORM)
     * @param demographicNo Integer the patient's demographic number for security validation
     * @return List&lt;String&gt; a list of document IDs as strings attached to the consultation request
     * @throws SecurityException if the user lacks the required "_con" read privilege
     */
    public List<String> getConsultAttachments(LoggedInInfo loggedInInfo, Integer requestId, DocumentType documentType, Integer demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, demographicNo)) {
            throw new SecurityException(MISSING_CONSULT_SECURITY_OBJECT);
        }

        List<String> consultAttachments = new ArrayList<>();
        List<ConsultDocs> consultDocs = consultDocsDao.findByRequestIdDocType(requestId, documentType.getType());
        for (ConsultDocs consultDocs1 : consultDocs) {
            consultAttachments.add(documentType == DocumentType.LAB
                    ? LabAttachmentReference
                        .stored(consultDocs1.getLabType(), consultDocs1.getDocumentNo()).key()
                    : String.valueOf(consultDocs1.getDocumentNo()));
        }
        return consultAttachments;
    }

    @Override
    public void requireUnchangedEFormLabs(LoggedInInfo info, int fdid, int patient, Set<String> shown) {
        if (!securityInfoManager.isAllowedAccessToPatientRecord(info, patient)
                || !securityInfoManager.hasPrivilege(info, "_eform", SecurityInfoManager.READ, patient)
                || !canReadLabs(info, patient)) {
            throw new SecurityException("Lab access denied");
        }
        var owner = eFormDataDao.lockForAttachmentSync(fdid);
        if (owner == null || !Integer.valueOf(patient).equals(owner.getDemographicId()) || !owner.isCurrent()) {
            throw new IllegalArgumentException("Reload the current eForm before editing attachments");
        }
        var rows = eFormDocsDao.findByFdidIdDocTypeForUpdate(fdid, DocumentType.LAB.getType());
        if (!activeLabKeys(rows).equals(shown)) {
            throw new org.springframework.dao.OptimisticLockingFailureException("The eForm lab selection changed");
        }
    }

    private static Set<String> activeLabKeys(List<EFormDocs> rows) {
        // Compare source and number. A verified result can have the same number as the unresolved link.
        Set<String> active = new HashSet<>();
        for (var row : rows) {
            active.add(LabAttachmentReference.stored(row.getLabType(), row.getDocumentNo()).key());
        }
        return active;
    }

    /**
     * Retrieves a list of document IDs attached to a specific electronic form (eForm).
     *
     * This method queries the eForm documents database to find all documents of a specified type
     * that are attached to a given eForm instance. Security checks ensure the user has read access
     * to eForm data for the specified patient.
     *
     * @param loggedInInfo LoggedInInfo the current user's session information
     * @param fdid Integer the unique form data identifier of the eForm
     * <p>LAB identifiers are source-qualified (for example {@code HL7:123}); legacy rows
     * whose source cannot be inferred use {@code UNRESOLVED:123}. Other types use numeric IDs.</p>
     *
     * @param documentType DocumentType the type of documents to retrieve (e.g., DOC, LAB, EFORM, HRM, FORM)
     * @param demographicNo Integer the patient's demographic number for security validation
     * @return List&lt;String&gt; a list of document IDs as strings attached to the eForm
     * @throws RuntimeException if the user lacks the required "_eform" read privilege
     */
    public List<String> getEFormAttachments(LoggedInInfo loggedInInfo, Integer fdid, DocumentType documentType, Integer demographicNo) {
        if (documentType == DocumentType.LAB
                && (demographicNo == null || demographicNo <= 0 || fdid == null || fdid <= 0)) {
            throw new SecurityException("Invalid eForm or patient");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demographicNo)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }

        if (documentType == DocumentType.LAB && !canReadEFormLabs(loggedInInfo, fdid, demographicNo)) {
            return List.of();
        }
        List<String> eFormAttachments = new ArrayList<>();
        List<EFormDocs> eFormDocs = eFormDocsDao.findByFdidIdDocType(fdid, documentType.getType());
        for (EFormDocs eFormDocs1 : eFormDocs) {
            eFormAttachments.add(documentType == DocumentType.LAB
                    ? LabAttachmentReference
                        .stored(eFormDocs1.getLabType(), eFormDocs1.getDocumentNo()).key()
                    : String.valueOf(eFormDocs1.getDocumentNo()));
        }
        return eFormAttachments;
    }

    private boolean canReadEFormLabs(LoggedInInfo info, Integer fdid, Integer patient) {
        if (!securityInfoManager.isAllowedAccessToPatientRecord(info, patient)) {
            throw new SecurityException("Patient record access denied");
        }
        EFormData owner = eformDataManager.findByFdid(info, fdid);
        if (owner == null || !patient.equals(owner.getDemographicId())) {
            throw new SecurityException("eForm does not match patient");
        }
        return canReadLabs(info, patient);
    }

    private boolean canReadLabs(LoggedInInfo info, Integer patient) {
        return securityInfoManager.hasPrivilege(info, "_lab", SecurityInfoManager.READ, null)
                && securityInfoManager.hasPrivilege(info, "_lab", SecurityInfoManager.READ, patient);
    }

    @Override
    public List<RetainedLabMarker> prepareLabCopy(LoggedInInfo info, EFormSubmissionGuard.CopySource source,
                                                  Integer patient, Integer fid, String[] selected) {
        if (source == null) return List.of();
        // A new fdid has no links to preserve. Check the original under the same locks as
        // revision and in-place edits, even if the browser omitted every lab input.
        eFormDataDao.lockPatientForSave(patient);
        EFormData owner = eFormDataDao.lockForAttachmentSync(source.fdid());
        if (owner == null || !patient.equals(owner.getDemographicId()) || !fid.equals(owner.getFormId())) {
            throw new SecurityException("Saved eForm does not match patient and template");
        }
        requireShownFormLinks(info, source, patient, owner);
        var rows = eFormDocsDao.findByFdidIdDocTypeForUpdate(source.fdid(), DocumentType.LAB.getType());
        if (source.visibleLabs().isEmpty() && rows.isEmpty()) return List.of();
        if (source.visibleLabs().isEmpty() || !canReadLabs(info, patient)
                || !securityInfoManager.hasPrivilege(info, "_eform", SecurityInfoManager.READ, patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(info, patient)) {
            throw new SecurityException("eForm attachment selection unavailable");
        }
        if (!owner.isCurrent() || !activeLabKeys(rows).equals(source.visibleLabs())) {
            throw new IllegalArgumentException("Reload the current eForm before editing attachments");
        }
        DocumentAttach.requireDistinctUnresolvedLinks(rows, Set.of());
        return retainedMarkers(source.fdid(), rows, selected);
    }

    /** Only a link actually offered on reopen can be deliberately omitted from the new revision. */
    private void requireShownFormLinks(LoggedInInfo info, EFormSubmissionGuard.CopySource source, Integer patient, EFormData owner) {
        var rows = eFormDocsDao.findByFdidIdDocTypeForUpdate(source.fdid(), DocumentType.FORM.getType());
        if (rows.isEmpty() && source.visibleForms().isEmpty()) return;
        if (!securityInfoManager.hasPrivilege(info, "_form", SecurityInfoManager.READ, patient)
                || !securityInfoManager.hasPrivilege(info, "_eform", SecurityInfoManager.READ, patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(info, patient)) {
            throw new SecurityException("eForm attachment selection unavailable");
        }
        Set<String> stored = new HashSet<>();
        for (EFormDocs row : rows) stored.add(Integer.toString(row.getDocumentNo()));
        if (!owner.isCurrent() || stored.size() != rows.size() || !stored.equals(source.visibleForms())) {
            throw new UnresolvedFormLinksException();
        }
    }

    private List<RetainedLabMarker> retainedMarkers(int sourceFdid, List<EFormDocs> rows, String[] selected) {
        String prefix = LabAttachmentReference.UNRESOLVED + ":";
        Set<String> wanted = new HashSet<>();
        for (String key : selected) {
            if (key.startsWith(prefix)) wanted.add(key);
        }
        List<RetainedLabMarker> retained = new ArrayList<>();
        for (var row : rows) {
            // Native NULL sources have the same UI key but cannot be copied as imported metadata.
            if (LabAttachmentReference.UNRESOLVED.equals(row.getLabType())
                    && wanted.remove(prefix + row.getDocumentNo())) {
                int rowId = row.getId();
                retained.add(target -> eFormDocsDao.copyImportedLabMarker(sourceFdid, rowId, target));
            }
        }
        if (!wanted.isEmpty()) throw new IllegalArgumentException("Unknown unresolved lab attachment");
        return retained;
    }

    /**
     * Retrieves a list of clinical encounter forms attached to a specific eForm.
     *
     * This method retrieves the full form objects (not just IDs) for all clinical encounter forms
     * that are attached to a given eForm. It first retrieves the list of attached form IDs, then
     * filters the patient's complete form list to return only the attached forms.
     *
     * @param loggedInInfo LoggedInInfo the current user's session information
     * @param fdid Integer the unique form data identifier of the eForm
     * <p>LAB identifiers are source-qualified (for example {@code HL7:123}); legacy rows
     * whose source cannot be inferred use {@code UNRESOLVED:123}. Other types use numeric IDs.</p>
     *
     * @param documentType DocumentType the type of documents to retrieve (typically FORM)
     * @param demographicNo Integer the patient's demographic number for security validation
     * @return List&lt;EctFormData.PatientForm&gt; a list of PatientForm objects attached to the eForm
     * @throws RuntimeException if the user lacks the required "_eform" read privilege
     */
    public List<EctFormData.PatientForm> getFormsAttachedToEForms(LoggedInInfo loggedInInfo, Integer fdid, DocumentType documentType, Integer demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demographicNo)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }

        List<EctFormData.PatientForm> attachedForms = new ArrayList<>();
        List<String> attachedFormIds = getEFormAttachments(loggedInInfo, fdid, documentType, demographicNo);
        // Forms that cannot be read stop only an eForm that has some attached.
        if (attachedFormIds.isEmpty()) return attachedForms;
        List<EctFormData.PatientForm> allForms = formsManager.getEncounterFormsbyDemographicNumber(loggedInInfo, demographicNo, true, true);
        for (String formId : attachedFormIds) {
            for (EctFormData.PatientForm form : allForms) {
                if (!form.getFormId().equals(formId)) {
                    continue;
                }
                attachedForms.add(form);
            }
        }

        return attachedForms;
    }

    /**
     * Retrieves all laboratory results for a patient, sorted and grouped by version relationships.
     *
     * This method is specifically designed for the attachment window (attachDocument.jsp) to present
     * laboratory results in a user-friendly format where the latest version of each lab is shown with
     * its historical versions grouped together. The method performs complex version tracking to ensure
     * that amended or corrected lab results are properly linked to their original versions.
     *
     * The algorithm identifies version relationships between labs (e.g., original, correction, amendment)
     * and groups them together, with the latest version as the primary entry and older versions as
     * sub-entries. This prevents duplicate selection and provides clear version history.
     *
     * <strong>Note:</strong> For general lab data access in other parts of the application, developers
     * should use CommonLabResultData.populateLabResultsData() instead.
     *
     * @param loggedInInfo LoggedInInfo the current user's session information
     * @param demographicNo String the patient's demographic number
     * @return List&lt;AttachmentLabResultData&gt; a list of lab results with version information,
     *         where each entry contains the latest version and a map of its historical versions
     */
    public List<AttachmentLabResultData> getAllLabsSortedByVersions(LoggedInInfo loggedInInfo, String demographicNo) {
        CommonLabResultData commonLabResultData = new CommonLabResultData();
        List<LabResultData> allLabs = commonLabResultData.populateLabResultsData(loggedInInfo, "", demographicNo, "", "", "", "U");
        return groupLabsByVersion(allLabs, Hl7textResultsData::getMatchingLabs);
    }

    /**
     * Groups labs for the picker: one entry per newest lab, with its older versions attached.
     *
     * @param allLabs List&lt;LabResultData&gt; the patient's labs from every configured source
     * @param hl7VersionChain UnaryOperator&lt;String&gt; resolves an HL7 segment id to its
     *        comma-separated version chain, oldest first, newest last
     *        ({@code Hl7textResultsData.getMatchingLabs} in production)
     * @return List&lt;AttachmentLabResultData&gt; newest labs with their version ids
     */
    List<AttachmentLabResultData> groupLabsByVersion(List<LabResultData> allLabs, UnaryOperator<String> hl7VersionChain) {
        Collections.sort(allLabs);

        // Segment ids are only unique within a lab source (HL7, MDS, CML and BCP each number
        // their own tables), so every lookup below is keyed by source and id together; an HL7
        // and an MDS lab that share an id are two labs, not one.
        List<String> allLabVersionIds = new ArrayList<>();
        List<AttachmentLabResultData> allLabsSortedByVersions = new ArrayList<>();

        Map<String, LabResultData> labMap = new HashMap<>();
        for (LabResultData lab : allLabs) {
            labMap.put(labKey(lab.getLabType(), lab.getSegmentID()), lab);
        }

        /*
         * Explaining this code with an example:
         * Let's assume the 'allLabs' variable contains these lab IDs [1, 2, 3, 4, 5, 6, 7, 8, 9, 10].
         * Among these IDs, ID 2 is the latest version, and 3, 4, and 5 are older versions of that.
         * Similarly, 6 is the latest version, and 1, 7, 8, and 9 are older versions of that.
         * Lab ID 10 doesn't have any version.
         *
         * First, I iterate through the 'allLabs' using a for loop.
         */
        for (LabResultData lab : allLabs) {
            if (allLabVersionIds.contains(labKey(lab.getLabType(), lab.getSegmentID()))) {
                continue;
            }

            AttachmentLabResultData attachmentLabResultData = new AttachmentLabResultData(lab.getSegmentID(), getDisplayLabName(lab), lab.getDateObj(), lab.getLabType());

            // Version chains exist for HL7 labs only; the matching walks hl7TextInfo, so an
            // MDS/CML/BCP id must never be looked up there (it would pull an unrelated HL7 lab
            // with the same number in as a "version").
            if (LabResultData.HL7TEXT.equals(lab.getLabType())) {
                /*
                 * Then, if, for example, I pass lab ID 1, it will give all its related labs in the correct version order.
                 * By 'correct order,' I mean it will return this array [7, 9, 8, 1, 6].
                 * This array will be in version order, where the first is the oldest and the last is the latest.
                 */
                String[] matchingLabIds = hl7VersionChain.apply(lab.getSegmentID()).split(",");

                /*
                 * Here, I add the latest lab (6) to 'allLabsSortedByVersions' after attaching its versions (7, 9, 8, and 1) to the latest lab.
                 */
                for (int i = matchingLabIds.length - 2; i >= 0; i--) {
                    LabResultData versionLab = labMap.get(labKey(LabResultData.HL7TEXT, matchingLabIds[i]));
                    if (versionLab != null) {
                        attachmentLabResultData.getLabVersionIds().put(versionLab.getSegmentID(), DateUtils.formatDate(versionLab.getDateObj(), null));
                    }

                    /*
                     * Then, I add those version labs (7, 9, and 8) into the 'allLabVersionIds' array so that they can be skipped.
                     * At the start of the for loop, `allLabVersionIds.contains(...)` ensures that labs already included as versions are skipped during the iteration.
                     */
                    allLabVersionIds.add(labKey(LabResultData.HL7TEXT, matchingLabIds[i]));
                }
            }
            allLabsSortedByVersions.add(attachmentLabResultData);
        }
        return allLabsSortedByVersions;
    }

    /** Source-qualified lab key; a null source (legacy rows) groups with HL7, the only unnamed source. */
    private static String labKey(String labType, String segmentId) {
        return (labType == null || labType.isEmpty() ? LabResultData.HL7TEXT : labType) + ":" + segmentId;
    }

    /**
     * Retrieves all current eForms for a patient, excluding a specified eForm.
     *
     * This method is specifically designed for the attachment window (attachDocument.jsp) to provide
     * a list of available eForms that can be attached to another eForm. The primary purpose is to
     * prevent circular references by excluding the target eForm from the list of attachable documents.
     * This ensures a user cannot attach an eForm to itself, which would create an invalid relationship.
     *
     * <strong>Note:</strong> For general eForm access in other parts of the application, developers
     * should use EFormUtil.listPatientEformsCurrent() instead.
     *
     * @param loggedInInfo LoggedInInfo the current user's session information
     * @param demographicNo Integer the patient's demographic number
     * @param fdid Integer the form data identifier of the eForm to exclude from results
     * @return List&lt;EFormData&gt; a list of all current eForms for the patient except the specified one
     * @throws RuntimeException if the user lacks the required "_eform" read privilege
     */
    public List<EFormData> getAllEFormsExpectFdid(LoggedInInfo loggedInInfo, Integer demographicNo, Integer fdid) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demographicNo)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }

        List<EFormData> allEForms = EFormUtil.listPatientEformsCurrent(demographicNo, true);
        Iterator<EFormData> iterator = allEForms.iterator();
        while (iterator.hasNext()) {
            EFormData eForm = iterator.next();
            if (fdid.equals(eForm.getId())) {
                iterator.remove();
            }
        }

        return allEForms;
    }

    /**
     * Attaches documents to a consultation request.
     *
     * This method creates attachment relationships between specified documents and a consultation request.
     * It supports attaching multiple document types (eDocs, labs, eForms, HRMs, forms) to a single
     * consultation request, enabling comprehensive patient information sharing for specialist referrals.
     *
     * @param loggedInInfo LoggedInInfo the current user's session information
     * @param documentType DocumentType the type of documents being attached
     * @param attachments String[] an array of document IDs to attach to the consultation
     * @param providerNo String the provider number performing the attachment operation
     * @param requestId Integer the unique identifier of the consultation request
     * @param demographicNo Integer the patient's demographic number for security validation
     * @throws SecurityException if the user lacks the required "_con" write privilege, or if any id
     *                           is submitted and the user may not access the patient's record
     */
    public void attachToConsult(LoggedInInfo loggedInInfo, DocumentType documentType, String[] attachments, String providerNo, Integer requestId, Integer demographicNo) {
        requireConsultAttachAccess(loggedInInfo, demographicNo, hasAttachmentIds(attachments));

        DocumentAttach documentAttach = new DocumentAttach(loggedInInfo, demographicNo, false, documentAttachCollaborators());
        documentAttach.attachToConsult(attachments, documentType, providerNo, requestId);
    }

    /**
     * Attaches documents to a consultation request with optional OceanMD eReferral integration.
     *
     * This method extends the basic consultation attachment functionality to support OceanMD eReferral
     * workflows. When editOnOcean is enabled, the method performs dual operations: it attaches documents
     * to the consultation request locally and registers them in the EreferAttachment table for automatic
     * transmission to OceanMD. This eliminates the need for manual attachment upload to external eReferral
     * systems, streamlining the specialist referral process.
     *
     * @param loggedInInfo LoggedInInfo the current user's session information
     * @param documentType DocumentType the type of documents being attached
     * @param attachments String[] an array of document IDs to attach to the consultation
     * @param providerNo String the provider number performing the attachment operation
     * @param requestId Integer the unique identifier of the consultation request
     * @param demographicNo Integer the patient's demographic number for security validation
     * @param editOnOcean Boolean when true, registers attachments for OceanMD transmission;
     *                            when false, performs standard local attachment only
     * @throws SecurityException if the user lacks the required "_con" write privilege, or if any id
     *                           is submitted and the user may not access the patient's record
     */
    public void attachToConsult(LoggedInInfo loggedInInfo, DocumentType documentType, String[] attachments, String providerNo, Integer requestId, Integer demographicNo, Boolean editOnOcean) {
        requireConsultAttachAccess(loggedInInfo, demographicNo, hasAttachmentIds(attachments));

        DocumentAttach documentAttach = new DocumentAttach(loggedInInfo, demographicNo, editOnOcean, documentAttachCollaborators());
        documentAttach.attachToConsult(attachments, documentType, providerNo, requestId);
    }

    @Override
    public void verifyConsultAttachments(LoggedInInfo loggedInInfo, Integer requestId, Integer demographicNo,
                                         Map<DocumentType, String[]> attachmentsByType) {
        verifyConsultAttachments(loggedInInfo, requestId, demographicNo, attachmentsByType, false);
    }

    @Override
    public void verifyConsultAttachments(LoggedInInfo loggedInInfo, Integer requestId, Integer demographicNo,
                                         Map<DocumentType, String[]> attachmentsByType, Boolean editOnOcean) {
        boolean attachesRecords = false;
        if (attachmentsByType != null) {
            for (String[] ids : attachmentsByType.values()) {
                attachesRecords |= hasAttachmentIds(ids);
            }
        }
        requireConsultAttachAccess(loggedInInfo, demographicNo, attachesRecords);
        if (attachmentsByType == null) {
            return;
        }
        DocumentAttach documentAttach = new DocumentAttach(loggedInInfo, demographicNo, editOnOcean, documentAttachCollaborators());
        for (Map.Entry<DocumentType, String[]> entry : attachmentsByType.entrySet()) {
            documentAttach.verifyConsultAttachments(entry.getValue(), entry.getKey(), requestId);
        }
    }

    /**
     * Patient-scoped gate for consultation attach, detach and verification.
     *
     * <p>{@code _con} write for the patient is always required. When the call would attach (or keep
     * attached) any record, the caller must also be allowed to access the patient's record:
     * a patient-scoped {@code _con} grant is not the circle-of-care check, and attached records are
     * later printed, faxed and sent to Ocean. A detach-only call (every id list empty) does not
     * disclose anything, so a consultation can still be saved without attachments.</p>
     */
    private void requireConsultAttachAccess(LoggedInInfo loggedInInfo, Integer demographicNo, boolean attachesRecords) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo)) {
            throw new SecurityException(MISSING_CONSULT_SECURITY_OBJECT);
        }
        if (attachesRecords
                && (demographicNo == null || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo))) {
            throw new SecurityException(MISSING_CONSULT_SECURITY_OBJECT);
        }
    }

    private static boolean hasAttachmentIds(String[] attachments) {
        if (attachments == null) {
            return false;
        }
        for (String id : attachments) {
            if (id != null && !id.isBlank()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Keeps the attachments whose id belongs to {@code demographicNo}, via
     * {@link AttachmentOwnershipService#retainOwned} (one batched lookup); everything else (foreign,
     * deleted, unparseable, {@code null}) is dropped and only the count logged.
     */
    <T> List<T> retainOwnedAttachments(DocumentType documentType, Integer demographicNo, List<T> attachments,
                                       java.util.function.Function<T, String> idOf) {
        List<T> retained = attachmentOwnershipService.retainOwned(documentType, demographicNo, attachments, idOf);
        int dropped = (attachments == null ? 0 : attachments.size()) - retained.size();
        if (dropped > 0) {
            logger.warn("Omitted {} consultation attachment(s) of type {} not owned by the consultation patient", dropped, documentType.getType());
        }
        return retained;
    }

    private static Integer parseAttachmentId(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer parseDemographicNo(String demographicId) {
        return parseAttachmentId(demographicId);
    }

    /**
     * Attaches documents to an electronic form (eForm).
     *
     * This method creates attachment relationships between specified documents and an eForm instance.
     * It enables clinicians to build comprehensive electronic forms by attaching supporting documents
     * such as lab results, imaging reports, previous forms, and other clinical documentation.
     *
     * @param loggedInInfo LoggedInInfo the current user's session information
     * @param documentType DocumentType the type of documents being attached
     * @param attachments String[] an array of document IDs to attach to the eForm
     * @param providerNo String the provider number performing the attachment operation
     * @param fdid Integer the unique form data identifier of the eForm
     * @param demographicNo Integer the patient's demographic number for security validation
     * @throws RuntimeException if the user lacks the required "_eform" write privilege
     */
    public void attachToEForm(LoggedInInfo loggedInInfo, DocumentType documentType, String[] attachments, String providerNo, Integer fdid, Integer demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.WRITE, demographicNo)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }

        DocumentAttach documentAttach = new DocumentAttach(loggedInInfo, demographicNo, false, documentAttachCollaborators());
        documentAttach.attachToEForm(attachments, documentType, providerNo, fdid);
    }

    /**
     * Concatenates multiple PDF documents into a single PDF file with flattened form fields.
     *
     * This method accepts a list of PDF documents (as Path strings or other compatible objects) and
     * merges them into a single consolidated PDF. After concatenation, all PDF form fields are
     * flattened to prevent further editing and ensure consistent rendering across different PDF
     * viewers. The resulting PDF is saved as a temporary file.
     *
     * @param pdfDocumentList ArrayList&lt;Object&gt; a list of PDF documents to concatenate,
     *                        where each entry can be a file path string or compatible object
     * @return Path the file system path to the generated concatenated PDF file
     * @throws PDFGenerationException if an error occurs during PDF concatenation or form field flattening
     */
    public Path concatPDF(ArrayList<Object> pdfDocumentList) throws PDFGenerationException {
        return concatPDF(pdfDocumentList, null);
    }

    /**
     * Concatenates a packet, naming the temp file after the patient it belongs to.
     *
     * <p>The name matters beyond tidiness. It survives into {@code DOCUMENT_DIR}: temp files are
     * promoted by their basename, so the packet name becomes the stored document name. Naming every
     * packet {@code combinedPDF_<epochMillis>} made that basename patient-agnostic, so two packets
     * built in the same millisecond — different patients, different specialists — competed for one
     * destination. {@code promoteApplicationTempFile} now claims destinations atomically so neither
     * can overwrite the other, but a name that cannot collide across patients in the first place is
     * the better property to hold: it keeps a same-millisecond collision within one chart, where the
     * worst case is a confusing duplicate rather than a cross-patient disclosure.</p>
     *
     * @param pdfDocumentList the documents to merge
     * @param demographicNo the patient this packet belongs to; digits only, ignored when absent or
     *        non-numeric so a malformed request attribute degrades to the previous naming rather
     *        than injecting into a filename
     */
    // Package-private, not private: DocumentAttachmentManagerImplUnitTest spies on this to assert
    // that a single unattached eForm PDF is passed through rather than needlessly re-merged, and
    // Mockito cannot intercept a private method.
    Path concatPDF(ArrayList<Object> pdfDocumentList, String demographicNo)
            throws PDFGenerationException {
        Path path = null;
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            int skipped = ConcatPDF.concat(pdfDocumentList, outputStream);
            if (skipped > 0) {
                // A document PDFBox could not parse/open was dropped from the merge (ConcatPDF logs
                // which). Do NOT ship a clinical packet silently missing content — a consult faxed
                // without its lab attachment, or a cover page with nothing behind it — so fail here
                // and let the caller surface it rather than mark the job WAITING/complete.
                throw new PDFGenerationException(skipped + " of " + pdfDocumentList.size()
                        + " document(s) could not be included in the merged PDF.");
            }
            boolean patientScoped = demographicNo != null && demographicNo.matches("\\d{1,15}");
            String packetName = patientScoped
                    ? "combinedPDF_" + demographicNo + "_" + new Date().getTime()
                    : "combinedPDF_" + new Date().getTime();
            path = nioFileManager.saveTempFile(packetName, outputStream);
            flattenPDFFormFields(path);
            logger.debug("Concatenated {} PDF document(s) into a combined PDF ({} bytes)",
                    pdfDocumentList.size(), outputStream.size());
        } catch (IOException e) {
            logger.error("Failed to concatenate {} PDF document(s) into a combined eForm PDF {}",
                    pdfDocumentList.size(), LogSafe.exceptionTrace(e));
            throw new PDFGenerationException("An error occurred while concatenating PDF.", e);
        }
        return path;
    }

    /**
     * Concatenates multiple PDF documents from Path objects into a single PDF file.
     *
     * This is a convenience method that converts a list of Path objects to the format required by
     * the primary concatPDF method. It then delegates to that method for the actual concatenation
     * and form field flattening operations.
     *
     * @param pdfDocuments List&lt;Path&gt; a list of Path objects pointing to PDF files to concatenate
     * @return Path the file system path to the generated concatenated PDF file
     * @throws PDFGenerationException if an error occurs during PDF concatenation or form field flattening
     */
    public Path concatPDF(List<Path> pdfDocuments) throws PDFGenerationException {
        ArrayList<Object> pdfDocumentList = new ArrayList<>();
        for (Path pdfDocument : pdfDocuments) {
            pdfDocumentList.add(pdfDocument.toString());
        }
        return concatPDF(pdfDocumentList);
    }

    /**
     * Renders a document to PDF format using HTTP request/response context.
     *
     * This is a convenience method that delegates to the primary renderDocument method with
     * minimal parameters. It is typically used when the document ID is not known in advance
     * and will be extracted from the request context.
     *
     * @param request HttpServletRequest the HTTP request containing document context
     * @param response HttpServletResponse the HTTP response for output streaming
     * @param documentType DocumentType the type of document to render
     * @return Path the file system path to the generated PDF file
     * @throws PDFGenerationException if an error occurs during document rendering
     */
    public Path renderDocument(HttpServletRequest request, HttpServletResponse response, DocumentType documentType) throws PDFGenerationException {
        return renderDocument(null, request, response, documentType, 0, null);
    }

    /**
     * Renders a healthcare document to PDF format based on document type and ID.
     *
     * This method provides a unified interface for rendering various types of healthcare documents
     * including electronic forms (eForms), electronic documents (eDocs), hospital report manager
     * documents (HRMs), and laboratory results (Labs). It delegates to the appropriate specialized
     * rendering service based on the document type.
     *
     * @param loggedInInfo LoggedInInfo the current user's session information
     * @param documentType DocumentType the type of document to render (EFORM, DOC, HRM, or LAB)
     * @param documentId Integer the unique identifier of the document to render
     * @return Path the file system path to the generated PDF file
     * @throws PDFGenerationException if an error occurs during document rendering
     */
    public Path renderDocument(LoggedInInfo loggedInInfo, DocumentType documentType, Integer documentId) throws PDFGenerationException {
        return renderDocument(loggedInInfo, null, null, documentType, documentId, null);
    }

    /**
     * Renders an eForm and returns its completeness report with the PDF, for callers that can show
     * the reader what the render reported.
     */
    @Override
    public EformDataManager.EformPdfRender renderEform(
            LoggedInInfo loggedInInfo, Integer eFormId, EFormRenderApproval approval) throws PDFGenerationException {
        return eformDataManager.createEformPdfWithCompleteness(loggedInInfo, eFormId, approval);
    }

    /**
     * eForm-aware overload using a server-issued approval for an exact incomplete render.
     */
    @Override
    public Path renderDocument(LoggedInInfo loggedInInfo, DocumentType documentType, Integer documentId,
            EFormRenderApproval approval) throws PDFGenerationException {
        return renderDocument(loggedInInfo, null, null, documentType, documentId, approval);
    }

    /**
     * Renders a complete consultation request form with all attached documents as a single PDF.
     *
     * This method generates a comprehensive consultation package by rendering the consultation request
     * form and all its attachments (eForms, eDocs, lab results, HRMs, and clinical forms) into a single
     * concatenated PDF document. This is typically used for printing or electronic transmission of
     * complete consultation referrals to specialists.
     *
     * The method retrieves the consultation request ID and demographic ID from request attributes,
     * renders the consultation form, fetches all attached documents, renders each attachment to PDF,
     * and concatenates everything into a single document with flattened form fields.
     *
     * @param request HttpServletRequest the HTTP request containing reqId and demographicId attributes
     * @param response HttpServletResponse the HTTP response for output streaming
     * @return Path the file system path to the generated consolidated PDF file
     * @throws PDFGenerationException if an error occurs during rendering or concatenation
     */
    public Path renderConsultationFormWithAttachments(HttpServletRequest request, HttpServletResponse response) throws PDFGenerationException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String requestId = (String) request.getAttribute("reqId");
        String demographicId = (String) request.getAttribute("demographicId");
        // The packet carries the patient's PHI. Callers check this too; enforce it here so a new
        // caller that only gates on role-level _con cannot render another patient's chart records.
        Integer ownerDemographicNo = parseDemographicNo(demographicId);
        if (ownerDemographicNo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, ownerDemographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, ownerDemographicNo)) {
            throw new SecurityException(MISSING_CONSULT_SECURITY_OBJECT);
        }
        requireConsultationOfPatient(loggedInInfo, request, requestId, ownerDemographicNo);
        Path consultationFormPDFPath = consultationManager.renderConsultationForm(request);

        // Defence in depth for issue #3867: the eForm and document lookups below resolve attachments
        // by consultation id alone, so a consult_docs row written before attach-time ownership checks
        // existed could still print or fax another patient's record. Keep only this patient's own.
        // HRM lookups are already scoped to the patient; forms have no common owner column.
        List<EFormData> attachedEForms = retainOwnedAttachments(DocumentType.EFORM, ownerDemographicNo,
                consultationManager.getAttachedEForms(requestId), eForm -> eForm.getId() == null ? null : String.valueOf(eForm.getId()));
        List<EDoc> attachedEDocs = retainOwnedAttachments(DocumentType.DOC, ownerDemographicNo,
                EDocUtil.listDocs(loggedInInfo, demographicId, requestId, EDocUtil.ATTACHED), EDoc::getDocId);
        CommonLabResultData labResultData = new CommonLabResultData();
        List<LabResultData> listedLabs = labResultData.populateLabResultsData(loggedInInfo, demographicId, requestId, CommonLabResultData.ATTACHED);
        List<LabResultData> attachedLabs = retainOwnedAttachments(DocumentType.LAB, ownerDemographicNo,
                AttachmentOwnershipService.renderableLabsOnly(listedLabs), LabResultData::getSegmentID);
        // Issue #4693: the labs the renderer cannot draw (CML, MDS, PathNet, unconfirmed source) are
        // still attached. The packet names them on a page after the letter, and the caller's
        // warning or confirmation page names them to the sender from this request attribute.
        Locale readerLocale = LocaleUtils.resolveBundleLocale(request);
        List<String> labsNotIncluded = ConsultationLabsNotIncluded.describe(
                AttachmentOwnershipService.labsNotRenderable(listedLabs), readerLocale);
        request.setAttribute(ConsultationLabsNotIncluded.REQUEST_ATTRIBUTE, labsNotIncluded);
        ArrayList<HashMap<String, ? extends Object>> attachedHRMs = consultationManager.getAttachedHRMDocuments(loggedInInfo, demographicId, requestId);
        List<EctFormData.PatientForm> attachedForms = consultationManager.getAttachedForms(loggedInInfo, Integer.parseInt(requestId), Integer.parseInt(demographicId));

        ArrayList<Object> pdfDocumentList = new ArrayList<>();
        try {
            pdfDocumentList.add(consultationFormPDFPath.toString());
            List<String> attachmentsNotIncluded = ConsultationAttachmentsNotIncluded.describe(consultationManager,
                    loggedInInfo, Integer.parseInt(requestId), attachedEDocs, attachedEForms, attachedForms, attachedHRMs, readerLocale);
            request.setAttribute(ConsultationAttachmentsNotIncluded.REQUEST_ATTRIBUTE, attachmentsNotIncluded);
            attachLabsNotIncludedNotice(labsNotIncluded, readerLocale, pdfDocumentList);
            attachAttachmentsNotIncludedNotice(attachmentsNotIncluded, readerLocale, pdfDocumentList);
            attachEFormPDFs(loggedInInfo, attachedEForms, pdfDocumentList);
            attachEDocPDFs(loggedInInfo, attachedEDocs, pdfDocumentList);
            attachLabPDFs(loggedInInfo, attachedLabs, pdfDocumentList);
            attachHRMPDFs(loggedInInfo, attachedHRMs, pdfDocumentList);
            attachFormPDFs(request, response, attachedForms, pdfDocumentList);

            Path result = concatPDF(pdfDocumentList, demographicId);
            cleanupRenderedTempInputs(pdfDocumentList, result);
            return result;
        } catch (PDFGenerationException | RuntimeException e) {
            // A packet that fails part way leaves no rendered input behind, as the eForm packet does:
            // the letter and the page naming the labs it leaves out both carry PHI.
            cleanupRenderedTempInputs(pdfDocumentList, null);
            throw e;
        }
    }

    private void attachAttachmentsNotIncludedNotice(List<String> warnings, Locale locale,
                                                    ArrayList<Object> pdfDocumentList) throws PDFGenerationException {
        if (warnings.isEmpty()) return;
        try (ByteArrayOutputStream notice = new ByteArrayOutputStream()) {
            notice.write(ConsultationAttachmentsNotIncluded.noticePage(warnings, locale));
            pdfDocumentList.add(nioFileManager.saveTempFile("consultationAttachmentsNotIncluded", notice).toString());
        } catch (IOException | DocumentException e) {
            throw new PDFGenerationException("The attachment omission notice could not be created", e);
        }
    }

    /**
     * Adds the page that names the attached labs the packet cannot draw, when there are any. The
     * receiver of a print or fax has no other way to learn that a lab was attached (issue #4693),
     * so a page that cannot be made fails the packet rather than leaving them out silently.
     */
    private void attachLabsNotIncludedNotice(List<String> labsNotIncluded, Locale locale,
                                             ArrayList<Object> pdfDocumentList) throws PDFGenerationException {
        if (labsNotIncluded.isEmpty()) {
            return;
        }
        try (ByteArrayOutputStream notice = new ByteArrayOutputStream()) {
            notice.write(ConsultationLabsNotIncluded.noticePage(labsNotIncluded, locale));
            Path noticePath = nioFileManager.saveTempFile("consultationLabsNotIncluded" + new Date().getTime(), notice);
            pdfDocumentList.add(noticePath.toString());
        } catch (IOException | DocumentException e) {
            throw new PDFGenerationException(
                    "The page naming the attached labs the consultation PDF cannot include could not be created", e);
        }
        logger.info("Consultation PDF names {} attached lab(s) it cannot include", labsNotIncluded.size());
    }

    /**
     * The check above authorizes the patient named by {@code demographicId}, but
     * {@code ConsultationPDFCreator} renders the consultation named by {@code reqId} (a raw
     * {@code reqId} request parameter taking precedence over the attribute). Tie the two together
     * before anything is rendered: the consultation must exist and belong to that patient, and a
     * {@code reqId} parameter, if present, must name the same consultation. Otherwise a mismatched
     * pair would render another patient's consultation under this patient's authorization.
     */
    private void requireConsultationOfPatient(LoggedInInfo loggedInInfo, HttpServletRequest request, String requestId,
                                              Integer ownerDemographicNo) {
        Integer consultationRequestId = parseAttachmentId(requestId);
        String requestIdParameter = request.getParameter("reqId");
        if (consultationRequestId == null
                || (requestIdParameter != null && !requestIdParameter.trim().equals(consultationRequestId.toString()))) {
            throw new SecurityException(MISSING_CONSULT_SECURITY_OBJECT);
        }
        ConsultationRequest consultation = consultationManager.getRequest(loggedInInfo, consultationRequestId);
        if (consultation == null || !ownerDemographicNo.equals(consultation.getDemographicId())) {
            throw new SecurityException(MISSING_CONSULT_SECURITY_OBJECT);
        }
    }

    /**
     * Renders a complete eForm with all attached documents as a single PDF.
     *
     * This method generates a comprehensive eForm package by rendering the eForm itself and all its
     * attachments (other eForms, eDocs, lab results, HRMs, and clinical forms) into a single
     * concatenated PDF document. This is typically used for printing, archiving, or electronic
     * transmission of complete electronic forms with supporting documentation.
     *
     * The method retrieves the form data ID (fdid) and demographic ID from request attributes,
     * renders the eForm, fetches all attached documents, renders each attachment to PDF,
     * and concatenates everything into a single document with flattened form fields.
     *
     * @param request HttpServletRequest the HTTP request containing fdid and demographicId attributes
     * @param response HttpServletResponse the HTTP response for output streaming
     * @return Path the file system path to the generated consolidated PDF file
     * @throws PDFGenerationException if an error occurs during rendering or concatenation
     */
    public Path renderEFormWithAttachments(HttpServletRequest request, HttpServletResponse response) throws PDFGenerationException {
        return renderEFormWithAttachments(request, response, null);
    }

    /**
     * Renders the eForm packet using exact approvals for any incomplete eForms it contains.
     */
    @Override
    public Path renderEFormWithAttachments(HttpServletRequest request, HttpServletResponse response,
            EFormRenderApproval approval) throws PDFGenerationException {
        return renderEFormPacket(request, response, approval).path();
    }

    /**
     * Renders the eForm packet and returns the merged completeness alongside it, for callers that
     * can show the reader what the render reported.
     */
    @Override
    public EformDataManager.EformPdfRender renderEFormPacketWithCompleteness(
            HttpServletRequest request, HttpServletResponse response, EFormRenderApproval approval)
            throws PDFGenerationException {
        return renderEFormPacket(request, response, approval);
    }

    /**
     * Renders an eForm packet to a temporary PDF for the fax confirmation workflow.
     *
     * <p>The caller owns the returned path and must either register an incomplete packet with
     * EFormRenderApprovalService.issueStagedFaxPreview(...) for session-bound cleanup, or delete
     * the file after the fax pipeline finishes with it.</p>
     *
     * @param request authenticated fax request carrying the eForm and demographic identifiers
     * @param response current response used while rendering supported packet attachments
     * @return temporary PDF path together with packet and per-form completeness metadata
     * @throws PDFGenerationException when the packet cannot be rendered or assembled
     * @since 2026-07-28
     */
    @Override
    public EformDataManager.EformPdfRender stageEFormPacketForFaxPreview(
            HttpServletRequest request, HttpServletResponse response, EFormRenderApproval approval) throws PDFGenerationException {
        if (approval == null) {
            throw new SecurityException("A staged fax preview requires an internal render approval");
        }
        return renderEFormPacket(request, response, approval);
    }

    /** Upper bound on PHI-safe console-error descriptions surfaced for a whole fax packet. */
    private static final int MAX_PACKET_CONSOLE_DETAILS = 10;

    private EformDataManager.EformPdfRender renderEFormPacket(HttpServletRequest request,
            HttpServletResponse response, EFormRenderApproval approval) throws PDFGenerationException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String fdid = (String) request.getAttribute("fdid");
        String demographicId = (String) request.getAttribute("demographicId");
        if (fdid == null || fdid.isBlank()) {
            throw new PDFGenerationException("eForm render request did not carry an fdid.");
        }
        int fdidValue;
        try {
            fdidValue = Integer.parseInt(fdid);
        } catch (NumberFormatException e) {
            throw new PDFGenerationException("eForm render request carried a non-numeric fdid.");
        }
        EFormData storedEform = eformDataManager.findByFdid(loggedInInfo, fdidValue);
        if (storedEform == null || storedEform.getDemographicId() == null) {
            throw new PDFGenerationException("eForm render request referenced an unknown fdid.");
        }
        String storedDemographicId = String.valueOf(storedEform.getDemographicId());
        if (demographicId != null && !storedDemographicId.equals(demographicId)) {
            throw new SecurityException("eForm demographic does not match fdid");
        }
        demographicId = storedDemographicId;
        request.setAttribute("demographicId", storedDemographicId);
        ArrayList<Object> pdfDocumentList = new ArrayList<>();
        long packetStartedNanos = System.nanoTime();
        try {
            EformDataManager.EformPdfRender primary =
                    eformDataManager.createEformPdfWithCompleteness(loggedInInfo, fdidValue, approval);
            long primaryRenderedNanos = System.nanoTime();
            Path eFormPath = primary.path();
            // Advisory conditions no longer withhold the document, so they would otherwise vanish on
            // this path. Merge every rendered eForm's report and hand it back for the caller to show.
            EFormRenderCompletenessReport packetCompleteness = primary.completeness();
            Map<Integer, EFormRenderCompletenessReport> formCompleteness =
                    new LinkedHashMap<>(primary.formCompleteness());
            List<String> severeConsoleDetails = new ArrayList<>();
            appendSevereConsoleDetails(severeConsoleDetails, primary.severeConsoleDetails());
            pdfDocumentList.add(eFormPath.toString());

            List<EFormData> attachedEForms = EFormUtil.listPatientEformsCurrentAttachedToEForm(fdid);
            List<EDoc> attachedEDocs = EDocUtil.listDocsAttachedToEForm(loggedInInfo, demographicId, fdid, EDocUtil.ATTACHED);
            CommonLabResultData labResultData = new CommonLabResultData();
            List<LabResultData> attachedLabs = labResultData.populateLabResultsDataEForm(loggedInInfo, demographicId, fdid, CommonLabResultData.ATTACHED);
            ArrayList<HashMap<String, ? extends Object>> attachedHRMs = eformDataManager.getHRMDocumentsAttachedToEForm(loggedInInfo, fdid, demographicId);
            List<EctFormData.PatientForm> attachedForms = eformDataManager.resolveFormsForPdf(loggedInInfo, fdid, demographicId);
            long attachmentsLocatedNanos = System.nanoTime();

            logger.debug("Rendering eForm with attachments: fdid={} eforms={} edocs={} labs={} hrms={} forms={}",
                    LogSafe.sanitize(fdid), attachedEForms.size(), attachedEDocs.size(), attachedLabs.size(),
                    attachedHRMs.size(), attachedForms.size());

            EFormPacketAttachments attached =
                    attachEFormPDFs(loggedInInfo, attachedEForms, pdfDocumentList, approval);
            packetCompleteness = packetCompleteness.merge(attached.completeness());
            formCompleteness.putAll(attached.formCompleteness());
            appendSevereConsoleDetails(severeConsoleDetails, attached.severeConsoleDetails());
            attachEDocPDFs(loggedInInfo, attachedEDocs, pdfDocumentList);
            attachLabPDFs(loggedInInfo, attachedLabs, pdfDocumentList);
            attachHRMPDFs(loggedInInfo, attachedHRMs, pdfDocumentList);
            attachFormPDFs(request, response, attachedForms, pdfDocumentList);
            long attachmentsRenderedNanos = System.nanoTime();

            Path result = preserveSingleEformPdfWhenUnattached(eFormPath, pdfDocumentList, demographicId);
            cleanupRenderedTempInputs(pdfDocumentList, result);
            long packetCompletedNanos = System.nanoTime();
            if (logger.isInfoEnabled()) {
                logger.info("eForm packet timing: fdid={} primaryRenderMs={} attachmentLookupMs={} "
                                + "attachmentRenderMs={} mergeMs={} totalMs={} attachments={}",
                        LogSafe.sanitize(fdid),
                        (primaryRenderedNanos - packetStartedNanos) / 1_000_000L,
                        (attachmentsLocatedNanos - primaryRenderedNanos) / 1_000_000L,
                        (attachmentsRenderedNanos - attachmentsLocatedNanos) / 1_000_000L,
                        (packetCompletedNanos - attachmentsRenderedNanos) / 1_000_000L,
                        (packetCompletedNanos - packetStartedNanos) / 1_000_000L,
                        attachedEForms.size() + attachedEDocs.size() + attachedLabs.size()
                                + attachedHRMs.size() + attachedForms.size());
            }
            return new EformDataManager.EformPdfRender(result, packetCompleteness,
                    Map.copyOf(formCompleteness), List.copyOf(severeConsoleDetails));
        } catch (PDFGenerationException | RuntimeException e) {
            cleanupRenderedTempInputs(pdfDocumentList, null);
            throw e;
        }
    }

    Path preserveSingleEformPdfWhenUnattached(Path eFormPath, List<Object> pdfDocumentList,
            String demographicNo) throws PDFGenerationException {
        if (pdfDocumentList.size() == 1 && eFormPath.toString().equals(pdfDocumentList.get(0))) {
            return eFormPath;
        }
        return concatPDF(new ArrayList<>(pdfDocumentList), demographicNo);
    }

    /**
     * Deletes the intermediate renderer temp inputs once they have been folded into {@code result}.
     * Two hard safety rules: never delete the returned {@code result} itself, and only ever delete a
     * file that lives under the CARLOS-owned application temp subtree
     * ({@link PathValidationUtils#isInApplicationTempDirectory}). The second rule makes it impossible
     * to delete a document-store edoc/lab/HRM file that was referenced (not copied) into the list —
     * so a stored patient document can never be removed by this cleanup. Best-effort only: the
     * scheduled ApplicationTempPurgeJob remains the backstop, so a failed delete never fails the render.
     */
    // PATH_TRAVERSAL_IN: deletion is gated by isInApplicationTempDirectory; only CARLOS-owned temp files are ever removed.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "deletion is gated by isInApplicationTempDirectory; only CARLOS-owned temp files are ever removed")
    private void cleanupRenderedTempInputs(List<Object> pdfDocumentList, Path result) {
        String resultPath = (result == null) ? null : result.toString();
        for (Object entry : pdfDocumentList) {
            if (!(entry instanceof String path)) {
                continue;
            }
            if (path.equals(resultPath)) {
                continue;
            }
            try {
                java.io.File file = new java.io.File(path);
                if (PathValidationUtils.isInApplicationTempDirectory(file)) {
                    Files.deleteIfExists(file.toPath());
                }
            } catch (RuntimeException | java.io.IOException e) {
                TEMP_CLEANUP_FAILURES.add(1);
                logger.error("event=eform_render_temp_cleanup_failure "
                        + "the scheduled temp purge is the backstop");
            }
        }
    }

    /**
     * Saves an eForm with all attachments as a permanent electronic document (eDoc).
     *
     * This method provides eForm archival functionality by rendering the eForm with all its
     * attachments as a PDF and saving it as a permanent eDoc in the document management system.
     * This is useful for creating immutable snapshots of eForms at specific points in time,
     * such as when submitting forms to external systems or archiving completed clinical assessments.
     *
     * @param request HttpServletRequest the HTTP request containing fdid and demographicId attributes
     * @param response HttpServletResponse the HTTP response for output streaming
     * @return Integer the unique document ID of the newly created eDoc
     * @throws PDFGenerationException if an error occurs during rendering or document creation
     */
    public Integer saveEFormAsEDoc(HttpServletRequest request, HttpServletResponse response) throws PDFGenerationException {
        return saveEFormAsEDoc(request, response, null);
    }

    /**
     * Archives the eForm packet as an eDoc, using an exact approval for a render the completeness
     * gate refused.
     */
    @Override
    public Integer saveEFormAsEDoc(HttpServletRequest request, HttpServletResponse response,
            EFormRenderApproval approval) throws PDFGenerationException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String fdid = (String) request.getAttribute("fdid");
        Path eFormPath = renderEFormWithAttachments(request, response, approval);
        String demographicId = (String) request.getAttribute("demographicId");
        return eformDataManager.saveEFormWithAttachmentsAsEDoc(loggedInInfo, fdid, demographicId, eFormPath);
    }

    /**
     * Converts a PDF document to Base64-encoded string for electronic transmission.
     *
     * This method reads a PDF file from the file system and encodes it as a Base64 string,
     * which is suitable for embedding in JSON/XML payloads, transmitting via web services,
     * or storing in text-based databases. This is commonly used for integration with external
     * healthcare systems such as provincial eReferral platforms or health information exchanges.
     *
     * @param renderedDocument Path the file system path to the PDF document to encode
     * @return String the Base64-encoded representation of the PDF file, or empty string if path is null
     * @throws PDFGenerationException if an error occurs while reading the PDF file
     */
    public String convertPDFToBase64(Path renderedDocument) throws PDFGenerationException {
        String base64 = "";
        if (renderedDocument == null) {
            return base64;
        }
        try {
            byte[] bytes = Files.readAllBytes(renderedDocument);
            base64 = Base64.getEncoder().encodeToString(bytes);
        } catch (IOException e) {
            throw new PDFGenerationException("An error occurred while processing the PDF file", e);
        }
        return base64 != null ? base64 : "";
    }

    private Path renderDocument(LoggedInInfo loggedInInfo, HttpServletRequest request, HttpServletResponse response,
            DocumentType documentType, Integer documentId, EFormRenderApproval approval) throws PDFGenerationException {
        Path path = null;
        switch (documentType) {
            case DOC:
                path = documentManager.renderDocument(loggedInInfo, String.valueOf(documentId));
                break;
            case LAB:
                path = labManager.renderLab(loggedInInfo, documentId);
                break;
            case EFORM:
                path = eformDataManager.createEformPDF(loggedInInfo, documentId, approval);
                break;
            case HRM:
                path = HRMUtil.renderHRM(loggedInInfo, documentId);
                break;
            case FORM:
                path = formsManager.renderForm(request, response, null);
                break;
            default:
                break;
        }
        return path;
    }

    private void attachEFormPDFs(LoggedInInfo loggedInInfo, List<EFormData> attachedEForms, ArrayList<Object> pdfDocumentList) throws PDFGenerationException {
        attachEFormPDFs(loggedInInfo, attachedEForms, pdfDocumentList, null);
    }

    /**
     * @return the merged completeness of every attached eForm, so an advisory condition on an
     *         attachment is not silently dropped from the packet the clinician receives
     */
    private EFormPacketAttachments attachEFormPDFs(LoggedInInfo loggedInInfo,
            List<EFormData> attachedEForms, ArrayList<Object> pdfDocumentList,
            EFormRenderApproval approval) throws PDFGenerationException {
        EFormRenderCompletenessReport merged = EFormRenderCompletenessReport.complete();
        Map<Integer, EFormRenderCompletenessReport> formCompleteness = new LinkedHashMap<>();
        List<String> severeConsoleDetails = new ArrayList<>();
        for (EFormData eForm : attachedEForms) {
            EformDataManager.EformPdfRender rendered =
                    eformDataManager.createEformPdfWithCompleteness(loggedInInfo, eForm.getId(), approval);
            merged = merged.merge(rendered.completeness());
            formCompleteness.putAll(rendered.formCompleteness());
            appendSevereConsoleDetails(severeConsoleDetails, rendered.severeConsoleDetails());
            pdfDocumentList.add(rendered.path().toString());
        }
        return new EFormPacketAttachments(merged, Map.copyOf(formCompleteness),
                List.copyOf(severeConsoleDetails));
    }

    /**
     * Merge one render's PHI-safe console-error descriptions into the packet's running list,
     * de-duplicating and capping the total. These are display-only strings for the
     * informed-override screen; they are never part of the completeness digest.
     */
    private static void appendSevereConsoleDetails(List<String> into, List<String> from) {
        if (from == null || from.isEmpty()) {
            return;
        }
        for (String detail : from) {
            if (into.size() >= MAX_PACKET_CONSOLE_DETAILS) {
                return;
            }
            if (detail != null && !detail.isBlank() && !into.contains(detail)) {
                into.add(detail);
            }
        }
    }

    private record EFormPacketAttachments(EFormRenderCompletenessReport completeness,
            Map<Integer, EFormRenderCompletenessReport> formCompleteness,
            List<String> severeConsoleDetails) {
    }

    private void attachEDocPDFs(LoggedInInfo loggedInInfo, List<EDoc> attachedEDocs, ArrayList<Object> pdfDocumentList) throws PDFGenerationException {
        for (EDoc eDoc : attachedEDocs) {
            Path path = documentManager.renderDocument(loggedInInfo, eDoc);
            pdfDocumentList.add(path.toString());
        }
    }

    void attachLabPDFs(LoggedInInfo loggedInInfo, List<LabResultData> attachedLabs, ArrayList<Object> pdfDocumentList) throws PDFGenerationException {
        for (LabResultData lab : attachedLabs) {
            if (lab.isAttachmentUnavailable()) {
                throw new PDFGenerationException("A lab attachment is unavailable or has an unresolved source. Select it again before printing.");
            }
            if (!LabResultData.HL7TEXT.equals(lab.getLabType())) {
                throw new PDFGenerationException("This lab source cannot be included in a PDF packet. Print it from its source-specific lab viewer.");
            }
            Path path = renderDocument(loggedInInfo, DocumentType.LAB, Integer.parseInt(lab.getSegmentID()));
            pdfDocumentList.add(path.toString());
        }
    }

    private void attachHRMPDFs(LoggedInInfo loggedInInfo, ArrayList<HashMap<String, ? extends Object>> attachedHRMs, ArrayList<Object> pdfDocumentList) throws PDFGenerationException {
        for (HashMap<String, ?> hrm : attachedHRMs) {
            Path path = renderDocument(loggedInInfo, DocumentType.HRM, (Integer) hrm.get("id"));
            pdfDocumentList.add(path.toString());
        }
    }

    private void attachFormPDFs(HttpServletRequest request, HttpServletResponse response, List<EctFormData.PatientForm> attachedForms, ArrayList<Object> pdfDocumentList) throws PDFGenerationException {
        for (EctFormData.PatientForm form : attachedForms) {
            Path path = formsManager.renderForm(request, response, form);
            pdfDocumentList.add(path.toString());
        }
    }

    private String getDisplayLabName(LabResultData labResultData) {
        String label = labResultData.getLabel() != null ? labResultData.getLabel() : "";
        String discipline = labResultData.getDiscipline() != null ? labResultData.getDiscipline() : "";
        String labTitle = !"".equals(label) ? label.substring(0, Math.min(label.length(), 40)) : discipline.substring(0, Math.min(discipline.length(), 40));
        return StringUtils.isNullOrEmpty(labTitle) ? "UNLABELLED" : labTitle;
    }

    /**
     * Flattens all form fields in a PDF document to prevent further editing.
     *
     * This method processes a PDF file containing interactive form fields (AcroForm) and flattens
     * them by converting the fields into static content. Flattening ensures that form data cannot
     * be modified after generation and provides consistent rendering across different PDF viewers
     * and platforms. This is particularly important for healthcare documents that must maintain
     * data integrity and comply with record-keeping regulations.
     *
     * <p>When the document carries an AcroForm the file is replaced with the flattened version,
     * written to a sibling temp file and atomically moved over the original (never {@code save()}
     * onto the live backing file). When there is no AcroForm the file is deliberately left
     * byte-for-byte untouched (see the inline note below).</p>
     *
     * @param pdfPath Path the file system path to the PDF document to flatten
     * @throws PDFGenerationException if an error occurs while loading, processing, or saving the PDF file
     */
    public void flattenPDFFormFields(Path pdfPath) throws PDFGenerationException {
        Path flattenedTemp = null;
        try (PDDocument document = Loader.loadPDF(pdfPath.toFile())) {
            PDAcroForm acroForm = document.getDocumentCatalog().getAcroForm();
            if (acroForm == null) {
                // Nothing to flatten — and, critically, do NOT rewrite the file: PDFBox loads from
                // the file lazily, and save() onto the SAME path the open document is still backed
                // by overwrites streams it has not yet read. That self-clobber corrupted the
                // browser-rendered eForm page of every merged PDF (its embedded subset font program
                // was destroyed, leaving glyph-shifted, unextractable text for PDF parsers).
                return;
            }
            acroForm.flatten();
            // Save to a SIBLING temp file, then atomically move it over the original. This never
            // save()s onto the live backing file (the self-clobber above), never truncates the input
            // in place (a save/IO failure mid-write would otherwise destroy a valid merged PDF), and
            // streams to disk instead of holding a second full in-heap copy of a possibly-large
            // merged packet. document.save() fully reads every referenced stream before returning, so
            // moving the backing file afterward is safe while the document is still open.
            flattenedTemp = pdfPath.resolveSibling(pdfPath.getFileName() + ".flatten.tmp");
            document.save(flattenedTemp.toFile());
            try {
                Files.move(flattenedTemp, pdfPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(flattenedTemp, pdfPath, StandardCopyOption.REPLACE_EXISTING);
            }
            flattenedTemp = null;
        } catch (IOException e) {
            logger.warn("PDF form flattening failed: type={}", e.getClass().getName());
            throw new PDFGenerationException("Unable to flatten PDF form fields.");
        } finally {
            if (flattenedTemp != null) {
                try {
                    Files.deleteIfExists(flattenedTemp);
                } catch (IOException cleanupFailure) {
                    // Best-effort cleanup on a failed move; the original file is intact. Log it (basename
                    // only) so an orphaned flatten temp is recorded rather than silently left on disk.
                    logger.warn("Could not remove orphaned flatten temp file");
                }
            }
        }
    }
}
