/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.documentManager.DocumentListAccess;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Assembles {@link NoteBrowserViewModel} for {@code casemgmt/noteBrowser.jsp} after authorization succeeds.
 *
 * <p>Moves all document, queue, patient-banner, and encounter-note queries out of {@code noteBrowser.jsp} so
 * unauthorized or unauthenticated requests return before any data is loaded (DEF-260).</p>
 *
 * @since 2027-01-01
 */
@Service
public class NoteBrowserViewModelAssembler {

    private static final String MODULE = "demographic";
    private static final int DEFAULT_QUEUE_ID = 1;

    private final SecurityInfoManager securityInfoManager;
    private final QueueDao queueDao;
    private final CaseManagementManager caseManagementManager;
    private final CaseManagementIssueNotesDao issueNotes;

    /**
     * Creates the assembler with its required security and data services.
     *
     * @param securityInfoManager   SecurityInfoManager used for patient and document read filtering
     * @param queueDao              QueueDao supplying inbox queues for document refiling
     * @param caseManagementManager CaseManagementManager supplying encounter notes for the patient
     * @param issueNotes            CaseManagementIssueNotesDao batch-loading note issue associations
     */
    public NoteBrowserViewModelAssembler(SecurityInfoManager securityInfoManager,
            QueueDao queueDao,
            CaseManagementManager caseManagementManager,
            CaseManagementIssueNotesDao issueNotes) {
        this.securityInfoManager = securityInfoManager;
        this.queueDao = queueDao;
        this.caseManagementManager = caseManagementManager;
        this.issueNotes = issueNotes;
    }

    /**
     * Builds the immutable Note Browser page model for an already-authorized patient record.
     *
     * @param request       HttpServletRequest carrying filter parameters and chart context
     * @param loggedInInfo  LoggedInInfo authenticated clinician session
     * @param patientNumber int validated positive demographic identifier
     * @return NoteBrowserViewModel populated for rendering
     */
    public NoteBrowserViewModel assemble(HttpServletRequest request, LoggedInInfo loggedInInfo, int patientNumber) {
        String demographicId = String.valueOf(patientNumber);
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String patientNameAge = DemographicNameAgeString.getInstance().getNameAgeString(loggedInInfo, patientNumber);
        boolean canReadDocuments = DocumentListAccess.mayReadPatient(loggedInInfo, securityInfoManager, demographicId);

        String viewStatus = request.getParameter("viewstatus");
        if (viewStatus == null) {
            viewStatus = "active";
        }
        String docView = request.getParameter("view");
        if (docView == null) {
            docView = "all";
        }

        String requestedSort = request.getParameter("sortorder");
        EDocUtil.EDocSort sort;
        String sortOrder;
        if ("Observation".equals(requestedSort)) {
            sort = EDocUtil.EDocSort.OBSERVATIONDATE;
            sortOrder = "Observation";
        } else if ("Update".equals(requestedSort)) {
            sort = EDocUtil.EDocSort.DATE;
            sortOrder = "Update";
        } else {
            sort = EDocUtil.EDocSort.CONTENTDATE;
            sortOrder = "Content";
        }

        List<String> docTypes = loadDocTypes(canReadDocuments);
        List<NoteBrowserViewModel.QueueOption> queues = loadQueues(canReadDocuments);
        List<NoteBrowserViewModel.DocumentOption> documents = loadDocuments(
                loggedInInfo, canReadDocuments, demographicId, docView, sort, viewStatus, sortOrder);
        List<NoteBrowserViewModel.NoteOption> notes = loadNotes(loggedInInfo, demographicId, locale);

        String errorMessage = request.getParameter("errorMessage");
        String deleteDocumentPrompt = LocaleUtils.getMessage(locale, "encounter.noteBrowser.confirmDeleteDocument");

        return new NoteBrowserViewModel(
                demographicId,
                patientNameAge == null ? "" : patientNameAge,
                ChartProgramContext.token(request),
                MODULE,
                viewStatus,
                docView,
                sortOrder,
                DEFAULT_QUEUE_ID,
                errorMessage != null && !errorMessage.isEmpty(),
                "active".equalsIgnoreCase(viewStatus),
                "deleted".equalsIgnoreCase(viewStatus),
                "Content".equals(sortOrder),
                docTypes,
                queues,
                documents,
                notes,
                deleteDocumentPrompt);
    }

    private List<String> loadDocTypes(boolean canReadDocuments) {
        if (!canReadDocuments) {
            return List.of();
        }
        List<?> rawTypes = EDocUtil.getDoctypes(MODULE);
        List<String> result = new ArrayList<>(rawTypes.size());
        for (Object item : rawTypes) {
            if (item != null) {
                result.add(String.valueOf(item));
            }
        }
        return result;
    }

    @SuppressWarnings("rawtypes")
    private List<NoteBrowserViewModel.QueueOption> loadQueues(boolean canReadDocuments) {
        if (!canReadDocuments) {
            return List.of();
        }
        List<Hashtable> rawQueues = queueDao.getQueues();
        List<NoteBrowserViewModel.QueueOption> result = new ArrayList<>(rawQueues.size());
        for (Hashtable ht : rawQueues) {
            Object id = ht.get("id");
            Object name = ht.get("queue");
            if (id instanceof Integer queueId) {
                result.add(new NoteBrowserViewModel.QueueOption(queueId, name == null ? "" : String.valueOf(name)));
            }
        }
        return result;
    }

    private List<NoteBrowserViewModel.DocumentOption> loadDocuments(LoggedInInfo loggedInInfo,
            boolean canReadDocuments,
            String demographicId,
            String docView,
            EDocUtil.EDocSort sort,
            String viewStatus,
            String sortOrder) {
        List<EDoc> docs = Collections.emptyList();
        if (canReadDocuments) {
            docs = DocumentListAccess.readableDocuments(loggedInInfo, securityInfoManager,
                    EDocUtil.listDocs(loggedInInfo, MODULE, demographicId, docView, EDocUtil.PRIVATE, sort, viewStatus));
        }
        List<NoteBrowserViewModel.DocumentOption> result = new ArrayList<>(docs.size());
        boolean contentSort = "Content".equals(sortOrder);
        for (EDoc doc : docs) {
            String description = doc.getDescription() == null ? "" : doc.getDescription();
            String shortDescription = description.length() < 30 ? description : description.substring(0, 30) + "...";
            String dateDisplay = contentSort ? doc.getContentDateTimeDisplay("yyyy-MM-dd") : doc.getDateTimeStamp();
            result.add(new NoteBrowserViewModel.DocumentOption(
                    doc.getDocId() + "-" + doc.getContentType(),
                    description,
                    dateDisplay == null ? "" : dateDisplay,
                    doc.getObservationDate() == null ? "" : doc.getObservationDate(),
                    doc.getType() == null ? "" : doc.getType(),
                    shortDescription));
        }
        return result;
    }

    private List<NoteBrowserViewModel.NoteOption> loadNotes(LoggedInInfo loggedInInfo,
            String demographicId,
            Locale locale) {
        List<CaseManagementNote> notes = caseManagementManager.getNotes(demographicId);
        List<Integer> noteIds = notes.stream()
                .map(CaseManagementNote::getId)
                .filter(Objects::nonNull)
                .map(Long::intValue)
                .toList();
        Map<Integer, List<CaseManagementIssue>> issuesByNoteId = noteIds.isEmpty()
                ? Map.of() : issueNotes.getNoteIssuesByNoteIds(noteIds);
        List<NoteDisplay> notesToDisplay = new ArrayList<>(notes.size());
        for (CaseManagementNote noteTemp : notes) {
            List<CaseManagementIssue> issues = noteTemp.getId() == null
                    ? List.of() : issuesByNoteId.getOrDefault(noteTemp.getId().intValue(), List.of());
            notesToDisplay.add(new NoteDisplayLocal(loggedInInfo, noteTemp, issues));
        }
        notesToDisplay.sort(NoteDisplay.noteObservationDateComparator);

        List<NoteBrowserViewModel.NoteOption> result = new ArrayList<>(notesToDisplay.size());
        for (NoteDisplay curNote : notesToDisplay) {
            String dateLabel = DateUtils.getDate(
                    MyDateFormat.getCalendar(curNote.getObservationDate()).getTime(),
                    "yyyy-MM-dd  HH:mm ",
                    locale);
            String noteId = String.valueOf(curNote.getNoteId());
            if (!curNote.isDocument() && !curNote.isEformData() && !curNote.isRxAnnotation() && !curNote.isCpp()) {
                result.add(new NoteBrowserViewModel.NoteOption(noteId, dateLabel, curNote.getProviderName()));
            }
            if (curNote.isExternalNote()) {
                result.add(new NoteBrowserViewModel.NoteOption(noteId, dateLabel, curNote.getProviderName()));
            }
        }
        return result;
    }
}
