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
    Lists HTML patient letter templates with starter template download, placeholder token reference,
    PDF preview, download, and deletion controls, and accepts HTML template uploads.
    Requires _admin or _admin.reporting write access enforced by PatientLetterTemplatesController.
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="report.ManageLetters.title"/></title>
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/share/css/searchBox.css" media="all"/>
        <style type="text/css" media="print">
            .searchBox { display: none; }
        </style>
    </head>
    <body>
    <fmt:message key="global.uploadWarningBody" var="uploadWarningBody"/>
    <fmt:message key="report.ManageLetters.btnUpload" var="btnUploadLabel"/>
    <fmt:message key="report.ManageLetters.needsReplacement.help" var="needsReplacementHelp"/>
    <div class="container">
    <div class="searchBox">
    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger" role="alert">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage mb-0"/>
        </div>
    </c:if>
    <c:if test="${requestScope.letterUploadFailed eq true}">
    <div id="letterUploadFailed" class="alert alert-danger" role="alert">
        <div><fmt:message key="report.ManageLetters.uploadFailed"/></div>
        <c:if test="${not empty requestScope.letterUploadProblems}">
        <ul class="mb-0 mt-1">
            <c:forEach var="problem" items="${requestScope.letterUploadProblems}">
            <li><fmt:message key="${problem.messageKey()}"><fmt:param><carlos:encode value="${problem.detail()}" context="html"/></fmt:param></fmt:message></li>
            </c:forEach>
        </ul>
        </c:if>
    </div>
    </c:if>
    <c:if test="${requestScope.letterDeleteFailed eq true}">
    <div id="letterDeleteFailed" class="alert alert-danger" role="alert"><fmt:message key="report.ManageLetters.deleteFailed"/></div>
    </c:if>

        <div style="background:#f5f5f5; padding:8px 15px; border-bottom:1px solid #ddd; margin-bottom:10px;">
            <h4 style="margin:0; font-size:18px;">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" style="vertical-align:text-bottom">
                    <path d="M1 2.5A1.5 1.5 0 0 1 2.5 1h3A1.5 1.5 0 0 1 7 2.5v3A1.5 1.5 0 0 1 5.5 7h-3A1.5 1.5 0 0 1 1 5.5zM2.5 2a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 1h3A1.5 1.5 0 0 1 15 2.5v3A1.5 1.5 0 0 1 13.5 7h-3A1.5 1.5 0 0 1 9 5.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zM1 10.5A1.5 1.5 0 0 1 2.5 9h3A1.5 1.5 0 0 1 7 10.5v3A1.5 1.5 0 0 1 5.5 15h-3A1.5 1.5 0 0 1 1 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 9h3a1.5 1.5 0 0 1 1.5 1.5v3a1.5 1.5 0 0 1-1.5 1.5h-3A1.5 1.5 0 0 1 9 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5z"/>
                </svg>
                &nbsp;<fmt:message key="report.ManageLetters.heading"/>
            </h4>
        </div>

        <form method="post" action="${pageContext.request.contextPath}/report/ManageLetters" enctype="multipart/form-data">
            <table class="table table-sm" style="font-size:13px;">
                <tr>
                    <td style="width:120px; font-weight:bold;"><label for="reportFile"><fmt:message key="report.ManageLetters.label.selectLetter"/></label></td>
                    <td>
                        <input type="file" id="reportFile" name="reportFile" accept=".html,.htm"/>
                        <span title="${carlos:forHtmlAttribute(uploadWarningBody)}"
                              style="vertical-align:middle; cursor:pointer;">
                            <img border="0" src="${pageContext.request.contextPath}/images/icon_alertsml.gif" alt=""/>
                        </span>
                    </td>
                </tr>
                <tr>
                    <td style="font-weight:bold;"><label for="reportName"><fmt:message key="report.ManageLetters.label.reportName"/></label></td>
                    <td><input type="text" id="reportName" name="reportName" maxlength="255" value="${carlos:forHtmlAttribute(reportName)}" class="form-control form-control-sm" style="width:auto; display:inline-block;"/></td>
                </tr>
            </table>
            <div style="padding:5px 0 15px 0;">
                <input type="submit" value="${carlos:forHtmlAttribute(btnUploadLabel)}" class="btn btn-sm btn-primary"/>
                <a href="${pageContext.request.contextPath}/report/DownloadStarterLetter" class="btn btn-sm btn-outline-secondary ms-2"><fmt:message key="report.ManageLetters.starterTemplate"/></a>
            </div>
        </form>

        <c:if test="${not empty requestScope.letterTokens}">
        <details id="letterPlaceholderList" class="mb-3">
            <summary><fmt:message key="report.ManageLetters.placeholders"/></summary>
            <div class="mt-2 p-2 border rounded bg-light" style="max-height:160px; overflow-y:auto; font-size:12px;">
                <c:forEach var="token" items="${requestScope.letterTokens}">
                <code class="me-2">&#36;{<carlos:encode value="${token}" context="html"/>}</code>
                </c:forEach>
            </div>
        </details>
        </c:if>

        <c:if test="${not empty letterTemplates}">
        <table class="table table-sm table-striped" style="font-size:13px;">
            <thead>
                <tr>
                    <th><fmt:message key="report.ManageLetters.header.id"/></th>
                    <th><fmt:message key="report.ManageLetters.header.provider"/></th>
                    <th><fmt:message key="report.ManageLetters.header.reportName"/></th>
                    <th><fmt:message key="report.ManageLetters.header.file"/></th>
                    <th><fmt:message key="report.ManageLetters.header.date"/></th>
                    <th></th>
                </tr>
            </thead>
            <tbody>
                <c:forEach var="template" items="${letterTemplates}">
                <tr>
                    <td><carlos:encode value="${template.id}"/></td>
                    <td><carlos:encode value="${template.providerNo}"/></td>
                    <td><carlos:encode value="${template.name}"/></td>
                    <td><a href="${pageContext.request.contextPath}/report/DownloadLetter?reportID=${carlos:forUriComponent(template.id)}"><carlos:encode value="${template.fileName}"/></a></td>
                    <td><carlos:encode value="${template.stored}"/></td>
                    <td>
                        <c:choose>
                        <c:when test="${template.usable}">
                        <a href="${pageContext.request.contextPath}/report/PreviewLetter?reportID=${carlos:forUriComponent(template.id)}" target="_blank" rel="noopener" class="btn btn-sm btn-outline-secondary me-1"><fmt:message key="report.ManageLetters.preview"/></a>
                        </c:when>
                        <c:otherwise>
                        <span class="badge bg-warning text-dark me-1" title="${carlos:forHtmlAttribute(needsReplacementHelp)}"><fmt:message key="report.ManageLetters.needsReplacement"/></span>
                        </c:otherwise>
                        </c:choose>
                        <form method="post" action="${pageContext.request.contextPath}/report/DeleteLetter" style="display:inline; margin:0;">
                            <input type="hidden" name="reportID" value="${carlos:forHtmlAttribute(template.id)}"/>
                            <button type="submit" class="btn btn-sm btn-danger"><fmt:message key="report.ManageLetters.btnDelete"/></button>
                        </form>
                    </td>
                </tr>
                </c:forEach>
            </tbody>
        </table>
        </c:if>

    </div>
    </div>
    </body>
</html>
