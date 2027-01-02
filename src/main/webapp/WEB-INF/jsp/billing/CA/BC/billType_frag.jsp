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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%--
This jsp fragment displays the Bill Type drop down which is used by the MSP and WCB "corrections" screens.
A page can name the current type itself with the message key in the request attribute "billTypeKey".
TODO: Localize Strings
--%>
<style>
    label {
        font-weight: bold;
    }
</style>
<table>
    <tr>
        <td nowrap="nowrap"><label for="billtype">Billing Type: </label>
        </td>
        <td>
            <div id="billtype"><c:choose>
                <c:when test="${not empty billTypeKey}"><fmt:message key="${billTypeKey}"/></c:when>
                <c:otherwise><carlos:encode value="${billTypeFragment.currentLabel}" context="html"/></c:otherwise>
            </c:choose>
            </div>
        </td>
    </tr>
    <tr>
        <td><label for="status">Change Type:</label></td>
        <td><select id="status" name="status">
            <c:forEach var="statusType" items="${billTypeFragment.options}">
                <option value="${carlos:forHtmlAttribute(statusType.code)}">
                        ${carlos:forHtmlContent(statusType.label)}
                </option>
            </c:forEach>
        </select></td>
    </tr>
</table>
<input type="hidden" name="xml_status" value="${carlos:forHtmlAttribute(billTypeFragment.billType)}">
<carlos:script src="/js/billing/CA/BC/billTypeFrag.js" defer="defer"/>
<br/>
