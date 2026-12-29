<%@ page import="io.github.carlos_emr.CarlosProperties" %><%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %><%--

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
/**
 * Form XML Data Import
 *
 * Administrative page that lets an authorized admin upload a zip archive of
 * form/eForm XML data for import into the CARLOS database. The upload form
 * posts to the "/form/xmlUpload" action (FrmXmlUploadController), which is
 * reached via this gated view served by ViewFormXmlUploadController.
 *
 * Main Features:
 * - CSRF-protected multipart file upload form (zip archive, field name "file1")
 * - Renders the action errors of a prior failed import attempt
 * - Inline tooltip warning about upload behavior (global.uploadWarningBody)
 *
 * Security Requirements:
 * - Requires "_admin" or "_admin.eform" write privilege via the security taglib;
 *   unauthorized requests are redirected to /securityError
 * - Requires an active user session; redirects to /logoutPage otherwise
 * - Form submission carries a CSRFGuard token (csrf:tokenname / csrf:tokenvalue)
 *
 * Request Attributes:
 * - actionErrors: optional List&lt;String&gt; of import errors rendered above the form
 *
 * @since 2026-08-05
 */
--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_admin,_admin.eform" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin.eform");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>


<% java.util.Properties oscarVariables = CarlosProperties.getInstance(); %>
<%
    if (session.getAttribute("user") == null)
        response.sendRedirect(request.getContextPath() + "/logoutPage");
    String user_no;
    user_no = (String) session.getAttribute("user");
    String docdownload = oscarVariables.getProperty("project_home");
    ;
    session.setAttribute("homepath", docdownload);

%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="admin.admin.btnImportFormData"/></title>
        <style>
            .css-tooltip {
                position: relative;
                display: inline-block;
            }
            .css-tooltip:focus {
                outline: 2px solid #005a9c;
                outline-offset: 2px;
            }
            .tooltip-text {
                display: none;
                position: absolute;
                left: 0;
                top: 100%;
                margin-top: 8px;
                width: 250px;
                padding: 12px;
                background: #fff;
                border: 1px solid #ccc;
                border-radius: 4px;
                box-shadow: 2px 2px 5px rgba(0,0,0,0.15);
                font-family: Arial, sans-serif;
                font-size: 13px;
                line-height: 1.5;
                color: #333;
                z-index: 1000;
            }
            .css-tooltip:hover .tooltip-text,
            .css-tooltip:focus-within .tooltip-text {
                display: block;
            }
        </style>
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">
    </head>

    <body>


    <div class="card card-body bg-body-tertiary">

        <h3><fmt:message key="admin.admin.btnImportFormData"/></h3>

        <form action="${pageContext.request.contextPath}/form/xmlUpload" method="POST" enctype="multipart/form-data">
            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>

            <% 
    java.util.List<String> actionErrors = (java.util.List<String>) request.getAttribute("actionErrors");
    if (actionErrors != null && !actionErrors.isEmpty()) {
%>
    <div class="action-errors">
        <ul>
            <% for (String error : actionErrors) { %>
                <li><%= SafeEncode.forHtmlContent(error) %></li>
            <% } %>
        </ul>
    </div>
<% } %>


            Select data in zip format:<br />

            <input type="file" name="file1" value="">
            <span class="css-tooltip" tabindex="0" aria-describedby="upload-warning-tooltip">
                <img border="0" src="<%= request.getContextPath() %>/images/icon_alertsml.gif" alt="Warning"/>
                <span id="upload-warning-tooltip" class="tooltip-text" role="tooltip"><fmt:message key="global.uploadWarningBody"/></span>
            </span>

            <input type="submit" name="Submit" class="btn btn-primary" value="Import">

            <p><i class="fa-solid fa-circle-info"></i> Use this function to import data for a specific form into the OSCAR
                database</p>

        </form>

    </div>
    </body>
</html>
