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
    Field Note administration summary: lists resident note counts and supervisor totals
    from FieldNoteReportViewModel.Report. Access requires _admin.fieldnote read rights;
    only writers receive the eForm-selection control.
    @since 2026-10-02
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.fieldNote.selectEformsButton" var="selectEformsBtnLabel"/>
<fmt:message key="admin.fieldNote.selectEforms" var="selectEformsTitle"/>
<fmt:message key="admin.fieldNote.getFieldNotes" var="getFieldNotesLabel"/>
<fmt:message key="admin.fieldNote.reset" var="resetLabel"/>
<fmt:message key="admin.fieldNote.resetDates" var="resetDatesTitle"/>
<fmt:message key="admin.fieldNote.observerNoteCount" var="observerCountLabel"/>
<fmt:message key="admin.fieldNote.view" var="viewLabel"/>
<fmt:message key="admin.fieldNote.viewReport" var="viewReportTitle"/>
<fmt:message key="admin.fieldNote.download" var="downloadLabel"/>
<fmt:message key="admin.fieldNote.downloadReport" var="downloadReportTitle"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.fieldNote.report"/></title>
        <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
        <carlos:stylesheet href="/share/css/eformStyle.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:stylesheet href="/css/eform/fieldNoteReport.css"/>
        <carlos:script src="/js/global.js"/>
        <carlos:script src="/share/calendar/calendar.js"/>
        <carlos:script src="/share/calendar/lang/calendar-en.js"/>
        <carlos:script src="/share/calendar/calendar-setup.js"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js"/>
        <carlos:script src="/library/jquery/jquery-compat.js"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/eform/eformFieldNoteReport.js" defer="defer"/>
    </head>
    <body>
    <div data-start="eform.fieldNoteReport" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <form name="fieldNoteReportForm" action="fieldnotereport">
        <input type="hidden" name="residentId"/>
        <input type="hidden" name="residentName"/>

        <table>
            <tr>
                <th class="eformInputHeading"><fmt:message key="admin.fieldNote.report"/></th>
            </tr>
            <tr class="${page.isNoEformAssigned() ? 'fieldnote-warning-row' : 'fieldnote-normal-row'}">
                <td align="${page.isNoEformAssigned() ? 'left' : 'right'}">
                    <c:if test="${page.isNoEformAssigned()}">
                        <fmt:message key="admin.fieldNote.noEformAssigned"/>
                    </c:if>
                    <c:if test="${page.isCanManageFieldNotes()}">
                        <input type="button" value="${carlos:forHtmlAttribute(selectEformsBtnLabel)}"
                               title="${carlos:forHtmlAttribute(selectEformsTitle)}"
                               data-on-click="eform.fieldNoteSelectPage" data-href="fieldnoteselect"/>
                    </c:if>
                </td>
            </tr>
            <tr class="fieldnote-filter-row">
                <td>
                    <fmt:message key="admin.fieldNote.startDate"/>:<input type="text" name="date_start" size="8"
                        value="${carlos:forHtmlAttribute(page.dateStart)}" id="startDate"><a
                        id="SCal"><img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar" border="0"/></a>
                    &nbsp;
                    <fmt:message key="admin.fieldNote.endDate"/>:<input type="text" name="date_end" size="8"
                        value="${carlos:forHtmlAttribute(page.dateEnd)}" id="endDate"><a id="ECal"><img
                        title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar" border="0"/></a>
                    &nbsp;
                    <input type="submit" value="${carlos:forHtmlAttribute(getFieldNotesLabel)}"
                           class="fieldnote-submit-btn" data-on-click="eform.fieldNoteSubmit"/>
                    <input type="button" value="${carlos:forHtmlAttribute(resetLabel)}"
                           title="${carlos:forHtmlAttribute(resetDatesTitle)}" data-on-click="eform.fieldNoteReset"/>
                </td>
            </tr>
        </table>
        <br/>
        <c:if test="${page.isShowData()}">
        <input type="button" id="supervisorReportButton"
               value="${carlos:forHtmlAttribute(observerCountLabel)} (${carlos:forHtmlAttribute(page.totalCount)})"
               data-on-click="eform.fieldNoteShowSupervisors"/>
        <table id="supervisorReport" class="fieldnote-hidden">
            <tr>
                <td valign="top">
                    <input type="button" value="X" class="fieldnote-close-btn"
                           data-on-click="eform.fieldNoteHideSupervisors"/>
                </td>
                <td>
                    <table class="bordered">
                        <tr>
                            <th class="bordered"><fmt:message key="admin.fieldNote.observerSupervisor"/></th>
                            <th class="bordered"><fmt:message key="admin.fieldNote.count"/></th>
                            <th class="bordered"><fmt:message key="admin.fieldNote.resident"/></th>
                            <th class="bordered"><fmt:message key="admin.fieldNote.count"/></th>
                        </tr>
                        <c:forEach items="${page.supervisors}" var="supervisor">
                            <c:forEach items="${supervisor.residents}" var="resident" varStatus="status">
                                <tr>
                                    <c:if test="${status.first}">
                                        <td class="bordered" rowspan="${carlos:forHtmlAttribute(supervisor.rowSpan)}" valign="top">
                                            <carlos:encode value="${supervisor.name}"/>
                                        </td>
                                        <td class="bordered" rowspan="${carlos:forHtmlAttribute(supervisor.rowSpan)}" valign="top" align="center">
                                            <carlos:encode value="${supervisor.totalCount}"/>
                                        </td>
                                    </c:if>
                                    <td class="bordered"><carlos:encode value="${resident.name}"/></td>
                                    <td class="bordered" align="center"><carlos:encode value="${resident.count}"/></td>
                                </tr>
                            </c:forEach>
                        </c:forEach>
                        <tr>
                            <td colspan="3" align="right"><fmt:message key="admin.fieldNote.total"/>:</td>
                            <td align="center"><carlos:encode value="${page.totalCount}"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <br/><br/>
        <div class="fieldnote-section-heading"><fmt:message key="admin.fieldNote.residentReports"/></div>
        <table>
            <c:forEach items="${page.residents}" var="resident">
            <tr>
                <td><carlos:encode value="${resident.name}"/></td>
                <td>
                    <input type="button" value="${carlos:forHtmlAttribute(viewLabel)}"
                           title="${carlos:forHtmlAttribute(viewReportTitle)}"
                           data-on-click="eform.fieldNoteResidentAction"
                           data-resident-id="${carlos:forHtmlAttribute(resident.id)}"
                           data-resident-name="${carlos:forHtmlAttribute(resident.name)}"
                           data-method="view"/>
                    <input type="button" value="${carlos:forHtmlAttribute(downloadLabel)}"
                           title="${carlos:forHtmlAttribute(downloadReportTitle)}"
                           data-on-click="eform.fieldNoteResidentAction"
                           data-resident-id="${carlos:forHtmlAttribute(resident.id)}"
                           data-resident-name="${carlos:forHtmlAttribute(resident.name)}"
                           data-method="download"/>
                </td>
            </tr>
            </c:forEach>
        </table>
        </c:if>
    </form>
    </div>
    </body>
</html>
