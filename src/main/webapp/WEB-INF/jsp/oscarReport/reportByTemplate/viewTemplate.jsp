<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: Renders `viewTemplate.jsp` for the reporting workflow.
  Access checks, missing-template fallback (DEF-260), and templateDetail view model
  are populated by ReportTemplateLibraryController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title>View Template</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/oscarReport/reportByTemplate/reportByTemplateLayout.css"/>
        <carlos:stylesheet href="/css/report/reportByTemplate.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportTemplateView.js" defer="defer"/>
    </head>

    <body class="rbt-page">

    <%@ include file="rbtTopNav.jspf" %>
    <h3>
        ${carlos:forHtml(templateDetail.title)}<br/>
        <small>${carlos:forHtml(templateDetail.description)}</small>
    </h3>

    <div class="xmlBorderDiv">
        <pre class="rbt-xml-pre"><carlos:encode value="${templateDetail.xml}" context="html"/></pre>
    </div>

    <div id="viewTemplateActions" class="form-actions noprint">
        <input type="button" class="btn btn-secondary" value="Back" data-on-click="go-back"/>
        <input type="button" class="btn btn-secondary" value="Print" data-on-click="print-page"/>
        <%-- Template changes require _admin or _admin.reporting write. --%>
        <c:if test="${rbtCanAuthor}">
            <input type="button" class="btn btn-primary" value="Edit"
                   data-on-click="rbt.view.navigate"
                   data-href="${ctx}/oscarReport/reportByTemplate/ViewAddEditTemplate?templateid=${carlos:forUriComponent(templateDetail.templateId)}&amp;opentext=1"/>
        </c:if>
    </div>

    </body>
</html>
