<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
    Displays the checked drugId, drugForm and version from DrugRecordController.
    Posts the selected form and originalVersion and reports stale edits before another attempt.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Drug Reason</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/updateForm.js" defer="defer"/>
    </head>
    <body data-start="rx.updateForm"
          data-updated="${page.updated ? 'true' : 'false'}"
          data-stored-form="${carlos:forHtmlAttribute(page.drugForm)}">

    <%-- A real action URL: CSRFGuard only injects its token into forms with one, and the page's
         <base href> made action="" post to the application root instead of this page. --%>
    <form action="${carlos:forHtmlAttribute(page.formAction)}" method="post">

        <h3>Current form is: <b><carlos:encode value="${page.drugForm}"/></b></h3>
        <br/>
        <label for="drugForm"><b>Select new drug form :</b></label>

        <select id="drugForm" name="drugForm" required>
            <option value=""></option>
            <c:forEach var="formOption" items="${page.formOptions}">
                <option value="${carlos:forHtmlAttribute(formOption)}"><carlos:encode value="${formOption}"/></option>
            </c:forEach>
        </select>

        <input type="hidden" name="id" value="${carlos:forHtmlAttribute(page.drugId)}"/>
        <input type="hidden" name="originalVersion" value="${carlos:forHtmlAttribute(page.drugFormVersion)}"/>
        <c:if test="${page.conflict}">
            <p><fmt:message key="oscarRx.rejectedForm"/> <carlos:encode value="${page.rejectedDrugForm}"/></p>
            <p role="alert"><fmt:message key="oscarRx.sourceChanged"/> <a href="${carlos:forHtmlAttribute(page.reloadUrl)}"><fmt:message key="oscarRx.reloadCurrentForm"/></a></p>
        </c:if>
        <input type="submit" class="btn btn-primary" value="submit">
    </form>
    </body>
</html>
