/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.common.NoteMarkdown;
import io.github.carlos_emr.carlos.casemgmt.common.NoteMarkupNode;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.EncounterUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable fragment model for {@code casemgmt/ChartNotesAjax.jsp}.
 *
 * @since 2027-01-01
 */
public record ChartNotesAjaxViewModel(
        boolean missingNotes,
        List<NoteItem> notes,
        boolean renderFallbackEditor,
        int offset,
        long savedId,
        String fallbackNoteText,
        NoteIssueListViewModel fallbackIssueList,
        int noteSize,
        int maxId,
        boolean found,
        boolean initialBatch,
        boolean restoredDraftPending,
        boolean locked,
        boolean sameUser,
        String lockAddress,
        boolean singleLine,
        String reason,
        List<Integer> unlockedNotes,
        String noteBody,
        List<String> templateNames) {

    public ChartNotesAjaxViewModel {
        notes = notes == null ? List.of() : List.copyOf(notes);
        fallbackNoteText = Objects.toString(fallbackNoteText, "");
        lockAddress = Objects.toString(lockAddress, "");
        reason = Objects.toString(reason, "");
        unlockedNotes = unlockedNotes == null ? List.of() : List.copyOf(unlockedNotes);
        templateNames = templateNames == null ? List.of() : List.copyOf(templateNames);
    }

    /**
     * One rendered note card (or inline editor) inside a chart notes batch.
     */
    public record NoteItem(
            String noteIdAttribute,
            String noteDisplay,
            String cursorStyle,
            String noteClassAttribute,
            String globalNoteId,
            boolean signed,
            boolean full,
            String bgColour,
            boolean editWarn,
            boolean emailNote,
            boolean editingSavedNote,
            String savedNoteText,
            NoteIssueListViewModel issueList,
            String minMaxMode,
            boolean groupNote,
            String groupNoteClientUrl,
            boolean groupNoteNewerVersion,
            boolean showPrintControl,
            boolean showEditLink,
            String editAction,
            boolean magicNote,
            String viewLinkAction,
            String viewLinkUrl,
            String viewLinkWindow,
            String viewLinkTitleKey,
            String viewLinkTitleText,
            String viewLinkLabelKey,
            String viewLinkProblem,
            String emailMinMaxMode,
            boolean readonlyExpandable,
            String bodyMode,
            String rawNote,
            List<NoteMarkupNode> formattedNodes,
            String shortText,
            boolean showObservationInWrapper,
            String observationDateText,
            boolean showCppRevision,
            String cppRevisionText,
            String cppHistoryNoteId,
            boolean showBottomMin,
            boolean showSignatureBlock,
            boolean hasRevision,
            String revision,
            List<String> editorNames,
            boolean showEncounterTime,
            String encounterTime,
            String encounterType,
            List<String> issueDescriptions) {
    }

    /**
     * Builds an error view model when {@code notesToDisplay} is missing.
     *
     * @return ChartNotesAjaxViewModel missing-notes model
     */
    public static ChartNotesAjaxViewModel missing() {
        return new ChartNotesAjaxViewModel(
                true, List.of(), false, 0, 0L, "", null,
                0, 0, false, false, false, false, false, "",
                false, "", List.of(), null, List.of());
    }

    /**
     * Assembles a batch of encounter notes for {@code casemgmt/ChartNotesAjax.jsp}.
     *
     * @param request            HttpServletRequest current batch request
     * @param loggedInInfo       LoggedInInfo authenticated viewer
     * @param chartPatientNo     String validated demographic number
     * @param notesToDisplay     List&lt;NoteDisplay&gt; batch notes from {@code NoteService}
     * @param moreNotes          boolean true when additional pages follow
     * @param staleDateProp      UserProperty stale note date setting
     * @param staleFormatProp    UserProperty stale single-line format setting
     * @param clinicPrefsDao     SystemPreferencesDao clinic settings
     * @param programDao         ProgramDao program lookup
     * @param linkLoader         ChartNoteLinkLoader target lookup for document/email entries
     * @param displayPreferences EchartDisplayPreferenceResolver markdown preference check
     * @param groupNoteCopies    GroupNoteCopies group note copy lookup service
     * @return ChartNotesAjaxViewModel immutable batch model
     */
    @SuppressWarnings("java:S107")
    public static ChartNotesAjaxViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo loggedInInfo,
            String chartPatientNo,
            List<NoteDisplay> notesToDisplay,
            boolean moreNotes,
            UserProperty staleDateProp,
            UserProperty staleFormatProp,
            SystemPreferencesDao clinicPrefsDao,
            ProgramDao programDao,
            ChartNoteLinkLoader linkLoader,
            EchartDisplayPreferenceResolver displayPreferences,
            GroupNoteCopies groupNoteCopies) {
        if (notesToDisplay == null) {
            MiscUtils.getLogger().error(
                    "notesToDisplay request attribute missing — upstream action misconfigured");
            return missing();
        }
        String ctx = Objects.toString(request.getContextPath(), "");
        boolean encounterTimeEnabled = false;
        try {
            encounterTimeEnabled = clinicPrefsDao != null && clinicPrefsDao.isReadBooleanPreference(
                    SystemPreferences.CLINIC_SETTINGS_KEYS.enable_encounter_time);
        } catch (RuntimeException ignored) {
            encounterTimeEnabled = false;
        }
        String programId = ChartProgramContext.resolve(request);
        Program program = null;
        if (programId != null && !programId.isBlank() && programDao != null) {
            try {
                program = programDao.getProgram(Integer.valueOf(programId));
            } catch (NumberFormatException ignored) {
                program = null;
            }
        }
        EctSessionBean bean = EncounterPatientContext.entryOrLoggedIn(request, loggedInInfo, chartPatientNo);
        String provNo = EncounterPatientContext.entryProvider(request, loggedInInfo, chartPatientNo);
        String rxModulePath = RxPageResolver.modulePath(loggedInInfo);
        String rxChartContext = ChartProgramContext.token(request);
        boolean renderMarkdown = displayPreferences != null
                && displayPreferences.isNoteFormattingShown(loggedInInfo.getLoggedInProviderNo());

        HttpSession session = request.getSession(false);
        String frmName = ChartProgramContext.formKey(request, chartPatientNo);
        CaseManagementEntryFormBean cform = session == null ? null
                : (CaseManagementEntryFormBean) session.getAttribute(frmName);
        if (cform == null) {
            cform = new CaseManagementEntryFormBean();
            if (session != null) {
                session.setAttribute(frmName, cform);
            }
        }
        if (request.getParameter("caseManagementEntryForm") == null) {
            request.setAttribute("caseManagementEntryForm", cform);
        }
        NoteIssueListViewModel sharedIssueList = NoteIssueListViewModel.assemble(
                request, loggedInInfo, cform, clinicPrefsDao, programDao, groupNoteCopies);

        int offset = parseOffset(request.getParameter("offset"));
        int maxId = 0;
        long savedId = cform.getCaseNote() != null && cform.getCaseNote().getId() != null
                ? cform.getCaseNote().getId() : 0L;
        boolean found = false;
        int noteSize = notesToDisplay.size();
        List<Integer> unlockedNotes = new ArrayList<>();
        List<NoteItem> items = new ArrayList<>();
        String dateFormat = "dd-MMM-yyyy H:mm";
        String anotherDateFormat = "dd-MM-yyyy";

        if (noteSize > 0) {
            Map<NoteDisplay, Integer> chartTargets = linkLoader == null
                    ? Map.of() : linkLoader.load(loggedInInfo, notesToDisplay);
            Date staleDate = computeStaleDate(staleDateProp);
            List<Boolean> fullTxtFormat = computeFullTextFlags(notesToDisplay, staleDateProp, staleDate);

            String issuesToHide = CarlosProperties.getInstance().getProperty("encounter.hide_notes_with_issue", "");
            String[] hiddenIssues = issuesToHide.split(",");
            boolean hideCppNotes = CarlosProperties.getInstance().isPropertyActive("encounter.hide_cpp_notes");
            boolean hideDocumentNotes = CarlosProperties.getInstance().isPropertyActive("encounter.hide_document_notes");
            boolean hideEformNotes = CarlosProperties.getInstance().isPropertyActive("encounter.hide_eform_notes");
            boolean hideInvoices = CarlosProperties.getInstance().isPropertyActive("encounter.hide_invoices");

            for (int idx = 0; idx < noteSize; idx++) {
                NoteDisplay note = notesToDisplay.get(idx);
                Integer noteId = note.getNoteId();
                String dispDocNo = "";
                String globalNoteId = "";
                if (noteId != null) {
                    globalNoteId = noteId.toString();
                    if (note.isDocument()) {
                        globalNoteId = "DOC" + noteId;
                        dispDocNo = Objects.toString(chartTargets.get(note), "");
                    } else if (note.isEformData()) {
                        globalNoteId = "EFORM" + noteId;
                    } else if (note.isInvoice()) {
                        globalNoteId = "INV" + noteId;
                    } else if (note.isEmailNote()) {
                        Integer emailId = chartTargets.get(note);
                        if (emailId == null) {
                            continue;
                        }
                        dispDocNo = emailId.toString();
                    }
                }

                boolean formattedNote = renderMarkdown && note.isTypedEncounterNote();
                String rawNote = Objects.toString(note.getNote(), "");
                boolean fulltxt = fullTxtFormat.get(noteSize - 1 - idx);
                String bgColour = Objects.toString(NoteColour.getNoteColour(note), "");
                String bodyMode;
                List<NoteMarkupNode> formattedNodes = List.of();
                String shortText = "";
                boolean showBottomMin = false;
                if (fulltxt && formattedNote) {
                    bodyMode = "formatted";
                    formattedNodes = NoteMarkupNode.fromMarkdown(rawNote);
                    showBottomMin = !note.isEmailNote() && largeNote(NoteMarkdown.toHtml(rawNote));
                } else if (fulltxt) {
                    bodyMode = "plain";
                    showBottomMin = false;
                } else {
                    bodyMode = "short";
                    String plain = formattedNote ? NoteMarkdown.toPlainText(rawNote) : rawNote;
                    shortText = plain.length() > 50 ? plain.substring(0, 50) : plain;
                }

                boolean editWarn = !note.isSigned() && !Objects.equals(note.getProviderNo(), provNo);
                String noteDisplay = "block";
                if ((note.isCpp() && hideCppNotes)
                        || (note.isDocument() && hideDocumentNotes)
                        || (note.isEformData() && hideEformNotes)
                        || (note.isInvoice() && hideInvoices)) {
                    noteDisplay = "none";
                }
                if (!"none".equals(noteDisplay) && !issuesToHide.isEmpty()) {
                    for (String hiddenIssue : hiddenIssues) {
                        if (note.containsIssue(hiddenIssue)) {
                            noteDisplay = "none";
                            break;
                        }
                    }
                }

                int currentNcId = Integer.parseInt(Integer.toString(offset) + (idx + 1));
                if (currentNcId > maxId) {
                    maxId = currentNcId;
                }
                String noteIdAttribute = "nc" + (offset > 0 ? offset : "") + (idx + 1);
                boolean isMagicNote = note.isDocument() || note.isCpp() || note.isEformData()
                        || note.isEncounterForm() || note.isInvoice();
                String noteClassAttribute = "note" + (isMagicNote ? "" : " noteRounded encounter-note");
                String cursorStyle = note.isCpp() ? "cursor: pointer;" : "";
                boolean editingSavedNote = noteId != null && noteId.longValue() == savedId;
                if (editingSavedNote) {
                    found = true;
                }

                boolean isNonExpandable = note.isDocument() || note.isCpp() || note.isEformData()
                        || note.isEncounterForm() || note.isInvoice() || note.isEmailNote();
                String minMaxMode = isNonExpandable ? "none" : (fulltxt ? "min" : "full");
                String groupNoteClientUrl = note.isGroupNote()
                        ? ctx + "/demographic/DemographicEdit?demographic_no=" + SafeEncode.forUriComponent(note.getLocation())
                        : "";
                boolean showPrintControl = !isNonExpandable;
                boolean showEditLink = false;
                String editAction = editWarn ? "noPrivs" : "edit";
                String viewLinkAction = "";
                String viewLinkUrl = "";
                String viewLinkWindow = "";
                String viewLinkTitleKey = "";
                String viewLinkTitleText = "";
                String viewLinkLabelKey = "encounter.view";
                String viewLinkProblem = "";
                String emailMinMaxMode = "none";

                if (!note.isDocument() && !note.isRxAnnotation()) {
                    if (!isNonExpandable && !note.isReadOnly()) {
                        showEditLink = true;
                    }
                } else if (note.isRxAnnotation()) {
                    if (!note.isReadOnly()) {
                        showEditLink = true;
                    }
                    RxPrescriptionData.Prescription rx = note.getRxFromAnnotation(note.getNoteLink());
                    if (rx != null) {
                        String url = ctx + rxModulePath + "/ViewStaticScript2?demographicNo="
                                + SafeEncode.forUriComponent(String.valueOf(rx.getDemographicNo()))
                                + "&regionalIdentifier=" + SafeEncode.forUriComponent(StringUtils.noNull(rx.getRegionalIdentifier()))
                                + "&cn=" + SafeEncode.forUriComponent(StringUtils.noNull(rx.getCustomName()));
                        if (rxChartContext != null && chartPatientNo.equals(String.valueOf(rx.getDemographicNo()))) {
                            url += "&chartContext=" + SafeEncode.forUriComponent(rxChartContext);
                        }
                        viewLinkAction = "popup";
                        viewLinkUrl = url;
                        viewLinkWindow = String.valueOf(Math.abs("dummie".hashCode()));
                        viewLinkTitleText = Objects.toString(rx.getSpecial(), "");
                        viewLinkLabelKey = "encounter.view.rxView";
                    }
                } else {
                    String winName = "docs" + chartPatientNo;
                    viewLinkAction = "document";
                    viewLinkUrl = ctx + "/documentManager/ViewShowDocument?inWindow=true&segmentID="
                            + SafeEncode.forUriComponent(dispDocNo);
                    viewLinkWindow = String.valueOf(Math.abs(winName.hashCode()));
                    viewLinkTitleKey = "encounter.view.docView";
                }

                if (note.isEformData()) {
                    CaseManagementNoteLink noteLink = note.getNoteLink();
                    String idPart = noteLink != null ? String.valueOf(noteLink.getTableId()) : String.valueOf(noteId);
                    viewLinkAction = "eform";
                    viewLinkUrl = ctx + "/eform/efmshowform_data?fdid=" + SafeEncode.forUriComponent(idPart);
                    viewLinkWindow = String.valueOf(Math.abs(("eforms" + chartPatientNo).hashCode()));
                    viewLinkTitleKey = "encounter.view.eformView";
                } else if (note.isInvoice()) {
                    viewLinkAction = "popup";
                    viewLinkUrl = ctx + ((NoteDisplayNonNote) note).getLinkInfo();
                    viewLinkWindow = String.valueOf(Math.abs(("invoice" + chartPatientNo).hashCode()));
                    viewLinkTitleKey = "encounter.view.eformView";
                } else if (note.isEncounterForm()) {
                    NoteDisplayNonNote formEntry = (NoteDisplayNonNote) note;
                    String createdDate = formEntry.getCreated() == null ? ""
                            : new SimpleDateFormat(anotherDateFormat).format(formEntry.getCreated());
                    String winName = formEntry.getNote().trim() + chartPatientNo + createdDate;
                    viewLinkAction = "form";
                    viewLinkUrl = ctx + formEntry.getLinkInfo();
                    viewLinkWindow = Math.abs(winName.hashCode()) + "started";
                    viewLinkTitleKey = "encounter.view.eformView";
                    viewLinkProblem = Objects.toString(formEntry.getProblem(), "");
                } else if (note.isEmailNote()) {
                    emailMinMaxMode = fulltxt ? "min" : "full";
                    viewLinkAction = "email";
                    viewLinkUrl = ctx + "/email/ViewSentEmail?logId=" + SafeEncode.forUriComponent(dispDocNo);
                    viewLinkTitleKey = "encounter.view.docView";
                }

                boolean showObservationInWrapper = note.isCpp() || note.isEformData()
                        || note.isEncounterForm() || note.isInvoice();
                String observationDateText = note.getObservationDate() != null
                        ? DateUtils.getDate(note.getObservationDate(), dateFormat, request.getLocale()) : "N/A";
                String rev = note.getRevision();
                String cppHistoryNoteId = globalNoteId.contains("EFORM") ? globalNoteId.replace("EFORM", "") : globalNoteId;
                boolean showSignatureBlock = !isMagicNote;
                boolean showEncounterTime = encounterTimeEnabled
                        || (program != null && Boolean.TRUE.equals(program.getEnableEncounterTime()));
                List<String> editorNames = note.getEditorNames() == null ? List.of() : List.copyOf(note.getEditorNames());
                List<String> issueDescriptions = note.getIssueDescriptions() == null
                        ? List.of() : note.getIssueDescriptions().stream().map(s -> s == null ? "" : s.trim()).toList();

                items.add(new NoteItem(
                        noteIdAttribute,
                        noteDisplay,
                        cursorStyle,
                        noteClassAttribute,
                        globalNoteId,
                        note.isSigned(),
                        fulltxt || editingSavedNote,
                        bgColour,
                        editWarn,
                        note.isEmailNote(),
                        editingSavedNote,
                        Objects.toString(cform.getCaseNote_note(), ""),
                        editingSavedNote ? sharedIssueList : null,
                        minMaxMode,
                        note.isGroupNote(),
                        groupNoteClientUrl,
                        note.hasNewerRevision(),
                        showPrintControl,
                        showEditLink,
                        editAction,
                        isMagicNote,
                        viewLinkAction,
                        viewLinkUrl,
                        viewLinkWindow,
                        viewLinkTitleKey,
                        viewLinkTitleText,
                        viewLinkLabelKey,
                        viewLinkProblem,
                        emailMinMaxMode,
                        note.isCpp() || note.isEmailNote(),
                        bodyMode,
                        rawNote,
                        formattedNodes,
                        shortText,
                        showObservationInWrapper,
                        observationDateText,
                        note.isCpp(),
                        rev == null ? "N/A" : rev,
                        cppHistoryNoteId,
                        showBottomMin,
                        showSignatureBlock,
                        rev != null,
                        Objects.toString(rev, ""),
                        editorNames,
                        showEncounterTime,
                        Objects.toString(note.getEncounterTime(), ""),
                        Objects.toString(note.getEncounterType(), ""),
                        issueDescriptions));

                if (noteId != null && noteId.longValue() != savedId
                        && !fulltxt && !note.isDocument() && !note.isEformData()
                        && !note.isEncounterForm() && !note.isRxAnnotation()
                        && !note.isInvoice() && !note.isEmailNote()) {
                    unlockedNotes.add(noteId);
                }
            }
        }

        boolean renderFallbackEditor = !found && !moreNotes;
        if (renderFallbackEditor && savedId > 0) {
            found = true;
        }
        boolean initialBatch = !moreNotes;
        boolean noteLocked = false;
        boolean noteLockedBySameUser = false;
        String noteLockIpAddress = "";
        CasemgmtNoteLock noteLock = session == null ? null
                : (CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock" + chartPatientNo);
        if (initialBatch && session != null) {
            String noteLockedElsewhere = ChartSessionKeys.noteLockedElsewhere(chartPatientNo);
            noteLocked = session.getAttribute(noteLockedElsewhere) != null;
            session.removeAttribute(noteLockedElsewhere);
            if (noteLock != null) {
                noteLockedBySameUser = noteLock.isLockedBySameUser()
                        && !Objects.equals(noteLock.getSessionId(), request.getRequestedSessionId());
                if (noteLockedBySameUser) {
                    noteLockIpAddress = Objects.toString(noteLock.getIpAddress(), "");
                }
            }
        }
        boolean singleLine = initialBatch && staleFormatProp != null && "yes".equals(staleFormatProp.getValue());
        String noteBody = initialBatch && request.getParameter("noteBody") != null
                ? request.getParameter("noteBody").replaceAll("<br>|<BR>", "\n") : null;
        List<String> templateNames = initialBatch && bean != null && bean.templateNames != null
                ? List.copyOf(bean.templateNames) : List.of();

        return new ChartNotesAjaxViewModel(
                false,
                items,
                renderFallbackEditor,
                offset,
                savedId,
                Objects.toString(cform.getCaseNote_note(), ""),
                renderFallbackEditor ? sharedIssueList : null,
                noteSize,
                maxId,
                found,
                initialBatch,
                cform.isRestoredDraftPending(),
                noteLocked,
                noteLockedBySameUser,
                noteLockIpAddress,
                singleLine,
                insertReason(request),
                unlockedNotes,
                noteBody,
                templateNames);
    }

    private static int parseOffset(String rawOffset) {
        if (rawOffset == null || rawOffset.isBlank()) {
            return 0;
        }
        return Integer.parseInt(rawOffset);
    }

    private static Date computeStaleDate(UserProperty staleDateProp) {
        Calendar cal = Calendar.getInstance();
        String strStaleDate = staleDateProp == null ? null : staleDateProp.getValue();
        if (strStaleDate != null && !strStaleDate.isBlank()) {
            if ("A".equalsIgnoreCase(strStaleDate)) {
                cal.set(0, 1, 1);
            } else if ("0".equalsIgnoreCase(strStaleDate)) {
                cal.add(Calendar.MONTH, 1);
            } else {
                cal.add(Calendar.MONTH, Integer.parseInt(strStaleDate));
            }
        } else {
            cal.add(Calendar.YEAR, -1);
        }
        return cal.getTime();
    }

    private static List<Boolean> computeFullTextFlags(List<NoteDisplay> notes, UserProperty staleDateProp, Date staleDate) {
        int noteSize = notes.size();
        int numToDisplay = Integer.MAX_VALUE;
        int numDisplayed = 0;
        List<Boolean> fullTxtFormat = new ArrayList<>(noteSize);
        for (int pos = noteSize - 1; pos >= 0; pos--) {
            NoteDisplay cmNote = notes.get(pos);
            if (cmNote.isCpp()) {
                fullTxtFormat.add(Boolean.FALSE);
                continue;
            }
            if (cmNote.isEmailNote()) {
                fullTxtFormat.add(Boolean.TRUE);
                continue;
            }
            if (cmNote.getObservationDate() == null) {
                fullTxtFormat.add(Boolean.FALSE);
                continue;
            }
            if (noteSize > numToDisplay && staleDateProp == null) {
                if (numDisplayed < numToDisplay && cmNote.getObservationDate().compareTo(staleDate) >= 0) {
                    fullTxtFormat.add(Boolean.TRUE);
                    if (EncounterUtil.EncounterType.FACE_TO_FACE_WITH_CLIENT.getOldDbValue()
                            .equalsIgnoreCase(cmNote.getEncounterType())) {
                        numDisplayed++;
                    }
                } else {
                    fullTxtFormat.add(Boolean.FALSE);
                }
            } else {
                fullTxtFormat.add(cmNote.getObservationDate().compareTo(staleDate) >= 0);
            }
        }
        return fullTxtFormat;
    }

    private static String insertReason(HttpServletRequest request) {
        if (CarlosProperties.getInstance().isPropertyActive("encounter.empty_new_note")) {
            return "";
        }
        String apptDate = request.getParameter("appointmentDate");
        String reason = Objects.toString(request.getParameter("reason"), "");
        if (apptDate == null || apptDate.isEmpty() || "null".equalsIgnoreCase(apptDate)) {
            return "\n[" + UtilDateUtilities.DateToString(new Date(), "dd-MMM-yyyy", request.getLocale())
                    + " .: " + reason + "] \n";
        }
        return "\n[" + convertDateFmt(apptDate) + " .: " + reason + "]\n";
    }

    private static String convertDateFmt(String strOldDate) {
        if (strOldDate == null || strOldDate.isEmpty()) {
            return "";
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd");
        try {
            Date tempDate = fmt.parse(strOldDate);
            return new SimpleDateFormat("dd-MMM-yyyy").format(tempDate);
        } catch (ParseException ex) {
            MiscUtils.getLogger().error("Error", ex);
            return "";
        }
    }

    private static boolean largeNote(String note) {
        int threshold = 10;
        int pos = -1;
        for (int count = 0; (pos = note.indexOf('\n', pos + 1)) != -1; count++) {
            if (count == threshold) {
                return true;
            }
        }
        return false;
    }
}
