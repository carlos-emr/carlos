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
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.ChartUpdateReceipt;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

/** An explicit per-proposal approval appends one record; no model can invoke this service. */
@Service
public class ReviewedChartUpdateService {
    private final ChartUpdateContext context;
    private final ChartUpdateReceiptStore receipts;
    private final TicklerManager ticklers;
    private final TicklerAttachmentService attachments;
    private final CaseManagementManager notes;
    private final ProviderDao providers;

    public record Approval(String text, String dueDate, String assignee, String destination, boolean confirmed, String fingerprint) { }
    public record Result(String kind, long target, boolean replay) { }

    public ReviewedChartUpdateService(ChartUpdateContext context, ChartUpdateReceiptStore receipts,
            TicklerManager ticklers, TicklerAttachmentService attachments, CaseManagementManager notes, ProviderDao providers) {
        this.context = context;
        this.receipts = receipts;
        this.ticklers = ticklers;
        this.attachments = Objects.requireNonNull(attachments);
        this.notes = notes;
        this.providers = providers;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result apply(LoggedInInfo user, ChartUpdateReview review, String token, String key, Approval approval,
            HttpServletRequest request) {
        ChartUpdateContext.requireEnabled();
        review.authorize(user.getLoggedInProviderNo(), token);
        var proposal = review.proposal(key);
        if ("review".equals(proposal.kind())) {
            throw new IllegalArgumentException("Use the normal chart form to review and save this information.");
        }
        if (!approval.confirmed()) throw new IllegalArgumentException("Confirm that you reviewed the source and chart before saving.");
        context.requireWrite(user, review.getPatient(), proposal.kind());
        boolean history = "history".equals(proposal.kind());
        if (history) context.requireSectionWrite(user, review.getPatient(), approval.destination());
        boolean legacy = !Boolean.parseBoolean(CarlosProperties.getInstance().getProperty("AbandonOldChart", "false"));
        receipts.requireTransactionalTables(history, legacy);
        receipts.lockPatient(review.getPatient());
        var fresh = context.loadForApproval(user, review.getDocument(), request);
        review.requireProgram(fresh);
        if (!review.matchesSource(fresh)) {
            throw new IllegalStateException("The source changed. Reopen the document and generate proposals again.");
        }
        // The document row can wait for another writer, so repeat the write checks after it is held.
        context.requireWrite(user, review.getPatient(), proposal.kind());
        if (history) context.requireSectionWrite(user, review.getPatient(), approval.destination());
        ChartUpdateReceipt existing = receipts.find(review.receiptKey(key));
        if (existing != null) {
            String kind = existing.getKind();
            long target = existing.getTarget();
            // The receipt deduplicates patient-wide. Its target is visible only in the authorized comparison.
            return new Result(kind, fresh.containsTarget(kind, target) ? target : 0, true);
        }
        if (history) receipts.requireNoteLock(user, fresh.patientId());
        if (!fresh.fingerprint().equals(review.getFingerprint()) || !fresh.fingerprint().equals(approval.fingerprint())) {
            throw new IllegalStateException("The chart changed during review. Reload the proposals and review the current entries before saving.");
        }
        String text = validateText(approval.text());
        if (fresh.entries().stream().anyMatch(entry -> entry.kind().equals(proposal.kind())
                && ((history && entry.destinations().contains(approval.destination())) || (!history && Objects.equals(entry.dueDate(), approval.dueDate())
                        && Objects.equals(entry.assignee(), approval.assignee())))
                && matchesEntry(fresh.patientId(), entry, text))) {
            throw new IllegalStateException("Matching text is already recorded. Review the existing entry instead of adding it again.");
        }
        String recorded = text + "\n\nSource document #" + fresh.documentId() + " (" + fresh.date() + ")"
                + "\nReviewed source passage:\n" + proposal.evidence();
        long target = history ? saveHistory(user, fresh, recorded, approval.destination())
                : saveTickler(user, fresh, recorded, approval.dueDate(), approval.assignee());
        receipts.save(new ChartUpdateReceipt(review.receiptKey(key), fresh.patientId(), fresh.documentId(),
                user.getLoggedInProviderNo(), proposal.kind(), target, fresh.sourceHash()));
        return new Result(proposal.kind(), target, false);
    }

    private boolean matchesEntry(int patient, ChartUpdateContext.Entry entry, String text) {
        String recorded = entry.entryText();
        if (normalize(recorded).equals(normalize(text))) return true;
        int separator = recorded.indexOf("\n\nSource document #");
        if (separator < 0 || !normalize(recorded.substring(0, separator)).equals(normalize(text))) return false;
        var suffix = SOURCE_ANNOTATION.matcher(recorded.substring(separator));
        String prefix = "history".equals(entry.kind()) ? "note-" : "tickler-";
        if (!suffix.matches() || !entry.id().startsWith(prefix)) return false;
        try {
            return receipts.hasProvenance(patient, entry.kind(), Long.parseLong(entry.id().substring(prefix.length())),
                    Integer.parseInt(suffix.group(1)), suffix.group(2));
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    private static final java.util.regex.Pattern SOURCE_ANNOTATION = java.util.regex.Pattern.compile(
            "\\n\\nSource document #([1-9][0-9]{0,8}) \\([^\\r\\n()]{0,100}\\)"
                    + "\\nReviewed source passage:\\n(.{1,2000})", java.util.regex.Pattern.DOTALL);

    private long saveTickler(LoggedInInfo user, ChartUpdateContext.Snapshot snapshot, String text, String date, String assignee) {
        if (date == null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new IllegalArgumentException("Choose a due date.");
        LocalDate due;
        try { due = LocalDate.parse(date); }
        catch (RuntimeException invalid) { throw new IllegalArgumentException("Choose a valid due date."); }
        if (assignee == null || !assignee.matches("[A-Za-z0-9]{1,20}")
                || providers.getActiveProviders().stream().noneMatch(provider -> assignee.equals(provider.getProviderNo()))) {
            throw new IllegalArgumentException("Choose an active assignee.");
        }
        Tickler tickler = new Tickler();
        tickler.setDemographicNo(snapshot.patientId());
        tickler.setProgramId(Integer.valueOf(snapshot.program()));
        tickler.setMessage(text);
        tickler.setCreator(user.getLoggedInProviderNo());
        tickler.setTaskAssignedTo(assignee);
        tickler.setServiceDate(Date.from(due.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        tickler.setStatus(Tickler.STATUS.A);
        tickler.setPriority(Tickler.PRIORITY.Normal);
        tickler.setCreateDate(new Date());
        tickler.setUpdateDate(new Date());
        if (!ticklers.addTickler(user, tickler) || tickler.getId() == null) throw new IllegalStateException("Tickler was not saved.");
        // The source document rides as a tickler attachment (develop's picker model, which replaced
        // tickler links): the service checks the caller's read on the document and its patient. A
        // refusal here is a race (access or filing changed between the review page and this save) and
        // surfaces as the usual 403; the transaction rolls the tickler back with it.
        attachments.syncAttachments(user, tickler, Map.of(DocumentType.DOC, List.of(String.valueOf(snapshot.documentId()))));
        return tickler.getId();
    }

    private long saveHistory(LoggedInInfo user, ChartUpdateContext.Snapshot snapshot, String text, String destination) {
        if (!ChartUpdateSections.CODES.contains(destination == null ? "" : destination)) {
            throw new IllegalArgumentException("Choose an available chart section.");
        }
        var issue = notes.getIssueByCode(destination);
        if (issue == null) throw new IllegalStateException("History destination is unavailable.");
        String patient = String.valueOf(snapshot.patientId());
        var patientIssue = notes.getIssueByIssueCode(patient, destination);
        if (patientIssue == null) {
            // A new issue row is an issue write; the transaction rolls back everything before it.
            context.requireIssueWrite(user, snapshot.patientId());
            patientIssue = new CaseManagementIssue();
            patientIssue.setDemographic_no(snapshot.patientId());
            patientIssue.setIssue_id(issue.getId());
            patientIssue.setIssue(issue);
            patientIssue.setProgram_id(Integer.valueOf(snapshot.program()));
            patientIssue.setType(issue.getRole());
            patientIssue.setUpdate_date(new Date());
            notes.saveCaseIssue(patientIssue);
        }
        CaseManagementNote note = new CaseManagementNote();
        note.setDemographic_no(patient);
        note.setProviderNo(user.getLoggedInProviderNo());
        note.setProgram_no(snapshot.program());
        note.setReporter_caisi_role(snapshot.role());
        note.setReporter_program_team("0");
        note.setNote(text);
        note.setCreate_date(new Date());
        note.setObservation_date(new Date());
        note.setUpdate_date(new Date());
        note.setRevision("1");
        note.setSigned(true);
        note.setSigning_provider_no(user.getLoggedInProviderNo());
        note.setArchived(false);
        note.setAppointmentNo(0);
        note.setIssues(new HashSet<>(Set.of(patientIssue)));
        CaseManagementCPP cpp = notes.getCPP(patient);
        if (cpp == null) {
            cpp = new CaseManagementCPP();
            cpp.setDemographic_no(patient);
        }
        String saved = notes.saveNote(cpp, note, user.getLoggedInProviderNo(), user.getLoggedInProvider().getFormattedName(),
                null, notes.getRoleName(user.getLoggedInProviderNo(), snapshot.program()));
        if (note.getId() == null || "Note is null".equals(saved)) throw new IllegalStateException("History entry was not saved.");
        CaseManagementNoteLink link = new CaseManagementNoteLink();
        link.setNoteId(note.getId());
        link.setTableName(CaseManagementNoteLink.DOCUMENT);
        link.setTableId((long) snapshot.documentId());
        notes.saveNoteLink(link);
        return note.getId();
    }

    static String validateText(String text) {
        if (text == null || text.isBlank() || text.length() > 2000 || text.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Enter between 1 and 2000 characters for the chart entry.");
        }
        return text.strip();
    }
    private static String normalize(String text) { return text.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ").strip(); }
}
