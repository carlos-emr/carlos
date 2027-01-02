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
  Purpose: Supports billingCodeSearch in the Ontario billing workflow.
  Expected request model data includes: codeSearchModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/billingCodeConfirm.js" defer="defer"/>
    <title>Service Code Search</title>
</head>

<body bgcolor="#FFFFFF" text="#000000" topmargin="0" leftmargin="0"
      rightmargin="0">
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#486ebd">
        <th align=CENTER NOWRAP bgcolor="#CCCCFF"><font face="Helvetica"
                                                        color="#000000">Service Code Search </font><font
                face="Arial, Helvetica, sans-serif" color="#FF0000">(Maximum 3
            selections)</font></th>
    </tr>
</table>
<form name="servicecode" id="servicecode" method="post"
      action="${pageContext.request.contextPath}/billing/CA/ON/BillingCodeConfirm">
    <c:if test="${codeSearchModel.hasNameFRaw}"><input type="hidden" name="nameF" value="<carlos:encode value='${codeSearchModel.nameFRaw}' context='htmlAttribute'/>"/></c:if>
</form>
    <table id="servicecodes" width="600" border="1">
        <tr bgcolor="#CCCCFF">
            <th scope="col" width="12%" style="text-align: left"><font face="Arial, Helvetica, sans-serif"
                                     size="2">Code</font></th>
            <th scope="col" width="88%" style="text-align: left"><font face="Arial, Helvetica, sans-serif"
                                     size="2">Description</font></th>
        </tr>

        <c:forEach var="__row" items="${codeSearchModel.rows}" varStatus="__rowStatus">
            <c:set var="__color" value="${__rowStatus.index % 2 == 0 ? '#FFFFFF' : '#EEEEFF'}"/>
        <tr bgcolor="<carlos:encode value='${__color}' context='htmlAttribute'/>">
            <td width="12%"><font face="Arial, Helvetica, sans-serif"
                                  size="2"><input type="checkbox" form="servicecode" id="selected${__rowStatus.index}" name="selected" value="<carlos:encode value='${__row.code}' context='htmlAttribute'/>" <c:if test="${__row.preChecked}">checked</c:if>>
                <label for="selected${__rowStatus.index}">${carlos:forHtml(__row.code)}</label>
            </font></td>
            <td width="88%"><font face="Arial, Helvetica, sans-serif"
                                  size="2"><form method="post" action="${pageContext.request.contextPath}/billing/CA/ON/BillingCodeUpdate"><input
                    type="hidden" name="code" value="<carlos:encode value='${__row.code}' context='htmlAttribute'/>"><input
                    type="text" name="description" aria-label="<carlos:encode value='${__row.code}' context='htmlAttribute'/>"
                    value="<carlos:encode value='${__row.description}' context='htmlAttribute'/>" size="50"><input
                    type="submit" value="update <carlos:encode value='${__row.code}' context='htmlAttribute'/>"></form></font></td>
        </tr>
        </c:forEach>

        <c:if test="${codeSearchModel.noMatch}">
        <tr>
            <td colspan="2"><font face="Arial, Helvetica, sans-serif"
                                  size="2">No match found.</font></td>
        </tr>
        </c:if>

    </table>
    <c:if test="${codeSearchModel.autoSelect}">
        <div data-start="billing.codeConfirm"
             data-first="${carlos:forHtmlAttribute(codeSearchModel.autoSelectCode)}"
             data-second=""
             data-third=""
             data-target="${carlos:forHtmlAttribute(codeSearchModel.nameFSafe)}"></div>
    </c:if>
    <input type="submit" form="servicecode" value="Confirm"><input
        type="button" name="cancel" value="Cancel"
        data-on-click="close-window">
</body>
</html>
