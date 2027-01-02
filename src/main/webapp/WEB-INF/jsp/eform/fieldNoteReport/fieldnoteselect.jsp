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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.fieldNote.back" var="backLabel"/>
<fmt:message key="admin.fieldNote.unselectEform" var="unselectTitle"/>
<fmt:message key="admin.fieldNote.addEform" var="addEformTitle"/>
<fmt:message key="admin.fieldNote.submit" var="submitLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="admin.fieldNote.selectEforms"/></title>
        <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
        <carlos:stylesheet href="/share/css/eformStyle.css"/>
        <carlos:stylesheet href="/css/eform/fieldNoteReport.css"/>
        <carlos:script src="/js/global.js"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/eform/eformFieldNoteReport.js" defer="defer"/>
    </head>
    <body>
    <div class="eformInputHeading" align="center">
        <fmt:message key="admin.fieldNote.selectEforms"/>
    </div>
    <input type="button" value="${carlos:forHtmlAttribute(backLabel)}"
           data-on-click="eform.fieldNoteReportPage" data-href="fieldnotereport"/>

    <form name="unselectFieldNoteForm" action="UnselectFieldNoteEForm" method="post">
        <input type="hidden" name="unselect_eform"/>
    </form>
    <form name="selectFieldNoteForm" action="SelectFieldNoteEForms" method="post">
        <table class="elements" width="100%">
            <tr class="fieldnote-select-header">
                <th><fmt:message key="eform.uploadhtml.btnFormName"/></th>
                <th><fmt:message key="eform.uploadhtml.btnSubject"/></th>
                <th><fmt:message key="eform.uploadhtml.btnFile"/></th>
                <th><fmt:message key="eform.uploadhtml.btnDate"/></th>
                <th><fmt:message key="eform.uploadhtml.btnTime"/></th>
                <th><fmt:message key="eform.uploadhtml.btnRoleType"/></th>
                <th><fmt:message key="eform.uploadhtml.msgAction"/></th>
            </tr>
            <tr class="eformInputHeadingActive fieldnote-muted">
                <td colspan="7">
                    <c:choose><c:when test="${empty selectedForms}"><fmt:message key="admin.fieldNote.noFieldNote"/></c:when><c:otherwise><fmt:message key="admin.fieldNote.eformSelected"/></c:otherwise></c:choose>
                </td>
            </tr>
            <c:forEach items="${selectedForms}" var="form">
            <tr>
                <td width="25%" class="fieldnote-select-cell">
                    <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/eform/efmshowform_data?fid=${carlos:forUriComponent(form.id)}"
                       target="_blank" rel="noopener"><carlos:encode value="${form.formName}"/></a>
                </td>
                <td width="30%" class="fieldnote-select-cell"><carlos:encode value="${form.subject}"/></td>
                <td width="25%" class="fieldnote-select-cell"><carlos:encode value="${form.fileName}"/></td>
                <td nowrap align="center" width="10%"><carlos:encode value="${form.formDate}"/></td>
                <td nowrap align="center" width="10%"><carlos:encode value="${form.formTime}"/></td>
                <td nowrap align="center" width="10%"><carlos:encode value="${form.roleType}"/></td>
                <td nowrap align="center">
                    <a href="#" title="${carlos:forHtmlAttribute(unselectTitle)}"
                       data-on-click="eform.fieldNoteUnselect" data-fid="${carlos:forHtmlAttribute(form.id)}"><fmt:message key="admin.fieldNote.unselect"/></a>
                </td>
            </tr>
            </c:forEach>
            <tr>
                <td colspan="7">&nbsp;<br/>&nbsp;</td>
            </tr>
            <c:forEach items="${offeredForms}" var="form">
            <tr class="fieldnote-note-row">
                <td width="25%" class="fieldnote-select-cell">
                    <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/eform/efmshowform_data?fid=${carlos:forUriComponent(form.id)}"
                       target="_blank" rel="noopener"><carlos:encode value="${form.formName}"/></a>
                </td>
                <td width="30%" class="fieldnote-select-cell"><carlos:encode value="${form.subject}"/></td>
                <td width="25%" class="fieldnote-select-cell"><carlos:encode value="${form.fileName}"/></td>
                <td nowrap align="center" width="10%"><carlos:encode value="${form.formDate}"/></td>
                <td nowrap align="center" width="10%"><carlos:encode value="${form.formTime}"/></td>
                <td nowrap align="center" width="10%"><carlos:encode value="${form.roleType}"/></td>
                <td nowrap align="center">
                    <input type="checkbox" value="${carlos:forHtmlAttribute(form.id)}"
                           title="${carlos:forHtmlAttribute(addEformTitle)}" name="selected_eform"/>
                </td>
            </tr>
            </c:forEach>
            <tr>
                <td colspan="7" align="right">
                    <fmt:message key="admin.fieldNote.enterCustomName"/>:
                    <input type="text" name="custom_name" size="60"/>
                </td>
            </tr>
            <tr>
                <td colspan="7" align="right">
                    <input type="submit" value="${carlos:forHtmlAttribute(submitLabel)}"/>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
