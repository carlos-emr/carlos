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
    Purpose: Form for adding a vaccine lot number record.
    Data: injectionPreventions and selectedPrevention from VaccineLotController.
    Script: /js/admin/vaccineLot.js.
    @since 2026-12-29
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.admin.adddelete_lot_nr.msgMissingParams" var="missingParamsMsg"/>
<fmt:message key="admin.lotaddrecordhtm.btnlotAddRecord" var="addBtnLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.add_lot_nr.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:stylesheet href="/css/admin/vaccineLot.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/vaccineLot.js" defer="defer"/>
    </head>

    <body class="lotnr-page">
    <div class="lotnr-center">
        <table class="lotnr-banner">
            <tr class="lotnr-banner-primary">
                <th><fmt:message key="admin.admin.add_lot_nr.description"/></th>
            </tr>
        </table>
        <form method="post" action="${pageContext.request.contextPath}/admin/LotNrAddRecord" name="addlotnr"
              data-start="admin.lotnr.addForm" data-on-submit="admin.lotnr.validateAdd"
              data-missing-params="${carlos:forHtmlAttribute(missingParamsMsg)}">
            <table class="lotnr-form-table">
                <tr>
                    <td class="lotnr-label-col"><label for="prevention"><fmt:message key="admin.admin.add_lot_nr.prevention"/><span class="lotnr-required-mark">:</span></label></td>
                    <td>
                        <select id="prevention" name="prevention">
                            <c:forEach var="prevName" items="${injectionPreventions}">
                                <option value="${carlos:forHtmlAttribute(prevName)}" <c:if test="${prevName eq selectedPrevention}">selected="selected"</c:if>><carlos:encode value="${prevName}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </td>
                </tr>

                <tr>
                    <td class="lotnr-label-col"><label for="lotnr"><fmt:message key="admin.admin.add_lot_nr.lotnr"/>:</label></td>
                    <td><input id="lotnr" type="text" name="lotnr" size="20" maxlength="20"></td>
                </tr>

                <tr>
                    <td colspan="2">
                        <div class="lotnr-center">
                            <input type="submit" name="submitbtn" value="${carlos:forHtmlAttribute(addBtnLabel)}">
                        </div>
                    </td>
                </tr>
            </table>
        </form>
    </div>
    </body>
</html>
