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


package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.utility.DateTimeFormatUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocUtil;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentStorageName;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.util.List;
import java.util.*;

import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Changes stored documents and files incoming ones.
 *
 * @see IncomingDocUtil
 * @since 2008-09-10
 */
@Controller
public class ManageDocumentController {

    private static final String DEMOGRAPHIC_MODULE = "demographic";
    private static final ObjectMapper objectMapper = new ObjectMapper();

    private final Logger log = MiscUtils.getLogger();

    private final DocumentDao documentDao;
    private final QueueDao queueDao;
    private final CtlDocumentDao ctlDocumentDao;
    private final ProviderInboxRoutingDao providerInboxRoutingDAO;
    private final SecurityInfoManager securityInfoManager;
    private final DemographicDao demographicDao;
    private final DemographicMergedDao demographicMergedDao;
    private final DocumentAssignmentHistory documentAssignmentHistory;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final PlatformTransactionManager platformTransactionManager;
    private final SecRoleDao secRoleDao;
    private final ProgramManager2 programManager2;
    private final CaseManagementManager caseManagementManager;

    public ManageDocumentController(DocumentDao documentDao,
            QueueDao queueDao,
            CtlDocumentDao ctlDocumentDao,
            ProviderInboxRoutingDao providerInboxRoutingDAO,
            SecurityInfoManager securityInfoManager,
            DemographicDao demographicDao,
            DemographicMergedDao demographicMergedDao,
            DocumentAssignmentHistory documentAssignmentHistory,
            PatientLabRoutingDao patientLabRoutingDao,
            PlatformTransactionManager platformTransactionManager,
            SecRoleDao secRoleDao,
            ProgramManager2 programManager2,
            CaseManagementManager caseManagementManager) {
        this.documentDao = documentDao;
        this.queueDao = queueDao;
        this.ctlDocumentDao = ctlDocumentDao;
        this.providerInboxRoutingDAO = providerInboxRoutingDAO;
        this.securityInfoManager = securityInfoManager;
        this.demographicDao = demographicDao;
        this.demographicMergedDao = demographicMergedDao;
        this.documentAssignmentHistory = documentAssignmentHistory;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.platformTransactionManager = platformTransactionManager;
        this.secRoleDao = secRoleDao;
        this.programManager2 = programManager2;
        this.caseManagementManager = caseManagementManager;
    }

    private static final String DOCUMENT_DIR = CarlosProperties.getInstance().getDocumentDirectory();

    // Canonical incoming-document queue subdirectories. Kept in sync with the allowlist
    // enforced by IncomingDocUtil.getIncomingDocumentFilePath.
    private static final Set<String> ALLOWED_INCOMING_QUEUE_DIRS = Set.of("Fax", "Mail", "File", "Refile");
    private static final int MAX_INCOMING_DOCUMENT_MOVE_ATTEMPTS = 1000;

    /**
     * Saves the description, the type and the date of a document, sends it to providers and files it to a patient. The
     * answer is JSON with the number of the patient, and so is a refusal.
     */
    @PostMapping("/documentManager/ManageDocumentUpdate")
    @RequiresSignIn("checks _edoc for the patients of the document and answers a refusal as JSON")
    public void documentUpdateAjax(HttpServletRequest request, HttpServletResponse response) {
        MetadataUpdate result;
        try { result = updateStoredMetadata(request); }
        catch (RuntimeException failure) { writeMetadataFailure(request, response,
                failure, request.getParameter("documentId")); return; }
        ObjectNode jsonObject = objectMapper.createObjectNode().put("success", true).put("accepted", true)
                .put("document", Integer.parseInt(result.documentId()));
        if (result.patient() == null) jsonObject.putNull("patientId");
        else jsonObject.put("patientId", result.patient());
        try {
            response.setContentType("application/json;charset=UTF-8");
            // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- JSON response; patientId is a validated numeric identifier or null
            response.getOutputStream().write(jsonObject.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            MiscUtils.getLogger().error("IOException writing JSON response in documentUpdateAjax", e);
            if (!response.isCommitted()) response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    /** Checks the rights for the document itself and serializes routing on its row. */
    private MetadataUpdate updateStoredMetadata(HttpServletRequest request) {
        String documentId = singleMetadataParameter(request, "documentId");
        String alias = singleMetadataParameter(request, "doc_no");
        if (documentId == null || documentId.isEmpty()) documentId = alias;
        else if (alias != null && !alias.equals(documentId)) throw new SecurityException("Conflicting document selection");
        if (!IncomingDocumentCapacityResponse.positiveId(documentId)) throw new SecurityException("Invalid document selection");
        String destination = singleMetadataParameter(request, "demog");
        if (destination != null && destination.isEmpty()) destination = null;
        if (destination != null && !"0".equals(destination) && !"-1".equals(destination)
                && !IncomingDocumentCapacityResponse.positiveId(destination)) throw new SecurityException("Invalid patient selection");
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
        IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, documentId);
        // Stored trimmed, as every other description writer (EDoc) stores it. document.docdesc
        // holds Document.DESCRIPTION_MAX_LENGTH characters and the packaged database cuts a longer
        // description off without an error, so the whole save is refused before the transaction:
        // no routing, audit row, metadata or patient link is written.
        String typedDescription = request.getParameter("documentDescription");
        String description = typedDescription == null ? null : typedDescription.trim();
        if (!Document.descriptionFits(description)) throw new DescriptionTooLongException();
        Date observation = typedObservationDate(request.getParameter("observationDate"));
        if (observation == null) throw new ObservationDateInvalidException();
        String sourceId = documentId;
        String requestedPatient = destination;
        String filedPatient = singleMetadataParameter(request, "filedPatient");
        if (filedPatient != null && !"0".equals(filedPatient)
                && !IncomingDocumentCapacityResponse.positiveId(filedPatient)) {
            throw new SecurityException("Invalid source chart");
        }
        return metadataTransaction(() -> {
            Document document = documentDao.findForPageMutation(Integer.parseInt(sourceId));
            if (document == null) throw new SecurityException("Document is not available");
            // Recheck after waiting for another metadata/page operation's row lock.
            IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, sourceId);
            CtlDocument primary = ctlDocumentDao.getCtrlDocument(Integer.parseInt(sourceId));
            if (filedPatient != null) {
                // Uploads and received faxes without a patient are stored with module_id -1,
                // the viewer posts "no patient yet" as 0.
                Integer owner = primary != null && primary.isDemographicDocument()
                        ? primary.getId().getModuleId() : null;
                String current = owner != null && owner > 0 ? String.valueOf(owner) : "0";
                if (!current.equals(filedPatient) && !current.equals(requestedPatient)) {
                    throw new jakarta.persistence.OptimisticLockException("The document's patient has changed");
                }
            }
            String patient = authorizedMetadataPatient(info, primary, requestedPatient);
            String[] providers = validatedMetadataProviders(request);
            // No audit, metadata, routing or note write precedes all authorization checks.
            LogAction.addLogStrict(info, LogConst.UPDATE, LogConst.CON_DOCUMENT, sourceId, patient, "Document metadata updated");
            if (providers.length > 0) {
                for (String provider : new LinkedHashSet<>(Arrays.asList(providers))) {
                    providerInboxRoutingDAO.addToProviderInboxStrict(provider, Integer.parseInt(sourceId), LabResultData.DOCUMENT);
                }
                if (!providerInboxRoutingDAO.removeLinkFromDocument("DOC", Integer.parseInt(sourceId), "0")) {
                    throw new IllegalStateException("Unassigned provider cleanup was not confirmed");
                }
            }
            document.setDocdesc(description);
            // A viewer that does not offer the stored type posts a blank one, which is not a request to clear it.
            String type = request.getParameter("docType");
            if (type != null && !type.isBlank()) document.setDoctype(type);
            document.setObservationdate(observation);
            documentDao.merge(document);
            if (patient != null) routeMetadataPatient(info, document, primary, Integer.parseInt(patient));
            return new MetadataUpdate(sourceId, patient);
        });
    }

    private String authorizedMetadataPatient(LoggedInInfo info, CtlDocument primary, String requestedPatient) {
        String patient = IncomingDocumentCapacityResponse.positiveId(requestedPatient) ? requestedPatient : null;
        if (primary != null && !primary.isDemographicDocument() && patient != null) {
            // Provider viewers echo their module ID as demog; it is not a patient ID.
            if (!("provider".equals(primary.getId().getModule()) || "providers".equals(primary.getId().getModule()))
                    || !patient.equals(String.valueOf(primary.getId().getModuleId()))) {
                throw new SecurityException("Patient selection does not match document module");
            }
            return null;
        }
        if (patient != null) {
            IncomingDocumentCapacityResponse.requirePatientDocumentWriteAccess(securityInfoManager, info, patient);
            int destination = Integer.parseInt(patient);
            // Merges take this same patient-row lock before retiring the chart. Inactive charts
            // remain selectable when the viewer's active-only filter is cleared.
            if (!demographicDao.lockForMerge(destination)
                    || !demographicMergedDao.findCurrentByDemographicNo(destination).isEmpty()) {
                throw new IllegalArgumentException("The selected patient chart is no longer available");
            }
        }
        return patient;
    }

    private String[] validatedMetadataProviders(HttpServletRequest request) {
        String[] providers = request.getParameterValues("flagproviders");
        if (providers == null) return new String[0];
        for (String provider : providers) {
            if (provider == null || !provider.matches("[a-zA-Z0-9_-]+")) throw new SecurityException("Invalid provider selection");
        }
        return providers;
    }

    private void routeMetadataPatient(LoggedInInfo info, Document document, CtlDocument primary, int target) {
        int documentId = document.getDocumentNo();
        List<CtlDocument> links = ctlDocumentDao.findByDocumentNoAndModule(documentId, DEMOGRAPHIC_MODULE);
        Set<Integer> owners = new HashSet<>();
        for (CtlDocument link : links) owners.add(link.getId().getModuleId());
        boolean newAssignment = !owners.contains(target);
        if (newAssignment && owners.stream().filter(id -> id != null && id > 0).count() > 1) {
            // The form has no source selector for an explicitly shared document.
            throw new IllegalArgumentException("Select a single source chart before moving this document");
        }
        Set<Integer> formerPatients = new TreeSet<>();
        if (newAssignment) {
            replaceMetadataPatientLinks(documentId, target, primary, links, formerPatients);
            owners.clear();
            owners.add(target);
        }

        reconcileMetadataRoutes(info, documentId, target, owners, formerPatients);
        if (newAssignment || !formerPatients.isEmpty()) {
            documentAssignmentHistory.record(info, document, formerPatients, target, newAssignment);
        }
    }

    private void replaceMetadataPatientLinks(int documentId, int target, CtlDocument primary,
                                             List<CtlDocument> links, Set<Integer> formerPatients) {
        CtlDocument replacement = new CtlDocument();
        replacement.setId(new CtlDocumentPK(DEMOGRAPHIC_MODULE, target, documentId));
        replacement.setStatus(primary == null ? "A" : primary.getStatus());
        ctlDocumentDao.persist(replacement);
        for (CtlDocument old : links) {
            Integer owner = old.getId().getModuleId();
            if (owner != null && owner > 0) formerPatients.add(owner);
            if (!ctlDocumentDao.remove(old.getId())) throw new IllegalStateException("Document ownership changed");
        }
    }

    private void reconcileMetadataRoutes(LoggedInInfo info, int documentId, int target,
                                         Set<Integer> owners, Set<Integer> formerPatients) {
        Set<Integer> routed = new HashSet<>();
        for (PatientLabRouting route : patientLabRoutingDao.findByLabNoAndLabTypeForUpdate(documentId, LabResultData.DOCUMENT)) {
            Integer owner = route.getDemographicNo();
            if (owners.contains(owner) && routed.add(owner)) continue;
            if (owner != null && owner > 0 && !owners.contains(owner)) {
                IncomingDocumentCapacityResponse.requirePatientDocumentWriteAccess(securityInfoManager, info, owner.toString());
                formerPatients.add(owner);
            }
            patientLabRoutingDao.remove(route);
        }
        if (!routed.contains(target)) {
            PatientLabRouting route = new PatientLabRouting();
            route.setDemographicNo(target);
            route.setLabNo(documentId);
            route.setLabType(LabResultData.DOCUMENT);
            patientLabRoutingDao.persist(route);
        }
    }

    private String singleMetadataParameter(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        if (values == null) return null;
        if (values.length != 1) throw new SecurityException("Ambiguous document update selection");
        return values[0];
    }

    private record MetadataUpdate(String documentId, String patient) { }

    /**
     * A typed description longer than {@code document.docdesc}. Thrown before the metadata
     * transaction starts, so the refusal is never an accepted write; answered with 400 and the
     * localized {@code dms.error.descriptionTooLong} text the viewer and inbox pages show.
     */
    private static final class DescriptionTooLongException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        DescriptionTooLongException() { super("Document description is longer than its column"); }
    }

    /** An observation date that is missing or not a calendar day; refused as the long description is. */
    private static final class ObservationDateInvalidException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        ObservationDateInvalidException() { super("Observation date is missing or is not a calendar day"); }
    }

    /**
     * Reads the observation date of the document forms, a free text box that takes dashes or slashes.
     *
     * @param typed String the submitted text; may be {@code null}
     * @return Date the start of that day, or {@code null} when nothing was typed or no such day exists
     */
    private static Date typedObservationDate(String typed) {
        try {
            return DateTimeFormatUtils.getDateFromString(Objects.toString(typed, "").trim().replace('/', '-'));
        } catch (IllegalStateException notACalendarDay) {
            return null;
        }
    }

    private static final class MetadataWriteFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final boolean accepted;
        MetadataWriteFailure(RuntimeException cause, boolean accepted) { super("Document update failed", cause); this.accepted = accepted; }
    }

    private <T> T metadataTransaction(java.util.function.Supplier<T> mutation) {
        org.springframework.transaction.support.TransactionTemplate transaction = new org.springframework.transaction.support.TransactionTemplate(
                platformTransactionManager);
        transaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        int[] completion = {-1}; // No callback yet means no mutation; unknown completion must prohibit replay.
        try {
            return Objects.requireNonNull(transaction.execute(status -> {
                completion[0] = org.springframework.transaction.support.TransactionSynchronization.STATUS_UNKNOWN;
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override public void afterCompletion(int result) { completion[0] = result; }
                        });
                return mutation.get();
            }), "Document transaction did not return a result");
        } catch (RuntimeException failure) {
            throw new MetadataWriteFailure(failure, completion[0] != -1
                    && completion[0] != org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
        }
    }

    private void writeMetadataFailure(HttpServletRequest request, HttpServletResponse response,
            RuntimeException failure, String documentId) {
        boolean accepted = failure instanceof MetadataWriteFailure write && write.accepted;
        Throwable cause = failure instanceof MetadataWriteFailure ? failure.getCause() : failure;
        int status = metadataFailureStatus(accepted, cause);
        ObjectNode data = objectMapper.createObjectNode().put("success", false).put("accepted", accepted).put("retryable", false)
                .put("error", accepted ? "Document outcome is unconfirmed; do not submit again" : "Document update was refused");
        if (cause instanceof DescriptionTooLongException) {
            // The user can correct this in the form: say so in their language.
            data.put("descriptionTooLong", true).put("error", ResourceBundle.getBundle("oscarResources", request.getLocale())
                    .getString("dms.error.descriptionTooLong"));
        } else if (cause instanceof ObservationDateInvalidException) {
            data.put("observationDateInvalid", true).put("error", ResourceBundle.getBundle("oscarResources", request.getLocale())
                    .getString("dms.error.observationDateInvalid"));
        }
        if (IncomingDocumentCapacityResponse.positiveId(documentId)) data.put("document", Integer.parseInt(documentId));
        try {
            response.setStatus(status); response.setContentType("application/json;charset=UTF-8");
            response.getOutputStream().write(data.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException writeFailure) {
            log.error("Could not report document update outcome: {}", LogSafe.exceptionTrace(writeFailure));
        }
    }

    private static int metadataFailureStatus(boolean accepted, Throwable cause) {
        if (accepted) return HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        if (cause instanceof SecurityException) return HttpServletResponse.SC_FORBIDDEN;
        if (cause instanceof jakarta.persistence.OptimisticLockException) return HttpServletResponse.SC_CONFLICT;
        if (cause instanceof IllegalArgumentException) return HttpServletResponse.SC_BAD_REQUEST;
        return HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
    }

    /**
     * Removes a provider's inbox routing link from a document and returns the remaining
     * linked providers as a JSON response.
     *
     */
    @PostMapping("/documentManager/ManageDocumentRemoveProviderLink")
    @RequiresSignIn("checks _edoc for the patients of the document and answers a refusal as JSON")
    public void removeLinkFromDocument(HttpServletRequest request, HttpServletResponse response) {
        String docId = request.getParameter("docId");
        ObjectNode jsonObject;
        try {
            String docType = singleMetadataParameter(request, "docType");
            String selectedId = singleMetadataParameter(request, "docId");
            String providerNo = singleMetadataParameter(request, "providerNo");
            if (!"DOC".equals(docType) || !IncomingDocumentCapacityResponse.positiveId(selectedId)
                    || providerNo == null || !providerNo.matches("[a-zA-Z0-9_-]+")) {
                throw new SecurityException("Invalid document provider selection");
            }
            LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
            IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, selectedId);
            jsonObject = metadataTransaction(() -> {
                int number = Integer.parseInt(selectedId);
                if (documentDao.findForPageMutation(number) == null) throw new SecurityException("Document is not available");
                IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, selectedId);
                if (!providerInboxRoutingDAO.removeLinkFromDocument("DOC", number, providerNo)) {
                    throw new IllegalStateException("Provider unlink was not confirmed");
                }
                ObjectNode data = objectMapper.createObjectNode().put("success", true).put("accepted", true).put("document", number);
                // Unlink preserves the routing audit row with status X. Match the viewer's
                // active-provider list instead of reporting that retained row as still linked.
                data.set("linkedProviders", objectMapper.valueToTree(providerInboxRoutingDAO.getProvidersWithRoutingForDocument("DOC", number)
                        .stream().filter(link -> !"X".equals(link.getStatus())).toList()));
                return data;
            });
        } catch (RuntimeException failure) {
            writeMetadataFailure(request, response, failure, docId);
            return;
        }
        try {
            response.setContentType("application/json;charset=UTF-8");
            response.getOutputStream().write(jsonObject.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            MiscUtils.getLogger().error("IOException writing JSON response in removeLinkFromDocument", e);
            if (!response.isCommitted()) response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    /** Copies a stored document into the folder of a queue, from where it is filed again. The answer has no content. */
    @PostMapping("/documentManager/ManageDocumentRefile")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public void refileDocumentAjax(HttpServletRequest request, HttpServletResponse response) {

        String documentId = request.getParameter("documentId");
        String queueId = request.getParameter("queueId");

        int parsedDocumentId = parsePositiveInteger(documentId);
        int parsedQueueId = parsePositiveInteger(queueId);
        if (parsedDocumentId < 1 || parsedQueueId < 1) {
            try {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid documentId or queueId");
            } catch (IOException e) {
                log.error("Unable to send invalid refile request response: {}", LogSafe.exceptionTrace(e));
            }
            return;
        }

        IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager,
                LoggedInInfo.getLoggedInInfoFromSession(request), queueId);
        IncomingDocumentCapacityResponse.requireRefileSourceAccess(securityInfoManager,
                LoggedInInfo.getLoggedInInfoFromSession(request), parsedDocumentId);

        Document targetDocument = documentDao.find(parsedDocumentId);
        if (targetDocument == null
                || targetDocument.getDocfilename() == null
                || targetDocument.getDocfilename().trim().isEmpty()
                || queueDao.find(parsedQueueId) == null) {
            try {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "document or queue not found");
            } catch (IOException e) {
                log.error("Unable to send missing refile target response: {}", LogSafe.exceptionTrace(e));
            }
            return;
        }

        try {
            EDocUtil.refileDocument(documentId, queueId);
        } catch (SecurityException e) {
            throw e;
        } catch (Exception e) {
            // Do not log the exception itself: file-system exception messages can include
            // document filenames or paths. Validated numeric IDs and the type are sufficient.
            log.error("Failed to refile document {} to queue {} ({})",
                    LogSafe.sanitize(documentId), LogSafe.sanitize(queueId),
                    e.getClass().getSimpleName()); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs
            if (!response.isCommitted()) {
                try {
                    response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                            "Unable to refile document");
                } catch (IOException ioe) {
                    log.error("Unable to send refile failure response: {}", LogSafe.exceptionTrace(ioe));
                }
            }
        }
    }

    private static int parsePositiveInteger(String value) {
        if (value == null || !value.matches("[1-9][0-9]*")) {
            return -1;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Creates a case management note recording that a document was filed or updated
     * for a patient. The note is signed by the system user ("-1") and linked to the
     * document via a {@link CaseManagementNoteLink}.
     *
     * @param request HttpServletRequest the current request for session access
     * @param docDesc String the document description to include in the note text
     * @param demog String the patient demographic number
     * @param documentId String the document ID to link the note to
     */
    private void saveDocNote(final HttpServletRequest request, String docDesc, String demog, String documentId) {

        Date now = EDocUtil.getDmsDateTimeAsDate();
        // String docDesc=d.getDocdesc();
        CaseManagementNote cmn = new CaseManagementNote();
        cmn.setUpdate_date(now);
        cmn.setObservation_date(now);
        cmn.setDemographic_no(demog);
        HttpSession se = request.getSession();
        String user_no = (String) se.getAttribute("user"); // NOSONAR javabugs:S2259 - getSession() never returns null
        String prog_no = new EctProgram(se).getProgram(user_no);
        cmn.setProviderNo("-1"); // set the providers no to be -1 so the editor appear as 'System'.
        Provider provider = EDocUtil.getProvider(user_no);
        String provFirstName = "";
        String provLastName = "";
        if (provider != null) {
            provFirstName = provider.getFirstName();
            provLastName = provider.getLastName();
        }
        String strNote = "Document" + " " + docDesc + " " + "created at " + now + " by " + provFirstName + " " + provLastName + ".";

        // String strNote="Document"+" "+docDesc+" "+ "created at "+now+".";
        cmn.setNote(strNote);
        cmn.setSigned(true);
        cmn.setSigning_provider_no("-1");
        cmn.setProgram_no(prog_no);

        SecRole doctorRole = secRoleDao.findByName("doctor");
        cmn.setReporter_caisi_role(doctorRole.getId().toString());

        cmn.setReporter_program_team("0");
        cmn.setLocked(false);
        cmn.setHistory(strNote);
        cmn.setPosition(0);

        Long note_id = caseManagementManager.saveNoteSimpleReturnID(cmn);
        // Debugging purposes on the live server
        MiscUtils.getLogger().info("Document Note ID: {}", note_id);

        // Add a noteLink to casemgmt_note_link
        CaseManagementNoteLink cmnl = new CaseManagementNoteLink();
        cmnl.setTableName(CaseManagementNoteLink.DOCUMENT);
        cmnl.setTableId(Long.parseLong(documentId));
        cmnl.setNoteId(note_id);
        EDocUtil.addCaseMgmtNoteLink(cmnl);
    }

    /*
     * private void savePatientLabRouting(String demog, String docId, String docType){ CommonLabResultData.updatePatientLabRouting(docId, demog, docType); }
     */

    /**
     * Files an incoming document: moves the PDF into the store, records it, sends it to the chosen providers, links it to
     * the patient and writes a note in the chart. Refused before anything is moved: a request without rights, a document
     * that has changed since it was shown, and fields that cannot be stored.
     */
    @PostMapping("/documentManager/ManageDocumentAddIncoming")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public void addIncomingDocument(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String pdfDir = request.getParameter("pdfDir");
        String pdfName = request.getParameter("pdfName");
        String demographic_no = request.getParameter("demog");
        String observationDate = request.getParameter("observationDate");
        String documentDescription = java.util.Objects.toString(request.getParameter("documentDescription"), "");
        String docType = request.getParameter("docType");
        String docClass = request.getParameter("docClass");
        String docSubClass = request.getParameter("docSubClass");
        String[] flagproviders = request.getParameterValues("flagproviders");
        String queueId1 = request.getParameter("queueId");
        
        // Patient-specific denial wins before inspecting any queued document.
        if (!IncomingDocumentCapacityResponse.positiveId(demographic_no)) {
            throw new IllegalArgumentException("A valid patient is required to file the document.");
        }
        int incomingPatientNo = Integer.parseInt(demographic_no);
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requireIncomingPatientAccess(loggedInInfo, incomingPatientNo);
        IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, queueId1);

        // Validate input parameters to prevent path traversal
        if (queueId1 == null || pdfDir == null || pdfName == null) {
            throw new IllegalArgumentException("Invalid parameters");
        }
        
        // Validate queueId and pdfDir to prevent directory traversal
        if (queueId1.contains("..") || queueId1.contains("/") || queueId1.contains("\\") ||
            pdfDir.contains("..") || pdfDir.contains("/") || pdfDir.contains("\\")) {
            log.warn("Invalid incoming document directory parameters rejected");
            throw new SecurityException("Invalid directory parameters");
        }

        // Restrict pdfDir to the canonical incoming queue subdirectories. Canonical-path
        // containment alone only bounds the move to the incoming root; without this
        // allowlist an _edoc writer could file documents out of any other single-segment
        // subdirectory under the queue (e.g. *_deleted/archive dirs). This mirrors the
        // restriction enforced by IncomingDocUtil.getIncomingDocumentFilePath.
        if (!ALLOWED_INCOMING_QUEUE_DIRS.contains(pdfDir)) {
            log.warn("Invalid incoming document directory parameters rejected");
            throw new SecurityException("Invalid directory parameters");
        }

        // document.docdesc holds Document.DESCRIPTION_MAX_LENGTH characters and the packaged
        // database cuts a longer description off without an error. Measured as EDoc stores it
        // (trimmed) and refused before the queued file is read, moved or filed.
        if (!Document.descriptionFits(documentDescription.trim())) {
            IncomingDocumentCapacityResponse.filingDescriptionTooLong(request, response);
            return;
        }
        // The chart lists documents by this date, so one without a readable date is not filed.
        Date obDate = typedObservationDate(observationDate);
        if (obDate == null) {
            IncomingDocumentCapacityResponse.filingObservationDateInvalid(request, response);
            return;
        }

        // The category may have been retired since the filing form was opened.
        if (docType == null || docType.isBlank() || !EDocUtil.getIncomingDocTypes().contains(docType)) {
            IncomingDocumentCapacityResponse.filingDocumentTypeInvalid(request, response);
            return;
        }

        String incomingDocDir = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        File incomingDir = validateConfiguredDocumentDirectory(incomingDocDir, "INCOMINGDOCUMENT_DIR");

        String sourcePdfName = validateIncomingDocumentSourceFileName(pdfName);
        File requestedSourceFile = incomingDir.toPath()
                .resolve(queueId1)
                .resolve(pdfDir)
                .resolve(sourcePdfName)
                .toFile();
        try (IncomingDocumentMutationLock.Lease mutation = IncomingDocumentMutationLock.acquire(requestedSourceFile, incomingDir)) {
            File sourceFile = mutation.source();
            String[] revisions = request.getParameterValues("sourceRevision");
            String observedRevision = revisions != null && revisions.length == 1 ? revisions[0] : null;
            io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision.requireMatch(sourceFile.toPath(), observedRevision);
            if (!sourceFile.isFile()) {
                log.warn("Incoming document source is not a regular file");
                throw new SecurityException("Incoming document source must be a regular file");
            }

            String savePath = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
            File saveDir = validateConfiguredDocumentDirectory(savePath, "DOCUMENT_DIR");


            String formattedDate = UtilDateUtilities.DateToString(obDate, EDocUtil.DMS_DATE_FORMAT);
            String source = "";


            int numberOfPages;
            try {
                // Admission and parsing finish before moving the queued file or filing anything.
                // An explicit capacity refusal therefore guarantees this POST accepted no work.
                numberOfPages = countIncomingDocumentPages(sourceFile);
            } catch (BoundedPdfTask.BusyException busy) {
                IncomingDocumentCapacityResponse.filingBusy(request, response);
                return;
            } catch (IOException failure) {
                log.warn("Incoming document filing refused before mutation ({})", failure.getClass().getSimpleName());
                IncomingDocumentCapacityResponse.filingRejected(request, response);
                return;
            }
            String originalSanitized = sanitizeIncomingDocumentDestinationFileName(sourcePdfName);
            String user = (String) request.getSession().getAttribute("user");
            EDoc newDoc = new EDoc(documentDescription, docType, originalSanitized, "", user, user, source, 'A', formattedDate, "", "", DEMOGRAPHIC_MODULE, demographic_no, false);

            // if the document was added in the context of a program
            ProgramProvider pp = programManager2.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
            if (pp != null && pp.getProgramId() != null) {
                newDoc.setProgramId(pp.getProgramId().intValue());
            }

            newDoc.setDocClass(docClass);
            newDoc.setDocSubClass(docSubClass);
            newDoc.setDocPublic("0");
            String doc_no = "";
            String storedFileName = null;
            File destFile = null;
            boolean success = false;

            // Admission may have waited behind another session; authorization can change meanwhile.
            requireIncomingPatientAccess(loggedInInfo, incomingPatientNo);
            IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, queueId1);

            io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision.requireMatch(sourceFile.toPath(), observedRevision);
            // The display name is shared by many filings (scan.pdf); the stored name is unique by
            // construction and keeps the display name recoverable for chart downloads.
            String filingStamp = IncomingDocumentStorageName.stamp(
                    java.time.LocalDateTime.now(java.time.ZoneId.systemDefault()));
            for (int counter = 0; counter < MAX_INCOMING_DOCUMENT_MOVE_ATTEMPTS; counter++) {
                String candidateFileName = IncomingDocumentStorageName.candidate(originalSanitized, filingStamp, counter);
                destFile = PathValidationUtils.validatePath(candidateFileName, saveDir);
                try {
                    success = moveIncomingDocument(sourceFile, destFile);
                } catch (FileAlreadyExistsException e) {
                    continue;
                }
                if (success) {
                    mutation.sourceRemoved();
                    storedFileName = destFile.getName();
                    newDoc.setFileName(storedFileName);
                }
                break;
            }

            if (!success) {
                // A failed move has not filed anything. Preserve the only queued source so the
                // operator can recover from permissions/storage errors without losing a document.
                throw new IOException("An incoming document could not be moved into the document store");
            }

            // The source has moved. Every subsequent failure has an accepted/uncertain
            // outcome, including a partial addDocumentSQL persistence failure.
            try {
                newDoc.setContentType("application/pdf");
                newDoc.setNumberOfPages(numberOfPages);
                doc_no = EDocUtil.addDocumentSQL(newDoc);
                LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), LogConst.ADD, LogConst.CON_DOCUMENT, doc_no, request.getRemoteAddr(), demographic_no);
                routeDocumentToProviders(flagproviders, doc_no);

                List<PatientLabRouting> patientLabRoutingList = patientLabRoutingDao.findByLabNoAndLabType(Integer.parseInt(doc_no), docType);
                if (patientLabRoutingList == null || patientLabRoutingList.isEmpty()) {
                    PatientLabRouting patientLabRouting = new PatientLabRouting();
                    patientLabRouting.setDemographicNo(incomingPatientNo);
                    patientLabRouting.setLabNo(Integer.parseInt(doc_no));
                    patientLabRouting.setLabType("DOC");
                    patientLabRoutingDao.persist(patientLabRouting);
                }
                CtlDocument ctlDocument = ctlDocumentDao.getCtrlDocument(Integer.parseInt(doc_no));
                ctlDocument.getId().setModuleId(incomingPatientNo);
                ctlDocumentDao.merge(ctlDocument);
                if (ctlDocument.isDemographicDocument()) {
                    saveDocNote(request, documentDescription, demographic_no, doc_no);
                }
                if (IncomingDocumentCapacityResponse.usesContract(request)) {
                    IncomingDocumentCapacityResponse.filed(request, response, Integer.parseInt(doc_no));
                    return;
                }
                response.sendRedirect(IncomingDocumentCapacityResponse.readOnlyUrl(request, queueId1, pdfDir,
                        request.getParameter("pdfNo"), "1"));
            } catch (Exception failure) {
                log.error("Incoming document filing could not be confirmed ({})", failure.getClass().getSimpleName());
                IncomingDocumentCapacityResponse.filingUnconfirmed(request, response);
                return;
            }
        } catch (io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision.ConflictException changed) {
            IncomingDocumentCapacityResponse.filingSourceChanged(request, response);
            return;
        } catch (java.nio.file.NoSuchFileException removed) {
            IncomingDocumentCapacityResponse.filingSourceUnavailable(request, response);
            return;
        } catch (BoundedPdfTask.BusyException busy) {
            // Per-source admission timed out before this caller could read or mutate the file.
            IncomingDocumentCapacityResponse.filingBusy(request, response);
            return;
        }
    }

    private void requireIncomingPatientAccess(LoggedInInfo info, int patientNo) {
        if (!securityInfoManager.hasPrivilege(info, "_edoc", "w", String.valueOf(patientNo))
                || !securityInfoManager.isAllowedAccessToPatientRecord(info, patientNo)) {
            throw new SecurityException("You do not have access to this patient's records.");
        }
        if (demographicDao.getDemographic(String.valueOf(patientNo)) == null) {
            throw new IllegalArgumentException("The patient could not be found.");
        }
    }

    /**
     * Validates a queued incoming filename without changing it. The source lookup must
     * use the exact queue filename while still rejecting path components and prefixes.
     */
    private String validateIncomingDocumentSourceFileName(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            log.warn("Invalid incoming document filename: null or empty");
            throw new SecurityException("Invalid filename");
        }
        rejectIncomingDocumentPathComponents(fileName);
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            log.warn("Incoming document source does not have a PDF extension");
            throw new SecurityException("Incoming document source must be a PDF");
        }
        return fileName;
    }

    /**
     * Keeps the validated incoming basename for chart display and rejects unsafe destinations.
     */
    private String sanitizeIncomingDocumentDestinationFileName(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return fallbackIncomingDocumentFileName();
        }
        rejectIncomingDocumentPathComponents(fileName);

        String sanitizedFileName = fileName.replaceAll("[^\\p{L}\\p{M}\\p{N} ._-]", "").strip();
        if (sanitizedFileName.trim().isEmpty()) {
            log.warn("Incoming document destination filename became empty after sanitization");
            throw new SecurityException("Invalid filename");
        }
        if (sanitizedFileName.startsWith(".")) {
            log.warn("Incoming document destination filename cannot be hidden");
            throw new SecurityException("Invalid filename");
        }

        return sanitizedFileName;
    }

    private void rejectIncomingDocumentPathComponents(String fileName) {
        try {
            PathValidationUtils.validatePathComponent(fileName, "incoming document filename");
        } catch (SecurityException e) {
            log.warn("Incoming document filename contains path components"); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            throw new SecurityException("Invalid filename", e);
        }
    }

    private String fallbackIncomingDocumentFileName() {
        return "document_" + System.currentTimeMillis() + ".dat";
    }

    /**
     * Resolves a configured document directory to its canonical directory.
     * Misconfiguration is reported as IllegalStateException so startup and
     * operator errors are distinguishable from request path violations.
     */
    private File validateConfiguredDocumentDirectory(String directoryPath, String propertyName) throws IOException {
        if (directoryPath == null || directoryPath.trim().isEmpty()) {
            if (log.isErrorEnabled()) {
                log.error("{} is not configured", LogSafe.sanitize(propertyName));
            }
            throw new IllegalStateException(propertyName + " not configured");
        }

        File directory = new File(directoryPath).getCanonicalFile();
        if (!directory.isDirectory()) {
            log.error("Rejected unapproved document directory"); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            throw new IllegalStateException(propertyName + " is not a directory");
        }

        return directory;
    }

    /**
     * Publishes a complete copy without replacing an existing destination, then removes
     * the queued source. Failures preserve the original; separate volumes are supported.
     * Protected so tests can simulate a failed move without filesystem-specific setup.
     */
    protected boolean moveIncomingDocument(File sourceFile, File destFile) throws FileAlreadyExistsException {
        try {
            io.github.carlos_emr.carlos.documentManager.IncomingDocumentPublication.move(sourceFile, destFile);
            return true;
        } catch (FileAlreadyExistsException e) {
            throw e;
        } catch (IOException e) {
            log.error("Failed to move incoming document into document store: {}", LogSafe.exceptionTrace(e));
            return false;
        }
    }

    private void routeDocumentToProviders(String[] flagproviders, String docNo) {
        if (flagproviders == null || flagproviders.length == 0) {
            return;
        }

        // Validate every selected recipient before beginning routing. A rejected or
        // failed delivery must reach the accepted-outcome handler, never look successful.
        for (String proNo : flagproviders) {
            if (proNo == null || !proNo.matches("^[a-zA-Z0-9_-]+$")) {
                throw new IllegalArgumentException("Invalid selected provider");
            }
        }
        for (String proNo : flagproviders) {
            providerInboxRoutingDAO.addToProviderInboxStrict(proNo, Integer.parseInt(docNo), LabResultData.DOCUMENT);
        }
    }

    /** Counts the validated source before mutation, sharing admission with previews and annotations. */
    protected int countIncomingDocumentPages(File source) throws IOException {
        return BoundedPdfTask.runWithin(30, "incoming-document-filing-pagecount", () -> {
            try (PDDocument reader = Loader.loadPDF(source, IOUtils.createTempFileOnlyStreamCache())) {
                return reader.getNumberOfPages();
            }
        });
    }

}
