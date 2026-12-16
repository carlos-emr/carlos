/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.summary.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.clinical.summary.ChartUpdateContext;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryGenerationException;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryGenerationService;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgents;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryTextExtractor;
import io.github.carlos_emr.carlos.clinical.summary.DocumentSummary;
import io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryKey;
import io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryService;
import io.github.carlos_emr.carlos.clinical.summary.SyntheticSummaryScope;
import io.github.carlos_emr.carlos.clinical.summary.DraftPayload;
import io.github.carlos_emr.carlos.clinical.summary.Origin;
import io.github.carlos_emr.carlos.clinical.summary.SavedDocumentSummary;
import io.github.carlos_emr.carlos.clinical.summary.SavedDocumentSummaryService;
import io.github.carlos_emr.carlos.clinical.summary.TraceCounts;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.Optional;
import java.util.function.Supplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/** Read-only Document Manager adapter around the reusable single-document summarizer. */
public final class AiDocumentSummary2Action extends ActionSupport {
    private final SecurityInfoManager security = SpringUtils.getBean(SecurityInfoManager.class);
    private final DocumentManager documents = SpringUtils.getBean(DocumentManager.class);
    private static final Logger LOG = LogManager.getLogger(AiDocumentSummary2Action.class);
    private static final DateTimeFormatter SAVED_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());
    private final Supplier<DocumentSummaryService> summarizerFactory;
    /** Built on first use, so the saved-summary key and the generated summary come from the same service. */
    private DocumentSummaryService summarizer;
    private final DemographicManager demographics;
    private final BooleanSupplier clinicAgent;
    /** Saved summaries (S2); {@code null} only in tests of the on-demand path, which then saves and reads nothing. */
    private final SavedDocumentSummaryService saved;

    public AiDocumentSummary2Action() {
        this(DocumentSummaryService::new, SpringUtils.getBean(DemographicManager.class),
                ClinicalSummaryAgents::clinicAgentConfigured, SpringUtils.getBean(SavedDocumentSummaryService.class));
    }

    AiDocumentSummary2Action(DocumentSummaryService summarizer) {
        this(() -> summarizer, null, () -> false, null);
    }

    AiDocumentSummary2Action(DocumentSummaryService summarizer, DemographicManager demographics, BooleanSupplier clinicAgent) {
        this(() -> summarizer, demographics, clinicAgent, null);
    }

    AiDocumentSummary2Action(DocumentSummaryService summarizer, SavedDocumentSummaryService saved) {
        this(() -> summarizer, null, () -> false, saved);
    }

    AiDocumentSummary2Action(DocumentSummaryService summarizer, DemographicManager demographics, BooleanSupplier clinicAgent,
            SavedDocumentSummaryService saved) {
        this(() -> summarizer, demographics, clinicAgent, saved);
    }

    private AiDocumentSummary2Action(Supplier<DocumentSummaryService> summarizerFactory, DemographicManager demographics,
            BooleanSupplier clinicAgent, SavedDocumentSummaryService saved) {
        this.summarizerFactory = summarizerFactory;
        this.demographics = demographics;
        this.clinicAgent = clinicAgent;
        this.saved = saved;
    }

    /**
     * The plain (unreviewed) route never sends a real patient's document to the clinic AI machine (design v2, D1): that
     * machine's gateway accepts real text, so with it configured only a synthetic fixture patient is summarised here. Real
     * documents go through the reviewed route. With any other adapter the gateway's own synthetic allow-list still applies.
     */
    private boolean plainRouteMayGenerate(LoggedInInfo user, int patientId) {
        if (!clinicAgent.getAsBoolean()) return true;
        if (demographics == null) return false;
        var demographic = demographics.getDemographic(user, Integer.valueOf(patientId));
        return demographic != null && !SyntheticSummaryScope.fixtureId(demographic).isEmpty();
    }

    @Override
    public String execute() throws Exception { return render(false); }

    public String generate() throws Exception { return render(true); }

    private String render(boolean generate) throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        // A switched-off feature answers 404 to every method, before anything else is read.
        CarlosProperties properties = CarlosProperties.getInstance();
        if (!"true".equals(properties.getProperty(DocumentSummaryService.ENABLED_PROPERTY, "false"))
                || !"true".equals(properties.getProperty(ClinicalSummaryGenerationService.ENABLED_PROPERTY, "false"))) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (generate ? !"POST".equals(request.getMethod())
                : !"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod())) {
            response.setHeader("Allow", generate ? "POST" : "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (user == null || !security.hasPrivilege(user, "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        int documentId;
        try {
            documentId = positiveId(request.getParameterValues("documentId"));
        } catch (IllegalArgumentException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        var document = authorizedDocument(user, documentId);
        DocumentSummaryMessages.prepare(request);
        request.setAttribute("documentSummaryId", documentId);
        boolean optedOut = saved != null && saved.summariesRefused(document.patientId());
        request.setAttribute("documentSummaryReviewAvailable",
                !optedOut && io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryReviewContext.enabled());
        if (optedOut) {
            // Ben: a patient's opt-out stops every document summary, this button and chart updates included, whether or
            // not saved summaries are switched on. Checked before the file is read: an opted-out patient's document is
            // not even text-extracted for AI. Nothing is generated or shown.
            request.setAttribute("documentSummaryTitle", document.title());
            request.setAttribute("documentSummaryOptedOut", true);
            request.setAttribute("documentSummaryAllowed", false);
            request.setAttribute("chartUpdatesEnabled", false);
            return SUCCESS;
        }
        String contentUnavailable = DocumentSummaryMessages.text(request, "documentSummary.contentUnavailable");
        ClinicalSummaryTextExtractor.Extract extract = extract(document.filename(), document.contentType(), contentUnavailable);
        // Same three flags as the eChart header, layout and document report, plus readable text.
        request.setAttribute("chartUpdatesEnabled",
                ChartUpdateContext.enabled() && extract.complete() && !extract.text().isBlank());
        request.setAttribute("documentSummaryTitle", document.title());
        request.setAttribute("documentSummaryExtraction", extract.reason());
        request.setAttribute("documentSummaryAllowed", !extract.text().isBlank());
        boolean savedOn = saved != null
                && "true".equals(properties.getProperty(SavedDocumentSummaryService.ENABLED_PROPERTY, "false"));
        Optional<DocumentSummaryKey> savedKey = savedOn ? savedKey(documentId, document.patientId()) : Optional.empty();
        if (savedKey.isPresent()) {
            // Reopening the page, or pressing the button again, never runs the model twice for the same bytes.
            // Showing a summary this route already made sends nothing anywhere, so it comes before the clinic-machine gate.
            Optional<SavedDocumentSummary> current = findSaved(user, savedKey.get());
            if (current.isPresent()) {
                show(request, current.get());
                return SUCCESS;
            }
        }
        if (generate && !extract.text().isBlank() && !plainRouteMayGenerate(user, document.patientId())) {
            request.setAttribute("documentSummaryError", DocumentSummaryMessages.text(request, "documentSummary.reviewedRouteOnly"));
            LogAction.addLogSynchronous(user, "DocumentSummary.generateRejected", AiReviewedDocumentSummary2Action.AUDIT_CONTENT,
                    Integer.toString(documentId), document.patientId(), "documentId=" + documentId + ",reason=reviewed_route_only");
        } else if (generate && !extract.text().isBlank()) {
            LogAction.addLogSynchronous(user, "DocumentSummary.generate", AiReviewedDocumentSummary2Action.AUDIT_CONTENT,
                    Integer.toString(documentId), document.patientId(), "documentId=" + documentId);
            try {
                var summary = createSummarizer().summarize(extract.text());
                if (!security.hasPrivilege(user, "_edoc", "r", null)) {
                    throw new SecurityException("missing required sec object (_edoc)");
                }
                var fresh = authorizedDocument(user, documentId);
                var freshExtract = extract(fresh.filename(), fresh.contentType(), contentUnavailable);
                if (!document.equals(fresh)
                        || !extract.text().equals(freshExtract.text())) {
                    throw new ClinicalSummaryGenerationException(
                            DocumentSummaryMessages.text(request, "documentSummary.changedDuringGeneration"));
                }
                request.setAttribute("documentSummaryOverview", summary.overview());
                request.setAttribute("documentSummaryPoints", summary.points());
                request.setAttribute("documentSummarySteeringMatches", summary.steeringMatches());
                request.setAttribute("documentSummaryLeftOut", summary.leftOut());
                request.setAttribute("documentSummaryGenerated", true);
                if (savedKey.isPresent()) save(request, savedKey.get(), document.patientId(), user, summary);
            } catch (ClinicalSummaryGenerationException rejected) {
                request.setAttribute("documentSummaryError", rejected.getMessage());
                LogAction.addLogSynchronous(user, "DocumentSummary.generateRejected", AiReviewedDocumentSummary2Action.AUDIT_CONTENT,
                        Integer.toString(documentId), document.patientId(), "documentId=" + documentId);
            }
        }
        return SUCCESS;
    }

    // Saved summaries fail open to the on-demand page: a missing keyring or table, or an unreadable row, only means
    // nothing is reused or kept. Logs carry the failure's class, never text or identifiers.

    private Optional<DocumentSummaryKey> savedKey(int documentId, int patientId) {
        try {
            return saved.currentKey(documentId, patientId, summarizer());
        } catch (IOException | RuntimeException unavailable) {
            LOG.warn("A saved-summary key could not be built ({})", unavailable.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Optional<SavedDocumentSummary> findSaved(LoggedInInfo user, DocumentSummaryKey key) {
        try {
            // Only what this route could have made itself (review finding S2, D1): a scheduled summary is never shown here.
            return saved.findCurrent(user, key, java.util.EnumSet.of(Origin.INTERACTIVE));
        } catch (SecurityException denied) {
            throw denied;
        } catch (RuntimeException unavailable) {
            LOG.warn("A saved summary could not be read ({})", unavailable.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private void save(HttpServletRequest request, DocumentSummaryKey key, int patientId, LoggedInInfo user, DocumentSummary summary) {
        try {
            var result = saved.saveDraft(key, patientId, Origin.INTERACTIVE, user.getLoggedInProviderNo(), DraftPayload.of(summary),
                    TraceCounts.NONE);
            request.setAttribute("documentSummarySaveOutcome", result.outcome().name());
        } catch (RuntimeException unavailable) {
            // The clinician still sees the summary; it is only not kept.
            LOG.warn("A document summary was shown but not saved ({})", unavailable.getClass().getSimpleName());
        }
    }

    private static void show(HttpServletRequest request, SavedDocumentSummary row) {
        DocumentSummary summary = row.shown().toSummary();
        request.setAttribute("documentSummaryOverview", summary.overview());
        request.setAttribute("documentSummaryPoints", summary.points());
        request.setAttribute("documentSummaryLeftOut", summary.leftOut());
        request.setAttribute("documentSummaryGenerated", true);
        request.setAttribute("documentSummarySavedAt", SAVED_AT.format(row.createdAt()));
    }

    private DocumentSummaryService summarizer() {
        if (summarizer == null) summarizer = summarizerFactory.get();
        return summarizer;
    }

    private DocumentSummaryService createSummarizer() throws ClinicalSummaryGenerationException {
        try {
            return summarizer();
        } catch (IllegalArgumentException invalidConfiguration) {
            // Configuration values may be present in the parser's exception message.
            throw new ClinicalSummaryGenerationException(
                    "The configured document summary agent is unavailable. The original document is unchanged.");
        }
    }

    // Copy values before inference: a managed entity (including its Date) may be mutable.
    private record Snapshot(int patientId, String filename, String contentType, String title, Long updated) { }

    private Snapshot authorizedDocument(LoggedInInfo user, int documentId) {
        var link = documents.getCtlDocumentByDocumentId(user, documentId);
        if (link == null || link.getId() == null || !link.isDemographicDocument()
                || link.getId().getModuleId() == null || link.getId().getModuleId() <= 0
                || !Objects.equals(link.getId().getDocumentNo(), documentId)) {
            throw new SecurityException("Document scope unavailable");
        }
        int patientId = link.getId().getModuleId();
        if (!security.hasPrivilege(user, "_edoc", "r", patientId)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        if (!security.isAllowedAccessToPatientRecord(user, patientId)) {
            throw new SecurityException("Document scope unavailable");
        }
        String patient = String.valueOf(patientId);
        boolean visible = EDocUtil.listDocs(user, "demographic", patient, "all", EDocUtil.PRIVATE,
                        EDocUtil.EDocSort.OBSERVATIONDATE, "active").stream()
                .anyMatch(item -> String.valueOf(documentId).equals(item.getDocId()));
        if (!visible) throw new SecurityException("Document scope unavailable");
        var document = documents.getDocument(user, documentId);
        if (document == null || !Objects.equals(document.getDocumentNo(), documentId)
                || document.getStatus() != 'A') {
            throw new SecurityException("Document scope unavailable");
        }
        return new Snapshot(patientId, document.getDocfilename(), document.getContenttype(),
                document.getDocdesc(), document.getUpdatedatetime() == null ? null : document.getUpdatedatetime().getTime());
    }

    private static ClinicalSummaryTextExtractor.Extract extract(String filename, String contentType, String unavailableReason) {
        try {
            return ClinicalSummaryTextExtractor.document(filename, contentType);
        } catch (IOException | IllegalArgumentException | FileValidationException unavailable) {
            // A stored filename that is not one path component, or resolves outside DOCUMENT_DIR, makes only the text
            // unavailable; authorization failures are other SecurityExceptions and still reach the 403 handler.
            return new ClinicalSummaryTextExtractor.Extract("", false, unavailableReason);
        }
    }

    private static int positiveId(String[] values) {
        if (values == null || values.length != 1 || values[0] == null
                || !values[0].matches("[1-9][0-9]{0,9}")) throw new IllegalArgumentException("Invalid document ID");
        try {
            return Integer.parseInt(values[0]);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid document ID", invalid);
        }
    }
}
