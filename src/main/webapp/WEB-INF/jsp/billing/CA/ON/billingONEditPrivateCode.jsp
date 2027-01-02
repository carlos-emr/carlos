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
  The private service codes of the clinic and their fees: a code is searched, then it is added, changed or deleted.
  Model: privateCodeModel (BillingOnEditPrivateCodeViewModel).
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.managePrivBillingCode"/></title>

        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/ON/billingONEditPrivateCode.js" defer="defer"/>
    </head>
    <body>

    <h3><fmt:message key="admin.admin.managePrivBillingCode"/></h3>

    <div class="container-fluid" data-start="billing.editPrivateCode">

        <div class="card card-body bg-body-tertiary">
            <form method="post" name="baseur0" action="${pageContext.request.contextPath}/billing/CA/ON/BillingONPrivateCodeSearch" class="d-flex flex-wrap align-items-center gap-2">

                Select Code to edit:<br>
                <select name="service_code" id="service_code" required>
                    <option selected="selected" value="">- choose one -</option>
                    <c:forEach var="opt" items="${privateCodeModel.options}">
                        <option value="<carlos:encode value='${opt.code}' context='htmlAttribute'/>"><carlos:encode value="${opt.label}" context="html"/>
                        </option>
                    </c:forEach>
                </select>
                <input class="btn btn-secondary" type="submit" value="Edit">
            </form>
        </div><!--select code to edit well-->

        <div class="card card-body bg-body-tertiary">
            <%-- Search stays the first button of the form, because the Enter key presses it. --%>
            <form method="post" name="baseurl" action="${pageContext.request.contextPath}/billing/CA/ON/BillingONPrivateCodeSearch">
                <input type="hidden" name="searchedCode" value="<carlos:encode value="${privateCodeModel.searchedCode}" context="htmlAttribute"/>">

                <div class="alert alert-<carlos:encode value='${privateCodeModel.alertLevel}' context='htmlAttribute'/>">
                    ${carlos:forHtmlContentWithBreakMarkers(privateCodeModel.message)}
                </div>

                Private Code_ <small>(e.g. O001A)</small><br>
                <div class="input-group">
                    <input type="text" name="service_code"
                           value="<carlos:encode value="${privateCodeModel.formFields['service_code']}" context="htmlAttribute"/>" class="col-md-2" maxlength='10'
                           data-on-blur="billing.editPrivateCode.upperCase" required/>
                    <button type="submit" class="btn btn-primary" data-on-click="billing.editPrivateCode.search">Search
                    </button>
                </div>

                <br>

                Description<br>
                <input type="text" name="description" value="${carlos:forHtmlAttribute(privateCodeModel.formFields['description'])}" size='50'><br>

                Fee <small>(format: xx.xx, e.g. 18.20)</small><br>
                <input type="text" name="value" value="${carlos:forHtmlAttribute(privateCodeModel.formFields['value'])}" size='8' maxlength='8'> <br>

                <c:set var="gstChecked" value="${privateCodeModel.formFields['gstFlag'] == '1'}"/>
                <input type="checkbox" name="gstCheck" id="gstCheck" data-on-click="billing.editPrivateCode.toggleGst"
                       <c:if test="${gstChecked}">checked</c:if>/> <label for="gstCheck">Add GST</label> <br>

                <input type="hidden" value="${gstChecked ? '1' : '0'}" id="gstFlag" name="gstFlag"/>

                <br>

                Issued Date <small>(effective date)</small><br>

                <div class="input-group date" data-date="">
                    <input style="width:90px" name="billingservice_date" id="billingservice_date" size="16" type="text"
                           value="${carlos:forHtmlAttribute(privateCodeModel.formFields['billingservice_date'])}" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" readonly>
                    <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                </div>

                <br>
                <input class="btn btn-secondary" type="submit" value="Delete" data-on-click="billing.editPrivateCode.delete"
                       formaction="${pageContext.request.contextPath}/billing/CA/ON/BillingONPrivateCodeDelete">
                <c:set var="saveAddress" value="${privateCodeModel.newCode ? '/billing/CA/ON/BillingONPrivateCodeAdd' : '/billing/CA/ON/BillingONPrivateCodeSave'}"/>
                <button class="btn btn-secondary" type="submit" data-on-click="billing.editPrivateCode.save"
                        formaction="${pageContext.request.contextPath}${saveAddress}"><fmt:message key="admin.resourcebaseurl.btnSave"/></button>
            </form>
        </div><!--edit/add well-->

    </div>

    </body>
</html>
