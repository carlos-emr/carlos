<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>


<%-- Updated by Eugene Petruhin on 09 jan 2009 while fixing #2482832 & #2494061 --%>
<%-- Updated by Eugene Petruhin on 15 jan 2009 while fixing #2510692 --%>
<%-- Updated by Eugene Petruhin on 27 jan 2009 while fixing #2510693 --%>

<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/casemgmt/classicChart.js" defer="defer"/>

<%-- Rendered only for a patient with imported CDS notes or additional categories. --%>
<source:cdsChartSourceLinks demographicNo="${page.demographicNo()}"/>
<form name="caseManagementViewForm" action="${pageContext.request.contextPath}/CaseManagementView" method="post">
    <c:if test="${not empty page.chartContext()}">
        <input type="hidden" name="chartContext" value="${carlos:forHtmlAttribute(page.chartContext())}"/>
    </c:if>
    <input type="hidden" name="demographicNo" id="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo())}"/>
    <input type="hidden" name="providerNo" id="providerNo" value="${carlos:forHtmlAttribute(page.providerNo())}"/>
    <input type="hidden" name="tab" id="tab" value="${carlos:forHtmlAttribute(param.tab)}"/>
    <input type="hidden" name="id" id="id"/>
    <input type="hidden" name="hideActiveIssue" id="hideActiveIssue" value="${carlos:forHtmlAttribute(page.resolvedIssuesHidden())}"/>
    <input type="hidden" name="issue_code" value=""/>

    <div class="tabs" id="tabs">
        <table>
            <tr>
                <th width="8%"></th>
                <th style="font-size: 20" colspan="2" width="80%"><b>Case Management Encounter</b></th>
                <th width="12%" align="right" nowrap></th>
            </tr>
        </table>
        <table cellpadding="0" cellspacing="0" border="0">
            <tr>
                <c:forEach var="tabItem" items="${page.tabs()}">
                    <c:if test="${tabItem.visible()}">
                        <c:choose>
                            <c:when test="${tabItem.active()}">
                                <td style="background-color: #555;${tabItem.highlighted() ? 'color:red;' : ''}"><a
                                        href="#" data-on-click="casemgmt.chart.tab"
                                        data-tab="${carlos:forHtmlAttribute(tabItem.name())}"><carlos:encode value="${tabItem.name()}"/></a></td>
                            </c:when>
                            <c:otherwise>
                                <td><a style="${tabItem.highlighted() ? 'color:red;' : ''}"
                                       href="#" data-on-click="casemgmt.chart.tab"
                                       data-tab="${carlos:forHtmlAttribute(tabItem.name())}"><carlos:encode value="${tabItem.name()}"/></a></td>
                            </c:otherwise>
                        </c:choose>
                    </c:if>
                </c:forEach>
            </tr>
        </table>
    </div>
    <br/>

    <table width="100%">
        <tr>
            <td width="75%">
                <table cellspacing="1" cellpadding="1">
                    <tr>
                        <td align="right" valign="top" nowrap><b>Client Name:</b></td>
                        <td><carlos:encode value="${page.patientName()}"/></td>
                    </tr>
                    <tr>
                        <td align="right" valign="top" nowrap><b>Age:</b></td>
                        <td><carlos:encode value="${page.patientAge()}"/></td>
                    </tr>
                    <tr>
                        <td align="right" valign="top" nowrap><b>DOB:</b></td>
                        <td><carlos:encode value="${page.patientDob()}"/></td>
                    </tr>
                    <tr>
                        <td align="right" valign="top" nowrap><b>Primary Health Care Provider:</b></td>
                        <td><carlos:encode value="${page.primaryPhysician()}"/></td>
                    </tr>
                    <tr>
                        <td align="right" valign="top" nowrap><b>Primary Counsellor/Caseworker:</b></td>
                        <td><carlos:encode value="${page.primaryCounsellor()}"/></td>
                    </tr>
                </table>
            </td>
            <td>
                <c:choose>
                    <c:when test="${page.imageExists()}">
                        <img id="ci"
                             src="${pageContext.request.contextPath}/imageRenderingServlet?source=local_client&amp;clientId=${carlos:forUriComponent(page.demographicNo())}"
                             alt="id_photo"
                             height="100" title="Click to upload a new photo."
                             data-on-error="casemgmt.chart.imageFallback"
                             data-fallback="${pageContext.request.contextPath}/images/defaultG_img.jpg"
                             data-on-click="casemgmt.chart.uploadPhoto"
                             data-url="${pageContext.request.contextPath}/casemgmt/ViewUploadimage"
                             data-patient="${carlos:forHtmlAttribute(page.demographicNo())}"/>
                    </c:when>
                    <c:otherwise>
                        <svg xmlns="http://www.w3.org/2000/svg" width="80" height="100" viewBox="0 0 80 100"
                             style="cursor: pointer; background: #e9ecef; border-radius: 4px;"
                             title="Click to upload a new photo."
                             data-on-click="casemgmt.chart.uploadPhoto"
                             data-url="${pageContext.request.contextPath}/casemgmt/ViewUploadimage"
                             data-patient="${carlos:forHtmlAttribute(page.demographicNo())}">
                            <circle cx="40" cy="32" r="16" fill="#adb5bd"/>
                            <ellipse cx="40" cy="82" rx="28" ry="22" fill="#adb5bd"/>
                        </svg>
                    </c:otherwise>
                </c:choose>
            </td>
        </tr>
        <tr>
            <td colspan="2" style="border-top: 1px solid #666666;">&nbsp;</td>
        </tr>
    </table>

    <c:choose>
        <c:when test="${page.selectedTab() eq 'Client History'}"><jsp:include page="/WEB-INF/jsp/casemgmt/client_history.jsp"/></c:when>
        <c:when test="${page.selectedTab() eq 'Allergies'}"><jsp:include page="/WEB-INF/jsp/casemgmt/allergies.jsp"/></c:when>
        <c:when test="${page.selectedTab() eq 'Prescriptions'}"><jsp:include page="/WEB-INF/jsp/casemgmt/prescriptions.jsp"/></c:when>
        <c:when test="${page.selectedTab() eq 'Reminders'}"><jsp:include page="/WEB-INF/jsp/casemgmt/reminders.jsp"/></c:when>
        <c:when test="${page.selectedTab() eq 'Ticklers'}"><jsp:include page="/WEB-INF/jsp/casemgmt/ticklers.jsp"/></c:when>
        <c:when test="${page.selectedTab() eq 'Search'}"><jsp:include page="/WEB-INF/jsp/casemgmt/search.jsp"/></c:when>
        <c:otherwise><jsp:include page="/WEB-INF/jsp/casemgmt/current_issues.jsp"/></c:otherwise>
    </c:choose>

    <input type="hidden" name="note_view" id="note_view" value="${carlos:forHtmlAttribute(page.noteView())}"/>
    <input type="hidden" name="prescipt_view" id="prescipt_view" value="${page.expiredPrescriptionsShown() ? 'all' : 'current'}"/>

    <br/>
    <br/>
    <c:if test="${page.canReadNotes() and not empty page.notes()}">
        <b>Progress Note Report View:</b>

        <table border="0" width="100%">
            <tr>
                <td align="left">
                    <span style="text-decoration: underline; cursor: pointer; color: blue"
                          data-on-click="casemgmt.chart.noteView" data-note-view="summary">Summary</span>
                    &nbsp;|&nbsp;
                    <span style="text-decoration: underline; cursor: pointer; color: blue"
                          data-on-click="casemgmt.chart.noteView" data-note-view="detailed">Detailed</span>
                    <c:if test="${page.canWriteNotes() and (requestScope.readonly == 'false')}">
                        &nbsp;|&nbsp;
                        <span style="text-decoration: underline; cursor: pointer; color: blue"
                              data-on-click="casemgmt.chart.newNote">New Note</span>
                    </c:if>
                    &nbsp;|&nbsp;
                    <span style="text-decoration: underline; cursor: pointer; color: blue"
                          data-on-click="casemgmt.chart.print">Print</span>
                    <c:if test="${page.canRestore()}">
                        <c:url value="/CaseManagementEntryRestoreDraft" var="noteURL">
                            <c:param name="from" value="casemgmt"/>
                            <c:param name="demographicNo" value="${param.demographicNo}"/>
                            <c:param name="providerNo" value="${param.providerNo}"/>
                        </c:url>
                        &nbsp;|&nbsp;
                        <span style="text-decoration: underline; cursor: pointer; color: blue"
                              data-on-click="casemgmt.chart.popupNote"
                              data-url="${carlos:forHtmlAttribute(noteURL)}">Restore Lost Note</span>
                    </c:if>
                </td>
                <td align="right">
                    Provider:
                    <select name="filter_provider" data-on-change="casemgmt.chart.filterProvider">
                        <option value="">All</option>
                        <c:forEach var="provider" items="${page.noteProviders()}">
                            <option value="${carlos:forHtmlAttribute(provider.value())}"><carlos:encode value="${provider.label()}"/></option>
                        </c:forEach>
                    </select>
                    &nbsp; &nbsp; &nbsp; Sort:
                    <select name="note_sort" data-on-change="casemgmt.chart.sortNotes"
                            data-note-view="${carlos:forHtmlAttribute(page.rawNoteView())}">
                        <option value="observation_date_desc">Observation Date - Desc</option>
                        <option value="observation_date_asc">Observation Date - Asc</option>
                        <option value="providerName">Provider</option>
                        <option value="programName">Program</option>
                        <option value="roleName">Role</option>
                    </select>
                </td>
            </tr>
        </table>

        <c:choose>
            <c:when test="${not page.detailedNoteView()}">
                <table id="test" width="100%" border="0" cellpadding="0" cellspacing="1" bgcolor="#C0C0C0">
                    <tr class="title">
                        <td></td>
                        <td>Date</td>
                        <td>Provider</td>
                        <td>Status</td>
                        <td>Program</td>
                        <td>Location</td>
                        <td>Role</td>
                    </tr>
                    <c:forEach var="note" items="${page.notes()}">
                        <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}" align="center">
                            <td>
                                <c:if test="${page.canUpdateNotes()}">
                                    <c:choose>
                                        <c:when test="${note.editable()}">
                                            <c:url value="/CaseManagementEntry" var="notesURL">
                                                <c:param name="from" value="casemgmt"/>
                                                <c:param name="noteId" value="${note.noteId()}"/>
                                                <c:param name="demographicNo" value="${param.demographicNo}"/>
                                                <c:param name="providerNo" value="${param.providerNo}"/>
                                                <c:param name="forceNote" value="true"/>
                                            </c:url>
                                            <img src="${pageContext.request.contextPath}/images/edit_white.png"
                                                 title="Edit/Sign Note" alt="Edit/Sign Note" style="cursor: pointer"
                                                 data-on-click="casemgmt.chart.popupNote"
                                                 data-url="${carlos:forHtmlAttribute(notesURL)}"/>
                                        </c:when>
                                        <c:otherwise>
                                            <img src="${pageContext.request.contextPath}/images/transparent_icon.gif" title="" alt=""/>
                                        </c:otherwise>
                                    </c:choose>
                                </c:if>
                                <c:choose>
                                    <c:when test="${note.hasHistory() and not note.locked()}">
                                        <c:url value="/CaseManagementEntryHistory" var="historyURL">
                                            <c:param name="from" value="casemgmt"/>
                                            <c:param name="noteId" value="${note.noteId()}"/>
                                            <c:param name="demographicNo" value="${param.demographicNo}"/>
                                            <c:param name="providerNo" value="${param.providerNo}"/>
                                        </c:url>
                                        <img src="${pageContext.request.contextPath}/images/history.gif"
                                             title="Note History" alt="Note History" style="cursor: pointer"
                                             data-on-click="casemgmt.chart.popupHistory"
                                             data-url="${carlos:forHtmlAttribute(historyURL)}"/>
                                    </c:when>
                                    <c:otherwise>
                                        <img src="${pageContext.request.contextPath}/images/transparent_icon.gif" title="" alt=""/>
                                    </c:otherwise>
                                </c:choose>
                            </td>
                            <td><carlos:encode value="${note.observationDateLabel()}"/></td>
                            <td><carlos:encode value="${note.providerName()}"/></td>
                            <td><carlos:encode value="${note.status()}"/></td>
                            <td><carlos:encode value="${note.programName()}"/></td>
                            <td><carlos:encode value="${note.location()}"/></td>
                            <td><carlos:encode value="${note.roleName()}"/></td>
                        </tr>
                    </c:forEach>
                </table>
            </c:when>
            <c:otherwise>
                <table id="test" width="100%" border="0" cellpadding="0" cellspacing="1" bgcolor="#C0C0C0">
                    <c:forEach var="note" items="${page.notes()}" varStatus="st">
                        <tr>
                            <td>
                                <table id="test${st.count}" width="100%" border="0" style="margin-bottom: 5px">
                                    <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                        <td width="7%">Facility</td>
                                        <td width="93%"><carlos:encode value="${note.location()}"/></td>
                                    </tr>
                                    <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                        <td width="7%">Program</td>
                                        <td width="93%"><carlos:encode value="${note.programName()}"/></td>
                                    </tr>
                                    <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                        <td width="7%">Provider</td>
                                        <td width="93%"><carlos:encode value="${note.providerName()}"/></td>
                                    </tr>
                                    <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                        <td width="7%">Date</td>
                                        <td width="93%"><carlos:encode value="${note.observationDateLabel()}"/></td>
                                    </tr>
                                    <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                        <td width="7%">Status</td>
                                        <td width="93%"><carlos:encode value="${note.status()}"/></td>
                                    </tr>
                                    <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                        <td width="7%">Action</td>
                                        <td width="93%">
                                            <c:if test="${page.canUpdateNotes() and note.editable()}">
                                                <c:url value="/CaseManagementEntry" var="notesURL">
                                                    <c:param name="from" value="casemgmt"/>
                                                    <c:param name="noteId" value="${note.noteId()}"/>
                                                    <c:param name="demographicNo" value="${param.demographicNo}"/>
                                                    <c:param name="providerNo" value="${param.providerNo}"/>
                                                </c:url>
                                                <input type="button" value="Edit and Sign"
                                                       data-on-click="casemgmt.chart.popupNote"
                                                       data-url="${carlos:forHtmlAttribute(notesURL)}"/>
                                            </c:if>
                                            <c:if test="${note.hasHistory()}">
                                                <c:url value="/CaseManagementEntryHistory" var="historyURL">
                                                    <c:param name="from" value="casemgmt"/>
                                                    <c:param name="noteId" value="${note.noteId()}"/>
                                                    <c:param name="demographicNo" value="${param.demographicNo}"/>
                                                    <c:param name="providerNo" value="${param.providerNo}"/>
                                                </c:url>
                                                <input type="button" value="Note History"
                                                       data-on-click="casemgmt.chart.popupHistory"
                                                       data-url="${carlos:forHtmlAttribute(historyURL)}"/>
                                            </c:if>
                                        </td>
                                    </tr>
                                    <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                        <td width="7%">Note</td>
                                        <td width="93%">
                                            <c:choose>
                                                <c:when test="${note.locked()}">
                                                    <span style="color: red"><i>Contents Hidden</i></span>
                                                </c:when>
                                                <c:otherwise>
                                                    <pre><carlos:encode value="${note.noteText()}"/></pre>
                                                </c:otherwise>
                                            </c:choose>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </c:forEach>
                </table>
            </c:otherwise>
        </c:choose>

        <span style="text-decoration: underline; cursor: pointer; color: blue"
              data-on-click="casemgmt.chart.noteView" data-note-view="summary">Summary</span>
        &nbsp;|&nbsp;
        <span style="text-decoration: underline; cursor: pointer; color: blue"
              data-on-click="casemgmt.chart.noteView" data-note-view="detailed">Detailed</span>
        <c:if test="${page.canWriteNotes() and (requestScope.readonly == 'false')}">
            &nbsp;|&nbsp;
            <span style="text-decoration: underline; cursor: pointer; color: blue"
                  data-on-click="casemgmt.chart.newNote">New Note</span>
        </c:if>
        &nbsp;|&nbsp;
        <span style="text-decoration: underline; cursor: pointer; color: blue"
              data-on-click="casemgmt.chart.print">Print</span>
        <c:if test="${page.canRestore()}">
            <c:url value="/CaseManagementEntryRestoreDraft" var="noteURL">
                <c:param name="from" value="casemgmt"/>
                <c:param name="demographicNo" value="${param.demographicNo}"/>
                <c:param name="providerNo" value="${param.providerNo}"/>
            </c:url>
            &nbsp;|&nbsp;
            <span style="text-decoration: underline; cursor: pointer; color: blue"
                  data-on-click="casemgmt.chart.popupNote"
                  data-url="${carlos:forHtmlAttribute(noteURL)}">Restore Lost Note</span>
        </c:if>
        <br/>
        <br/>
    </c:if>

    <c:if test="${page.canWriteNotes() and ('Current Issues' == page.selectedTab()) and empty page.notes() and (requestScope.readonly == 'false')}">
        <span style="text-decoration: underline; cursor: pointer; color: blue"
              data-on-click="casemgmt.chart.newNote">New Note</span>
    </c:if>
</form>
