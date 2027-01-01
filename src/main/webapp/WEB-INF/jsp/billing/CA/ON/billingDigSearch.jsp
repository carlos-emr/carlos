<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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
  Purpose: Supports billingDigSearch in the Ontario billing workflow.
  Expected request model data includes: digSearchModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="billing.billingDigSearch.title"/></title>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/ON/billingDigSearch.js" defer="defer"/>
    </head>

    <body>
    <div id="billingDigSearchConfig" hidden
         data-start="billing.digSearch"
         data-has-target="${digSearchModel.hasTargetElement ? 'true' : 'false'}"
         data-target-form-idx="${carlos:forHtmlAttribute(digSearchModel.targetFormIdx)}"
         data-target-element="${carlos:forHtmlAttribute(digSearchModel.targetElement)}"
         data-name2-parse-error="${digSearchModel.name2ParseError ? 'true' : 'false'}"
         data-auto-select="${digSearchModel.autoSelect ? 'true' : 'false'}"
         data-auto-select-code="${carlos:forHtmlAttribute(digSearchModel.autoSelectCode)}"
         data-auto-select-desc="${carlos:forHtmlAttribute(digSearchModel.autoSelectDesc)}"></div>
    <table style="width:100%">
        <tr>
            <th style="text-align:center; background-color:silver;"><fmt:message key="billing.billingDigSearch.msgDiagnostic"/><fmt:message key="billing.billingDigSearch.msgMaxSelections"/></th>
        </tr>
    </table>

    <form name="codesearch" id="codesearch" method="post"
          action="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingDigSearch">
        <c:if test="${digSearchModel.showName2Echo}">
        <input type="hidden" name="name2"
               value="<carlos:encode value='${digSearchModel.name2}' context='htmlAttribute'/>"/>
        </c:if>
        <p><b><fmt:message key="billing.billingDigSearch.msgRefine"/></b><br>
            <label for="coderange"><fmt:message key="billing.billingDigSearch.msgCodeRange"/></label>: <select
                    id="coderange" name="coderange">
                <option value="0" selected>000-099</option>
                <option value="1">100-199</option>
                <option value="2">200-299</option>
                <option value="3">300-399</option>
                <option value="4">400-499</option>
                <option value="5">500-599</option>
                <option value="6">600-699</option>
                <option value="7">700-799</option>
                <option value="8">800-899</option>
                <option value="9">900-999</option>
            </select> <fmt:message key="billing.billingDigSearch.msgOR"/> <br/>
            <label for="codedesc"><fmt:message key="billing.billingDigSearch.msgDescription"/></label>: <input
                    type="text" id="codedesc" name="codedesc" value=""> <input type="submit" class="btn btn-secondary"
                                                                 name="search1"
                                                                 value="<fmt:message key="billing.billingDigSearch.btnSearch"/>"/>
        </p>
        <input type="hidden" name="search"
               value="<fmt:message key="billing.billingDigSearch.btnSearch"/>"/>
    </form>

        <table id="diagcode" style="width:800px; margin:auto" class="table-striped table-sm">
            <thead>
            <tr>
                <th style="width:12%"><b><fmt:message key="billing.billingDigSearch.formCode"/></b></th>
                <th style="width:88%"><b><fmt:message key="billing.billingDigSearch.formDescription"/></b></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="__row" items="${digSearchModel.rows}">
            <tr>
                <td style="width:12%"><a
                        href="#" data-on-click="billing.digSearch.attach"
                        data-code="${carlos:forHtmlAttribute(__row.code)}"
                        data-description="${carlos:forHtmlAttribute(__row.description)}"><carlos:encode value="${__row.code}" context="html"/>
                </a></td>
                <td style="width:88%"><form method="post" action="${pageContext.request.contextPath}/billing/CA/ON/BillingDigUpdate"><input
                        type="hidden" name="code" value="<carlos:encode value='${__row.code}' context='htmlAttribute'/>"><input
                        type="text" class="form-control" style="margin-bottom: 0px;" name="description" aria-label="<carlos:encode value='${__row.code}' context='htmlAttribute'/>"
                        value="<carlos:encode value='${__row.description}' context='htmlAttribute'/>">&nbsp;<input type="submit" class="btn btn-secondary"
                        value="<fmt:message key="billing.billingDigSearch.btnUpdate"/> <carlos:encode value='${__row.code}' context='htmlAttribute'/>"></form>
                </td>
            </tr>
            </c:forEach>

            <c:if test="${digSearchModel.noMatch}">
            <tr>
                <td colspan="2"><fmt:message key="billing.billingDigSearch.msgNoMatch"/>.</td>
            </tr>
            </c:if>

            </tbody>
        </table>
    <p>&nbsp;</p>
    </body>
</html>
