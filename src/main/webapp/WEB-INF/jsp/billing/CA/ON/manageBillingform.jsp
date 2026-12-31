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
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%@ include file="/WEB-INF/jsp/admin/dbconnection.jsp" %>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="billing.manageBillingform.title"/></title>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
        <script type="text/javascript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/carlosCsrfForm.js"></script>
        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <!-- Bootstrap -->

        <fmt:message var="msgLoadBillTypeFailed" key="billing.manageBillingform.msgLoadBillTypeFailed"/>
        <script>
            var msgLoadBillTypeFailed = '${carlos:forJavaScript(msgLoadBillTypeFailed)}';

            function selectprovider(s) {
                if (self.location.href.lastIndexOf("&providerview=") > 0) a = self.location.href.substring(0, self.location.href.lastIndexOf("&providerview="));
                else a = self.location.href;
                self.location.href = a + "&providerview=" + s.options[s.selectedIndex].value;
            }

            function openBrWindow(theURL, winName, features) {
                window.open(theURL, winName, features);
            }

            function setfocus() {
                this.focus();
                document.ADDAPPT.keyword.focus();
                document.ADDAPPT.keyword.select();
            }

            function valid(form) {
                if (validateServiceType(form)) {
                    form.action = "${pageContext.request.contextPath}/billing/CA/ON/DbManageBillingformAdd";
                    carlosSubmitForm(form);
                }
            }

            function validateServiceType() {
                if (document.servicetypeform.typeid.value == "MFP") {
                    alert("<fmt:message key="billing.manageBillingform.msgIDExists"/>");
                    return false;
                }

                if (document.servicetypeform.typeid.value == '') {
                    alert("<fmt:message key="billing.manageBillingform.btnManage.msgRequiredField"/>");
                    return false;
                }
                return true;
            }

            function refresh() {
                var u = self.location.href;
                if (u.lastIndexOf("view=1") > 0) {
                    self.location.href = u.substring(0, u.lastIndexOf("view=1")) + "view=0" + u.substring(eval(u.lastIndexOf("view=1") + 6));
                } else {
                    history.go(0);
                }
            }

            function manageType(stype, stype_name) {
                var url = "${pageContext.request.contextPath}/billing/CA/ON/ManageBillingformBilltype";
                var selection = {};
                var panel = document.getElementById("manage_type");
                manageType.selection = selection;
                // The previous fragment's buttons still target its form until the fragment is removed.
                panel.textContent = "";
                panel.setAttribute("aria-busy", "true");
                showManageType(true);
                var params = new URLSearchParams({type_id: stype, type_name: stype_name});
                fetch(url + "?" + params.toString(), {method: "get"})
                    .then(function (response) {
                        if (!response.ok) {
                            throw new Error(String(response.status));
                        }
                        return response.text();
                    })
                    .then(function (html) {
                        if (manageType.selection === selection) panel.innerHTML = html;
                    })
                    .catch(function () {
                        if (manageType.selection === selection) panel.textContent = msgLoadBillTypeFailed;
                    })
                    .finally(function () {
                        if (manageType.selection === selection) panel.removeAttribute("aria-busy");
                    });
            }

            function postToPopup(action, params, winName, w, h) {
                // Open the popup inside the click handler (popup blockers), then
                // post into it. carlosPostForm attaches the CSRF token, which
                // CSRFGuard cannot inject into a runtime-built form in time (#4130).
                var popup = window.open('', winName, 'width=' + w + ',height=' + h);
                carlosPostForm(action, params, {target: winName, popup: popup});
            }

            function onUnbilled(servicetype) {
                if (confirm("<fmt:message key="billing.manageBillingform.msgDeleteBillingConfirm"/>")) {
                    postToPopup('${pageContext.request.contextPath}/billing/CA/ON/DbManageBillingformDelete',
                        {servicetype: servicetype}, 'deletePopup', 700, 720);
                }
            }

            function showManageType(cmd) {
                var el = document.getElementById("manage_type");
                if (el == null) {
                    return;
                }
                if (cmd) el.style.display = "block";
                else el.style.display = "none";
            }

            function manageBillType(id, oldtype, newtype) {
                postToPopup('${pageContext.request.contextPath}/billing/CA/ON/DbManageBillingformBilltype',
                    {servicetype: id, billtype_old: oldtype, billtype: newtype},
                    'billtypePopup', 700, 720);
            }

        </script>
    </head>
    <body onload="showManageType(false);">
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

    </body>
</html>