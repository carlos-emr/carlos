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


<%-- Updated by Eugene Petruhin on 27 jan 2009 while fixing #2510693 --%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/casemgmt/classicChart.js" defer="defer"/>

<c:if test="${page.canReadNotes()}">
<table width="100%" border="0" cellpadding="0" cellspacing="1"
       bgcolor="#C0C0C0">
    <tr class="title">
        <td colspan="2">Search Notes</td>
    </tr>
    <tr>
        <td bgcolor="#EEEEFF">Date Range:</td>
        <td bgcolor="#EEEEFF"><input type="text" name="searchStartDate" id="searchStartDate" />
            to <input type="text" name="searchEndDate" id="searchEndDate" /> (yyyy-mm-dd)
        </td>
    </tr>

    <tr>
        <td bgcolor="#EEEEFF">Program:</td>
        <td bgcolor="#EEEEFF"><select name="searchProgramId" id="searchProgramId">
            <option value="0">&nbsp;</option>
            <c:forEach var="p" items="${page.searchPrograms()}">
                <option value="${carlos:forHtmlAttribute(p.value())}">
                    <carlos:encode value="${p.label()}"/>
                </option>
            </c:forEach>
        </select></td>
    </tr>

    <c:if test="${not empty page.searchRoles()}">
    <tr>
        <td bgcolor="#EEEEFF">Role:</td>
        <td bgcolor="#EEEEFF"><select name="searchRoleId" id="searchRoleId">
            <option value="0">&nbsp;</option>
            <c:forEach var="role" items="${page.searchRoles()}">
                <option value="${carlos:forHtmlAttribute(role.value())}">
                    <carlos:encode value="${role.label()}"/>
                </option>
            </c:forEach>
        </select></td>
    </tr>
    </c:if>

    <tr>
        <td bgcolor="#EEEEFF" colspan="2"><input type="submit" value="Submit" formaction="${pageContext.request.contextPath}/CaseManagementViewSearch"/></td>
    </tr>
</table>

<br/>
<br/>
<c:if test="${not empty page.searchResults()}">
    <table border="0" width="100%">
        <tr>
            <td align="left"><span
                    style="text-decoration: underline; cursor: pointer; color: blue"
                    data-on-click="casemgmt.search.noteView"
                    data-note-view="summary"
                    data-action="${pageContext.request.contextPath}/CaseManagementViewSearch">Summary</span>
                &nbsp;|&nbsp; <span
                        style="text-decoration: underline; cursor: pointer; color: blue"
                        data-on-click="casemgmt.search.noteView"
                        data-note-view="detailed"
                        data-action="${pageContext.request.contextPath}/CaseManagementViewSearch">Detailed</span>
            </td>
            <td align="right">Sort: <select name="note_sort"
                                            data-on-change="casemgmt.search.sortNotes"
                                            data-note-view="${carlos:forHtmlAttribute(param.note_view)}"
                                            data-action="${pageContext.request.contextPath}/CaseManagementViewSearch">
                <option value="update_date">Date</option>
                <option value="providerName">Provider</option>
                <option value="programName">Program</option>
                <option value="roleName">Role</option>
            </select></td>
        </tr>
    </table>
    <c:choose>
        <c:when test="${param.note_view != 'detailed'}">
            <table id="test" width="100%" border="0" cellpadding="0"
                   cellspacing="1" bgcolor="#C0C0C0">
                <tr class="title">
                    <td></td>
                    <td>Date</td>
                    <td>Provider</td>
                    <td>Status</td>
                    <td>Program</td>
                    <td>Role</td>
                </tr>

                <c:forEach var="note" items="${page.searchResults()}">
                    <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}" align="center">
                        <td><c:choose>
                            <c:when test="${note.canEditUnsigned() and (requestScope.readonly == 'false')}">
                                <c:url value="/CaseManagementEntry" var="notesURL">
                                    <c:param name="from" value="casemgmt"/>
                                    <c:param name="noteId" value="${note.id()}"/>
                                    <c:param name="demographicNo" value="${param.demographicNo}"/>
                                    <c:param name="providerNo" value="${param.providerNo}"/>
                                </c:url>
                                <img src="${pageContext.request.contextPath}/images/edit_white.png"
                                     title="Edit/Sign Note" alt="Edit/Sign Note" style="cursor: pointer"
                                     data-on-click="casemgmt.search.popupNote"
                                     data-url="${carlos:forHtmlAttribute(notesURL)}"/>
                            </c:when>
                            <c:when test="${note.canEditSigned()}">
                                <c:url value="/CaseManagementEntry" var="notesURL">
                                    <c:param name="from" value="casemgmt"/>
                                    <c:param name="noteId" value="${note.id()}"/>
                                    <c:param name="demographicNo" value="${param.demographicNo}"/>
                                    <c:param name="providerNo" value="${param.providerNo}"/>
                                </c:url>
                                <img src="${pageContext.request.contextPath}/images/edit_white.png"
                                     title="Edit Note" alt="Edit Note" style="cursor: pointer"
                                     data-on-click="casemgmt.search.popupNote"
                                     data-url="${carlos:forHtmlAttribute(notesURL)}"/>
                            </c:when>
                            <c:otherwise>
                                <img src="${pageContext.request.contextPath}/images/transparent_icon.gif"
                                     title="" alt=""/>
                            </c:otherwise>
                        </c:choose> <c:choose>
                            <c:when test="${note.hasHistory()}">
                                <c:url value="/CaseManagementEntryHistory" var="historyURL">
                                    <c:param name="from" value="casemgmt"/>
                                    <c:param name="noteId" value="${note.id()}"/>
                                    <c:param name="demographicNo" value="${param.demographicNo}"/>
                                    <c:param name="providerNo" value="${param.providerNo}"/>
                                </c:url>
                                <img src="${pageContext.request.contextPath}/images/history.gif"
                                     title="Note History" alt="Note History" style="cursor: pointer"
                                     data-on-click="casemgmt.search.popupHistory"
                                     data-url="${carlos:forHtmlAttribute(historyURL)}"/>
                            </c:when>
                            <c:otherwise>
                                <img src="${pageContext.request.contextPath}/images/transparent_icon.gif"
                                     title="" alt=""/>
                            </c:otherwise>
                        </c:choose></td>
                        <td><carlos:encode value="${note.updateDateLabel()}"/></td>
                        <td><carlos:encode value="${note.providerName()}"/></td>
                        <td><carlos:encode value="${note.status()}"/></td>
                        <td><carlos:encode value="${note.programName()}"/></td>
                        <td><carlos:encode value="${note.roleName()}"/></td>
                    </tr>
                </c:forEach>
            </table>
        </c:when>
        <c:otherwise>
            <table id="test" width="100%" border="0" cellpadding="0"
                   cellspacing="1" bgcolor="#C0C0C0">
                <c:forEach var="note" items="${page.searchResults()}">
                    <tr>
                        <td>
                            <table width="100%" border="0" style="margin-bottom: 5px">
                                <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                    <td width="7%">Provider</td>
                                    <td width="93%"><carlos:encode value="${note.providerFormattedName()}"/></td>
                                </tr>
                                <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                    <td width="7%">Date</td>
                                    <td width="93%"><carlos:encode value="${note.updateDateLabel()}"/></td>
                                </tr>
                                <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                    <td width="7%">Status</td>
                                    <td width="93%"><carlos:encode value="${note.status()}"/></td>
                                </tr>
                                <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                    <td width="7%">Action</td>
                                    <td width="93%"><c:if test="${note.canEditUnsigned() and (requestScope.readonly == 'false')}">
                                        <c:url value="/CaseManagementEntry" var="notesURL">
                                            <c:param name="from" value="casemgmt"/>
                                            <c:param name="noteId" value="${note.id()}"/>
                                            <c:param name="demographicNo" value="${param.demographicNo}"/>
                                            <c:param name="providerNo" value="${param.providerNo}"/>
                                        </c:url>
                                        <input type="button" value="Edit and Sign"
                                               data-on-click="casemgmt.search.popupNote"
                                               data-url="${carlos:forHtmlAttribute(notesURL)}"/>
                                    </c:if> <c:if test="${note.canEditSigned()}">
                                        <c:url value="/CaseManagementEntry" var="notesURL">
                                            <c:param name="from" value="casemgmt"/>
                                            <c:param name="noteId" value="${note.id()}"/>
                                            <c:param name="demographicNo" value="${param.demographicNo}"/>
                                            <c:param name="providerNo" value="${param.providerNo}"/>
                                        </c:url>
                                        <input type="button" value="Edit This Note"
                                               data-on-click="casemgmt.search.popupNote"
                                               data-url="${carlos:forHtmlAttribute(notesURL)}"/>
                                    </c:if> <c:if test="${note.hasHistory()}">
                                        <c:url value="/CaseManagementEntryHistory" var="historyURL">
                                            <c:param name="from" value="casemgmt"/>
                                            <c:param name="noteId" value="${note.id()}"/>
                                            <c:param name="demographicNo" value="${param.demographicNo}"/>
                                            <c:param name="providerNo" value="${param.providerNo}"/>
                                        </c:url>
                                        <input type="button" value="Note History"
                                               data-on-click="casemgmt.search.popupHistory"
                                               data-url="${carlos:forHtmlAttribute(historyURL)}"/>
                                    </c:if></td>
                                </tr>
                                <tr bgcolor="${note.evenRow() ? '#EEEEFF' : 'white'}">
                                    <td width="7%">Note</td>
                                    <td width="93%"><c:choose>
                                        <c:when test="${note.locked()}">
                                            <span style="color: red"><i>Contents Hidden</i></span>
                                        </c:when>
                                        <c:otherwise>
                                            <pre><carlos:encode value="${note.noteText()}"/></pre>
                                        </c:otherwise>
                                    </c:choose></td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </c:forEach>
            </table>
        </c:otherwise>
    </c:choose>

    <span style="text-decoration: underline; cursor: pointer; color: blue"
          data-on-click="casemgmt.search.noteView"
          data-note-view="summary"
          data-action="${pageContext.request.contextPath}/CaseManagementViewSearch">Summary</span>
    &nbsp;|&nbsp;
    <span style="text-decoration: underline; cursor: pointer; color: blue"
          data-on-click="casemgmt.search.noteView"
          data-note-view="detailed"
          data-action="${pageContext.request.contextPath}/CaseManagementViewSearch">Detailed</span>
</c:if>
</c:if>
