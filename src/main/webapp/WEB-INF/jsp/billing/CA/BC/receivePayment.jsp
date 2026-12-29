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
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ReceivePaymentController" %>
<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Transitional//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd">
<%@taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_billing" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<html xmlns="http://www.w3.org/1999/xhtml">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title><fmt:message key="oscar.billing.CA.BC.title"/></title>
    <script type="javascript">
        function refreshParent() {
            opener.window.location.href = opener.window.location.href;
        }
    </script>
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
</head>
<body>
<c:if test="${receivePaymentActionForm.paymentReceived}">
    <fieldset>
        <legend><fmt:message key="oscar.billing.CA.BC.received"/></legend>
        <div class="msgDisplay">
            <%
                ReceivePaymentController frm = (ReceivePaymentController) request.getAttribute("receivePaymentActionForm");
            %> <%=java.text.NumberFormat.getCurrencyInstance().format(new Double(frm.getAmountReceived()))%>
            <fmt:message key="oscar.billing.CA.BC.credit"/> &nbsp; <fmt:message key="oscar.billing.CA.BC.invoice"/> 
            ${carlos:forHtmlContent(receivePaymentActionForm.billNo)} &nbsp; <fmt:message key="oscar.billing.CA.BC.lineNo"/> 
            ${carlos:forHtmlContent(receivePaymentActionForm.billingmasterNo)}</div>
        <div align="center">
            <button
                    onclick="opener.window.location.reload();self.close();return false;">Close
            </button>
        </div>
    </fieldset>
</c:if>
<c:if test="${not receivePaymentActionForm.paymentReceived}">
    <form action="${pageContext.request.contextPath}/billing/CA/BC/receivePaymentAction" method="post">
        <input type="hidden" name="carlosFormSubmission"
               value="<carlos:encode value='${formSubmissionToken}' context='htmlAttribute'/>"/>
        <input type="hidden" name="billingmasterNo" id="billingmasterNo"
               value="<carlos:encode value='${receivePaymentActionForm.billingmasterNo}' context="htmlAttribute"/>"/>
        <input type="hidden" name="billNo" id="billNo"
               value="<carlos:encode value='${receivePaymentActionForm.billNo}' context="htmlAttribute"/>"/>

        <fieldset>
            <legend><fmt:message key="oscar.billing.CA.BC.title"/></legend>
            <c:forEach var="err" items="${receivePaymentActionForm.actionErrors}">
                <p class="msgDisplay" id="receivePaymentError"><carlos:encode value="${err}"/></p>
            </c:forEach>
            <div class="msgDisplay">
                <p><fmt:message key="oscar.billing.CA.BC.invoice"/> 
                    ${carlos:forHtmlContent(receivePaymentActionForm.billNo)}</p>
                <p><fmt:message key="oscar.billing.CA.BC.lineNo"/> 
                    ${carlos:forHtmlContent(receivePaymentActionForm.billingmasterNo)}</p>
            </div>
            <p><label> <fmt:message key="oscar.billing.CA.BC.amount"/>
                <input type="text" maxlength="7" name="amountReceived" /><!--&nbsp;<input type="checkbox" name="isRefund" value="true"/>-->
            </label></p>
            <p>
                <label> <fmt:message key="oscar.billing.CA.BC.method"/>
                    <select name="paymentMethod" id="paymentMethod">
                        <c:forEach var="method" items="${receivePaymentActionForm.paymentMethodList}">
                            <option value="<carlos:encode value='${method.id}' context="htmlAttribute"/>"><carlos:encode value="${method.paymentType}"/></option>
                        </c:forEach>
                    </select>
                </label>
            </p>
            <p><input type="submit" value="Submit"/></p>
        </fieldset>
    </form>
</c:if>
</body>
</html>
