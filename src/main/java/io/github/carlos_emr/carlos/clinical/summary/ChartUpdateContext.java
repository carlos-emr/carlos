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
package io.github.carlos_emr.carlos.clinical.summary;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.File;
import java.io.IOException;
import java.io.FileNotFoundException;
import java.nio.file.NoSuchFileException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Reloads authorized evidence and chart comparison locally. None of the chart is sent to an agent. */
@Service
public class ChartUpdateContext {
    /** The security object that guards the eChart's signed notes (read for the comparison pane, write for a history entry). */
    private static final String NOTES_OBJECT = "_casemgmt.notes";
    /** The source file is absent and the native viewer has no stored HTML fallback. */
    public static final class OriginalDocumentMissingException extends IllegalStateException {
        public OriginalDocumentMissingException() {
            super("The original document file is missing. Choose another document or ask an administrator to restore it.");
        }
    }

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;
    private final SecurityInfoManager security;
    private final DocumentManager documents;
    private final DocumentDao documentRows;
    private final CaseManagementManager notes;
    private final TicklerDao ticklers;
    private final ProgramProviderDAO programs;
    private final ProgramManager programManager;
    private final TicklerManager ticklerAccess;
    private final ChartUpdateChartRecords records;
    private final SavedDocumentSummaryService optOut;

    public ChartUpdateContext(SecurityInfoManager security, DocumentManager documents, CaseManagementManager notes,
            TicklerDao ticklers, ProgramProviderDAO programs, ProgramManager programManager, TicklerManager ticklerAccess,
            ChartUpdateChartRecords records, @Qualifier("documentDao") DocumentDao documentRows,
            SavedDocumentSummaryService optOut) {
        this.optOut = Objects.requireNonNull(optOut);
        this.security = security;
        this.documents = documents;
        this.documentRows = documentRows;
        this.notes = notes;
        this.ticklers = ticklers;
        this.programs = programs;
        this.programManager = programManager;
        this.ticklerAccess = ticklerAccess;
        this.records = records;
    }

    public record Entry(String id, String kind, String text, String entryText, String dueDate, String assignee,
            java.util.Set<String> destinations) implements Serializable {
        public Entry { destinations = java.util.Collections.unmodifiableSortedSet(new java.util.TreeSet<>(destinations)); }
        public Entry(String id, String kind, String text) { this(id, kind, text, text, "", ""); }
        public Entry(String id, String kind, String text, String entryText, String dueDate, String assignee) {
            this(id, kind, text, entryText, dueDate, assignee, java.util.Set.of());
        }
        public String getId() { return id; }
        public String getKind() { return kind; }
        public String getText() { return text; }
        public List<String> getDestinations() { return destinations.stream().sorted().toList(); }
        public String getDestinationCodes() { return String.join(" ", getDestinations()); }
    }
    public record Snapshot(int documentId, int patientId, String patientLabel, String title, String date, String source,
            String sourceHash, String originalSha256, String fingerprint, String program, String role, List<Entry> entries) {
        public boolean containsTarget(String kind, long target) {
            String prefix = switch (kind) {
                case "tickler" -> "tickler-";
                case "history" -> "note-";
                default -> "";
            };
            return target > 0 && !prefix.isEmpty()
                    && entries.stream().anyMatch(entry -> kind.equals(entry.kind()) && (prefix + target).equals(entry.id()));
        }
    }

    /** True only when chart updates, document summaries and summary generation are all switched on. */
    public static boolean enabled() {
        CarlosProperties properties = CarlosProperties.getInstance();
        return List.of(ChartUpdateProposals.ENABLED, DocumentSummaryService.ENABLED_PROPERTY,
                ClinicalSummaryGenerationService.ENABLED_PROPERTY).stream()
                .allMatch(flag -> "true".equals(properties.getProperty(flag, "false")));
    }

    public static void requireEnabled() {
        if (!enabled()) throw new IllegalStateException("Chart updates are disabled.");
    }

    // Loading evidence also records a synchronous access audit. MySQL enforces
    // read-only connections, so the audit insert needs a writable transaction.
    @Transactional
    public Snapshot load(LoggedInInfo user, int documentId, HttpServletRequest request) {
        return load(user, documentId, request, false);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Snapshot loadForApproval(LoggedInInfo user, int documentId, HttpServletRequest request) {
        return load(user, documentId, request, true);
    }

    private Snapshot load(LoggedInInfo user, int documentId, HttpServletRequest request, boolean holdOriginal) {
        requireEnabled();
        if (user == null || documentId <= 0 || !security.hasPrivilege(user, "_edoc", "r", null)) deny();
        // This boundary is only called before writes or after their transaction completes.
        // Discard Open-EntityManager-in-View identity-cache entries before rechecking freshness.
        entityManager.clear();
        int patient = documentPatient(user, documentId);
        requireChartRead(user, patient);
        // Proposals made from a document are an AI summary of it: a patient's opt-out refuses them too (Ben: the opt-out
        // covers every summary), before the chart or the document is read.
        if (optOut.summariesRefused(patient)) throw new SavedDocumentSummaryService.SummariesRefusedException();
        Demographic demographic = entityManager.find(Demographic.class, patient);
        if (demographic == null) deny();
        String program = ChartProgramContext.resolveForPatient(request, patient);
        if (program == null || !program.matches("[1-9][0-9]{0,8}")) {
            throw new IllegalStateException("Open this patient's eChart to establish program context first.");
        }
        var membership = requireProgram(user, program);
        requireVisibleDocument(user, patient, documentId);
        var document = documents.getDocument(user, documentId);
        if (document == null || !Objects.equals(document.getDocumentNo(), documentId) || document.getStatus() != 'A') deny();
        ClinicalSummaryTextExtractor.CapturedDocument captured;
        try {
            if (holdOriginal) {
                String filename = document.getDocfilename();
                File directory = ClinicalSummaryTextExtractor.documentDirectory();
                File source = ClinicalSummaryTextExtractor.resolveStoredDocument(directory, filename);
                var lease = holdUntilCompletion(source, directory);
                // Stored PDF publication takes this same row lock before changing bytes.
                document = documentRows.findForPageMutation(documentId);
                if (document == null || document.getStatus() != 'A'
                        || !Objects.equals(document.getDocumentNo(), documentId)
                        || !Objects.equals(document.getDocfilename(), filename)) {
                    throw new IllegalStateException("The source changed. Reopen the document and generate proposals again.");
                }
                entityManager.clear();
                if (!security.hasPrivilege(user, "_edoc", "r", null)
                        || documentPatient(user, documentId) != patient) deny();
                requireChartRead(user, patient);
                membership = requireProgram(user, program);
                requireVisibleDocument(user, patient, documentId);
                demographic = entityManager.find(Demographic.class, patient);
                if (demographic == null) deny();
                captured = ClinicalSummaryTextExtractor.captureLockedDocument(lease, document.getContenttype());
            } else {
                captured = ClinicalSummaryTextExtractor.captureDocument(document.getDocfilename(), document.getContenttype());
            }
        } catch (BoundedPdfTask.BusyException busy) {
            throw new IllegalStateException("The original is being used by another request. Try again after it finishes.");
        } catch (IOException invalid) {
            if ((invalid instanceof NoSuchFileException || invalid instanceof FileNotFoundException)
                    && document != null && (document.getDocxml() == null || document.getDocxml().isBlank())) {
                throw new OriginalDocumentMissingException();
            }
            throw new IllegalStateException("Document text is unavailable. Reopen the original.");
        } catch (FileValidationException invalidName) {
            // A stored filename that is not one path component, or resolves outside DOCUMENT_DIR: the text is
            // unavailable, as for any unreadable file. Authorization failures are other SecurityExceptions.
            throw new IllegalStateException("Document text is unavailable. Reopen the original.");
        }
        var extract = captured.extract();
        if (captured.originalSha256() == null || !extract.complete() || extract.text().isBlank()) {
            throw new IllegalStateException("Complete readable document text is required for chart-update proposals.");
        }
        List<Entry> entries = new ArrayList<>();
        List<CaseManagementNote> allNotes = notes.getNotes(String.valueOf(patient));
        if (allNotes.stream().anyMatch(note -> !String.valueOf(patient).equals(note.getDemographic_no()))) deny();
        List<CaseManagementNote> candidates = allNotes.stream().filter(note -> note.isSigned() && !note.isArchived() && !note.isLocked())
                .filter(note -> note.getNote() != null && !note.getNote().isBlank())
                .filter(note -> note.getReporter_caisi_role() != null && note.getReporter_caisi_role().matches("[1-9][0-9]{0,8}"))
                .toList();
        var readableSections = ChartUpdateSections.CODES.stream()
                .filter(code -> ChartUpdateSections.accessible(security, user, patient, code, "r")).collect(java.util.stream.Collectors.toSet());
        for (CaseManagementNote note : notes.filterNotes(user, user.getLoggedInProviderNo(), candidates, program)) {
            var destinations = note.getIssues().stream().filter(issue -> issue.getIssue() != null)
                    .map(issue -> issue.getIssue().getCode()).filter(readableSections::contains)
                    .collect(java.util.stream.Collectors.toSet());
            if (!destinations.isEmpty()) {
                entries.add(new Entry("note-" + note.getId(), "history", note.getNote(), note.getNote(), "", "", destinations));
            }
        }

        List<Tickler> activeTicklers = ticklers.findActiveByDemographicNo(patient);
        if (activeTicklers.stream().anyMatch(tickler -> !Objects.equals(tickler.getDemographicNo(), patient))) deny();
        for (Tickler tickler : ticklerAccess.filterTicklersByAccess(activeTicklers, user.getLoggedInProviderNo(), program)) {
            if (!Objects.equals(tickler.getDemographicNo(), patient)) deny();
            if (tickler.getProgramId() != null && !programManager.hasAccessBasedOnCurrentFacility(user, tickler.getProgramId())) continue;
            entries.add(new Entry("tickler-" + tickler.getId(), "tickler", Objects.toString(tickler.getMessage(), "")
                    + "\nDue: " + date(tickler.getServiceDate()) + "\nAssigned to: " + tickler.getTaskAssignedTo(),
                    Objects.toString(tickler.getMessage(), ""), date(tickler.getServiceDate()), tickler.getTaskAssignedTo()));
        }
        entries.addAll(records.load(user, patient));
        entries.sort(Comparator.comparing(Entry::id));
        String date = date(document.getObservationdate());
        // Keep the text-derived key for durable duplicate and replay protection.
        String sourceHash = ChartUpdateProposals.hash(extract.text());
        String patientLabel = demographic.getFormattedName();
        String fingerprint = ChartUpdateProposals.hash(documentId + "\n" + patient + "\n" + patientLabel + "\n" + program + "\n"
                + membership.getRoleId() + "\n" + sourceHash + "\n" + captured.originalSha256() + "\n"
                + document.getDocfilename() + "\n"
                + document.getUpdatedatetime() + "\n" + document.getDocdesc() + "\n" + date + "\n" + entries);
        LogAction.addLogSynchronous(user, "ChartUpdates.read", LogConst.CON_AI_CHART_UPDATE, Integer.toString(documentId),
                patient, "documentId=" + documentId + ",demographicNo=" + patient);
        return new Snapshot(documentId, patient, patientLabel, document.getDocdesc(), date, extract.text(), sourceHash,
                captured.originalSha256(), fingerprint, program, membership.getRoleId().toString(), List.copyOf(entries));
    }

    private void requireChartRead(LoggedInInfo user, int patient) {
        for (String permission : List.of("_edoc", "_demographic", "_eChart", "_tickler")) {
            if (!security.hasPrivilege(user, permission, "r", patient)) deny();
        }
        // The comparison pane exposes the same signed note text as the eChart.
        requireObject(user, NOTES_OBJECT, "r", patient);
        if (!security.isAllowedAccessToPatientRecord(user, patient)) deny();
        if (!"true".equals(CarlosProperties.getInstance().getProperty("program_domain.show_echart", "false"))
                && !notes.isClientInProgramDomain(user.getLoggedInProviderNo(), String.valueOf(patient))
                && !notes.isClientReferredInProgramDomain(user.getLoggedInProviderNo(), String.valueOf(patient))) deny();
    }

    private ProgramProvider requireProgram(LoggedInInfo user, String program) {
        var membership = programs.getProgramProvider(user.getLoggedInProviderNo(), Long.valueOf(program));
        if (membership == null || membership.getRoleId() == null || membership.getRoleId() <= 0
                || !programManager.hasAccessBasedOnCurrentFacility(user, Integer.valueOf(program))) deny();
        return membership;
    }

    private static void requireVisibleDocument(LoggedInInfo user, int patient, int documentId) {
        boolean visible = EDocUtil.listDocs(user, "demographic", String.valueOf(patient), "all", EDocUtil.PRIVATE,
                EDocUtil.EDocSort.OBSERVATIONDATE, "active").stream()
                .anyMatch(document -> String.valueOf(documentId).equals(document.getDocId()));
        if (!visible) deny();
    }

    private int documentPatient(LoggedInInfo user, int documentId) {
        var link = documents.getCtlDocumentByDocumentId(user, documentId);
        if (link == null || link.getId() == null || !link.isDemographicDocument()
                || !Objects.equals(link.getId().getDocumentNo(), documentId)
                || link.getId().getModuleId() == null || link.getId().getModuleId() <= 0) deny();
        return link.getId().getModuleId();
    }

    private static IncomingDocumentMutationLock.Lease holdUntilCompletion(File source, File directory) throws IOException {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("Chart approval requires an active transaction.");
        }
        // Never wait for an editor while holding the patient row. In this local Spring transaction
        // manager afterCompletion runs on the lease-owning thread, after commit or rollback.
        var lease = IncomingDocumentMutationLock.tryAcquire(source, directory);
        try {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) { lease.close(); }
            });
            return lease;
        } catch (RuntimeException | Error failure) {
            lease.close();
            throw failure;
        }
    }

    private static String date(java.util.Date value) {
        if (value == null) return "";
        // java.sql.Date has no toInstant(); use the calendar date in the application zone.
        return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(value);
    }

    public void requireWrite(LoggedInInfo user, int patient, String kind) {
        if (!security.hasPrivilege(user, "tickler".equals(kind) ? "_tickler" : "_eChart", "w", patient)) deny();
        // A history entry is a signed casemgmt note: the eChart's own note save needs _eChart w
        // AND _casemgmt.notes w, so this route must not be a way around a read-only notes right.
        if ("history".equals(kind)) requireObject(user, NOTES_OBJECT, "w", patient);
    }

    /**
     * Creating the patient's issue row for a history section is the eChart's issue write, which
     * needs {@code _casemgmt.issues} w; called only when that row does not exist yet.
     *
     * @throws SecurityException {@code missing required sec object (_casemgmt.issues)} without it
     */
    public void requireIssueWrite(LoggedInInfo user, int patient) {
        requireObject(user, "_casemgmt.issues", "w", patient);
    }

    private void requireObject(LoggedInInfo user, String object, String right, int patient) {
        if (!security.hasPrivilege(user, object, right, patient)) {
            throw new SecurityException("missing required sec object (" + object + ")");
        }
    }

    public List<String> writableSections(LoggedInInfo user, int patient) {
        // No history destination is offered that requireWrite("history") would then refuse.
        if (!security.hasPrivilege(user, NOTES_OBJECT, "w", patient)) return List.of();
        return ChartUpdateSections.CODES.stream().filter(code -> ChartUpdateSections.accessible(security, user, patient, code, "w")).toList();
    }

    public void requireSectionWrite(LoggedInInfo user, int patient, String destination) {
        if (!ChartUpdateSections.CODES.contains(destination)) throw new IllegalArgumentException("Choose an available chart section.");
        if (!ChartUpdateSections.accessible(security, user, patient, destination, "w")) deny();
    }

    // Rx and allergy landing pages replace session-wide patient/stash state; do not embed them.
    public String nativeReviewUrl(LoggedInInfo user, int patient, String destination) {
        String permission = switch (destination) {

            case "Preventions" -> "_prevention";
            case "Demographics" -> "_demographic";
            default -> "";
        };
        if (permission.isEmpty() || !security.hasPrivilege(user, permission, "r", patient)
                || !security.hasPrivilege(user, permission, "w", patient)) return "";
        return switch (destination) {

            case "Preventions" -> "/prevention/ViewPreventionIndex?demographic_no=" + patient;
            case "Demographics" -> "/demographic/DemographicEdit?demographic_no=" + patient;
            default -> "";
        };
    }

    private static void deny() { throw new SecurityException("Chart-update access unavailable"); }
}
