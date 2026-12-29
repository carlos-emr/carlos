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
import org.openpdf.text.pdf.PdfReader;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.utility.DateTimeFormatUtils;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory;
import io.github.carlos_emr.carlos.documentManager.DocumentLink;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocUtil;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.HtmlResponse;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentStorageName;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import org.apache.commons.io.FilenameUtils;
import org.owasp.encoder.Encode;

import javax.imageio.ImageIO;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.*;

import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action for document viewing, updating, routing, and incoming document processing
 * in the CARLOS EMR document management system.
 *
 * <p>Uses a method-based routing pattern via a static {@code ACTIONS} map that dispatches
 * the request parameter "method" to the corresponding handler. Supported operations include:
 * <ul>
 *   <li>Document viewing as PDF or rendered PNG images with caching</li>
 *   <li>Document metadata updates (description, type, observation date)</li>
 *   <li>Provider inbox routing and demographic linking</li>
 *   <li>Incoming document filing from the incoming document queue to the document store</li>
 *   <li>Document refiling between queues</li>
 *   <li>Document info/annotation/tickler display</li>
 * </ul>
 *
 * <p>PDF page counting uses OpenPDF {@link PdfReader} for existing documents in the
 * document store. Incoming document rendering uses Apache PDFBox for PDF-to-PNG conversion.
 *
 * <p>Security: All operations require the {@code _edoc} read or write privilege. File
 * paths are validated using {@link PathValidationUtils}. HTTP response headers are
 * sanitized to prevent response splitting attacks.
 *
 * @see AddEditDocumentController
 * @see IncomingDocUtil
 * @see EDocUtil
 * @see PathValidationUtils
 * @since 2008-09-10
 */
@PageController
public class ManageDocumentController extends PageSupport {

    /** Suggestions the description typeahead returns. */
    private static final int DESCRIPTION_SUGGESTIONS = 20;
    /** Candidate documents read per description page (the DAO's maximum). */
    private static final int DESCRIPTION_PAGE_SIZE = 100;
    /** Pages a single typeahead request may authorize before answering with what it found. */
    static final int DESCRIPTION_SCAN_PAGES = 10;
    private static final String DEMOGRAPHIC_MODULE = "demographic";
    private static final String HEADER_ALLOW = "Allow";
    private static final ObjectMapper objectMapper = new ObjectMapper();

    private final Logger log = MiscUtils.getLogger();

    private final transient DocumentDao documentDao;
    private final transient QueueDao queueDao;
    private final transient CtlDocumentDao ctlDocumentDao;
    private final transient ProviderInboxRoutingDao providerInboxRoutingDAO;
    private final transient SecurityInfoManager securityInfoManager;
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

    /** Historic render resolution. Cache entries at this DPI keep their original names. */
    private static final int DEFAULT_RENDER_DPI = 96;

    /**
     * Resolutions the annotation viewer may request. An allowlist rather than a range:
     * the rendered pixel count grows with the square of DPI, so an unbounded parameter is
     * a denial-of-service lever on a shared server.
     */
    private static final java.util.Set<Integer> ALLOWED_RENDER_DPI = java.util.Set.of(96, 144, 192);

    /**
     * Ceiling on one rendered page. A crafted PDF can declare a page box of arbitrary size;
     * at 144 dpi a 200-by-200-inch page would ask for over 800 megapixels and exhaust the heap
     * before any limit downstream applied.
     */
    private static final long MAX_RENDER_MEGAPIXELS = 30L;
    private static final String DOCUMENT_CACHE_DIR = CarlosProperties.getInstance().getDocumentCacheDirectory();

    // Canonical incoming-document queue subdirectories. Kept in sync with the allowlist
    // enforced by IncomingDocUtil.getIncomingDocumentFilePath.
    private static final Set<String> ALLOWED_INCOMING_QUEUE_DIRS = Set.of("Fax", "Mail", "File", "Refile");
    private static final int MAX_INCOMING_DOCUMENT_MOVE_ATTEMPTS = 1000;

    private static final Map<String, ActionHandler> ACTIONS = new HashMap<>();

    // Method-based dispatch consolidates all document operations (view, update, refile,
    // add, etc.) under a single action class, keeping struts.xml minimal.
    static {
        ACTIONS.put("refileDocumentAjax", (ctx, request, response, _) -> ctx.refileDocumentAjax(request, response));
        ACTIONS.put("viewDocPage", (ctx, request, response, _) -> ctx.directResponse(response, "viewDocPage",
                () -> ctx.viewDocPage(request, response)));
        ACTIONS.put("display", (ctx, request, response, _) -> ctx.directResponse(response, "display",
                () -> ctx.display(request, response)));
        ACTIONS.put("viewAnnotationAcknowledgementTickler", (ctx, request, response, _) -> ctx.directResponse(response, "viewAnnotationAcknowledgementTickler",
                () -> ctx.viewAnnotationAcknowledgementTickler(request, response)));
        ACTIONS.put("viewDocumentDescription", (ctx, request, response, _) -> ctx.directResponse(response, "viewDocumentDescription",
                () -> ctx.viewDocumentDescription(request, response)));
        ACTIONS.put("viewIncomingDocPageAsPdf", (ctx, request, response, _) -> ctx.directResponse(response, "viewIncomingDocPageAsPdf",
                () -> ctx.viewIncomingDocPageAsPdf(request, response)));
        ACTIONS.put("viewIncomingDocPageAsImage", (ctx, request, response, _) -> ctx.directResponse(response, "viewIncomingDocPageAsImage",
                () -> ctx.viewIncomingDocPageAsImage(request, response)));
        ACTIONS.put("displayIncomingDocs", (ctx, request, response, _) -> ctx.directResponse(response, "displayIncomingDocs",
                () -> ctx.displayIncomingDocs(request, response)));
        ACTIONS.put("documentUpdate", (ctx, request, response, _) -> ctx.documentUpdate(request, response));
        ACTIONS.put("documentUpdateAjax", (ctx, request, response, _) -> ctx.directResponse(response, "documentUpdateAjax",
                () -> ctx.documentUpdateAjax(request, response)));
        ACTIONS.put("getDemoNameAjax", (ctx, request, response, _) -> ctx.directResponse(response, "getDemoNameAjax",
                () -> ctx.getDemoNameAjax(request, response)));
        ACTIONS.put("showPage", (ctx, request, response, _) -> ctx.directResponse(response, "showPage",
                () -> ctx.showPage(request, response)));
        ACTIONS.put("view", (ctx, request, response, _) -> ctx.directResponse(response, "view",
                () -> ctx.view(request, response)));
        ACTIONS.put("addIncomingDocument", (ctx, request, response, messages) -> ctx.addIncomingDocument(request, response, messages));
        //  Enable calling the method to remove providers
        ACTIONS.put("removeLinkFromDocument", (ctx, request, response, _) -> {
            ctx.removeLinkFromDocument(request, response);
            return NONE;
        });
        ACTIONS.put("viewDocumentInfo", (ctx, request, response, _) -> ctx.directResponse(response, "viewDocumentInfo",
                () -> ctx.viewDocumentInfo(request, response)));
        ACTIONS.put("searchDocumentDescriptions", (ctx, request, response, _) -> ctx.directResponse(response, "searchDocumentDescriptions",
                () -> ctx.searchDocumentDescriptions(request, response)));
    }

    /**
     * Main Struts2 entry point. Dispatches to the appropriate handler method based on the
     * "method" request parameter using the static {@code ACTIONS} map. Falls back to
     * {@link #documentUpdate(HttpServletRequest, HttpServletResponse)} if no method is specified and document parameters are present.
     *
     * @return String the Struts2 result name, or "error" if no valid handler is found
     */
    @GetOrPostMapping("/documentManager/ManageDocument")
    @RequiresSignIn("checks _edoc, for the patient when the request names one")
    @Outcome(name = "displaySingleDoc", view = "/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp")
    @Outcome(name = "nextIncomingDoc", view = "/WEB-INF/jsp/documentManager/incomingDocs.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/failure.jsp", onFailure = true)
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        String method = request.getParameter("method");
        ActionHandler handler = ACTIONS.get(method);

        if (handler != null) {
            try {
                return handler.handle(this, request, response, messages);
            } catch (SecurityException e) {
                log.warn("Authorization denied in {}(): method={}: {}", LogSafe.sanitize(method), LogSafe.exceptionTrace(e));
                if (response.isCommitted()) {
                    return NONE;
                }
                try {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN);
                } catch (IOException ioe) {
                    log.error("Unable to send authorization failure for {}(): {}", LogSafe.sanitize(method), LogSafe.exceptionTrace(ioe));
                }
                return NONE;
            } catch (Exception e) {
                log.error("Error in {}(): {}", LogSafe.sanitize(method), LogSafe.exceptionTrace(e)); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs
                if (response.isCommitted()) {
                    return NONE;
                }
                messages.addErrorText("An error occurred while processing the document. Please try again or contact your system administrator.");
                return "error";
            }
        }

        // Only call documentUpdate() if no method is specified and required parameters are present
        if (method == null || method.trim().isEmpty()) {
            String documentId = request.getParameter("documentId");
            String documentDescription = request.getParameter("documentDescription");

            // Check if this looks like a documentUpdate request
            if (documentId != null || documentDescription != null) {
                return documentUpdate(request, response);
            }
        }

        log.error("No valid method found and insufficient parameters for documentUpdate. Method: {}", LogSafe.sanitize(method)); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        messages.addErrorText("Invalid request. The requested operation could not be performed.");
        return "error";
    }

    /** Functional interface for method-based action dispatch handlers. */
    @FunctionalInterface
    private interface ActionHandler {
        String handle(ManageDocumentController ctx, HttpServletRequest request, HttpServletResponse response,
                PageMessages messages) throws Exception;
    }

    @FunctionalInterface
    private interface DirectResponseHandler {
        void handle() throws Exception;
    }

    private String directResponse(HttpServletResponse response,
            String method, DirectResponseHandler handler) throws Exception {
        try {
            handler.handle();
        } catch (SecurityException e) {
            log.warn("Authorization denied in direct response handler {}(): method={}: {}", LogSafe.sanitize(method), LogSafe.exceptionTrace(e));
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
            }
        } catch (Exception e) {
            log.error("Error in direct response handler {}(): {}", LogSafe.sanitize(method), LogSafe.exceptionTrace(e)); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
        return NONE;
    }

    /**
     * AJAX handler for updating document metadata (description, type, observation date),
     * routing to provider inboxes, and linking to patient demographics. Responds with
     * a JSON object containing the patient ID.
     *
     * @throws SecurityException if the user lacks _edoc write privilege
     */
    public void documentUpdateAjax(HttpServletRequest request, HttpServletResponse response) {
        if (!requireMetadataPost(request, response)) return;
        MetadataUpdate result;
        try { result = updateStoredMetadata(request, true); }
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

    /** Both metadata entry points authorize the actual source and serialize routing on its row. */
    private MetadataUpdate updateStoredMetadata(HttpServletRequest request, boolean ajax) {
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
                if (ajax && !providerInboxRoutingDAO.removeLinkFromDocument("DOC", Integer.parseInt(sourceId), "0")) {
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

    private boolean requireMetadataPost(HttpServletRequest request, HttpServletResponse response) {
        if ("POST".equals(request.getMethod())) return true;
        response.setHeader(HEADER_ALLOW, "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return false;
    }

    /**
     * AJAX handler that returns the demographic (patient) name for the specified
     * demographic number as a JSON response.
     *
     * @throws SecurityException if the user lacks _demographic read privilege
     */
    public void getDemoNameAjax(HttpServletRequest request, HttpServletResponse response) {
        String dn = request.getParameter("demo_no");

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_demographic", "r", dn)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        if (dn != null && !dn.matches("^\\d+$")) {
            throw new SecurityException("Invalid demographic number");
        }

        HashMap hm = new HashMap();
        hm.put("demoName", getDemoName(LoggedInInfo.getLoggedInInfoFromSession(request), dn));
        ObjectNode jsonObject = objectMapper.valueToTree(hm);
        try {
            response.setContentType("application/json;charset=UTF-8");
            // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- JSON API response with application/json content-type and Jackson serialization
            response.getOutputStream().write(jsonObject.toString().getBytes(StandardCharsets.UTF_8)); // CodeQL[java/xss] JSON response — application/json content-type with Jackson serialization
        } catch (IOException e) {
            MiscUtils.getLogger().error("IOException writing JSON response in getDemoNameAjax", e);
            if (!response.isCommitted()) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
    }

    /**
     * Removes a provider's inbox routing link from a document and returns the remaining
     * linked providers as a JSON response.
     *
     * @throws SecurityException if the user lacks _edoc write privilege
     */
    public void removeLinkFromDocument(HttpServletRequest request, HttpServletResponse response) {
        if (!requireMetadataPost(request, response)) return;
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

    /**
     * AJAX handler that refiles a document to a different queue.
     *
     * @return String null (no Struts2 result forwarding)
     * @throws SecurityException if the user lacks _edoc write privilege
     */
    public String refileDocumentAjax(HttpServletRequest request, HttpServletResponse response) {

        String documentId = request.getParameter("documentId");
        String queueId = request.getParameter("queueId");

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        if (!"POST".equals(request.getMethod())) {
            try {
                response.setHeader(HEADER_ALLOW, "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            } catch (IOException e) {
                log.error("Unable to send invalid refile method response: {}", LogSafe.exceptionTrace(e));
            }
            return NONE;
        }

        int parsedDocumentId = parsePositiveInteger(documentId);
        int parsedQueueId = parsePositiveInteger(queueId);
        if (parsedDocumentId < 1 || parsedQueueId < 1) {
            try {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid documentId or queueId");
            } catch (IOException e) {
                log.error("Unable to send invalid refile request response: {}", LogSafe.exceptionTrace(e));
            }
            return NONE;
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
            return NONE;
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
        return NONE;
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
     * Updates document metadata and routing, then forwards to the single document display view.
     * Handles description, type, observation date, provider routing, and demographic linking.
     *
     * @return String the Struts2 result name ("displaySingleDoc" or "error")
     * @throws SecurityException if the user lacks _edoc write privilege
     */
    public String documentUpdate(HttpServletRequest request, HttpServletResponse response) {
        if (!requireMetadataPost(request, response)) return NONE;
        MetadataUpdate result;
        try { result = updateStoredMetadata(request, false); }
        catch (RuntimeException failure) {
            String documentId = request.getParameter("documentId");
            writeMetadataFailure(request, response,
                    failure, documentId == null ? request.getParameter("doc_no") : documentId);
            return NONE;
        }
        String demoName = result.patient() == null ? "" : getDemoName(LoggedInInfo.getLoggedInInfoFromSession(request), result.patient());
        request.setAttribute("demoName", demoName);
        request.setAttribute("segmentID", result.documentId());
        request.setAttribute("providerNo", request.getParameter("providerNo"));
        request.setAttribute("searchProviderNo", request.getParameter("searchProviderNo"));
        request.setAttribute("status", request.getParameter("status"));
        return "displaySingleDoc";
    }

    /**
     * Retrieves the formatted demographic (patient) name for the given demographic number.
     *
     * @param loggedInInfo LoggedInInfo the current user's session information
     * @param demog String the patient demographic number
     * @return String the formatted patient name
     */
    private String getDemoName(LoggedInInfo loggedInInfo, String demog) {
        // Get demographic name based on login info and the demographic number of patient
        return EDocUtil.getDemographicName(loggedInInfo, demog);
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
     * Returns the absolute path of the document cache directory. Uses the explicitly
     * configured cache directory if available, otherwise derives one from the main
     * document directory.
     *
     * @return String the absolute path to the document cache directory
     */
    private static String getDocumentCacheDir() {
        if (DOCUMENT_CACHE_DIR != null && !DOCUMENT_CACHE_DIR.isEmpty()) {
            return DOCUMENT_CACHE_DIR;
        }
        return getDocumentCacheDir(DOCUMENT_DIR).getAbsolutePath();
    }

    /**
     * Derives a cache directory from the given document directory by appending
     * {@code _cache} to the directory name. Creates the directory if it does not exist.
     *
     * @param docdownload String the document directory path used as the basis
     * @return File the cache directory
     */
    private static File getDocumentCacheDir(String docdownload) {
        File docDir = PathValidationUtils.resolveConfiguredDirectory(docdownload, "DOCUMENT_DIR");
        String documentDirName = docDir.getName();
        File parentDir = docDir.getParentFile();

        File cacheDir = PathValidationUtils.validateUserFilePath(documentDirName + "_cache", parentDir);

        if (!cacheDir.exists()) {
            cacheDir.mkdir();
        }
        return cacheDir;
    }

    /**
     * Checks whether a cached PNG rendering exists for the given document page.
     *
     * @param d Document the document to look up in the cache
     * @param pageNum Integer the 1-based page number, may be null
     * @return File the cached PNG file if it exists, or null
     */
    private File hasCacheVersion2(Document d, Integer pageNum) {
        return hasCacheVersion2(d, pageNum, DEFAULT_RENDER_DPI);
    }

    /**
     * Cache lookup at a specific resolution. The DPI is part of the key, or a zoomed
     * request would be served the 96 dpi image it happens to find.
     */
    private File hasCacheVersion2(Document d, Integer pageNum, int dpi) {
        File cacheDir = PathValidationUtils.resolveConfiguredDirectory(getDocumentCacheDir(), "DOCUMENT_CACHE_DIR");
        Path outFile = PathValidationUtils.validateGeneratedChildPath(PathValidationUtils.validateGeneratedFileName(cacheName(d, pageNum, dpi)), cacheDir).toPath();
        if (!Files.exists(outFile)) {
            return null;
        }
        return outFile.toFile();
    }

    /**
     * Deletes the cached PNG images for a specific page of a document.
     *
     * <p>Every DPI variant is removed, not just the default one. Since the annotation viewer
     * can request 144 and 192 DPI, deleting only the legacy 96-DPI filename would leave a
     * rotated or deleted page still being served from the higher-resolution cache — the
     * clinician would see the pre-edit image and, worse, could annotate it.
     *
     * @param d Document the document whose cache entries should be deleted
     * @param pageNum int the 1-based page number of the cache entries to delete
     */
    public static void deleteCacheVersion(Document d, int pageNum) {
        try {
            deleteCacheVersionChecked(d, pageNum);
        } catch (IOException failure) {
            MiscUtils.getLogger().error("Failed to invalidate document page cache", failure);
        }
    }

    /** Page mutations must surface failed cache invalidation instead of showing stale clinical pages. */
    public static void deleteCacheVersionChecked(Document d, int pageNum) throws IOException {
        File cacheDir = PathValidationUtils.resolveConfiguredDirectory(getDocumentCacheDir(), "DOCUMENT_CACHE_DIR");
        IOException failure = null;
        for (int dpi : ALLOWED_RENDER_DPI) {
            Path cached = PathValidationUtils.validateGeneratedChildPath(
                    PathValidationUtils.validateGeneratedFileName(cacheName(d, pageNum, dpi)), cacheDir).toPath();
            if (!Files.exists(cached)) {
                continue;
            }
            try {
                Files.delete(cached);
            } catch (IOException e) {
                if (failure == null) failure = e;
                else failure.addSuppressed(e);
            }
        }
        if (failure != null) throw failure;
    }

    /**
     * Cache file name for a page at a resolution. The default DPI keeps the historic
     * {@code <file>_<page>.png} name so existing cached pages stay valid after this change.
     */
    private static String cacheName(Document d, Integer pageNum, int dpi) {
        return dpi == DEFAULT_RENDER_DPI
                ? d.getDocfilename() + "_" + pageNum + ".png"
                : d.getDocfilename() + "_" + pageNum + "_" + dpi + "dpi.png";
    }

    /**
     * Reads the optional {@code dpi} request parameter against {@link #ALLOWED_RENDER_DPI}.
     * Anything absent, unparseable or outside the allowlist falls back to the default rather
     * than failing, so an old link without the parameter still works.
     */
    private int resolveRequestedDpi(HttpServletRequest request) {
        String raw = request.getParameter("dpi");
        if (raw == null || raw.isBlank()) {
            return DEFAULT_RENDER_DPI;
        }
        try {
            int requested = Integer.parseInt(raw.trim());
            return ALLOWED_RENDER_DPI.contains(requested) ? requested : DEFAULT_RENDER_DPI;
        } catch (NumberFormatException e) {
            return DEFAULT_RENDER_DPI;
        }
    }

    /** Returned by the renderer when a page cannot be produced; never written to the response. */
    private static final byte[] EMPTY_IMAGE = new byte[0];

    /**
     * Answers a failed page render with a real status. A direct-response action owns its own
     * error response: returning a Struts result here would let an HTML error page be written
     * where an image was requested.
     */
    private void sendRenderFailure(HttpServletResponse response) {
        try {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        } catch (IOException e) {
            log.error("Could not send the page-render failure status: {}", LogSafe.exceptionTrace(e));
        }
    }

    private void sendRenderBusy(HttpServletResponse response, BoundedPdfTask.BusyException busy) {
        response.setHeader("Retry-After", String.valueOf(BoundedPdfTask.RETRY_AFTER_SECONDS));
        response.setHeader("Cache-Control", "no-store");
        try {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, busy.getMessage());
        } catch (IOException e) {
            log.error("Could not send the page-render busy status: {}", LogSafe.exceptionTrace(e));
        }
    }

    /** The same stored-source gate protects both the viewer and its direct metadata/image requests. */
    private void requireDocumentPatientAccess(HttpServletRequest currentRequest, HttpServletResponse response,
            String docNo) {
        response.setHeader("Cache-Control", "no-store");
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(currentRequest);
        IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(securityInfoManager, info, Integer.parseInt(docNo));
    }

    /** Writes the audit row of one view, filed under the patient the document belongs to. */
    private void logDocumentRead(HttpServletRequest request, String docNo) {
        String provider = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(); // NOSONAR javabugs:S2259 - every caller has refused a request without a login
        CtlDocument link = ctlDocumentDao.getCtrlDocument(Integer.parseInt(docNo));
        if (link != null && link.isDemographicDocument()) {
            LogAction.addLog(provider, LogConst.READ, LogConst.CON_DOCUMENT, docNo, request.getRemoteAddr(), "" + link.getId().getModuleId());
        } else {
            LogAction.addLog(provider, LogConst.READ, LogConst.CON_DOCUMENT, docNo, request.getRemoteAddr());
        }
    }

    /**
     * Renders a page at the default resolution. Delegates; holds no path sinks of its own.
     *
     * @param d Document the document to render
     * @param pageNum Integer the 1-based page number to render
     * @return byte[] the PNG bytes, or an empty array on failure — see the 3-arg overload
     */
    public byte[] createCacheVersion2(Document d, Integer pageNum) throws BoundedPdfTask.BusyException {
        return createCacheVersion2(d, pageNum, DEFAULT_RENDER_DPI);
    }

    /**
     * Renders a specific page of a PDF document as a PNG image using Apache PDFBox, saves it to
     * the document cache directory, and returns the image bytes. Refuses pages whose pixel count
     * would exceed {@link #MAX_RENDER_MEGAPIXELS}.
     *
     * @param d Document the document to render
     * @param pageNum Integer the 1-based page number to render
     * @param dpi one of {@link #ALLOWED_RENDER_DPI}; callers must resolve it through
     *            {@link #resolveRequestedDpi} rather than passing request data
     * @return the PNG bytes, or an empty array if rendering fails or the page is out of
     *         bounds. Callers must treat an empty array as a failure and send an error
     *         status; writing it would serve a zero-byte image under a 200.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    // Sonar S2629: error level is always enabled here, and LogSafe.sanitize is a cheap CRLF/length
    // guard. Gating it behind isErrorEnabled() adds a branch that is never false and makes a
    // security control conditional.
    @SuppressWarnings("java:S2629") // error level is always enabled; LogSafe.sanitize is required, not optional
    public byte[] createCacheVersion2(Document d, Integer pageNum, int dpi) throws BoundedPdfTask.BusyException {
        if (!ALLOWED_RENDER_DPI.contains(dpi)) return EMPTY_IMAGE;
        try {
            return BoundedPdfTask.runWithin(
                    30, "document-page-render", () -> renderPageToCache(d, pageNum, dpi));
        } catch (BoundedPdfTask.BusyException busy) {
            throw busy;
        } catch (IOException failure) {
            log.warn("Document page rendering failed ({})", failure.getClass().getSimpleName());
            return EMPTY_IMAGE;
        }
    }

    // FindSecBugs PATH_TRAVERSAL_IN: the render body lives here rather than in
    // createCacheVersion2, so the containment guard has to be declared on this method too --
    // both paths below are resolved through PathValidationUtils before anything is opened.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private byte[] renderPageToCache(Document d, Integer pageNum, int dpi) throws BoundedPdfTask.BusyException {
        File documentDir = PathValidationUtils.resolveConfiguredDirectory(DOCUMENT_DIR, "DOCUMENT_DIR");
        Path pdfPath = PathValidationUtils.validateExistingPath(new File(documentDir, d.getDocfilename()), documentDir).toPath();
        File cacheDir = PathValidationUtils.resolveConfiguredDirectory(getDocumentCacheDir(), "DOCUMENT_CACHE_DIR");
        Path pngFile = PathValidationUtils.validateGeneratedChildPath(PathValidationUtils.validateGeneratedFileName(cacheName(d, pageNum, dpi)), cacheDir).toPath();

        try (io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock.Lease lease =
                     io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock.acquireForRender(pdfPath.toFile(), documentDir);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            try (PDDocument pdf = Loader.loadPDF(pdfPath.toFile(), IOUtils.createTempFileOnlyStreamCache())) {
                // Validate page number is within bounds
                if (pageNum == null) {
                    log.error("Page number is null for document"); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs
                    return EMPTY_IMAGE;
                }

                int pageIndex = pageNum - 1;
                int totalPages = pdf.getNumberOfPages();
                if (pageIndex < 0 || pageIndex >= totalPages) {
                    log.error("Invalid page number {} for document with {} pages", pageNum, totalPages); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs
                    return EMPTY_IMAGE;
                }

                org.apache.pdfbox.pdmodel.common.PDRectangle mediaBox =
                        pdf.getPage(pageIndex).getCropBox();
                if (!isRenderWithinPixelLimit(mediaBox, dpi)) {
                    log.error("Refusing to render page {} of document: pixel dimensions exceed the limit", pageNum);
                    return EMPTY_IMAGE;
                }

                PDFRenderer rend = new PDFRenderer(pdf);
                BufferedImage image = rend.renderImageWithDPI(pageIndex, dpi, ImageType.RGB);

                if (!ImageIO.write(image, "png", baos)) {
                    throw new IOException("PNG writer unavailable");
                }
                Path stagedPng = Files.createTempFile(cacheDir.toPath(), "page-render-", ".png");
                try {
                    Files.write(stagedPng, baos.toByteArray());
                    Files.move(stagedPng, pngFile, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(stagedPng);
                }

                image.flush();
            }

            return baos.toByteArray();
        } catch (BoundedPdfTask.BusyException busy) {
            throw busy;
        } catch (Exception e) {
            log.error("Error decoding pdf file: {}", LogSafe.exceptionTrace(e)); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs
            return EMPTY_IMAGE;
        }
    }

    /**
     * Renders a specific document page as a PNG image based on the "page" request parameter.
     *
     * @throws Exception if page rendering fails
     */
    public void showPage(HttpServletRequest request, HttpServletResponse response) throws Exception {
        getPage(request, response, Integer.parseInt(request.getParameter("page")));
    }

    /**
     * Renders the first page of a document as a PNG image.
     */
    public void view(HttpServletRequest request, HttpServletResponse response) {
        getPage(request, response, 1);
    }

    /**
     * Retrieves or generates a cached PNG rendering of the specified document page
     * and writes it to the HTTP response. Uses the document cache for performance.
     *
     * @param pageNum int the 1-based page number to render
     */
    public void getPage(HttpServletRequest request, HttpServletResponse response, int pageNum) {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String doc_no = request.getParameter("doc_no");
        requireDocumentPatientAccess(request, response, doc_no);
        log.debug("Document No :{}", LogSafe.sanitize(doc_no));
        logDocumentRead(request, doc_no);
        Document d = documentDao.getDocument(doc_no);
        if (d == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        log.debug("Rendering selected document"); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs

        int dpi = resolveRequestedDpi(request);
        File outfile = hasCacheVersion2(d, pageNum, dpi);

        byte[] pdfBytes = null;
        if (outfile == null) {
            try {
                pdfBytes = createCacheVersion2(d, pageNum, dpi);
            } catch (BoundedPdfTask.BusyException busy) {
                sendRenderBusy(response, busy);
                return;
            }
            if (pdfBytes.length == 0) {
                // Rendering failed or the page is out of range. Writing the empty array would
                // serve a zero-byte PNG under a 200, which reaches an <img> tag as a broken
                // image with nothing in the network log to explain it.
                sendRenderFailure(response);
                return;
            }
        }

        // Content type must be set BEFORE the body: setResponse writes the bytes and closes
        // the output stream, so a header set afterwards is silently dropped and the image was
        // served with no Content-Type at all. Browsers sniffed the PNG magic bytes, which is
        // why this went unnoticed, but a stricter client or proxy has nothing to go on.
        response.setContentType("image/png");

        if (outfile != null) {
            setResponse(response, outfile);
        } else {
            setResponse(response, pdfBytes);
        }

        // Deliberately left after the write, where it has no effect. These bytes are consumed
        // by <img> tags in showDocument and the annotation viewer; newly activating an
        // "attachment" disposition would turn an inline page image into a download prompt.
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(
                IncomingDocumentStorageName.displayName(d.getDocfilename()), "document"));
    }

    /**
     * Views a specific page of a document as a PNG image. For non-PDF documents,
     * delegates to {@link #display}. Uses caching for PDF page rendering.
     *
     * @throws SecurityException if the user lacks _edoc read privilege
     */
    public void viewDocPage(HttpServletRequest request, HttpServletResponse response) {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        log.debug("in viewDocPage");

        String doc_no = request.getParameter("doc_no");
        requireDocumentPatientAccess(request, response, doc_no);
        String pageNum = request.getParameter("curPage");
        if (pageNum == null) {
            pageNum = "1";
        }
        Integer pn = Integer.parseInt(pageNum);
        log.debug("Document No :{}", LogSafe.sanitize(doc_no));

        Document d = documentDao.getDocument(doc_no);
        //if the file is not a pdf, use display function, which also writes the audit row
        if (d != null && !(d.getContenttype().equals("application/pdf") || d.getDocfilename().endsWith(".pdf"))) {
            try {
                display(request, response);
            } catch (Exception e) {
                log.error("Error while displaying document: {}", LogSafe.exceptionTrace(e));
            }
            return;
        }
        logDocumentRead(request, doc_no);
        if (d == null) {
            log.error("Document not found for ID: {}", LogSafe.sanitize(doc_no)); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs
            try {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Document not found");
            } catch (IOException e) {
                log.error("Error sending error response: {}", LogSafe.exceptionTrace(e));
            }
            return;
        }

        log.debug("Rendering selected document"); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs

        String name = d.getDocfilename() + "_" + pn + ".png";
        log.debug("name {}", LogSafe.sanitize(name)); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs

        File outfile = hasCacheVersion2(d, pn);
        response.setContentType("image/png");
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(name, "document.png"));

        if (outfile != null) {
            setResponse(response, outfile);
        } else {
            byte[] pdfBytes;
            try {
                pdfBytes = createCacheVersion2(d, pn);
            } catch (BoundedPdfTask.BusyException busy) {
                sendRenderBusy(response, busy);
                return;
            }
            if (pdfBytes.length == 0) {
                sendRenderFailure(response);
                return;
            }
            setResponse(response, pdfBytes);
        }

    }

    /**
     * Returns the total page count of a PDF document as a JSON response.
     * Uses OpenPDF PdfReader with try-with-resources for page counting.
     *
     * @throws SecurityException if the user lacks _edoc read privilege
     */
    public void getDocPageNumber(HttpServletRequest request, HttpServletResponse response) {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String doc_no = request.getParameter("doc_no");
        requireDocumentPatientAccess(request, response, doc_no);
        String docdownload = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        // File documentDir = new File(docdownload);
        Document d = documentDao.getDocument(doc_no);
        String filePath = docdownload + d.getDocfilename();

        int numOfPage = 0;
        try (PdfReader reader = new PdfReader(filePath)) {
            numOfPage = reader.getNumberOfPages();

            HashMap hm = new HashMap();
            hm.put("numOfPage", numOfPage);
            ObjectNode jsonObject = objectMapper.valueToTree(hm);
            response.setContentType("application/json;charset=UTF-8");
            response.getOutputStream().write(jsonObject.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            MiscUtils.getLogger().error("IOException reading PDF page count for doc_no: " + LogSafe.sanitize(doc_no), e); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs
            if (!response.isCommitted()) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
    }

    /**
     * Displays a document by writing its binary content to the HTTP response with
     * the appropriate content type. Supports both file-system-stored documents and
     * legacy HTML documents stored in the docxml database field.
     *
     * @throws Exception if the document file does not exist and no docxml fallback is available
     * @throws SecurityException if the user lacks _edoc read privilege
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public void display(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String doc_no = request.getParameter("doc_no");
        requireDocumentPatientAccess(request, response, doc_no);
        log.debug("Document No :{}", LogSafe.sanitize(doc_no)); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs

        String docxml = null;
        String contentType = null;
        byte[] contentBytes = null;
        String filename = null;

        logDocumentRead(request, doc_no);

        Document d = documentDao.getDocument(doc_no);
        if (d == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        log.debug("Rendering selected document"); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs

        docxml = Document.isEconsultImportMarker(d.getDocxml()) ? null : d.getDocxml();
        contentType = d.getContenttype();
        filename = d.getDocfilename();

        File documentDirectory = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("DOCUMENT_DIR", DOCUMENT_DIR), "DOCUMENT_DIR");
        Path file = PathValidationUtils.validateExistingPath(new File(documentDirectory, filename), documentDirectory).toPath();

        if (Files.exists(file)) {
            contentBytes = Files.readAllBytes(file);
        } else if (docxml == null || docxml.trim().isEmpty()) {
            // No stored HTML fallback is available, so fail before any response bytes are written.
            if (log.isWarnEnabled()) {
                log.warn("Local document file is missing for eDoc: documentId={}", LogSafe.sanitizeObject(d.getId()));
            }
            throw new IllegalStateException("Local document file is missing");
        }

        response.setHeader("X-Content-Type-Options", "nosniff");

        if (docxml != null && !docxml.trim().equals("")) {
            // Generated Add Link pages contain only a validated top-level redirect. The stored name
            // carries EDoc's save timestamp in front of "link"; matching the bare name sent every
            // saved link to the sandboxed viewer, where the meta refresh is refused.
            if (DocumentLink.isStoredLinkFileName(filename)) {
                Optional<String> upgraded = DocumentLink.upgradeLegacyRedirectHtml(docxml);
                // A former link page's script cannot run in the sandboxed viewer, so one whose
                // address cannot be made a redirect would open blank: show its address instead.
                docxml = upgraded.isPresent() ? upgraded.get()
                        : DocumentLink.legacyLinkNoticeHtml(docxml, legacyLinkNotice(request)).orElse(docxml);
                if (DocumentLink.isGeneratedRedirectHtml(docxml)) {
                    response.setHeader("Content-Security-Policy", DocumentLink.LINK_REDIRECT_CSP);
                    request.setAttribute(EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE, Boolean.TRUE);
                    HtmlResponse.writeStoredHtml(response, HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET, docxml);
                    return;
                }
            }
            writeStoredDocumentViewer(response, docxml);
            return;
        }

        // TODO: Right now this assumes it's a pdf which it shouldn't
        if (contentType == null || contentType.isBlank()) {
            contentType = "application/octet-stream";
        } else {
            contentType = contentType.trim();
        }

        // The view is already audited above as read/document, keyed by the document id and filed
        // under the patient its stored link names. A second row was written here as read/"Document"
        // with no contentId and the request's demoNo (usually absent): one view counted twice, under
        // two spellings of the content type, the second not findable from the patient.

        String mediaType = extractMediaType(contentType);
        boolean isHtml = "text/html".equals(mediaType);
        boolean isActiveMarkup = isActiveMarkupMediaType(mediaType);
        if (isActiveMarkup) {
            response.setHeader("Content-Security-Policy", "sandbox");
        }
        // Active markup is offered as a download; everything else keeps its inline display.
        // A filed incoming PDF is stored under a unique name; offer the name it arrived with.
        response.setHeader("Content-Disposition", ContentDispositionHeader.build(
                isActiveMarkup ? "attachment" : "inline",
                IncomingDocumentStorageName.displayName(filename), "document"));
        if (contentBytes == null) {
            response.setContentLength(0);
            return;
        }
        if (isHtml) {
            writeStoredDocumentViewer(response, HtmlResponse.decodeStoredHtml(contentType, contentBytes));
            return;
        }
        response.setContentType(contentType);
        response.setContentLength(contentBytes.length);
        log.debug("about to Print to stream");
        try (ServletOutputStream outs = response.getOutputStream()) {
            outs.write(contentBytes); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- binary document download with validated content-type
            outs.flush();
        }
    }

    /**
     * The explanation shown with a former link's address that cannot be opened, in the language the
     * browser asked for: {@link LocaleUtils#getMessage(jakarta.servlet.ServletRequest, String)} tries
     * each preference that has a bundle, then English, never the server's own locale.
     */
    private String legacyLinkNotice(HttpServletRequest request) {
        return LocaleUtils.getMessage(request, "dms.link.legacyUnopenable");
    }

    /**
     * Keeps the popup in the application origin so the logout listener can close it.
     *
     * <p>The stored body runs in an iframe whose sandbox grants only {@code allow-same-origin}:
     * no scripts, forms, popups, plugins or top-level navigation, so stored markup stays inert.
     * Same-origin access exists only so this viewer's own script can size the frame to the
     * document. A fixed viewport-sized frame prints as a single clipped page; a frame as tall
     * as its document prints every page. Sandbox flags persist across navigations inside the
     * frame, so a link followed from the document is just as inert.</p>
     */
    private static void writeStoredDocumentViewer(HttpServletResponse response, String storedHtml) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        String viewer = """
                <!doctype html><html><head><meta charset="utf-8"><title>Document</title>
                <link rel="icon" href="../images/favicon.ico">
                <style>html,body{margin:0;height:100%}#storedDocument{display:block;width:100%;height:100%;border:0}                @media print{html,body{height:auto}}</style></head><body>
                <iframe id="storedDocument" sandbox="allow-same-origin" title="Document" srcdoc="                """ + SafeEncode.forHtmlAttribute(storedHtml) + """
                "></iframe>
                <script>(function () {
                  var frame = document.getElementById('storedDocument');
                  function fit() {
                    try {
                      var doc = frame.contentDocument;
                      if (!doc || !doc.documentElement) { return; }
                      var height = Math.max(doc.documentElement.scrollHeight, doc.body ? doc.body.scrollHeight : 0);
                      frame.style.height = Math.max(height, window.innerHeight) + 'px';
                    } catch (e) { /* the frame stays viewport-sized */ }
                  }
                  frame.addEventListener('load', fit);
                  window.addEventListener('beforeprint', fit);
                  window.addEventListener('resize', fit);
                }());</script></body></html>""";
        HtmlResponse.writeStoredHtml(response, HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET, viewer);
    }

    /**
     * Extracts and lowercases the bare MIME media type without parameters or surrounding whitespace.
     *
     * @param contentType String non-null stored MIME type, optionally with parameters
     * @return String normalized lowercase media type (e.g. {@code "text/html"})
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String extractMediaType(String contentType) {
        int semicolon = contentType.indexOf(';');
        return (semicolon >= 0 ? contentType.substring(0, semicolon) : contentType)
                .trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Identifies non-{@code text/html} active markup and scriptable MIME types (including all
     * {@code *+xml} structured types such as SVG, XHTML, MathML, RDF, Atom, RSS, and XSLT, as well
     * as raw XML/XSL, MHTML/RFC822 archives, and JavaScript) that can execute active content when
     * rendered inline in an authenticated origin.
     *
     * @param mediaType String normalized lowercase MIME media type (without parameters)
     * @return boolean {@code true} if the MIME type requires sandbox CSP and attachment disposition
     */
    private static boolean isActiveMarkupMediaType(String mediaType) {
        return mediaType.endsWith("+xml")
                || "text/xml".equals(mediaType)
                || "application/xml".equals(mediaType)
                || "text/xsl".equals(mediaType)
                || "multipart/related".equals(mediaType)
                || "message/rfc822".equals(mediaType)
                || "application/html".equals(mediaType)
                || JAVASCRIPT_MEDIA_TYPES.contains(mediaType);
    }

    /**
     * Every "JavaScript MIME type essence" of the WHATWG MIME Sniffing standard. A browser runs a
     * same-origin {@code <script src>} served with any of them, {@code nosniff} included, so a stored
     * document carrying an alias such as {@code application/x-javascript} must be isolated as well.
     */
    private static final Set<String> JAVASCRIPT_MEDIA_TYPES = Set.of(
            "application/ecmascript", "application/javascript", "application/x-ecmascript",
            "application/x-javascript", "text/ecmascript", "text/javascript", "text/javascript1.0",
            "text/javascript1.1", "text/javascript1.2", "text/javascript1.3", "text/javascript1.4",
            "text/javascript1.5", "text/jscript", "text/livescript", "text/x-ecmascript",
            "text/x-javascript");

    /**
     * Renders both document annotations/acknowledgements/ticklers and document description
     * metadata as an HTML fragment.
     *
     * @throws Exception if response writing fails
     */
    public void viewDocumentInfo(HttpServletRequest request, HttpServletResponse response) throws Exception {
        response.setContentType("text/html;charset=UTF-8");
        doViewDocumentInfo(request, response, response.getWriter(), true, true);

    }

    /**
     * Renders only the document description metadata (dates, type, creator, etc.)
     * as an HTML fragment, without annotations or ticklers.
     *
     * @throws Exception if response writing fails
     */
    public void viewDocumentDescription(HttpServletRequest request, HttpServletResponse response) throws Exception {
        response.setContentType("text/html;charset=UTF-8");
        doViewDocumentInfo(request, response, response.getWriter(), false, true);
    }

    /**
     * Renders only the document annotations, acknowledgements, and ticklers as an HTML
     * fragment, without the document description metadata.
     *
     * @throws Exception if response writing fails
     */
    public void viewAnnotationAcknowledgementTickler(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        response.setContentType("text/html;charset=UTF-8");
        doViewDocumentInfo(request, response, response.getWriter(), true, false);
    }

    /**
     * Renders document information as an HTML page, with configurable sections for
     * annotations/acknowledgements/ticklers and document description metadata.
     *
     * @param request HttpServletRequest the current request for session and locale access
     * @param out PrintWriter the response writer to output HTML to
     * @param viewAnnotationAcknowledgementTicklerFlag boolean whether to include annotations, acknowledgements, and ticklers
     * @param viewDocumentDescriptionFlag boolean whether to include document description metadata
     * @throws SecurityException if the user lacks _edoc read privilege
     */
    // FindSecBugs XSS_SERVLET: renders helper-generated HTML fragments whose dynamic values are HTML-encoded.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "renders helper-generated HTML fragments whose dynamic values are HTML-encoded")
    public void doViewDocumentInfo(HttpServletRequest request, HttpServletResponse response,
            PrintWriter out, boolean viewAnnotationAcknowledgementTicklerFlag, boolean viewDocumentDescriptionFlag) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String doc_no = request.getParameter("doc_no");
        requireDocumentPatientAccess(request, response, doc_no);
        Locale locale = request.getLocale();

        String annotation = "", acknowledgement = "", tickler = "";
        if (doc_no != null && doc_no.length() > 0) {
            annotation = EDocUtil.getHtmlAnnotation(doc_no);
            acknowledgement = EDocUtil.getHtmlAcknowledgement(locale, doc_no);
            if (acknowledgement == null) {
                acknowledgement = "";
            }
            tickler = EDocUtil.getHtmlTicklers(loggedInInfo, doc_no);
        }

        out.println("<!DOCTYPE html><html><head><meta http-equiv='Content-Type' content='text/html; charset=UTF-8'></head><body>");

        if (viewAnnotationAcknowledgementTicklerFlag) {
            if (annotation.length() > 0) {
                out.println(annotation);
            }
            if (tickler.length() > 0) {
                out.println(tickler + "<br>");
            }
            if (acknowledgement.length() > 0) {
                out.println(acknowledgement + "<br>");
            }
        }

        if (viewDocumentDescriptionFlag) {
            EDoc curDoc = EDocUtil.getDoc(doc_no);
            ResourceBundle props = ResourceBundle.getBundle("oscarResources", locale);
            out.println("<br>" + props.getString("dms.documentBrowser.DocumentUpdated") + ": " + Encode.forHtml(Objects.toString(curDoc.getDateTimeStamp(), "")));
            out.println("<br>" + props.getString("dms.documentBrowser.ContentUpdated") + ": " + Encode.forHtml(curDoc.getContentDateTimeDisplay()));
            out.println("<br>" + props.getString("dms.documentBrowser.ObservationDate") + ": " + Encode.forHtml(Objects.toString(curDoc.getObservationDate(), "")));
            out.println("<br>" + props.getString("dms.documentBrowser.Type") + ": " + Encode.forHtml(Objects.toString(curDoc.getType(), "")));
            out.println("<br>" + props.getString("dms.documentBrowser.Class") + ": " + Encode.forHtml(Objects.toString(curDoc.getDocClass(), "")));
            out.println("<br>" + props.getString("dms.documentBrowser.Subclass") + ": " + Encode.forHtml(Objects.toString(curDoc.getDocSubClass(), "")));
            out.println("<br>" + props.getString("dms.documentBrowser.Description") + ": " + Encode.forHtml(Objects.toString(curDoc.getDescription(), "")));
            out.println("<br>" + props.getString("dms.documentBrowser.Creator") + ": " + Encode.forHtml(Objects.toString(curDoc.getCreatorName(), "")));
            out.println("<br>" + props.getString("dms.documentBrowser.Responsible") + ": " + Encode.forHtml(Objects.toString(curDoc.getResponsibleName(), "")));
            out.println("<br>" + props.getString("dms.documentBrowser.Reviewer") + ": " + Encode.forHtml(Objects.toString(curDoc.getReviewerName(), "")));
            out.println("<br>" + props.getString("dms.documentBrowser.Source") + ": " + Encode.forHtml(Objects.toString(curDoc.getSource(), "")));
        }

        out.println("</body></html>");
        out.flush();
        out.close();

    }

    /**
     * Processes an incoming document from the incoming document queue: moves the PDF to
     * the permanent document store, creates the EDoc record, routes to provider inboxes,
     * links to the patient demographic, and creates a case management note.
     *
     * @return String the Struts2 result name ("nextIncomingDoc" on success, "error" on failure)
     * @throws Exception if parameter validation or file operations fail
     * @throws SecurityException if the user lacks _edoc write privilege or path traversal is detected
     */
    public String addIncomingDocument(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws Exception {

        if (!"POST".equals(request.getMethod())) {
            response.setHeader(HEADER_ALLOW, "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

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
        
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        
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
            return NONE;
        }
        // The chart lists documents by this date, so one without a readable date is not filed.
        Date obDate = typedObservationDate(observationDate);
        if (obDate == null) {
            IncomingDocumentCapacityResponse.filingObservationDateInvalid(request, response);
            return NONE;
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


            if (IncomingDocumentCapacityResponse.usesContract(request)) {
                // Validate the eventual navigation contract before any file or database mutation.
                IncomingDocumentCapacityResponse.readOnlyUrl(request, queueId1, pdfDir, request.getParameter("pdfNo"), "1");
            }
            int numberOfPages;
            try {
                // Admission and parsing finish before moving the queued file or filing anything.
                // An explicit capacity refusal therefore guarantees this POST accepted no work.
                numberOfPages = countIncomingDocumentPages(sourceFile);
            } catch (BoundedPdfTask.BusyException busy) {
                IncomingDocumentCapacityResponse.filingBusy(request, response);
                return NONE;
            } catch (IOException failure) {
                log.warn("Incoming document filing refused before mutation ({})", failure.getClass().getSimpleName());
                IncomingDocumentCapacityResponse.filingRejected(request, response);
                return NONE;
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
            String filingStamp = IncomingDocumentStorageName.stamp(java.time.LocalDateTime.now());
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
                log.error("Not able to move incoming document into document store");
                // A failed move has not filed anything. Preserve the only queued source so the
                // operator can recover from permissions/storage errors without losing a document.
                log.error("Failed to save incoming document");
                messages.addErrorText("Failed to save document file. Please try again or contact your system administrator.");
                return "error";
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
                    return NONE;
                }
                return "nextIncomingDoc";
            } catch (Exception failure) {
                log.error("Incoming document filing could not be confirmed ({})", failure.getClass().getSimpleName());
                IncomingDocumentCapacityResponse.filingUnconfirmed(request, response);
                return NONE;
            }
        } catch (io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision.ConflictException changed) {
            IncomingDocumentCapacityResponse.filingSourceChanged(request, response);
            return NONE;
        } catch (java.nio.file.NoSuchFileException removed) {
            IncomingDocumentCapacityResponse.filingSourceUnavailable(request, response);
            return NONE;
        } catch (BoundedPdfTask.BusyException busy) {
            // Per-source admission timed out before this caller could read or mutate the file.
            IncomingDocumentCapacityResponse.filingBusy(request, response);
            return NONE;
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

    /**
     * Serves a single page of an incoming PDF document as a standalone PDF using
     * Apache PDFBox. Validates file paths against the INCOMINGDOCUMENT_DIR using
     * {@link PathValidationUtils}.
     *
     * @throws Exception if path validation or PDF extraction fails
     * @throws SecurityException if the user lacks _edoc read privilege or path traversal is detected
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    // FindSecBugs XSS_SERVLET: serves PDF bytes; error HTML uses resource strings and an encoded filename.
    @SuppressFBWarnings(value = {"XSS_SERVLET", "PATH_TRAVERSAL_IN"}, justification = "XSS_SERVLET: serves PDF bytes; error HTML uses resource strings and an encoded filename. PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use")
    public void viewIncomingDocPageAsPdf(HttpServletRequest request, HttpServletResponse response) throws Exception {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String pageNum = request.getParameter("curPage");
        String queueId = request.getParameter("queueId");
        String pdfDir = request.getParameter("pdfDir");
        String pdfName = request.getParameter("pdfName");
        
        // Validate input parameters to prevent path traversal
        if (queueId == null || pdfDir == null || pdfName == null) {
            throw new IllegalArgumentException("Invalid parameters");
        }
        
        IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager,
                LoggedInInfo.getLoggedInInfoFromSession(request), queueId);

        // Sanitize filename to prevent path traversal
        String sanitizedPdfName = FilenameUtils.getName(pdfName);
        if (!sanitizedPdfName.equals(pdfName)) {
            throw new SecurityException("Invalid filename");
        }
        
        // Validate queueId and pdfDir to prevent directory traversal
        if (queueId.contains("..") || queueId.contains("/") || queueId.contains("\\") ||
            pdfDir.contains("..") || pdfDir.contains("/") || pdfDir.contains("\\")) {
            throw new SecurityException("Invalid directory parameters");
        }
        
        String filePath = IncomingDocUtil.getIncomingDocumentFilePathName(queueId, pdfDir, sanitizedPdfName);
        
        // Validate canonical path to ensure file is within allowed directory
        String incomingDocDir = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        if (incomingDocDir == null || incomingDocDir.isEmpty()) {
            throw new IllegalStateException("INCOMINGDOCUMENT_DIR not configured");
        }
        
        // Validate file path using PathValidationUtils
        File baseDir = new File(incomingDocDir);
        File file = PathValidationUtils.validateExistingPath(filePath, baseDir);

        Locale locale = request.getLocale();
        ResourceBundle props = ResourceBundle.getBundle("oscarResources", locale);

        if (pageNum == null) {
            pageNum = "1";
        }

        int pageNumber = Integer.parseInt(pageNum);

        response.setHeader("Cache-Control", "no-store");
        try (IncomingPdfPage extracted = new IncomingPdfPage()) {
            boolean found = BoundedPdfTask.runWithin(30, "incoming-document-page-extract", () -> {
                Path staged = PathValidationUtils.createSecureTempFile("incoming-page-", ".pdf").toPath();
                try {
                    try (PDDocument reader = Loader.loadPDF(file, IOUtils.createTempFileOnlyStreamCache())) {
                        int pageIndex = pageNumber - 1;
                        if (pageIndex < 0 || pageIndex >= reader.getNumberOfPages()) {
                            return false;
                        }
                        try (PDDocument page = new PDDocument(IOUtils.createTempFileOnlyStreamCache())) {
                            org.apache.pdfbox.pdmodel.PDPage imported = page.importPage(reader.getPage(pageIndex));
                            // Resources may be inherited from the original page tree.
                            imported.setResources(reader.getPage(pageIndex).getResources());
                            page.save(staged.toFile());
                        }
                    }
                    extracted.publish(staged);
                    staged = null; // Ownership transferred only after the PDF is fully closed.
                    return true;
                } finally {
                    if (staged != null) Files.deleteIfExists(staged);
                }
            });
            if (!found) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                response.setContentType("text/html;charset=UTF-8");
                response.getWriter().print(props.getString("dms.incomingDocs.errorInOpening") + Encode.forHtml(sanitizedPdfName));
                response.getWriter().print("<br>Invalid page number");
                return;
            }
            response.setContentType("application/pdf");
            response.setHeader("Content-Disposition", ContentDispositionHeader.inline(
                    sanitizedPdfName + UtilDateUtilities.getToday("yyyy-MM-dd.hh.mm.ss") + ".pdf", "document.pdf"));
            try (InputStream input = Files.newInputStream(extracted.path())) {
                input.transferTo(response.getOutputStream());
            }
        } catch (BoundedPdfTask.BusyException busy) {
            sendIncomingPreviewBusy(request, response, busy);
        } catch (IOException | RuntimeException ex) {
            if (!response.isCommitted()) {
                // Streaming may have selected the binary channel before an I/O failure.
                // Reset that channel and its headers before producing an HTML error.
                response.reset();
                response.setHeader("Cache-Control", "no-store");
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                response.setContentType("text/html;charset=UTF-8");
                response.getWriter().print(props.getString("dms.incomingDocs.errorInOpening") + Encode.forHtml(sanitizedPdfName));
                response.getWriter().print("<br>" + props.getString("dms.incomingDocs.PDFCouldBeCorrupted"));
            }
            log.error("Failed to extract incoming document page {} ({})",
                    LogSafe.sanitizeObject(pageNumber), LogSafe.sanitize(ex.getClass().getSimpleName()));
        }
    }

    /** Owns a completed extraction even when its caller times out before the worker finishes. */
    static final class IncomingPdfPage implements AutoCloseable {
        private Path file;
        private boolean closed;

        synchronized void publish(Path completed) throws IOException {
            if (closed) {
                Files.deleteIfExists(completed);
                throw new IOException("Incoming preview request already ended");
            }
            file = completed;
        }

        synchronized Path path() {
            return file;
        }

        @Override
        public synchronized void close() throws IOException {
            closed = true;
            if (file != null) {
                Files.deleteIfExists(file);
                file = null;
            }
        }
    }

    /** Only an explicit unaccepted GET receives automatic iframe retry; mutations never reload. */
    // FindSecBugs cannot model the context-specific OWASP encoders at this HTML sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "Only the resource message and context-relative script URL are dynamic; OWASP Encode escapes them for HTML text and quoted HTML attribute contexts respectively")
    private void sendIncomingPreviewBusy(HttpServletRequest request, HttpServletResponse response,
            BoundedPdfTask.BusyException busy) throws IOException {
        if (!"GET".equals(request.getMethod())) {
            sendRenderBusy(response, busy);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setHeader("Retry-After", String.valueOf(BoundedPdfTask.RETRY_AFTER_SECONDS));
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("text/html;charset=UTF-8");
        ResourceBundle labels = ResourceBundle.getBundle("oscarResources", request.getLocale());
        String message = labels.getString("faxAnnotateViewer.status.documentServerBusy");
        String script = request.getContextPath() + "/js/incomingDocumentCapacityWait.js";
        response.getWriter().print("<!DOCTYPE html><html><body><p id=\"incomingDocumentCapacityWait\" role=\"status\">"
                + Encode.forHtml(message) + "</p><script src=\"" + Encode.forHtmlAttribute(script)
                + "\"></script></body></html>");
    }

    /**
     * Counts the number of pages in a PDF file using Apache PDFBox.
     * The file is located in the configured DOCUMENT_DIR.
     *
     * @param fileName String the PDF filename (relative to DOCUMENT_DIR)
     * @return int the number of pages, or 0 if the file cannot be read
     */
    public int countNumOfPages(String fileName) throws BoundedPdfTask.BusyException {
        File documentDir = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
        try {
            return countIncomingDocumentPages(PathValidationUtils.validatePath(fileName, documentDir));
        } catch (BoundedPdfTask.BusyException busy) {
            throw busy;
        } catch (IOException failure) {
            log.warn("Document page count unavailable ({})", failure.getClass().getSimpleName());
            return 0;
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

    /**
     * Serves the raw PDF content of an incoming document for inline display.
     * Validates file paths against the INCOMINGDOCUMENT_DIR using {@link PathValidationUtils}.
     *
     * @throws Exception if path validation or file I/O fails
     * @throws SecurityException if the user lacks _edoc read privilege or path traversal is detected
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public void displayIncomingDocs(HttpServletRequest request, HttpServletResponse response) throws Exception {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String queueId = request.getParameter("queueId");
        String pdfDir = request.getParameter("pdfDir");
        String pdfName = request.getParameter("pdfName");
        
        // Validate input parameters to prevent path traversal
        if (queueId == null || pdfDir == null || pdfName == null) {
            throw new IllegalArgumentException("Invalid parameters");
        }
        
        IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager,
                LoggedInInfo.getLoggedInInfoFromSession(request), queueId);

        // Sanitize filename to prevent path traversal
        String sanitizedPdfName = FilenameUtils.getName(pdfName);
        if (!sanitizedPdfName.equals(pdfName)) {
            throw new SecurityException("Invalid filename");
        }
        
        // Validate queueId and pdfDir to prevent directory traversal
        if (queueId.contains("..") || queueId.contains("/") || queueId.contains("\\") ||
            pdfDir.contains("..") || pdfDir.contains("/") || pdfDir.contains("\\")) {
            throw new SecurityException("Invalid directory parameters");
        }
        
        String filePath = IncomingDocUtil.getIncomingDocumentFilePathName(queueId, pdfDir, sanitizedPdfName);
        
        // Validate canonical path to ensure file is within allowed directory
        String incomingDocDir = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        if (incomingDocDir == null || incomingDocDir.isEmpty()) {
            throw new IllegalStateException("INCOMINGDOCUMENT_DIR not configured");
        }
        
        // Validate file path using PathValidationUtils
        File baseDir = new File(incomingDocDir);
        File file = PathValidationUtils.validateExistingPath(filePath, baseDir);

        String contentType = "application/pdf";
        response.setContentType(contentType);
        response.setContentLength((int) file.length());
        response.setHeader("Content-Disposition", ContentDispositionHeader.inline(sanitizedPdfName, "document.pdf"));

        BufferedInputStream bfis = null;
        ServletOutputStream outs = response.getOutputStream();

        try {
            // Re-validate file path at point of use for static analysis visibility
            File validatedFile = PathValidationUtils.validateExistingPath(file, baseDir);
            bfis = new BufferedInputStream(new FileInputStream(validatedFile));

            bfis.transferTo(outs);
            outs.flush();

        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        } finally {
            if (bfis != null) {
                bfis.close();
            }
        }
    }

    /**
     * Renders a specific page of an incoming PDF document as a PNG image using
     * Apache PDFBox via {@link #createIncomingCacheVersion}. Validates file paths
     * to prevent path traversal attacks.
     *
     * @throws Exception if path validation, rendering, or I/O fails
     * @throws SecurityException if the user lacks _edoc read privilege or path traversal is detected
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive file-extension comparison for content-type routing; Locale.ROOT is deterministic; not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive file-extension comparison for content-type routing; Locale.ROOT is deterministic; not a security or authorization decision")
    public void viewIncomingDocPageAsImage(HttpServletRequest request, HttpServletResponse response) throws Exception {


        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        response.setHeader("Cache-Control", "no-store");
        String pageNum = request.getParameter("curPage");
        String queueId = request.getParameter("queueId");
        String pdfDir = request.getParameter("pdfDir");
        String pdfName = request.getParameter("pdfName");
        
        // Validate input parameters to prevent path traversal
        if (queueId == null || pdfDir == null || pdfName == null) {
            throw new IllegalArgumentException("Invalid parameters");
        }
        
        IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager,
                LoggedInInfo.getLoggedInInfoFromSession(request), queueId);

        // Sanitize filename to prevent path traversal
        String sanitizedPdfName = FilenameUtils.getName(pdfName);
        if (!sanitizedPdfName.equals(pdfName)) {
            throw new SecurityException("Invalid filename");
        }
        
        // Validate queueId and pdfDir to prevent directory traversal
        if (queueId.contains("..") || queueId.contains("/") || queueId.contains("\\") ||
            pdfDir.contains("..") || pdfDir.contains("/") || pdfDir.contains("\\")) {
            throw new SecurityException("Invalid directory parameters");
        }

        if (pageNum == null) {
            pageNum = "1";
        }

        // Locale.ROOT so the extension check is deterministic regardless of the server
        // locale (matches createIncomingCacheVersion's .pdf check above).
        // The IMPROPER_UNICODE suppression for this call sits on the METHOD declaration, not
        // here: @SuppressFBWarnings has CLASS retention and the class-file format has no place
        // to record a declaration annotation on a local, so javac silently drops one written at
        // this site and SpotBugs keeps reporting the bug. Do not move it back down.
        String lowerName = sanitizedPdfName.toLowerCase(Locale.ROOT);
        boolean isPdf = lowerName.endsWith(".pdf");
        boolean isImage = lowerName.endsWith(".png") || lowerName.endsWith(".jpg")
                || lowerName.endsWith(".jpeg") || lowerName.endsWith(".gif");

        // Anything that is neither a rasterisable PDF nor a directly-viewable image
        // cannot be previewed here. Previously an unsupported type (e.g. an X-ray
        // image) threw a SecurityException INSIDE the try below, after the output
        // stream had been opened, and the blanket catch swallowed it — producing an
        // empty HTTP 200 that the viewer rendered as a blank iframe. Fail loud instead.
        if (!isPdf && !isImage) {
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE,
                    "This document cannot be previewed (only PDF and image files are supported).");
            }
            return;
        }

        BufferedInputStream bfis = null;
        ServletOutputStream outs = null;

        try {
            if (isImage) {
                // The incoming file is already an image (e.g. an X-ray). Stream it
                // directly with the correct content type rather than routing every file
                // through the PDF rasteriser, which rejected non-PDFs and blanked the pane.
                File incomingRoot = PathValidationUtils.resolveConfiguredDirectory(
                        CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR"), "INCOMINGDOCUMENT_DIR");
                File imageFile = PathValidationUtils.validateExistingPath(
                        resolveIncomingImageFile(queueId, pdfDir, sanitizedPdfName), incomingRoot);
                // Check existence BEFORE touching the response: validateExistingPath
                // enforces containment but not existence, and a missing file must be a
                // clean 404 rather than a 500 emitted after the output stream was opened.
                if (!imageFile.isFile()) {
                    if (!response.isCommitted()) {
                        response.sendError(HttpServletResponse.SC_NOT_FOUND, "This document is not available.");
                    }
                    return;
                }
                response.setContentType(imageContentType(lowerName));
                response.setHeader("Content-Disposition", ContentDispositionHeader.inline(sanitizedPdfName, "document"));
                outs = response.getOutputStream();
                bfis = new BufferedInputStream(new FileInputStream(imageFile));
                bfis.transferTo(outs);
                outs.flush();
                return;
            }

            Integer pn = Integer.parseInt(pageNum);
            File outfile = createIncomingCacheVersion(queueId, pdfDir, sanitizedPdfName, pn);

            if (outfile != null) {
                // Incoming previews may only read this incoming tree, including its
                // per-queue cache directories; an unrelated filed document is not valid.
                File incomingRoot = PathValidationUtils.resolveConfiguredDirectory(
                        CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR"), "INCOMINGDOCUMENT_DIR");
                outfile = PathValidationUtils.validateExistingPath(outfile, incomingRoot);
                response.setContentType("image/png");
                response.setHeader("Content-Disposition", ContentDispositionHeader.inline(sanitizedPdfName, "document.png"));
                outs = response.getOutputStream();
                bfis = new BufferedInputStream(new FileInputStream(outfile));
                bfis.transferTo(outs);
                outs.flush();

            } else {
                log.info("Unable to retrieve queued document content"); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs
                if (!response.isCommitted()) {
                    response.sendError(HttpServletResponse.SC_NOT_FOUND,
                        "This document page is not available.");
                }
            }
        } catch (BoundedPdfTask.BusyException busy) {
            sendIncomingPreviewBusy(request, response, busy);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            // Fail loud: a blank iframe hides the failure from the clinician. Emit a
            // real error status/message when nothing has been written yet.
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Unable to render this document.");
            }
        } finally {
            if (bfis != null) {
                bfis.close();
            }
        }
    }

    /**
     * Resolves and path-validates a directly-viewable incoming image file (png/jpg/
     * jpeg/gif) within the configured incoming-document directory, mirroring the
     * containment checks {@link #createIncomingCacheVersion} performs for PDFs.
     *
     * @param queueId String the incoming document queue identifier (already checked for traversal)
     * @param pdfDir String the subdirectory type (already checked for traversal)
     * @param sanitizedPdfName String the filename (already basename-sanitized)
     * @return File the validated image file within the allowed directory
     * @throws Exception if the directory is not configured or the path escapes the base directory
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private File resolveIncomingImageFile(String queueId, String pdfDir, String sanitizedPdfName) throws Exception {
        String incomingDocPath = IncomingDocUtil.getIncomingDocumentFilePath(queueId, pdfDir);
        String incomingDocDir = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        if (incomingDocDir == null || incomingDocDir.isEmpty()) {
            throw new IllegalStateException("INCOMINGDOCUMENT_DIR not configured");
        }
        File baseDir = new File(incomingDocDir);
        File file = new File(new File(incomingDocPath), sanitizedPdfName);
        return PathValidationUtils.validateExistingPath(file, baseDir);
    }

    /**
     * Maps a lower-cased image filename to its inline content type.
     *
     * @param lowerName String the lower-cased filename
     * @return String the image MIME type (defaults to image/jpeg for jpg/jpeg)
     */
    private String imageContentType(String lowerName) {
        if (lowerName.endsWith(".png")) {
            return "image/png";
        }
        if (lowerName.endsWith(".gif")) {
            return "image/gif";
        }
        return "image/jpeg";
    }

    /**
     * Renders a page of an incoming PDF as a cached PNG image using Apache PDFBox.
     * The image is saved to a cache directory adjacent to the incoming document directory.
     * Validates all input parameters and file paths to prevent path traversal.
     *
     * @param queueId String the incoming document queue identifier
     * @param pdfDir String the subdirectory type (Fax, Mail, File, or Refile)
     * @param pdfName String the PDF filename
     * @param pageNum Integer the 1-based page number to render
     * @return File the generated PNG cache file, or null if rendering fails
     * @throws Exception if parameter validation fails
     * @throws SecurityException if path traversal is detected or file type is not PDF
     */
    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "PATH_TRAVERSAL_IN"}, justification = "case-fold in a trust path (locale-safe hardening tracked in #2496); path validated for directory containment via PathValidationUtils before use")
    public File createIncomingCacheVersion(String queueId, String pdfDir, String pdfName, Integer pageNum) throws Exception {
        
        // Validate input parameters to prevent path traversal
        if (queueId == null || pdfDir == null || pdfName == null) {
            throw new IllegalArgumentException("Invalid parameters");
        }
        
        // Sanitize filename to prevent path traversal
        String sanitizedPdfName = FilenameUtils.getName(pdfName);
        if (!sanitizedPdfName.equals(pdfName)) {
            throw new SecurityException("Invalid filename");
        }
        
        // Validate queueId and pdfDir to prevent directory traversal
        if (queueId.contains("..") || queueId.contains("/") || queueId.contains("\\") ||
            pdfDir.contains("..") || pdfDir.contains("/") || pdfDir.contains("\\")) {
            throw new SecurityException("Invalid directory parameters");
        }
        
        // Ensure the file has a .pdf extension
        if (!sanitizedPdfName.toLowerCase().endsWith(".pdf")) {
            throw new SecurityException("Invalid file type - only PDF files are allowed");
        }

        String incomingDocPath = IncomingDocUtil.getIncomingDocumentFilePath(queueId, pdfDir);
        
        // Validate canonical path to ensure file is within allowed directory
        String incomingDocDir = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        if (incomingDocDir == null || incomingDocDir.isEmpty()) {
            throw new IllegalStateException("INCOMINGDOCUMENT_DIR not configured");
        }
        
        // Validate file path using PathValidationUtils
        File baseDir = new File(incomingDocDir);
        File documentDir = new File(incomingDocPath);
        File documentCacheDir = getDocumentCacheDir(incomingDocPath);
        File file = new File(documentDir, sanitizedPdfName);
        file = PathValidationUtils.validateExistingPath(file, baseDir);

        // Re-validate file path at point of use for static analysis visibility
        File validatedFile = PathValidationUtils.validateExistingPath(file, baseDir);

        return BoundedPdfTask.runWithin(30, "incoming-document-page-render",
                () -> renderIncomingPage(validatedFile, documentCacheDir, sanitizedPdfName, pageNum));
    }

    /** Matches PDFRenderer's floor-and-minimum-one allocation dimensions before multiplying. */
    static boolean isRenderWithinPixelLimit(org.apache.pdfbox.pdmodel.common.PDRectangle box, int dpi) {
        // PDFRenderer receives a float scale; retain its rounding here too.
        float scale = dpi / 72f;
        double rawWidth = box.getWidth() * scale;
        double rawHeight = box.getHeight() * scale;
        if (dpi <= 0 || !Double.isFinite(rawWidth) || !Double.isFinite(rawHeight)
                || rawWidth <= 0 || rawHeight <= 0) {
            return false;
        }
        double width = Math.max(1, Math.floor(rawWidth));
        double height = Math.max(1, Math.floor(rawHeight));
        long maximumPixels = MAX_RENDER_MEGAPIXELS * 1_000_000L;
        if (width > maximumPixels || height > maximumPixels
                || width > Integer.MAX_VALUE || height > Integer.MAX_VALUE) {
            return false;
        }
        return (long) width * (long) height <= maximumPixels;
    }

    /** Builds a complete PNG before atomically publishing its shared incoming-preview cache entry. */
    private File renderIncomingPage(File source, File cacheDirectory, String filename, Integer pageNum) throws IOException {
        try (PDDocument document = Loader.loadPDF(source, IOUtils.createTempFileOnlyStreamCache())) {
            if (pageNum == null || pageNum < 1 || pageNum > document.getNumberOfPages()) {
                return null;
            }
            int pageIndex = pageNum - 1;
            org.apache.pdfbox.pdmodel.common.PDRectangle box = document.getPage(pageIndex).getCropBox();
            if (!isRenderWithinPixelLimit(box, DEFAULT_RENDER_DPI)) {
                throw new IOException("Incoming document page exceeds the preview pixel limit");
            }
            BufferedImage rendered = new PDFRenderer(document).renderImageWithDPI(pageIndex, DEFAULT_RENDER_DPI, ImageType.RGB);
            try {
                String cacheName = filename.substring(0, filename.lastIndexOf('.')) + "_" + pageNum + ".png";
                File target = PathValidationUtils.validatePath(cacheName, cacheDirectory);
                Path staged = Files.createTempFile(cacheDirectory.toPath(), "incoming-page-", ".png");
                try {
                    if (!ImageIO.write(rendered, "png", staged.toFile())) {
                        throw new IOException("PNG writer unavailable");
                    }
                    Files.move(staged, target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    return target;
                } finally {
                    Files.deleteIfExists(staged);
                }
            } finally {
                rendered.flush();
            }
        }
    }

    /**
     * Writes the given byte array directly to the servlet response output stream.
     *
     * @param response HttpServletResponse the servlet response to write to
     * @param pdfBytes byte[] the content bytes to stream to the client
     * @return HttpServletResponse the same response object
     */
    private HttpServletResponse setResponse(HttpServletResponse response, byte[] pdfBytes) {
        try (ServletOutputStream outs = response.getOutputStream();
             ByteArrayInputStream fileInputStream = new ByteArrayInputStream(pdfBytes)) {
            fileInputStream.transferTo(outs);
        } catch (Exception e) {
            log.error("Error retrieving PDF document: {}", LogSafe.exceptionTrace(e));
        }
        return response;
    }

    /**
     * Writes the contents of the given file directly to the servlet response output stream.
     *
     * @param response HttpServletResponse the servlet response to write to
     * @param output File the file whose contents are streamed to the client
     * @return HttpServletResponse the same response object
     */
    private HttpServletResponse setResponse(HttpServletResponse response, File output) {
        try (ServletOutputStream outs = response.getOutputStream();
             FileInputStream fileInputStream = new FileInputStream(output)
        ) {
            fileInputStream.transferTo(outs);
        } catch (Exception e) {
            log.error("Error retrieving document: {}", LogSafe.exceptionTrace(e)); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs
        }
        return response;
    }
    
    /**
     * AJAX endpoint that returns a JSON array of distinct document descriptions matching
     * the {@code term} request parameter. Used by the document description typeahead in
     * showDocument.jsp and incomingDocs.jsp.
     *
     * <p>Security: requires {@code _edoc} write privilege.</p>
     *
     * <p>Response format (compatible with standard autocomplete {@code label} convention):</p>
     * <pre>
     * [{"label":"Blood Work Results"}, {"label":"Referral Letter"}, ...]
     * </pre>
     *
     * @throws IOException if writing the JSON response fails
     * @since 2026-02-28
     */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public void searchDocumentDescriptions(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (info == null || !securityInfoManager.hasPrivilege(info, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String keyword = request.getParameter("term");
        // Wrap keyword with SQL wildcards for partial matching
        if (keyword == null || keyword.trim().isEmpty()) {
            keyword = "%";
        } else {
            keyword = "%" + keyword.trim() + "%";
        }

        if (!securityInfoManager.hasPrivilege(info, "_edoc", "r", (String) null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        // Every suggestion must come from a document this user may read, so candidates are
        // authorized one by one, newest first. A typeahead answers each keystroke, so the scan
        // is bounded: a description already offered is not authorized again, and after
        // DESCRIPTION_SCAN_PAGES pages the suggestions found so far are returned.
        LinkedHashSet<String> visibleDescriptions = new LinkedHashSet<>();
        Integer beforeDocumentNo = null;
        for (int page = 0; page < DESCRIPTION_SCAN_PAGES && visibleDescriptions.size() < DESCRIPTION_SUGGESTIONS; page++) {
            List<Document> candidates = documentDao.findDocumentDescriptionCandidates(keyword, beforeDocumentNo,
                    DESCRIPTION_PAGE_SIZE);
            if (candidates == null || candidates.isEmpty()) break;
            for (Document candidate : candidates) {
                if (candidate == null || candidate.getDocumentNo() == null || candidate.getDocumentNo() <= 0
                        || (beforeDocumentNo != null && candidate.getDocumentNo() >= beforeDocumentNo)) {
                    throw new IllegalStateException("Invalid document description page order");
                }
                beforeDocumentNo = candidate.getDocumentNo();
                String description = candidate.getDocdesc();
                if (description == null || description.isEmpty() || visibleDescriptions.contains(description)) {
                    continue;
                }
                if (io.github.carlos_emr.carlos.documentManager.DocumentListAccess.mayReadDocument(
                        info, securityInfoManager, candidate.getDocumentNo())) {
                    visibleDescriptions.add(description);
                    if (visibleDescriptions.size() == DESCRIPTION_SUGGESTIONS) break;
                }
            }
            if (candidates.size() < DESCRIPTION_PAGE_SIZE) break;
        }
        List<String> descriptions = new ArrayList<>(visibleDescriptions);

        LogAction.addLogSynchronous(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.READ, LogConst.CON_DOCUMENT, "document_description_lookup", request.getRemoteAddr());

        com.fasterxml.jackson.databind.node.ArrayNode jsonArray = objectMapper.createArrayNode();
        for (String desc : descriptions) {
            com.fasterxml.jackson.databind.node.ObjectNode item = objectMapper.createObjectNode();
            item.put("label", desc);
            jsonArray.add(item);
        }

        log.debug("searchDocumentDescriptions returning {} results", LogSafe.sanitizeObject(descriptions.size()));

        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().print(jsonArray.toString());
        response.getWriter().flush();
    }
}
