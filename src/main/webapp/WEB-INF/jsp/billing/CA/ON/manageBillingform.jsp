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
  Purpose: Supports manageBillingform in the Ontario billing workflow.
  Expected request model data includes: manageBillingformModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="billing.manageBillingform.title"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/ON/manageBillingform.js" defer="defer"/>
    </head>
    <body>
    <fmt:message var="msgLoadBillTypeFailed" key="billing.manageBillingform.msgLoadBillTypeFailed"/>
    <fmt:message var="msgIdExists" key="billing.manageBillingform.msgIDExists"/>
    <fmt:message var="msgRequiredField" key="billing.manageBillingform.btnManage.msgRequiredField"/>
    <fmt:message var="msgDeleteBillingConfirm" key="billing.manageBillingform.msgDeleteBillingConfirm"/>
    <div id="billingFormPage" data-start="billing.manageForm"
         data-billtype-url="${pageContext.request.contextPath}/billing/CA/ON/ManageBillingformBilltype"
         data-add-url="${pageContext.request.contextPath}/billing/CA/ON/DbManageBillingformAdd"
         data-delete-url="${pageContext.request.contextPath}/billing/CA/ON/DbManageBillingformDelete"
         data-save-billtype-url="${pageContext.request.contextPath}/billing/CA/ON/DbManageBillingformBilltype"
         data-msg-load-bill-type-failed="${carlos:forHtmlAttribute(msgLoadBillTypeFailed)}"
         data-msg-id-exists="${carlos:forHtmlAttribute(msgIdExists)}"
         data-msg-required-field="${carlos:forHtmlAttribute(msgRequiredField)}"
         data-msg-delete-confirm="${carlos:forHtmlAttribute(msgDeleteBillingConfirm)}">
    <h4><b>oscar<fmt:message key="billing.manageBillingform.msgBilling"/></h4>

    <form name="serviceform" method="post" action="${pageContext.request.contextPath}/billing/CA/ON/ManageBillingform">

        <div class="card card-body bg-body-tertiary">
            <table width="100%">
                <tr>
                    <td style="width:30%; text-align:right">
                        <input type="radio" id="reportServiceCodes" name="reportAction" value="servicecode"
                               <c:if test="${manageBillingformModel.reportAction eq 'servicecode'}">checked</c:if>>
                        <label for="reportServiceCodes"><fmt:message key="billing.manageBillingform.formServiceCode"/></label>
                        <input type="radio" id="reportDiagnoses" name="reportAction" value="dxcode"
                               <c:if test="${manageBillingformModel.reportAction eq 'dxcode'}">checked</c:if>>
                        <label for="reportDiagnoses"><fmt:message key="billing.manageBillingform.formDxCode"/></label></td>
                    <td style="width:40%; text-align: center">
                        <div style="align:right">
                            <label for="billingform"><fmt:message key="billing.manageBillingform.formSelectForm"/></label>&nbsp;&nbsp;
                            <select id="billingform" name="billingform">
                                <option value="000" <c:if test="${manageBillingformModel.clinicView eq '000'}">selected</c:if>><fmt:message key="billing.manageBillingform.formAddDelete"/></option>
                                <option value="***" <c:if test="${manageBillingformModel.clinicView eq '***'}">selected</c:if>><fmt:message key="billing.manageBillingform.formManagePremium"/></option>
                                <c:forEach var="opt" items="${manageBillingformModel.serviceTypes}">
                                    <option value="<carlos:encode value='${opt.code}' context='htmlAttribute'/>"
                                            <c:if test="${manageBillingformModel.clinicView eq opt.code}">selected</c:if>>
                                        <carlos:encode value='${opt.name}' context='html'/>
                                    </option>
                                </c:forEach>
                            </select></div>
                    </td>
                    <td style="width:30%;">
                        <input type="submit" name="Submit" class="btn btn-secondary"
                               value="<fmt:message key="billing.manageBillingform.btnManage"/>">
                    </td>
                </tr>
            </table>
    </form>
    <br>
    <c:choose>
        <c:when test="${manageBillingformModel.clinicView eq '000'}">
            <%@ include file="manageBillingform_add.jspf" %>
        </c:when>
        <c:when test="${manageBillingformModel.clinicView eq '***'}">
            <%@ include file="manageBillingform_premium.jspf" %>
        </c:when>
        <c:when test="${empty manageBillingformModel.reportAction}">
            <p>&nbsp;</p>
        </c:when>
        <c:when test="${manageBillingformModel.reportAction eq 'servicecode'}">
            <%@ include file="manageBillingform_service.jspf" %>
        </c:when>
        <c:when test="${manageBillingformModel.reportAction eq 'dxcode'}">
            <%@ include file="manageBillingform_dx.jspf" %>
        </c:when>
    </c:choose>
    </div>
    </div>

    </body>
</html>