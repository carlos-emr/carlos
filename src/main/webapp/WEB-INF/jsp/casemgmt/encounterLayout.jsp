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


<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/css/casemgmt.css" type="text/css"/>
        <carlos:stylesheet href="/css/print.css" type="text/css" media="print"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/oscarClientManagement/profilePicture.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/casemgmt/classicChart.js" defer="defer"/>
        <title>Case Management</title>
        <c:if test="${not empty page.refreshSeconds()}">
            <meta http-equiv="refresh" content="${carlos:forHtmlAttribute(page.refreshSeconds())};">
        </c:if>
    </head>
    <body data-start="casemgmt.classicChart"
          data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
          data-chart-context="${carlos:forHtmlAttribute(page.chartContext())}"
          data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo())}"
          data-provider-no="${carlos:forHtmlAttribute(param.providerNo)}"
          data-note-view="${carlos:forHtmlAttribute(page.noteView())}"
          data-filter-provider="${carlos:forHtmlAttribute(page.filterProvider())}">
    <table border="0" width="100%" cellspacing="5">
        <tbody>
        <tr>
            <td width="22%" valign="top"><jsp:include page="/WEB-INF/jsp/casemgmt/navigation.jsp"/></td>
            <td width="78%" valign="top"><jsp:include page="/WEB-INF/jsp/casemgmt/CaseManagementView.jsp"/></td>
        </tr>
        </tbody>
    </table>
    </body>
</html>
