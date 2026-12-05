<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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
    Parameters: reportName (display name), reportFile (multipart HTML template), and goto (return target).
    Retains reportName/goto and renders letterUploadFailed / letterUploadProblems after a refused upload.
    Requires _admin or _admin.reporting write access; upload, preview, download, and deletion enforce
    the same privilege at their respective Struts actions.
    @since 2026-07-07
--%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.reporting" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.reporting");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<%@ page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.report.data.ManageLetters" %>
<%@ page import="org.apache.commons.lang3.StringUtils" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="report.ManageLetters.title"/></title>
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <link href="<%= request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/searchBox.css">

        <style type="text/css" media="print">
            .searchBox { display: none; }
        </style>
    </head>

    <body>
    <div class="container">
    <div class="searchBox">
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
            <input type="hidden" name="${_csrf.parameterName}" value="${_csrf.token}"/>
            <input type="hidden" name="goto" value="<carlos:encode value='<%= StringUtils.defaultString(request.getParameter("goto")) %>' context="htmlAttribute"/>"/>
            <table class="table table-sm" style="font-size:13px;">
                <tr>
                    <td style="width:120px; font-weight:bold;"><label for="reportFile"><fmt:message key="report.ManageLetters.label.selectLetter"/></label></td>
                    <td>
                        <input type="file" id="reportFile" name="reportFile" accept=".html,.htm"/>
                        <span title="<fmt:message key="global.uploadWarningBody"/>"
                              style="vertical-align:middle; cursor:pointer;">
                            <img border="0" src="<%= request.getContextPath() %>/images/icon_alertsml.gif"/>
                        </span>
                    </td>
                </tr>
                <tr>
                    <td style="font-weight:bold;"><label for="reportName"><fmt:message key="report.ManageLetters.label.reportName"/></label></td>
                    <td><input type="text" id="reportName" name="reportName" maxlength="255" value="<carlos:encode value='<%= StringUtils.defaultString(request.getParameter("reportName")) %>' context="htmlAttribute"/>" class="form-control form-control-sm" style="width:auto; display:inline-block;"/></td>
                </tr>
            </table>
            <div style="padding:5px 0 15px 0;">
                <input type="submit" value="<fmt:message key='report.ManageLetters.btnUpload'/>" class="btn btn-sm btn-primary"/>
                <a href="${pageContext.request.contextPath}/report/DownloadLetter?starter=true" class="btn btn-sm btn-outline-secondary ms-2"><fmt:message key="report.ManageLetters.starterTemplate"/></a>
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

        <%
            ManageLetters mLetter = new ManageLetters();
            ArrayList list = mLetter.getActiveReportList();

            if (list.size() > 0) {
        %>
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
                <% for (int i = 0; i < list.size(); i++) {
                    Hashtable h = (Hashtable) list.get(i);
                %>
                <tr>
                    <td><carlos:encode value='<%= String.valueOf(h.get("ID")) %>' context="html"/></td>
                    <td><carlos:encode value='<%= String.valueOf(h.get("provider_no")) %>' context="html"/></td>
                    <td><carlos:encode value='<%= String.valueOf(h.get("report_name")) %>' context="html"/></td>
                    <td><a href="<%= request.getContextPath() %>/report/DownloadLetter?reportID=<carlos:encode value='<%= String.valueOf(h.get("ID")) %>' context="htmlAttribute"/>"><carlos:encode value='<%= String.valueOf(h.get("file_name")) %>' context="html"/></a></td>
                    <td><carlos:encode value='<%= String.valueOf(h.get("date_time")) %>' context="html"/></td>
                    <td>
                        <% if (Boolean.TRUE.equals(h.get("usable"))) { %>
                        <a href="${pageContext.request.contextPath}/report/PreviewLetter?reportID=<carlos:encode value='<%= String.valueOf(h.get("ID")) %>' context="htmlAttribute"/>" target="_blank" rel="noopener" class="btn btn-sm btn-outline-secondary me-1"><fmt:message key="report.ManageLetters.preview"/></a>
                        <% } else { %>
                        <span class="badge bg-warning text-dark me-1" title="<fmt:message key="report.ManageLetters.needsReplacement.help"/>"><fmt:message key="report.ManageLetters.needsReplacement"/></span>
                        <% } %>
                        <%-- Delete needs reporting administration write (DeletePatientLetters2Action); others get no button. --%>
                        <security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.reporting" rights="w">
                        <form method="POST" action="<%= request.getContextPath() %>/report/DeleteLetter" style="display:inline; margin:0;">
                            <input type="hidden" name="${_csrf.parameterName}" value="${_csrf.token}"/>
                            <input type="hidden" name="reportID" value="<carlos:encode value='<%= String.valueOf(h.get("ID")) %>' context="htmlAttribute"/>"/>
                        <button type="submit" class="btn btn-sm btn-danger"><fmt:message key="report.ManageLetters.btnDelete"/></button>
                        </form>
                        </security:oscarSec>
                    </td>
                </tr>
                <%}%>
            </tbody>
        </table>
        <%}%>

    </div>
    </div>
    </body>
</html>
