<%--
    SPDX-License-Identifier: GPL-3.0-or-later
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    ChartNotesAjax.jsp — AJAX endpoint that returns rendered note HTML fragments.

    Called by notesLoader() in newCaseManagementView.js.jsp via CarlosAjax.updater().
    Returns a batch of notes (controlled by offset/numToReturn params) as HTML
    inserted into #encMainDiv.

    The 1 MB buffer prevents Tomcat 11 response truncation during CSRF filter
    forward dispatch (see ChartNotes.jsp for full explanation).

    @since 2006-01-01
--%>

<%@page buffer="1024kb" %>
<% response.setBufferSize(1024 * 1024); %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.carlosrx.RxPageResolver" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.common.NoteMarkdown" %>
<%@page import="io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver" %>


<%@include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="carlos" prefix="carlos" %>
<%@page import="java.util.Enumeration" %>

<%@page import="java.util.ArrayList, java.util.Iterator, java.text.SimpleDateFormat, java.util.Calendar, java.util.Date, java.text.ParseException" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.UserProperty, io.github.carlos_emr.carlos.casemgmt.model.*" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.web.formbeans.*" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.model.*" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.*" %>
<%@page import="io.github.carlos_emr.carlos.util.DateUtils" %>
<%@page import="io.github.carlos_emr.carlos.documentManager.EDocUtil" %>



<%@page import="io.github.carlos_emr.carlos.documentManager.EDoc" %>


<%@page import="io.github.carlos_emr.carlos.utility.EncounterUtil" %>

<%@page import="io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewAction" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>

<%@page import="io.github.carlos_emr.CarlosProperties" %>
<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.LogSafe" %>
<%@page import="java.util.Objects" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.model.Program" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.web.NoteDisplayNonNote" %>


<%@page import="io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.EmailLog" %>
<%@page import="io.github.carlos_emr.carlos.managers.EmailManager" %>
<%@page import="io.github.carlos_emr.carlos.managers.EmailComposeManager"%>
<%@page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager"%>
<%@ page import="io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext" %>
<%@ page import="io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean" %>
<%@ page import="io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.SystemPreferences" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed2 = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_casemgmt.notes" rights="r" reverse="<%=true%>">
    <%authed2 = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_casemgmt.notes");%>
</security:oscarSec>
<%
    if (!authed2) {
        return;
    }
%>

<%
    String ctx = request.getContextPath();

    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    boolean chartNotesEncounterTimeEnabled = false;
    try {
        SystemPreferencesDao chartNotesPrefsDao = SpringUtils.getBean(SystemPreferencesDao.class);
        chartNotesEncounterTimeEnabled = chartNotesPrefsDao != null && chartNotesPrefsDao.isReadBooleanPreference(
                SystemPreferences.CLINIC_SETTINGS_KEYS.enable_encounter_time);
    } catch (RuntimeException ignored) {
        chartNotesEncounterTimeEnabled = false;
    }
    EmailManager emailManager = SpringUtils.getBean(EmailManager.class);
EmailComposeManager emailComposeManager = SpringUtils.getBean(EmailComposeManager.class);

    String pId = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.resolve(request);
    Program program = null;
    if (pId == null) {
        pId = "";
    } else {
        ProgramDao programDao = (ProgramDao) SpringUtils.getBean(ProgramDao.class);
        program = programDao.getProgram(Integer.valueOf(pId));
    }

    String chartPatientNo;
    try {
        chartPatientNo = EncounterPatientContext.requireDemographicNo(request);
    } catch (IllegalArgumentException invalidPatient) {
        response.sendError(400);
        return;
    }
    String demographicNo = chartPatientNo;
    EctSessionBean bean = EncounterPatientContext.entryOrLoggedIn(request, loggedInInfo, chartPatientNo);
    // Encounter metadata belongs to the explicitly named chart.

    // This chart's own entry provider: the patient's remembered entry, or the logged-in provider
    // when this login has not entered the chart. The login-wide bean's belongs to whichever chart
    // was entered last, so taking it only when it was this chart's still changed the same chart's
    // edit warnings with the order its windows were opened in (issue #4673).
    String provNo = EncounterPatientContext.entryProvider(request, loggedInInfo, chartPatientNo);
    String rxModulePath = RxPageResolver.modulePath(loggedInInfo);
    String rxChartContext = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request);
    // Note formatting (NoteMarkdown, #4349) is OSCAR 19's opt-in: the clinic property
    // encounter.render_markdown, then the viewing provider's own "Format notes" setting.
    boolean renderMarkdown = SpringUtils.getBean(EchartDisplayPreferenceResolver.class)
            .isNoteFormattingShown(loggedInInfo.getLoggedInProviderNo());

    String dateFormat = "dd-MMM-yyyy H:mm";
    String anotherDateFormat = "dd-MM-yyyy";
    long savedId = 0;
    boolean found = false;
    String bgColour;
    ArrayList<Integer> unLockedNotes = new ArrayList<Integer>();
    ArrayList<Integer> unEditableNotes = new ArrayList<Integer>();

    @SuppressWarnings("unchecked")
    ArrayList<NoteDisplay> notesToDisplay = (ArrayList<NoteDisplay>) request.getAttribute("notesToDisplay");
    if (notesToDisplay == null) {
        // Programming defect: every supported entry path sets this attribute. Surface a
        // visible error so the clinician doesn't mistake a broken render for an empty chart.
        MiscUtils.getLogger().error(
                "notesToDisplay request attribute missing for demographic {} — upstream action misconfigured",
                LogSafe.sanitize(demographicNo));
%>
<div class="alert alert-danger" role="alert">
    Unable to load encounter notes. Please refresh the page.
    If the problem persists, contact your administrator.
</div>
<%
        return;
    }
    int noteSize = notesToDisplay.size();

    SimpleDateFormat jsfmt = new SimpleDateFormat("MMM dd, yyyy");
    Date dToday = new Date();
    String strToday = jsfmt.format(dToday);

    String frmName = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(request, demographicNo);
    CaseManagementEntryFormBean cform = (CaseManagementEntryFormBean) session.getAttribute(frmName);

    if (cform == null) {
        cform = new CaseManagementEntryFormBean();
        session.setAttribute(frmName, cform);
    }

    if (request.getParameter("caseManagementEntryForm") == null) {
        if (cform != null) {
            request.setAttribute("caseManagementEntryForm", cform);
        }
    }

    Integer offset = Integer.parseInt(request.getParameter("offset"));
    int maxId = 0;

//We determine the lock status of the note
    CasemgmtNoteLock casemgmtNoteLock = (CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock" + demographicNo);
%>

<% if (noteSize > 0) { %>
    <%
        int idx = 0;

        //Notes list will contain all notes including most recently saved
        //we need to skip this one when displaying

        //if we're editing a note, check to see if it is locked
        //
        if (cform.getCaseNote().getId() != null) {
            savedId = cform.getCaseNote().getId();
        }

        //Check user property for stale date and show appropriately
        UserProperty uProp = (UserProperty) request.getAttribute(UserProperty.STALE_NOTEDATE);

        Date dStaleDate = null;
        int numToDisplay = Integer.MAX_VALUE;
        int numDisplayed = 0;
        Calendar cal = Calendar.getInstance();
        if (uProp != null) {
            String strStaleDate = uProp.getValue();
            if (strStaleDate.equalsIgnoreCase("A")) {
                cal.set(0, 1, 1);
            } else if (strStaleDate.equalsIgnoreCase("0")) {
                cal.add(Calendar.MONTH, 1);
            } else {
                int pastMths = Integer.parseInt(strStaleDate);
                cal.add(Calendar.MONTH, pastMths);
            }

        } else {
            cal.add(Calendar.YEAR, -1);
        }

        dStaleDate = cal.getTime();

        String noteStr;
        int length;

        /*
         *  Cycle through notes starting from the most recent and marking them for full inclusion or one line display
         *  Need to do this now as we only count face to face encounters against limit of how many to fully display
         *  If no user preference, show at most five face to face encounter notes
         *  Else show all notes withing the user preference
         */
        ArrayList<Boolean> fullTxtFormat = new ArrayList<Boolean>(noteSize);
        int pos;
        idx = 0;

        for (pos = noteSize - 1; pos >= 0; --pos) {
            NoteDisplay cmNote = notesToDisplay.get(pos);

            if (cmNote.isCpp()) {
                fullTxtFormat.add(Boolean.FALSE);
                continue;
            }

			if (cmNote.isEmailNote())
			{
				fullTxtFormat.add(Boolean.TRUE);
                continue;
            }

            if (cmNote.getObservationDate() == null) {
                fullTxtFormat.add(Boolean.FALSE);
                continue;
            }

            if (noteSize > numToDisplay) {
                if (uProp == null) {
                    if (numDisplayed < numToDisplay && cmNote.getObservationDate().compareTo(dStaleDate) >= 0) {
                        fullTxtFormat.add(Boolean.TRUE);

                        if (EncounterUtil.EncounterType.FACE_TO_FACE_WITH_CLIENT.getOldDbValue().equalsIgnoreCase(cmNote.getEncounterType())) {
                            ++numDisplayed;
                        }
                    } else {
                        fullTxtFormat.add(Boolean.FALSE);
                    }
                } else {
                    if (cmNote.getObservationDate().compareTo(dStaleDate) >= 0) {
                        fullTxtFormat.add(Boolean.TRUE);
                    } else {
                        fullTxtFormat.add(Boolean.FALSE);
                    }
                }
            } else {
                if (cmNote.getObservationDate().compareTo(dStaleDate) >= 0) {
                    fullTxtFormat.add(Boolean.TRUE);
                } else {
                    fullTxtFormat.add(Boolean.FALSE);
                }
            }
        } //end of for loop

        boolean fulltxt;
        pos = noteSize - 1;

        String issuesToHide = CarlosProperties.getInstance().getProperty("encounter.hide_notes_with_issue", "");
        String[] is = issuesToHide.split(",");


        int currentNcId = 0;
        String strCurrentNcId = null;
        // begin for loop for rendering notes
        for (idx = 0; idx < noteSize; ++idx) {

            NoteDisplay note = notesToDisplay.get(idx);
            noteStr = note.getNote();
            Integer noteId = note.getNoteId();
            EDoc doc = new EDoc();
            String dispDocNo = "";
            String dispFilename = "";
            String dispStatus = " ";
            String globalNoteId = "";

            if (noteId != null) {
                globalNoteId = note.getNoteId().toString();

                if (note.isDocument()) {

                    globalNoteId = "DOC" + note.getNoteId();
                    doc = EDocUtil.getDocFromNote((long) noteId.intValue());

                    if (doc != null) {
                        dispDocNo = doc.getDocId();
                        dispFilename = doc.getFileName();
                        Character status = doc.getStatus();

                        if (status == 'A') {
                            dispStatus = "active";
                        }
                        //find docname, docno and docstatus
                    }
                } else if (note.isEformData()) {
                    globalNoteId = "EFORM" + note.getNoteId();
                } else if (note.isInvoice()) {
                    globalNoteId = "INV" + note.getNoteId();
                } else if (note.isEmailNote()) {
					if (!emailComposeManager.hasEmailPrivilege(loggedInInfo, SecurityInfoManager.READ)) { continue; }
                    EmailLog emailLog = emailManager.getEmailLogByCaseManagementNoteId(loggedInInfo, Long.valueOf(noteId));
                    if (emailLog == null) {
                        continue;
                    }
                    dispDocNo = String.valueOf(emailLog.getId());
                }
            }

            // An encounter note's text may carry Markdown marks (NoteMarkdown, #4349), shown formatted
            // when formatting is on for this provider; documents, eForms, forms, invoices, history and
            // email notes are generated text and are always shown as before.
            boolean formattedNote = renderMarkdown && note.isTypedEncounterNote();
            String rawNote = noteStr == null ? "" : noteStr;
            noteStr = SafeEncode.forHtml(noteStr);
            fulltxt = fullTxtFormat.get(pos);
            --pos;
            bgColour = CaseManagementViewAction.getNoteColour(note);
            if (fulltxt && formattedNote) {
                // The formatted note, then its stored text in a template: the editor takes the text
                // from there (renderedNoteText), so the marks survive an edit. Both are escaped.
                noteStr = "<div class=\"note-md\">" + NoteMarkdown.toHtml(rawNote) + "</div><template class=\"note-src\">"
                        + SafeEncode.forHtml(rawNote) + "</template>";
            } else if (fulltxt) {
                noteStr = noteStr.replaceAll("\n", "<br>");
            } else {
                // Cut before escaping, so an entity is never cut in half; without its marks.
                String shortText = formattedNote ? NoteMarkdown.toPlainText(rawNote) : rawNote;
                noteStr = SafeEncode.forHtml(shortText.length() > 50 ? shortText.substring(0, 50) : shortText);
            }

            boolean editWarn = !note.isSigned() && !note.getProviderNo().equals(provNo);
            boolean hideCppNotes = CarlosProperties.getInstance().isPropertyActive("encounter.hide_cpp_notes");
            boolean hideDocumentNotes = CarlosProperties.getInstance().isPropertyActive("encounter.hide_document_notes");
            boolean hideEformNotes = CarlosProperties.getInstance().isPropertyActive("encounter.hide_eform_notes");
            //boolean hideMetaData = CarlosProperties.getInstance().isPropertyActive("encounter.hide_metadata");
            boolean hideInvoices = CarlosProperties.getInstance().isPropertyActive("encounter.hide_invoices");

            String noteDisplay = "block";
            if (note.isCpp() && hideCppNotes) {
                noteDisplay = "none";
            }
            if (note.isDocument() && hideDocumentNotes) {
                noteDisplay = "none";
            }
            if (note.isEformData() && hideEformNotes) {
                noteDisplay = "none";
            }

            if (note.isInvoice() && hideInvoices) {
                noteDisplay = "none";
            }

            if (!noteDisplay.equals("none") && issuesToHide.length() > 0) {
                for (String i : is) {
                    if (note.containsIssue(i)) {
                        noteDisplay = "none";
                        break;
                    }
                }
            }

            strCurrentNcId = offset.toString() + String.valueOf(idx + 1);
            currentNcId = Integer.parseInt(strCurrentNcId);

            if (currentNcId > maxId) {
                maxId = currentNcId;
            }

            //String metaDisplay = (hideMetaData)?"none":"block";

            String noteIdAttribute = new StringBuilder("nc").append(offset > 0 ? offset : "").append(idx + 1).toString();
			boolean isMagicNote = note.isDocument() || note.isCpp() || note.isEformData() || note.isEncounterForm() || note.isInvoice();
            String noteClassAttribute = new StringBuilder("note").append(isMagicNote ? "" : " noteRounded encounter-note").toString();
    %>

		<%
			String cursorStyle = (note.isCpp()) ? "cursor: pointer;" : "";
		%>
    <div id="<%=noteIdAttribute%>"
			 style="display: <%= noteDisplay %>; <%= cursorStyle %>"
         class="<%=noteClassAttribute%>">

        <input type="hidden" id="signed<%=globalNoteId%>" value="<%=note.isSigned()%>"/>
        <input type="hidden" id="full<%=globalNoteId%>"
               value="<%=fulltxt || (note.getNoteId() !=null && note.getNoteId().equals(savedId))%>"/>
        <input type="hidden" id="bgColour<%=globalNoteId%>" value="<%=bgColour%>"/>
        <input type="hidden" id="editWarn<%=globalNoteId%>" value="<%=editWarn%>"/>
			<%
			if (note.isEmailNote()) {
			%>
				<input type="hidden" id="emailNote<%=globalNoteId%>" value="true" />
			<%
			}
			%>

        <div id="n<%=globalNoteId%>" class="note-contents">
            <%
                //display last saved note for editing
                if (note.getNoteId() != null && !"".equals(note.getNoteId()) && note.getNoteId().intValue() == savedId) {
                    found = true;
            %>
            <div class='tool-button print-button'>
                <%@ include file="/WEB-INF/jsp/casemgmt/notePrintControl.jspf" %>
            </div>
            <textarea tabindex="7" cols="84" rows="10"
                      class="txtArea boxsizingBorder <%= note.isSigned() ? "" : "unsigned-textarea"%>" wrap="soft"
                      style="line-height: 1.1em;" name="caseNote_note"
                      id="caseNote_note<%=savedId%>"><carlos:encode value='<%= cform.getCaseNote_note() %>' context="html"/></textarea>

            <div class="sig <%= note.isSigned() ? "" : "note-unsigned"%>" id="sig<%=globalNoteId%>">
                <%@ include file="/WEB-INF/jsp/casemgmt/noteIssueList.jsp" %>
            </div>


            <%
            } else { // else display contents of note for viewing
                String rev = note.getRevision();
                    if (note.isDocument() || note.isCpp() || note.isEformData() || note.isEncounterForm() || note.isInvoice() || note.isEmailNote()) {
                        // blank if so it never displays min/max icon for documents
                    } else if (fulltxt) {
            %>
            <img title="<fmt:message key="encounter.MinDisplay.title"/>" id='quitImg<%=globalNoteId%>'
                 alt="<fmt:message key="encounter.MinDisplay.title"/>" data-note-action="min"
                 style='float: right; margin-right: 5px; margin-bottom: 3px; margin-top: 2px;'
                 src='<%=ctx %>/encounter/graphics/triangle_up.gif'/>
            <%
            } else {
            %>
            <img title="<fmt:message key="encounter.MaxDisplay.title"/>" id='quitImg<%=globalNoteId%>'
                 name='fullViewTrigger' alt="Maximize Display" data-note-action="full"
                 style='float: right; margin-right: 5px; margin-top: 2px;'
                 src='<%=ctx %>/encounter/graphics/triangle_down.gif'/>
            <%
                    }

                if (note.isGroupNote())
                {
            %>
            <div style="background-color:#33FFCC; text-align:right">
                Group Note - Editable note in this <a href="#"
                                                      data-note-action="client" data-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/demographic/DemographicEdit?demographic_no=<%= SafeEncode.forUriComponent(note.getLocation()) %>">client</a>
            </div>
            <%
                    if (note.hasNewerRevision()) {
            %>
            <div class="group-note-newer-version" style="background-color:#33FFCC; text-align:right">
                <fmt:message key="encounter.groupNote.newerVersion.msg"/>
            </div>
            <%
                    }
                }

                if (!note.isDocument() && !note.isCpp() && !note.isEformData() && !note.isEncounterForm() && !note.isInvoice() && !note.isEmailNote()) {

            %>
            <%@ include file="/WEB-INF/jsp/casemgmt/notePrintControl.jspf" %>
            <%
                }

                if (!note.isDocument() && !note.isRxAnnotation()) {
                    if (!note.isCpp() && !note.isEformData() && !note.isEncounterForm() && !note.isInvoice() && !note.isEmailNote()) {
                        if (!note.isReadOnly()) {
            %>
            <a title="<fmt:message key="encounter.edit.msgEdit"/>" id="edit<%=globalNoteId%>"
               href="#" data-note-action="<%=editWarn ? "noPrivs" : "edit"%>"
               style="float: right; margin-right: 5px;">
                <fmt:message key="encounter.edit.msgEdit"/>
            </a>
            <%
                }

                }
            } else if (note.isRxAnnotation())//prescription note
            {
                String winName = "dummie";
                int hash = Math.abs(winName.hashCode());
                //get drug from note id.
                RxPrescriptionData.Prescription rx = note.getRxFromAnnotation(note.getNoteLink());

                if (!note.isReadOnly()) {
            %>
            <a title="<fmt:message key="encounter.edit.msgEdit"/>" id="edit<%=globalNoteId%>"
               href="#" data-note-action="<%=editWarn ? "noPrivs" : "edit"%>"
               style="float: right; margin-right: 5px; ">
                <fmt:message key="encounter.edit.msgEdit"/>
            </a>
            <%
                }

                if (rx != null) {
                    String url = request.getContextPath() + rxModulePath + "/ViewStaticScript2?demographicNo=" + SafeEncode.forUriComponent(String.valueOf(rx.getDemographicNo()))
                            + "&regionalIdentifier=" + SafeEncode.forUriComponent(StringUtils.noNull(rx.getRegionalIdentifier()))
                            + "&cn=" + SafeEncode.forUriComponent(StringUtils.noNull(rx.getCustomName()));
                    if (rxChartContext != null && chartPatientNo.equals(String.valueOf(rx.getDemographicNo()))) {
                        url += "&chartContext=" + SafeEncode.forUriComponent(rxChartContext);
                    }
            %>
            <div class="view-links"
                 style="<%=(note.isDocument()||note.isCpp()||note.isEformData()||note.isEncounterForm()||note.isInvoice())?(bgColour):""%>">
                <a class="links" title="<carlos:encode value='<%= rx.getSpecial() %>' context="htmlAttribute"/>" id="view<%=globalNoteId%>" href="#"
                   data-note-action="popup" data-url="<carlos:encode value='<%= url %>' context="htmlAttribute"/>" data-window="<%=hash%>" style="float: right; margin-right: 5px; "> <fmt:message key="encounter.view.rxView"/> </a>
            </div>
            <%
                }
            } else if (note.isDocument() && !note.getProviderNo().equals("-1")) {
                //document annotation
                String url;

                Enumeration em = request.getAttributeNames();

                String winName = "docs" + demographicNo;
                int hash = Math.abs(winName.hashCode());

                String encodedDispDocNo = SafeEncode.forUriComponent(dispDocNo);
                url = request.getContextPath() + "/documentManager/ViewShowDocument?inWindow=true&segmentID=" + encodedDispDocNo;
            %>
            <div class="view-links"
                 style="<%=(note.isDocument()||note.isCpp()||note.isEformData()||note.isEncounterForm()||note.isInvoice())?(bgColour):""%>">
                <a class="links" title="<fmt:message key="encounter.view.docView"/>" id="view<%=globalNoteId%>"
                   href="#" data-note-action="document" data-url="<carlos:encode value='<%= url %>' context="htmlAttribute"/>" data-window="<%=hash%>" style="float: right; "> <fmt:message key="encounter.view"/> </a>
            </div>
            <%
            } else { //document note
                String url;

                Enumeration em = request.getAttributeNames();
                String winName = "docs" + demographicNo;
                int hash = Math.abs(winName.hashCode());

                String encodedDispDocNo = SafeEncode.forUriComponent(dispDocNo);
                url = request.getContextPath() + "/documentManager/ViewShowDocument?inWindow=true&segmentID=" + encodedDispDocNo;
            %>
            <div class="view-links"
                 style="<%=(note.isDocument()||note.isCpp()||note.isEformData()||note.isEncounterForm()||note.isInvoice())?(bgColour):""%>">
                <a class="links" title="<fmt:message key="encounter.view.docView"/>" id="view<%=globalNoteId%>"
                   href="#" data-note-action="document" data-url="<carlos:encode value='<%= url %>' context="htmlAttribute"/>" data-window="<%=hash%>">
                    <fmt:message key="encounter.view"/>
                </a>
            </div>
            <%
                }

                if (note.isEformData()) {
                    String winName = "eforms" + demographicNo;
                    int hash = Math.abs(winName.hashCode());
                    String url = request.getContextPath() + "/eform/efmshowform_data?fdid=";

                    CaseManagementNoteLink noteLink = note.getNoteLink();
                    if (noteLink != null) url += noteLink.getTableId();
                    else url += note.getNoteId();

            %>
            <div class="view-links"
                 style="<%=(note.isDocument()||note.isCpp()||note.isEformData()||note.isEncounterForm()||note.isInvoice())?(bgColour):""%>">
                <a class="links" title="<fmt:message key="encounter.view.eformView"/>" id="view<%=globalNoteId%>"
                   href="#" data-note-action="eform" data-url="<carlos:encode value='<%= url %>' context="htmlAttribute"/>" data-window="<%=hash%>"> <fmt:message key="encounter.view"/> </a>
            </div>
            <%
            } else if (note.isInvoice()) {
                String winName = "invoice" + demographicNo;
                int hash = Math.abs(winName.hashCode());
                String url = request.getContextPath() + ((NoteDisplayNonNote) note).getLinkInfo();
            %>
            <div class="view-links"
                 style="<%=(note.isDocument()||note.isCpp()||note.isEformData()||note.isEncounterForm()||note.isInvoice())?(bgColour):""%>">
                <a class="links" title="<fmt:message key="encounter.view.eformView"/>" id="view<%=globalNoteId%>"
                   href="#" data-note-action="popup" data-url="<carlos:encode value='<%= url %>' context="htmlAttribute"/>" data-window="<%=hash%>"> <fmt:message key="encounter.view"/> </a>
            </div>
            <%
            } else if (note.isEncounterForm()) {
                NoteDisplayNonNote formEntry = (NoteDisplayNonNote) note;
                SimpleDateFormat simpleDateFormat = new SimpleDateFormat(anotherDateFormat);
                String createdDate = "";
                if (formEntry.getCreated() != null) {
                    createdDate = simpleDateFormat.format(formEntry.getCreated());
                }
                String winName = formEntry.getNote().trim() + demographicNo + createdDate;
                int hash = Math.abs(winName.hashCode());
                String url = request.getContextPath() + formEntry.getLinkInfo();
            %>
            <div class="view-links"
                 style="<%=(note.isDocument()||note.isCpp()||note.isEformData()||note.isEncounterForm()||note.isInvoice())?(bgColour):""%>">
                <% if (formEntry.getProblem() != null) { %>
                <i class="fa-solid fa-triangle-exclamation" role="img" aria-label="<carlos:encode value='<%= formEntry.getProblem() %>' context="htmlAttribute"/>" title="<carlos:encode value='<%= formEntry.getProblem() %>' context="htmlAttribute"/>"></i>
                <% } %>
                <a class="links" title="<fmt:message key="encounter.view.eformView"/>" id="view<%=globalNoteId%>"
                   href="#" data-note-action="form" data-url="<carlos:encode value='<%= url %>' context="htmlAttribute"/>" data-window="<%=hash%>started"><fmt:message key="encounter.view"/></a>
            </div>
            <%
            } else if (note.isEmailNote()) {
                String url = request.getContextPath() + "/admin/ManageEmails?method=resendEmail&logId=" + SafeEncode.forUriComponent(dispDocNo);
							if (fulltxt) {
								%>
									<img title='Minimize Display' id='readOnlyQuitImg<%=globalNoteId%>' style='float: right;' alt='Minimize Display' data-note-action="minReadOnly" data-note-id="<carlos:encode value='<%= globalNoteId %>' context="htmlAttribute"/>" src='<%=ctx %>/encounter/graphics/triangle_up.gif'>
								<%
							} else {
                                // STRUTS2 TODO - below image MaxDisplay.title might need further setup to be available to the fmt bundle below
                                // moved over from commit by Italiya 2025-02-10 as part of merging changes during STRUTS2 migration
                               %>
                                    <img title="<fmt:message key="encounter.MaxDisplay.title"/>" id='fullImg<%=globalNoteId%>' alt="Maximize Display" data-note-action="full" style='float: right;' src='<%=ctx %>/encounter/graphics/triangle_down.gif' />
                               <%
                            }
                            %>
            <div class="view-links" style="<%=(isMagicNote)?(bgColour):""%>">
                <a class="links" title="<fmt:message key="encounter.view.docView"/>" id="view<%=globalNoteId%>"
                   href="#" data-note-action="email" data-url="<carlos:encode value='<%= url %>' context="htmlAttribute"/>"><fmt:message key="encounter.view"/> </a>
            </div>
            <%
                }
            %>

							<div id="wrapper<%=globalNoteId%>" style="<%=(note.isDocument()||note.isCpp()||note.isEformData()||note.isEncounterForm()||note.isInvoice())?(bgColour):""%>">
                    <%-- render the note contents here --%>
			  				<div id="txt<%=globalNoteId%>" name="<%=(note.isCpp()||note.isEmailNote())?"expandableReadonlyNoteText":""%>">

                    <%=noteStr%>
                </div> <!-- end of txt<%=globalNoteId%> -->
                <%
		  							if (note.isCpp()||note.isEformData()||note.isEncounterForm()||note.isInvoice())
		  							{
                %>
                <div id="observation<%=globalNoteId%>" style="display:ruby;">
                    <fmt:message key="encounter.encounterDate.title"/>:&nbsp;
                    <span id="obs<%=globalNoteId%>"><%=note.getObservationDate() != null ? SafeEncode.forHtml(DateUtils.getDate(note.getObservationDate(), dateFormat, request.getLocale())) : "N/A"%></span>
                    <%
                        if (note.isCpp()) {
                    %>
                    &nbsp;
                    <fmt:message key="encounter.noteRev.title"/>
                    <%

                        if (rev != null) {
                            if (globalNoteId.contains("EFORM")) {
                    %>
                    <a style="color:#ddddff;" href="#"
                       data-note-action="history" data-note-id="<carlos:encode value='<%= globalNoteId.replace("EFORM","") %>' context="htmlAttribute"/>"><carlos:encode value='<%= rev %>' context="html"/>
                    </a>
                    <%
                    } else {
                    %>
                    <a style="color:#ddddff;" href="#"
                       data-note-action="history" data-note-id="<carlos:encode value='<%= globalNoteId %>' context="htmlAttribute"/>"><carlos:encode value='<%= rev %>' context="html"/>
                    </a>
                    <%
                        }
                    } else {
                    %>
                    N/A
                    <%
                            }
                        }
                    %>
                </div> <!-- end of observation<%=globalNoteId%> -->
                <%
                    }
                %>
            </div> <!-- end of wrapper<%=globalNoteId%> -->
            <%

                if (!note.isEmailNote() && largeNote(noteStr)) {
            %>
            <img title="<fmt:message key="encounter.MinDisplay.title"/>" id='bottomQuitImg<%=globalNoteId%>'
                 alt="<fmt:message key="encounter.MinDisplay.title"/>" data-note-action="min"
                 style='float: right; margin-right: 5px; margin-bottom: 3px;'
                 src='<%=ctx %>/encounter/graphics/triangle_up.gif'/>
            <%
                }

						if (!note.isDocument() && !note.isCpp() && !note.isEformData() && !note.isEncounterForm() && !note.isInvoice())
						{
						%>
							<div id="sig<%=globalNoteId%>" class="sig" style="<%=note.isEmailNote()?(bgColour):""%>">
								<div id="sumary<%=globalNoteId%>" style="<%=note.isEmailNote()?"color: #FFF !important":""%>">
                    <div id="observation<%=globalNoteId%>" style="float: right; margin-right: 3px;">
                        <fmt:message key="encounter.encounterDate.title"/>:&nbsp;
                        <span id="obs<%=globalNoteId%>"><carlos:encode value='<%= DateUtils.getDate(note.getObservationDate(), dateFormat, request.getLocale()) %>' context="html"/></span>&nbsp;
                        <%if (!note.isEmailNote()) {%>
                            <fmt:message key="encounter.noteRev.title"/>
                        <%
                            if (rev != null) {
                        %>
                        <a href="#" data-note-action="history" data-note-id="<carlos:encode value='<%= globalNoteId %>' context="htmlAttribute"/>"><carlos:encode value='<%= rev %>' context="html"/>
                        </a>
                        <%
                        } else {
                        %>
                        N/A
                        <%
                            }
                        %>
											<%}%>
                    </div>



									<%if (!note.isEmailNote()) {%>
                    <div>
                        <span style="float: left;"><fmt:message key="encounter.editors.title"/>:</span>
                        <ul style="list-style: none inside none; margin: 0;">
                            <%
                                ArrayList<String> editorNames = note.getEditorNames();
                                Iterator<String> it = editorNames.iterator();
                                int count = 0;
                                int MAXLINE = 2;
                                while (it.hasNext()) {
                                    String providerName = it.next();

                                    if (count % MAXLINE == 0) {
                                        out.print("<li>" + SafeEncode.forHtml(providerName) + "; ");
                                    } else {
                                        out.print(SafeEncode.forHtml(providerName) + "</li>");
                                    }
                                    if (it.hasNext()) ++count;
                                }
                                if (count % MAXLINE == 0) out.print("</li>");
                            %>
                        </ul>
                    </div>
									<%}%>


                    <%
                        if (chartNotesEncounterTimeEnabled || (program != null && program.getEnableEncounterTime())) {
                    %>
                    <div style="clear: right; margin-right: 3px; float: right;">
                        <fmt:message key="encounter.encounterTime.title"/>:&nbsp;<span
                            id="encTime<%=globalNoteId%>"><carlos:encode value='<%= note.getEncounterTime() %>' context="html"/></span>
                    </div>
                    <% } %>

									<%if (!note.isEmailNote()) {%>
                    <div style="clear: right; margin-right: 3px; float: right;">
                        <fmt:message key="encounter.encType.title"/>:&nbsp;
                        <span id="encType<%=globalNoteId%>"><%=note.getEncounterType().equals("") ? "" : "&quot;" + SafeEncode.forHtml(note.getEncounterType()) + "&quot;"%></span>
                    </div>

                    <div>
                        <span style="float: left;"><fmt:message key="encounter.assignedIssues.title"/></span>
                        <%
                            ArrayList<String> issueDescriptions = note.getIssueDescriptions();

                            if (issueDescriptions.size() > 0) {
                        %>
                        <ul style="float: left; list-style:none; margin: 0;">
                            <%
                                for (String issueDescription : issueDescriptions) {
                            %>
                            <li><carlos:encode value='<%= issueDescription.trim() %>' context="html"/>
                            </li>
                            <%
                                }
                            %>
                        </ul>
                        <%
                            }
                        %>
                        <br style="clear: both;"/>
                    </div> <!-- end of assigned title -->
									<%}%>

										<%if (note.isEmailNote()) {%>
										<div>
											Email Note
										</div>
										<%}%>
                </div> <!-- end of div summary<%=globalNoteId%> -->
            </div> <!-- end of div sig<%=globalNoteId%> -->
            <%
                        } // end of if (!note.isDocument() && !note.isCpp() && !note.isEformData() && !note.isEncounterForm() && !note.isInvoice())
                    }

                    // Collect note ids for deferred fullView click-listener attachment
                    // emitted once at the end of this page. CPP notes must stay eligible
                    // (see cursorStyle assignment above), so this sits outside the
                    // !isCpp type-guard above.
                    if (note.getNoteId() != null && note.getNoteId() != savedId
                            && !fulltxt && !note.isDocument() && !note.isEformData()
                            && !note.isEncounterForm() && !note.isRxAnnotation()
                            && !note.isInvoice() && !note.isEmailNote()) {
                        unLockedNotes.add(note.getNoteId());
                    }
            %>
        </div><!-- end of note contents -->
    </div>
    <!-- end of note wrapper -->
    <%
                }
            %>
<% } %> <%-- END OF "not empty notesToDisplay" --%>


<%
    if (!found && request.getAttribute("moreNotes") == null) {
        //if we didn't find note but savedId is > 0 then we have a note to edit which is not part of the quick chart
        if (savedId > 0) {
            found = true;
        }

        //savedId = 0;
%>
<div id="nc<%=offset%><%=savedId%>" class="note noteRounded encounter-note">
    <input type="hidden" id="signed<%=savedId%>" value="false"/>
    <input type="hidden" id="full<%=savedId%>" value="true"/>
    <input type="hidden" id="bgColour<%=savedId%>" value="color:#000000;background-color:#CCCCFF;"/>
    <input type="hidden" id="editWarn<%=savedId%>" value="false"/>
    <div id="n<%=savedId%>">
        <textarea tabindex="7" cols="84" rows="10" class="txtArea boxsizingBorder" wrap="soft"
                  style="line-height: 1.1em;" name="caseNote_note"
                  id="caseNote_note<%=savedId%>"><carlos:encode value='<%= cform.getCaseNote_note() %>' context="html"/></textarea>
        <div class="sig" id="sig<%=savedId%>">
            <%@ include file="/WEB-INF/jsp/casemgmt/noteIssueList.jsp" %>
        </div> <!-- end of div sig<%=savedId%> -->


    </div> <!-- end of div n<%=savedId%>  -->
</div>
<!-- end of div nc<%=offset%><%=savedId%> -->

<%
    }
%>

<%
    boolean renderMoreNotesScript = request.getAttribute("moreNotes") == null;
    boolean hasNoteLock = casemgmtNoteLock != null;
    // The editor opened a new note because the note it was asked for is being edited by another
    // provider. It leaves a marker for this list to say so once; the cached lock is this provider's
    // own lock on the new note, so it no longer carries that fact (#6992).
    boolean noteLocked = false;
    if (renderMoreNotesScript) {
        String noteLockedElsewhere = io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys.noteLockedElsewhere(demographicNo);
        noteLocked = session.getAttribute(noteLockedElsewhere) != null;
        session.removeAttribute(noteLockedElsewhere);
    }
    // Asked whatever the marker says. The new note opened beside a locked note has a lock of its
    // own, and this provider may already hold that one in another browser. Without the question
    // the lock is never moved here and every save of the new note is refused.
    boolean noteLockedBySameUser = false;
    String noteLockIpAddress = "";
    if (renderMoreNotesScript && hasNoteLock) {
        noteLockedBySameUser = casemgmtNoteLock.isLockedBySameUser()
                && !Objects.equals(casemgmtNoteLock.getSessionId(), request.getRequestedSessionId());
        if (noteLockedBySameUser) {
            noteLockIpAddress = casemgmtNoteLock.getIpAddress();
        }
    }

    String singleLineFormat = "false";
    if (renderMoreNotesScript) {
        UserProperty slProp = (UserProperty) request.getAttribute(UserProperty.STALE_FORMAT);
        if (slProp != null && slProp.getValue().equals("yes")) {
            singleLineFormat = "true";
        }
    }

    String noteBody = null;
    if (renderMoreNotesScript && request.getParameter("noteBody") != null) {
        noteBody = request.getParameter("noteBody").replaceAll("<br>|<BR>", "\n");
    }
%>
<%-- Each successful batch has a marker, including the zero-note end of a chart.
     Only the current request may consume its state and start an editor. --%>
<div hidden data-note-batch data-size="<%=noteSize%>" data-offset="<%=offset%>" data-max-id="<%=maxId%>"
     data-found="<%=found%>" data-saved-id="<%=savedId%>" data-initial="<%=renderMoreNotesScript%>"
     data-restored-draft-pending="<carlos:encode value='<%= Boolean.toString(cform.isRestoredDraftPending()) %>' context="htmlAttribute"/>"
     data-locked="<%=noteLocked%>" data-same-user="<%=noteLockedBySameUser%>"
     data-lock-address="<carlos:encode value='<%= noteLockIpAddress %>' context="htmlAttribute"/>" data-single-line="<%=singleLineFormat%>"
     data-reason="<carlos:encode value='<%= insertReason(request) %>' context="htmlAttribute"/>">
    <% for (Integer id : unLockedNotes) { %>
        <span data-unlocked="<%=id%>"></span>
    <% } %>
    <% if (noteBody != null) { %>
        <span data-body="<carlos:encode value='<%= noteBody %>' context="htmlAttribute"/>"></span>
    <% } %>
    <% if (renderMoreNotesScript && bean.templateNames != null) {
        for (String templateName : bean.templateNames) { %>
        <span data-template="<carlos:encode value='<%= templateName %>' context="htmlAttribute"/>"></span>
    <%  }
       } %>
</div>

<%!
    /*
     *Insert encounter reason for new note
     */

    protected String insertReason(HttpServletRequest request) {
        if (CarlosProperties.getInstance().isPropertyActive("encounter.empty_new_note")) {
            return new String();
        }
        String encounterText = "";
        String apptDate = request.getParameter("appointmentDate");
        String reason = request.getParameter("reason");

        if (reason == null) {
            reason = "";
        }

        if (apptDate == null || apptDate.equals("") || apptDate.equalsIgnoreCase("null")) {
            encounterText = "\n[" + UtilDateUtilities.DateToString(new java.util.Date(), "dd-MMM-yyyy", request.getLocale()) + " .: " + reason + "] \n";
        } else {
            apptDate = convertDateFmt(apptDate);
            encounterText = "\n[" + apptDate + " .: " + reason + "]\n";
        }

        return encounterText;
    }

    protected String convertDateFmt(String strOldDate) {
        String strNewDate = "";
        if (strOldDate != null && strOldDate.length() > 0) {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd");
            try {

                Date tempDate = fmt.parse(strOldDate);
                strNewDate = new SimpleDateFormat("dd-MMM-yyyy").format(tempDate);

            } catch (ParseException ex) {
                MiscUtils.getLogger().error("Error", ex);
            }
        }

        return strNewDate;
    }

    protected boolean largeNote(String note) {
        final int THRESHOLD = 10;
        boolean isLarge = false;
        int pos = -1;

        for (int count = 0; (pos = note.indexOf("\n", pos + 1)) != -1; ++count) {
            if (count == THRESHOLD) {
                isLarge = true;
                break;
            }
        }

        return isLarge;
    }
%>
