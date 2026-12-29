<%--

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
    Purpose:
        Waiting-list manager: lists the patients on one waiting list of the logged-in
        provider's schedule group, in position order, and lets staff maintain them.

    Features:
        List picker over the group's current lists; choosing one reloads the page.
        A row's note and "on list since" date are saved by posting to
        waitinglist/SetupDisplayWaitingList?update=Y with the selectors
        demographicNumSelected / wlNoteSelected / onListSinceSelected naming that row.
        Remove posts to waitinglist/RemoveFromWaitingList in a popup. Both writes
        require POST and _demographic write; this page itself needs _demographic read.
        Opens the patient's Master Record and an appointment-booking popup per row.
        "Create List" opens waitinglist/WLEditWaitingListNameAction, for roles
        containing "admin". Reached from Report > Waiting List when
        DEMOGRAPHIC_WAITING_LIST is true.
        List, patient and provider names and notes go through the CARLOS encoder.

    Parameters:
        Rendered by waitinglist/SetupDisplayWaitingList (waitingListId selects the list),
        which sets request attribute WLId and session attributes waitingList,
        waitingListName, waitingListNames, allProviders, nbPatients and today.

    @since 2026-04-15 at this WEB-INF path (#1674); the page predates CARLOS
        (its header is dated 2001-2002).
--%>

<%@page import="io.github.carlos_emr.carlos.utility.SessionConstants" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@page import="io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ProviderPreference" %>
<%
    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");

    String styleClass = "data2";
%>
<%@ page
        import="java.util.*, io.github.carlos_emr.carlos.waitinglist.bean.*" %>
<%@ page import="io.github.carlos_emr.carlos.waitinglist.bean.WLWaitingListNameBeanHandler" %>
<%@ page import="io.github.carlos_emr.carlos.waitinglist.bean.WLWaitingListNameBean" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.securityupdate.msgMaximumCharacters" var="waitingListNoteLimitMessage"/>
<fmt:message key="oscarwaitinglist.displayWaitingList.confirmOtherRows" var="waitingListOtherRowsMessage"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String wlid = (String) request.getAttribute("WLId");
    if (wlid == null) {
        request.setAttribute("WLId", "0");
    }
%>
<link rel="stylesheet" type="text/css"
      href="<%= request.getContextPath() %>/encounter/encounterStyles.css">
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key='oscarwaitinglist.displayWaitingList.title'/></title>

        <!-- calendar stylesheet -->
        <link rel="stylesheet" type="text/css" media="all"
              href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1">

        <style>
            .master-record-button {
                background: none;
                border: 0;
                padding: 0;
                color: LinkText;
                cursor: pointer;
                font: inherit;
                text-align: inherit;
                text-decoration: underline;
            }
        </style>

        <!-- main calendar program -->
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>

        <!-- language for the calendar -->
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key='global.javascript.calendar'/>"></script>

        <!-- the following script defines the Calendar.setup helper function, which makes
               adding a calendar a matter of 1 or 2 lines of code. -->
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>

    </head>
    <body class="BodyStyle" vlink="#0000FF"
          onload='window.resizeTo(900,400)'>
    <!--  -->
    <form action="${pageContext.request.contextPath}/waitinglist/SetupDisplayWaitingList?update=Y" method="post">
        <%-- #6141: a note longer than the column holds is refused, and so is a date that cannot be read;
             nothing on the list changes. --%>
        <c:if test="${not empty waitingListNoteErrors}">
            <div role="alert" data-carlos-waiting-list-note-error="true" style="color: #b00020; font-weight: bold; margin: 4px;">
                <c:forEach var="noteError" items="${waitingListNoteErrors}">
                    <carlos:encode value="${noteError}"/><br/>
                </c:forEach>
            </div>
        </c:if>

        <%-- The posted row's patient was taken off the list since the page was drawn. Nothing was saved, and no
             row is left to hold the typed note, so the message shows it. --%>
        <c:if test="${waitingListEntryGone}">
            <div role="alert" data-carlos-waiting-list-entry-gone="true" style="color: #b00020; font-weight: bold; margin: 4px;">
                <fmt:message key="oscarwaitinglist.displayWaitingList.entryGone"/>
                <c:if test="${not empty waitingListSubmittedNote}">
                    <fmt:message key="oscarwaitinglist.displayWaitingList.typedNote"/>
                    <div style="color: #000000; font-weight: normal; white-space: pre-wrap;"><carlos:encode value="${waitingListSubmittedNote}"/></div>
                </c:if>
            </div>
        </c:if>

        <input type="hidden" name="demographicNumSelected" value=""/>
        <input type="hidden" name="wlNoteSelected" value=""/>
        <input type="hidden" name="onListSinceSelected" value=""/>


        <input type="hidden" name="waitingListId" value=""/>
        <input type="hidden" name="update" value=""/>


        <table class="MainTable" id="scrollNumber1" name="encounterTable">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowRightColumn" colspan="2" width="85%">
                    <table class="TopStatusBar">
                        <tr>
                            <td><fmt:message key='oscarwaitinglist.displayWaitingList.currentList'/> <c:if test="${not empty waitingListName}">
                                ${carlos:forHtml(waitingListName)}
                            </c:if></td>
                            <td align="right"></td>

                            <td align="left"><fmt:message key='oscarwaitinglist.displayWaitingList.selectWaitingList'/></td>
                            <td>
                                <select name="selectedWL" id="selectedWL">
                                <option value=""></option>
                                        <%
                                	String providerNo = (String)session.getAttribute("user");
                                	String groupNo = "";
                                	ProviderPreference providerPreference=(ProviderPreference)session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
                                    if(providerPreference.getMyGroupNo() != null){
                                    	groupNo = providerPreference.getMyGroupNo();
                                    }
                                    WLWaitingListNameBeanHandler wlNameHd = new WLWaitingListNameBeanHandler(groupNo, providerNo);
                                    List allWaitingListName = wlNameHd.getWaitingListNameList();
                                    for(int i=0; i<allWaitingListName.size(); i++){
                                        WLWaitingListNameBean wLBean = (WLWaitingListNameBean) allWaitingListName.get(i);
                                        String id = wLBean.getId();
                                        String name = wLBean.getWaitingListName();                                       
                                        String selected = id.compareTo((String) request.getAttribute("WLId")==null?"0":(String) request.getAttribute("WLId"))==0?"SELECTED":"";                                        
                                %>
                                <option value="<carlos:encode value='<%= id %>' context="htmlAttribute"/>" <%=selected%>><carlos:encode value='<%= name %>'/>
                                </option>
                                        <%}%>
                                </select> <INPUT type="button" onClick="goToPage()" value="<fmt:message key='oscarwaitinglist.displayWaitingList.generateReport'/>">
                                        <%
        SecurityInfoManager wlSecurityInfoManager = OscarRoleObjectPrivilege.findSecurityInfoManager();
        LoggedInInfo wlLoggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (OscarRoleObjectPrivilege.hasExactActiveRole(wlSecurityInfoManager, wlLoggedInInfo, "admin")) {
%> <a href="#" onclick="popupEditWlNamePage();"
      style="color: #000000; text-decoration: none;"><fmt:message key='oscarwaitinglist.displayWaitingList.createList'/></a> <%
        }
%>

                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableLeftColumn"></td>
                <td class="tableColumnEven">
                    <table border=0 cellspacing=4 width="100%">
                        <tr>
                            <td>
                                <table>
                                    <tr>
                                        <td>
                                    <tr>
                                        <td align="left" class="Header" width="20"></td>
                                        <td align="left" class="Header" width="100"><fmt:message key='oscarwaitinglist.displayWaitingList.patientName'/></td>
                                        <td align="center" class="Header" width="370"><fmt:message key='oscarwaitinglist.displayWaitingList.note'/></td>
                                        <td align="left" class="Header" width="50">
                                            <fmt:message key='oscarwaitinglist.displayWaitingList.dateOfRequest'/><br/>
                                            <fmt:message key='oscarwaitinglist.displayWaitingList.dateFormat'/>
                                        </td>
                                        <td align="center" class="Header" width="300"><fmt:message key='oscarwaitinglist.displayWaitingList.provider'/></td>
                                        <td align="left" class="Header" width="50"></td>
                                    </tr>
                                    <c:forEach var="waitingListBean" items="${waitingList.waitingList}" varStatus="ctr">
                                        <%-- The row's fields are named waitingListBean[i].x: setParameters() reads the
                                             index out of the name and the update posts them under those names, which
                                             is the shape SetupDisplayWaitingList requires. The plain names left over
                                             from the Struts 1 indexed tags never reached the action. --%>
                                        <input type="hidden" name="waitingListBean[${ctr.index}].demographicNo" value="${carlos:forHtmlAttribute(waitingListBean.demographicNo)}"/>

                                        <c:set var="styleClass" value="${(ctr.index % 2 == 0) ? 'data5' : 'data2'}"/>

                                    <tr>
                                        <td><a name="anchor_${ctr.index}"></a></td>
                                    </tr>
                                    <tr>
                                        <td class="${styleClass}">
                                            ${carlos:forHtml(waitingListBean.position)}
                                        </td>
                                        <td class="${styleClass}">
                                            <button type="button" class="master-record-button" onclick="popupDemographicPage('<%= request.getContextPath() %>/demographic/DemographicEdit?demographic_no=${carlos:forJavaScript(carlos:forUriComponent(waitingListBean.demographicNo))}'); return false;">
                                                ${carlos:forHtml(waitingListBean.patientName)}
                                            </button>
                                            <input type="button" value="<fmt:message key='oscarwaitinglist.displayWaitingList.update'/>" name="update_${ctr.index}" style="font-size: 7pt;"
                                                   onClick="updateWaitingList('${carlos:forJavaScript(waitingListBean.waitingListID)}', ${ctr.index});"/>
                                        </td>
                                        <td class="${styleClass}">
                                            <fmt:message key="oscarwaitinglist.displayWaitingList.note" var="waitingListNoteLabel"/>
                                            <%-- #6141: a refused note's message also sits by the note box of the row it came
                                                 from. That is the row the action validated in wlNoteSelected, with the
                                                 patient number posted for it (a list re-ordered since the page was drawn
                                                 shows the message above the list only). --%>
                                            <c:set var="noteRowSelector" value="waitingListBean[${ctr.index}].note"/>
                                            <c:set var="noteRefusedHere" value="${not empty waitingListNoteErrors and param.wlNoteSelected eq noteRowSelector and param[param.demographicNumSelected] eq waitingListBean.demographicNo}"/>
                                            <%-- #6139: on that refused row the box shows the note the user posted (the action's
                                                 waitingListSubmittedNote request attribute, encoded for the text-area body), not
                                                 the saved note, so a refusal does not cost them what they typed. Any other row,
                                                 or a row whose patient no longer matches, shows its saved note as before. --%>
                                            <textarea cols="45" name="waitingListBean[${ctr.index}].note" id="waitingListNote_${ctr.index}" aria-label="${carlos:forHtmlAttribute(waitingListNoteLabel)}"<c:if test="${noteRefusedHere}"> aria-invalid="true" aria-describedby="waitingListNoteError_${ctr.index}"</c:if> class="data3">
${noteRefusedHere ? carlos:forHtmlContent(waitingListSubmittedNote) : carlos:forHtmlContent(waitingListBean.note)}</textarea>
                                            <c:if test="${noteRefusedHere}">
                                                <div role="alert" id="waitingListNoteError_${ctr.index}" data-carlos-waiting-list-note-row-error="true" style="color: #b00020; font-weight: bold;">
                                                    <c:forEach var="noteError" items="${waitingListNoteErrors}">
                                                        <carlos:encode value="${noteError}"/><br/>
                                                    </c:forEach>
                                                </div>
                                            </c:if>
                                        </td>
                                        <td class="${styleClass}">
                                            <fmt:message key="oscarwaitinglist.displayWaitingList.dateOfRequest" var="waitingListDateLabel"/>
                                            <input type="text" name="waitingListBean[${ctr.index}].onListSince" value="${carlos:forHtmlAttribute(noteRefusedHere ? waitingListSubmittedDate : waitingListBean.onListSince)}" id="waitingListOnListSince_${ctr.index}" aria-label="${carlos:forHtmlAttribute(waitingListDateLabel)}"<c:if test="${noteRefusedHere and waitingListDateRefused}"> aria-invalid="true" aria-describedby="waitingListNoteError_${ctr.index}"</c:if> class="data3"/>
                                            <img src="<%= request.getContextPath() %>/images/cal.gif" id="referral_date_cal_${ctr.index}">
                                            <script type="text/javascript">
                                                Calendar.setup({
                                                    inputField: "waitingListOnListSince_${ctr.index}",
                                                    ifFormat: "%Y-%m-%d",
                                                    showsTime: false,
                                                    button: "referral_date_cal_${ctr.index}",
                                                    singleClick: true,
                                                    step: 1
                                                });
                                            </script>
                                        </td>
                                        <td class="${styleClass}">
                                            <select name="selectedProvider" class="data3">
                                                <c:forEach var="allProvider" items="${allProviders}">
                                                    <option value="${carlos:forHtmlAttribute(allProvider.providerID)}">
                                                            ${carlos:forHtml(allProvider.providerName)}
                                                    </option>
                                                </c:forEach>
                                            </select>
                                            <a href="#" onClick="popupPage(${ctr.index}, '${carlos:forJavaScript(waitingListBean.demographicNo)}', '${carlos:forJavaScript(today)}', 400, 780, '<%= request.getContextPath() %>/schedule/FlipView?originalpage=<%= request.getContextPath() %>/waitinglist/SetupDisplayWaitingList'); return false;">
                                                <fmt:message key='oscarwaitinglist.displayWaitingList.makeAppointment'/>
                                            </a>
                                        </td>
                                        <td class="${styleClass}">
                                            <a href="#" onClick="removePatient('${carlos:forJavaScript(waitingListBean.demographicNo)}', '${carlos:forJavaScript(WLId)}');"><fmt:message key='oscarwaitinglist.displayWaitingList.remove'/></a>
                                        </td>
                                    </tr>
                                    </c:forEach>
                            </td>
                        </tr>
                    </table>
                    <table>
                        <tr>

                            <td><input type="button" name="closeWindow"
                                       value="<fmt:message key='global.btnClose'/>"
                                       style="font-size: 8pt;" onClick="window.close()"></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
        </table>
    </form>
    <script type="text/javascript">
        function goToPage() {
            var waitingListId =
                document.forms[0].selectedWL.options[document.forms[0].selectedWL.selectedIndex].value;
            document.forms[0].waitingListId.value = waitingListId;
            window.location = "<%=request.getContextPath()%>/waitinglist/SetupDisplayWaitingList?waitingListId=" +
                encodeURIComponent(waitingListId); // codeql[js/xss-through-dom] -- assigns a navigation URL; it does not reinterpret text as HTML.
        }

        function popupEditWlNamePage() {
            var waitingListId =
                document.forms[0].selectedWL.options[document.forms[0].selectedWL.selectedIndex].value;
            document.forms[0].waitingListId.value = waitingListId;

            var redirectPage = "<%=request.getContextPath()%>/waitinglist/WLEditWaitingListNameAction?waitingListId=" +
                encodeURIComponent(waitingListId);
            popupDemographicPage(redirectPage);
        }

        function popupDemographicPage(varpage) { //open a new popup window
            var page = "" + varpage;
            var windowprops = "height=660,width=1000,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0";
            var popup = window.open(page, "studydemo", windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
            }
        }

        function setParameters(thisObj) {

            var thisObjName = thisObj.name;
            var indexNum1 = thisObjName.indexOf("[");
            var indexNum2 = thisObjName.indexOf("]");

            var wlCount = 0;
            if (indexNum1 > 0) {
                wlCount = thisObjName.substring(indexNum1 + 1, indexNum2);
            }
            //alert("setParameters(): wlCount = " + wlCount);
            document.forms[0].demographicNumSelected.value = "waitingListBean[" + wlCount + "].demographicNo";
            document.forms[0].wlNoteSelected.value = "waitingListBean[" + wlCount + "].note";
            document.forms[0].onListSinceSelected.value = "waitingListBean[" + wlCount + "].onListSince";
            //alert("setParameters(): wlNoteSelected = " + document.forms[0].wlNoteSelected.value);
            //alert("setParameters(): onListSinceSelected = " + document.forms[0].onListSinceSelected.value);
        }

        function popupPage(ctr, demographicNo, startDate, vheight, vwidth, varpage) {
            var nbPatients = parseInt('${carlos:forJavaScript(nbPatients)}');
            if (nbPatients > 1) {
                var selected = document.forms[0].selectedProvider[ctr].options[document.forms[0].selectedProvider[ctr].selectedIndex].value;
            } else {
                var selected = document.forms[0].selectedProvider.options[document.forms[0].selectedProvider.selectedIndex].value;
            }
            var page = varpage
                + '&provider_no=' + encodeURIComponent(selected)
                + '&startDate=' + encodeURIComponent(startDate)
                + '&demographic_no=' + encodeURIComponent(demographicNo);
            var windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0";
            var popup = window.open(page, "<fmt:message key='provider.appointmentProviderAdminDay.apptProvider'/>", windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
                popup.focus();
            }
        }

        // #6141: the note boxes keep the waiting-list note's limit, counted as the server counts it:
        // Unicode code points, each line break as the CR LF the browser submits (as the Master
        // Record note does). The row's update button submits by script, which skips the browser's
        // own check, so updateWaitingList() checks the row's note itself.
        var WAITING_LIST_NOTE_MAX = <%= io.github.carlos_emr.carlos.commn.model.WaitingList.NOTE_MAX_LENGTH %>;
        var WAITING_LIST_NOTE_MESSAGE = '${carlos:forJavaScript(waitingListNoteLimitMessage)}'.replace('{0}', WAITING_LIST_NOTE_MAX);

        function waitingListNoteFits(field) {
            var submitted = (field.value || '').replace(/\r?\n/g, '\r\n');
            var fits = Array.from(submitted).length <= WAITING_LIST_NOTE_MAX;
            field.setCustomValidity(fits ? '' : WAITING_LIST_NOTE_MESSAGE);
            return fits;
        }

        document.addEventListener('DOMContentLoaded', function () {
            var notes = document.querySelectorAll('textarea[id^="waitingListNote_"]');
            for (var i = 0; i < notes.length; i++) {
                // HTML counts UTF-16 units; this allows any note the code-point check accepts.
                notes[i].setAttribute('maxlength', WAITING_LIST_NOTE_MAX * 2);
                notes[i].setAttribute('data-max-codepoints', WAITING_LIST_NOTE_MAX);
                notes[i].addEventListener('input', function (event) { waitingListNoteFits(event.target); });
            }
        });

        // Whether the row of this note box holds a change the list does not have yet. A refused note (#6139)
        // is one, although the page shows it as the box's own value.
        function waitingListRowChanged(note) {
            var date = document.getElementById(note.id.replace('waitingListNote_', 'waitingListOnListSince_'));
            return note.value !== note.defaultValue || date.value !== date.defaultValue
                || note.getAttribute('aria-invalid') === 'true';
        }

        // Saves the row whose button was pressed, and only that row: the page then reloads with the saved
        // list. For an unchanged row no row is named, which only puts the list in order; naming it would
        // add an entry to its history.
        function updateWaitingList(waitingListId, ctr) {
            var selectedNote = document.getElementById('waitingListNote_' + ctr);
            var changed = waitingListRowChanged(selectedNote);
            if (changed && !waitingListNoteFits(selectedNote)) {
                selectedNote.reportValidity();
                return;
            }
            var notes = document.querySelectorAll('textarea[id^="waitingListNote_"]');
            var otherChanged = Array.from(notes).some(function (note) {
                return note !== selectedNote && waitingListRowChanged(note);
            });
            if (otherChanged && !confirm('${carlos:forJavaScript(waitingListOtherRowsMessage)}')) {
                return;
            }
            document.forms[0].demographicNumSelected.value = '';
            document.forms[0].wlNoteSelected.value = '';
            document.forms[0].onListSinceSelected.value = '';
            if (changed) {
                setParameters(selectedNote);
            }
            document.forms[0].waitingListId.value = waitingListId;
            document.forms[0].update.value = "Y";
            document.forms[0].action = "<%=request.getContextPath()%>/waitinglist/SetupDisplayWaitingList#anchor_" + ctr;
            document.forms[0].submit();
        }

        function appendCsrfToken(form) {
            var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
            if (csrfEl) {
                var csrfInput = document.createElement('input');
                csrfInput.type = 'hidden';
                csrfInput.name = 'CSRF-TOKEN';
                csrfInput.value = csrfEl.value;
                form.appendChild(csrfInput);
            } else {
                console.warn('CSRF token not found on page; form submission may be rejected by server.');
            }
        }

        function removePatient(demographicNo, waitingList) {
            var agree = confirm("<fmt:message key='oscarwaitinglist.displayPatientWaitingList.confirmRemove'/>");
            if (agree) {
                var form = document.createElement('form');
                form.method = 'post';
                form.action = '<%= request.getContextPath() %>/waitinglist/RemoveFromWaitingList';
                form.target = 'removeWaitingList';
                var fields = {listId: waitingList, demographicNo: demographicNo, remove: 'Y'};
                for (var key in fields) {
                    var input = document.createElement('input');
                    input.type = 'hidden';
                    input.name = key;
                    input.value = fields[key];
                    form.appendChild(input);
                }
                appendCsrfToken(form);
                document.body.appendChild(form);
                window.open('', 'removeWaitingList', 'height=50,width=50,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0');
                form.submit();
                document.body.removeChild(form);
            } else {
                return false;
            }
        }
    </script>
    </body>
</html>
