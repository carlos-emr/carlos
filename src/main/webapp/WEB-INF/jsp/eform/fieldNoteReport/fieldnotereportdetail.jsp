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
    Field Note resident detail: displays counts and note contents, or downloads the same
    report as a Word-compatible document using FieldNoteReportViewModel.Detail.
    @since 2026-10-02
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.fieldNote.close" var="closeLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.fieldNote.report"/></title>
        <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
        <carlos:stylesheet href="/share/css/eformStyle.css"/>
        <carlos:stylesheet href="/css/eform/fieldNoteReport.css"/>
        <c:if test="${not page.isDownload()}">
            <carlos:script src="/js/global.js"/>
            <carlos:script src="/library/jquery/jquery-3.7.1.min.js"/>
            <carlos:script src="/library/jquery/jquery-compat.js"/>
            <carlos:script src="/js/carlosPage.js" defer="defer"/>
            <carlos:script src="/js/eform/eformFieldNoteReport.js" defer="defer"/>
        </c:if>
    </head>
    <body>
    <div data-start="eform.fieldNoteDetail">
    <div class="eformInputHeading" align="center"><fmt:message key="admin.fieldNote.report"/></div>

    <c:choose>
        <c:when test="${page.isDownload()}">
            <table width="100%">
                <tr>
                    <td>
                        Resident : <carlos:encode value="${page.residentName}"/><br/>
                        Report dates : <carlos:encode value="${page.dateStart}"/> ~ <carlos:encode value="${page.dateEnd}"/><br/>
                        Total field notes : <carlos:encode value="${page.totalNotes}"/><br/>
                        <br/>
                        <c:forEach items="${page.purposes}" var="item">
                            <carlos:encode value="${item.label}"/> : <carlos:encode value="${item.count}"/><br/>
                        </c:forEach>
                    </td>
                    <td>
                        <c:forEach items="${page.roleSkills}" var="item">
                            <carlos:encode value="${item.label}"/> : <carlos:encode value="${item.count}"/><br/>
                        </c:forEach>
                    </td>
                </tr>
            </table>

            <c:forEach items="${page.impressions}" var="impression">
                <hr/>
                <carlos:encode value="${impression.label}"/> (<carlos:encode value="${impression.count}"/>)<br/>
                <br/>
                <c:choose>
                    <c:when test="${not impression.isHasNotes()}">
                        <div class="fieldnote-muted">No field note</div>
                    </c:when>
                    <c:otherwise>
                        <c:forEach items="${impression.domains}" var="domain">
                            <div class="fieldnote-domain-heading">
                                Clinical Domain : <carlos:encode value="${domain.label}"/> (<carlos:encode value="${domain.count}"/>)
                            </div>
                            <c:forEach items="${domain.notes}" var="note">
                                <table width="100%" class="fieldnote-note-row">
                                    <tr>
                                        <td width="15%">Topic(s):</td>
                                        <td><carlos:encode value="${note.topic}"/></td>
                                    </tr>
                                    <c:if test="${note.isHasRoleSkills()}">
                                        <tr>
                                            <td>Role/Skill(s):</td>
                                            <td><carlos:encode value="${note.roleSkills}"/></td>
                                        </tr>
                                    </c:if>
                                    <c:if test="${note.isHasDoneWell()}">
                                        <tr>
                                            <td>Done well:</td>
                                            <td><carlos:encode value="${note.doneWell}"/></td>
                                        </tr>
                                    </c:if>
                                    <c:if test="${note.isHasWorkOn()}">
                                        <tr>
                                            <td>Work on:</td>
                                            <td><carlos:encode value="${note.workOn}"/></td>
                                        </tr>
                                    </c:if>
                                    <c:if test="${note.isHasFollowUp()}">
                                        <tr>
                                            <td>Follow-up:</td>
                                            <td><carlos:encode value="${note.followUp}"/></td>
                                        </tr>
                                    </c:if>
                                    <tr>
                                        <td>Date:</td>
                                        <td><carlos:encode value="${note.apptDate}"/></td>
                                    </tr>
                                </table>
                                <br/>
                            </c:forEach>
                        </c:forEach>
                    </c:otherwise>
                </c:choose>
            </c:forEach>
        </c:when>
        <c:otherwise>
            <table width="100%">
                <tr>
                    <td valign="top">
                        <input type="button" value="${carlos:forHtmlAttribute(closeLabel)}" data-on-click="close-window"/>
                    </td>
                    <td>
                        <table>
                            <tr>
                                <td>Resident</td>
                                <td>:</td>
                                <td><carlos:encode value="${page.residentName}"/></td>
                            </tr>
                            <tr>
                                <td>Report dates</td>
                                <td>:</td>
                                <td><carlos:encode value="${page.dateStart}"/> ~ <carlos:encode value="${page.dateEnd}"/></td>
                            </tr>
                            <tr>
                                <td>Total field notes</td>
                                <td>:</td>
                                <td><carlos:encode value="${page.totalNotes}"/></td>
                            </tr>
                        </table>
                        <br/>
                        <table>
                            <c:forEach items="${page.purposes}" var="item">
                                <tr>
                                    <td><carlos:encode value="${item.label}"/></td>
                                    <td>:</td>
                                    <td><carlos:encode value="${item.count}"/></td>
                                </tr>
                            </c:forEach>
                        </table>
                    </td>
                    <td valign="top">
                        <table>
                            <c:forEach items="${page.roleSkills}" var="item">
                                <tr>
                                    <td><carlos:encode value="${item.label}"/></td>
                                    <td>:</td>
                                    <td><carlos:encode value="${item.count}"/></td>
                                </tr>
                            </c:forEach>
                        </table>
                    </td>
                </tr>
            </table>
            <br/>

            <table width="100%">
                <c:forEach items="${page.impressions}" var="impression">
                    <tr>
                        <td class="eformInputHeadingActive" colspan="2">
                            <carlos:encode value="${impression.label}"/> (<carlos:encode value="${impression.count}"/>)
                        </td>
                    </tr>
                    <tr>
                        <td width="10%">&nbsp;</td>
                    </tr>
                    <c:choose>
                        <c:when test="${not impression.isHasNotes()}">
                            <tr>
                                <td colspan="2"><div class="fieldnote-muted">No field note</div></td>
                            </tr>
                            <tr>
                                <td>&nbsp;</td>
                            </tr>
                        </c:when>
                        <c:otherwise>
                            <c:forEach items="${impression.domains}" var="domain">
                                <tr>
                                    <td class="fieldnote-domain-heading" colspan="2">
                                        Clinical Domain : <carlos:encode value="${domain.label}"/> (<carlos:encode value="${domain.count}"/>)
                                    </td>
                                </tr>
                                <c:forEach items="${domain.notes}" var="note">
                                    <tr class="fieldnote-note-row">
                                        <td>Topic(s):</td>
                                        <td><carlos:encode value="${note.topic}"/></td>
                                    </tr>
                                    <c:if test="${note.isHasRoleSkills()}">
                                        <tr class="fieldnote-note-row">
                                            <td>Role/Skill(s):</td>
                                            <td><carlos:encode value="${note.roleSkills}"/></td>
                                        </tr>
                                    </c:if>
                                    <c:if test="${note.isHasDoneWell()}">
                                        <tr class="fieldnote-note-row">
                                            <td>Done well:</td>
                                            <td><carlos:encode value="${note.doneWell}"/></td>
                                        </tr>
                                    </c:if>
                                    <c:if test="${note.isHasWorkOn()}">
                                        <tr class="fieldnote-note-row">
                                            <td>Work on:</td>
                                            <td><carlos:encode value="${note.workOn}"/></td>
                                        </tr>
                                    </c:if>
                                    <c:if test="${note.isHasFollowUp()}">
                                        <tr class="fieldnote-note-row">
                                            <td>Follow-up:</td>
                                            <td><carlos:encode value="${note.followUp}"/></td>
                                        </tr>
                                    </c:if>
                                    <tr class="fieldnote-note-row">
                                        <td>Date:</td>
                                        <td><carlos:encode value="${note.apptDate}"/></td>
                                    </tr>
                                    <tr>
                                        <td>&nbsp;</td>
                                    </tr>
                                </c:forEach>
                            </c:forEach>
                        </c:otherwise>
                    </c:choose>
                </c:forEach>
            </table>
            <br/>
            <input type="button" value="${carlos:forHtmlAttribute(closeLabel)}" data-on-click="close-window"/>
        </c:otherwise>
    </c:choose>
    </div>
    </body>
</html>
