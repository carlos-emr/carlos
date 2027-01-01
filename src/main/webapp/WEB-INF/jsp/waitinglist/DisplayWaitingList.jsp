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
        waitinglist/WaitingListEntryUpdate with the selectors
        demographicNumSelected / wlNoteSelected / onListSinceSelected naming that row.
        Remove posts to waitinglist/RemoveFromWaitingList in a popup. Both writes
        require POST and _demographic write; this page itself needs _demographic read.
        Opens the patient's Master Record and an appointment-booking popup per row.
        "Create List" opens waitinglist/WLEditWaitingListNameAction, for the role
        "admin". Reached from Report > Waiting List when
        DEMOGRAPHIC_WAITING_LIST is true.
        List, patient and provider names and notes go through the CARLOS encoder.

    Parameters:
        Rendered by waitinglist/SetupDisplayWaitingList (waitingListId selects the list) and,
        when a row could not be saved, by waitinglist/WaitingListEntryUpdate. Both set the
        request attribute page (WaitingListViewModel).

    @since 2026-04-15 at this WEB-INF path (#1674); the page predates CARLOS
        (its header is dated 2001-2002).
--%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.securityupdate.msgMaximumCharacters" var="waitingListNoteLimitMessage"/>
<fmt:message key="oscarwaitinglist.displayWaitingList.confirmOtherRows" var="waitingListOtherRowsMessage"/>
<fmt:message key="oscarwaitinglist.displayPatientWaitingList.confirmRemove" var="waitingListConfirmRemoveMessage"/>
<fmt:message key="provider.appointmentProviderAdminDay.apptProvider" var="apptProviderWindowName"/>
<fmt:message key="oscarwaitinglist.displayWaitingList.generateReport" var="generateReportLabel"/>
<fmt:message key="oscarwaitinglist.displayWaitingList.update" var="updateRowLabel"/>
<fmt:message key="global.btnClose" var="closeWindowLabel"/>
<fmt:message key="global.javascript.calendar" var="calendarLanguage"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:stylesheet href="/encounter/encounterStyles.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <c:choose>
            <c:when test="${calendarLanguage eq 'calendar-es.js'}">
                <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLanguage eq 'calendar-fr.js'}">
                <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLanguage eq 'calendar-pl.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLanguage eq 'calendar-pt.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
            </c:when>
            <c:otherwise>
                <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
            </c:otherwise>
        </c:choose>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/waitinglist/displayWaitingList.js" defer="defer"/>
        <title><fmt:message key='oscarwaitinglist.displayWaitingList.title'/></title>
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
    </head>
    <body class="BodyStyle" vlink="#0000FF">
    <!--  -->
    <form action="${pageContext.request.contextPath}/waitinglist/WaitingListEntryUpdate" method="post"
          data-start="waitinglist.display"
          data-setup-url="${pageContext.request.contextPath}/waitinglist/SetupDisplayWaitingList"
          data-edit-name-url="${pageContext.request.contextPath}/waitinglist/WLEditWaitingListNameAction"
          data-update-url="${pageContext.request.contextPath}/waitinglist/WaitingListEntryUpdate"
          data-remove-url="${pageContext.request.contextPath}/waitinglist/RemoveFromWaitingList"
          data-flip-view-url="${pageContext.request.contextPath}/schedule/FlipView"
          data-original-page="${pageContext.request.contextPath}/waitinglist/SetupDisplayWaitingList"
          data-appt-window-name="${carlos:forHtmlAttribute(apptProviderWindowName)}"
          data-confirm-remove="${carlos:forHtmlAttribute(waitingListConfirmRemoveMessage)}"
          data-other-rows-message="${carlos:forHtmlAttribute(waitingListOtherRowsMessage)}"
          data-note-max="${carlos:forHtmlAttribute(page.noteMaxLength)}"
          data-note-limit-message="${carlos:forHtmlAttribute(waitingListNoteLimitMessage)}"
          data-row-count="${fn:length(page.rows)}">
        <%-- #6141: a note longer than the column holds is refused, and so is a date that cannot be read;
             nothing on the list changes. --%>
        <c:if test="${not empty page.refused.problems}">
            <div role="alert" data-carlos-waiting-list-note-error="true" style="color: #b00020; font-weight: bold; margin: 4px;">
                <c:forEach var="noteError" items="${page.refused.problems}">
                    <carlos:encode value="${noteError}"/><br/>
                </c:forEach>
            </div>
        </c:if>

        <%-- The posted row's patient was taken off the list since the page was drawn. Nothing was saved, and no
             row is left to hold the typed note, so the message shows it. --%>
        <c:if test="${page.refused.entryGone}">
            <div role="alert" data-carlos-waiting-list-entry-gone="true" style="color: #b00020; font-weight: bold; margin: 4px;">
                <fmt:message key="oscarwaitinglist.displayWaitingList.entryGone"/>
                <c:if test="${not empty page.refused.note}">
                    <fmt:message key="oscarwaitinglist.displayWaitingList.typedNote"/>
                    <div style="color: #000000; font-weight: normal; white-space: pre-wrap;"><carlos:encode value="${page.refused.note}"/></div>
                </c:if>
            </div>
        </c:if>

        <input type="hidden" name="demographicNumSelected" value=""/>
        <input type="hidden" name="wlNoteSelected" value=""/>
        <input type="hidden" name="onListSinceSelected" value=""/>


        <input type="hidden" name="waitingListId" value="${carlos:forHtmlAttribute(page.listId)}"/>


        <table class="MainTable" id="scrollNumber1" name="encounterTable">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowRightColumn" colspan="2" width="85%">
                    <table class="TopStatusBar">
                        <tr>
                            <td><fmt:message key='oscarwaitinglist.displayWaitingList.currentList'/> <carlos:encode value="${page.listName}"/></td>
                            <td align="right"></td>

                            <td align="left"><fmt:message key='oscarwaitinglist.displayWaitingList.selectWaitingList'/></td>
                            <td>
                                <select name="selectedWL" id="selectedWL">
                                <option value=""></option>
                                <c:forEach var="list" items="${page.lists}">
                                <option value="${carlos:forHtmlAttribute(list.id)}"<c:if test="${list.id == page.listId}"> selected="selected"</c:if>><carlos:encode value="${list.name}"/>
                                </option>
                                </c:forEach>
                                </select> <input type="button" data-on-click="waitinglist.goToList" value="${carlos:forHtmlAttribute(generateReportLabel)}">
                                <c:if test="${page.mayEditNames}">
                                <a href="#" data-on-click="waitinglist.editNames"
                                   style="color: #000000; text-decoration: none;"><fmt:message key='oscarwaitinglist.displayWaitingList.createList'/></a>
                                </c:if>
                            </td>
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
                                    <c:forEach var="waitingListBean" items="${page.rows}" varStatus="ctr">
                                        <%-- The row's fields are named waitingListBean[i].x: setParameters() reads the
                                             index out of the name and the update posts them under those names, which
                                             is the shape WaitingListEntryUpdate requires. --%>
                                        <input type="hidden" name="waitingListBean[${ctr.index}].demographicNo" value="${carlos:forHtmlAttribute(waitingListBean.patient)}"/>

                                        <c:set var="styleClass" value="${(ctr.index % 2 == 0) ? 'data5' : 'data2'}"/>

                                    <tr>
                                        <td><a name="anchor_${ctr.index}"></a></td>
                                    </tr>
                                    <tr>
                                        <td class="${styleClass}">
                                            <carlos:encode value="${waitingListBean.position}"/>
                                        </td>
                                        <td class="${styleClass}">
                                            <button type="button" class="master-record-button"
                                                    data-on-click="waitinglist.openDemographic"
                                                    data-demographic-url="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(waitingListBean.patient)}">
                                                ${carlos:forHtml(waitingListBean.patientName)}
                                            </button>
                                            <input type="button" value="${carlos:forHtmlAttribute(updateRowLabel)}" name="update_${ctr.index}" style="font-size: 7pt;"
                                                   data-on-click="waitinglist.updateRow"
                                                   data-list-id="${carlos:forHtmlAttribute(page.listId)}"
                                                   data-row-index="${ctr.index}"/>
                                        </td>
                                        <td class="${styleClass}">
                                            <fmt:message key="oscarwaitinglist.displayWaitingList.note" var="waitingListNoteLabel"/>
                                            <%-- #6141: a refused note's message also sits by the note box of the row it came
                                                 from, if that row still shows the same patient (a list re-ordered since the
                                                 page was drawn shows the message above the list only). --%>
                                            <c:set var="noteRefusedHere" value="${not empty page.refused.problems and page.refused.index == ctr.index and page.refused.patient == waitingListBean.patient}"/>
                                            <%-- #6139: on that refused row the box shows the note the user posted, not the
                                                 saved note, so a refusal does not cost them what they typed. Any other row, or a
                                                 row whose patient no longer matches, shows its saved note. --%>
                                            <textarea cols="45" name="waitingListBean[${ctr.index}].note" id="waitingListNote_${ctr.index}" aria-label="${carlos:forHtmlAttribute(waitingListNoteLabel)}"<c:if test="${noteRefusedHere}"> aria-invalid="true" aria-describedby="waitingListNoteError_${ctr.index}"</c:if> class="data3">
${noteRefusedHere ? carlos:forHtmlContent(page.refused.note) : carlos:forHtmlContent(waitingListBean.note)}</textarea>
                                            <c:if test="${noteRefusedHere}">
                                                <div role="alert" id="waitingListNoteError_${ctr.index}" data-carlos-waiting-list-note-row-error="true" style="color: #b00020; font-weight: bold;">
                                                    <c:forEach var="noteError" items="${page.refused.problems}">
                                                        <carlos:encode value="${noteError}"/><br/>
                                                    </c:forEach>
                                                </div>
                                            </c:if>
                                        </td>
                                        <td class="${styleClass}">
                                            <fmt:message key="oscarwaitinglist.displayWaitingList.dateOfRequest" var="waitingListDateLabel"/>
                                            <input type="text" name="waitingListBean[${ctr.index}].onListSince" value="${carlos:forHtmlAttribute(noteRefusedHere ? page.refused.since : waitingListBean.since)}" id="waitingListOnListSince_${ctr.index}" aria-label="${carlos:forHtmlAttribute(waitingListDateLabel)}"<c:if test="${noteRefusedHere and page.refused.dateRefused}"> aria-invalid="true" aria-describedby="waitingListNoteError_${ctr.index}"</c:if> class="data3"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="referral_date_cal_${ctr.index}" alt=""
                                                 data-start="waitinglist.calendar"
                                                 data-input-field="waitingListOnListSince_${ctr.index}"
                                                 data-button-id="referral_date_cal_${ctr.index}">
                                        </td>
                                        <td class="${styleClass}">
                                            <select name="selectedProvider" class="data3">
                                                <c:forEach var="provider" items="${page.providers}">
                                                    <option value="${carlos:forHtmlAttribute(provider.number)}">
                                                            ${carlos:forHtml(provider.name)}
                                                    </option>
                                                </c:forEach>
                                            </select>
                                            <a href="#" data-on-click="waitinglist.makeAppointment"
                                               data-row-index="${ctr.index}"
                                               data-patient="${carlos:forHtmlAttribute(waitingListBean.patient)}"
                                               data-today="${carlos:forHtmlAttribute(page.today)}">
                                                <fmt:message key='oscarwaitinglist.displayWaitingList.makeAppointment'/>
                                            </a>
                                        </td>
                                        <td class="${styleClass}">
                                            <a href="#" data-on-click="waitinglist.removePatient"
                                               data-patient="${carlos:forHtmlAttribute(waitingListBean.patient)}"
                                               data-list-id="${carlos:forHtmlAttribute(page.listId)}"><fmt:message key='oscarwaitinglist.displayWaitingList.remove'/></a>
                                        </td>
                                    </tr>
                                    </c:forEach>
                            </td>
                        </tr>
                    </table>
                    <table>
                        <tr>

                            <td><input type="button" name="closeWindow"
                                       value="${carlos:forHtmlAttribute(closeWindowLabel)}"
                                       style="font-size: 8pt;" data-on-click="close-window"></td>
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
    </body>
</html>
