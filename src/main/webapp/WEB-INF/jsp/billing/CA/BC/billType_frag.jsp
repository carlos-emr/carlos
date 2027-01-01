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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@page  errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@page
        import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Transitional//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd">
<%--
This jsp fragment displays the Bill Type drop down which is used by the MSP and WCB "corrections" screens.
A page can name the current type itself with the message key in the request attribute "billTypeKey".
TODO: Localize Strings
--%>
<%
    BillingFormData billForm = new BillingFormData();
    Properties statusTypeProps = billForm.getStatusProperties(billForm.getStatusTypes(null));
    String[] codes = (String[]) request.getAttribute("codes");
    String BillType = request.getParameter("BillType");
    List statusTypes = billForm.getStatusTypes(codes);
    request.setAttribute("statusTypes", statusTypes);
%>
<style>
    label {
        font-weight: bold;
    }
</style>
<script type="text/javascript">
    function callToggleWCB() {
        if (typeof toggleWCB === 'function') {
            toggleWCB();
        }
    }
</script>
<table>
    <tr>
        <td nowrap="nowrap"><label for="billtype">Billing Type: </label>
        </td>
        <td>
            <div id="billtype"><c:choose>
                <c:when test="${not empty billTypeKey}"><fmt:message key="${billTypeKey}"/></c:when>
                <c:otherwise><carlos:encode value='<%= StringUtils.noNull(statusTypeProps.getProperty(BillType)) %>' context="html"/></c:otherwise>
            </c:choose>
            </div>
        </td>
    </tr>
    <tr>
        <td><label for="status">Change Type:</label></td>
        <td><select id="status" name="status"
                         onchange="javascript:document.forms[0].xml_status.value = this.value;callToggleWCB();">
            <c:forEach var="statusType" items="${statusTypes}">
                <option value="${carlos:forHtmlAttribute(statusType.billingstatus)}">
                        ${carlos:forHtml(statusType.displayNameExt)}
                </option>
            </c:forEach>
        </select></td>
    </tr>
</table>
<input type="hidden" name="xml_status" value="<carlos:encode value='<%= BillType %>' context="htmlAttribute"/>">
<br/>
