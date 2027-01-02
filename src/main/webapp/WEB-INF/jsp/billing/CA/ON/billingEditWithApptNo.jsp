<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.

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
  Purpose: Supports billingEditWithApptNo in the Ontario billing workflow.
  Expected request model data includes: editApptModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Edit Billing</title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/billingEditWithApptNo.js" defer="defer"/>
</head>
<body>
<c:choose>
<c:when test="${editApptModel.billedItemBlocked}">
<p>
<h1>Sorry, cannot delete billed items.</h1>
</p>
<form><input type="button" value="Back to previous page"
             data-on-click="close-window"></form>
</c:when>
<c:otherwise>

<c:if test="${editApptModel.serviceFieldsLoadFailed}">
    <div class="alert alert-warning" role="alert">
        Existing billing service lines could not be loaded. Review this bill before resubmitting.
    </div>
</c:if>

<form method="post" name="editBillingForm" data-start="billing.editWithApptNo" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing">
    <input type="hidden" name="billRegion" value="ON"/>
    <input type="hidden" name="billNo_old" id="billNo_old" value="${carlos:forHtmlAttribute(editApptModel.billNo)}"/>
    <input type="hidden" name="billStatus_old" id="billStatus_old" value="${carlos:forHtmlAttribute(editApptModel.status)}"/>
    <input type="hidden" name="apptProvider_no" id="apptProvider_no" value="${carlos:forHtmlAttribute(editApptModel.apptProviderNo)}"/>
    <input type="hidden" name="providerview" id="providerview" value="${carlos:forHtmlAttribute(editApptModel.providerView)}"/>
    <input type="hidden" name="service_date" id="service_date" value="${carlos:forHtmlAttribute(editApptModel.serviceDate)}"/>
    <input type="hidden" name="appointment_date" id="appointment_date" value="${carlos:forHtmlAttribute(editApptModel.appointmentDate)}"/>
    <input type="hidden" name="billing_date" id="billing_date" value="${carlos:forHtmlAttribute(editApptModel.billingDate)}"/>
    <input type="hidden" name="appointment_no" id="appointment_no" value="${carlos:forHtmlAttribute(editApptModel.appointmentNo)}"/>
    <input type="hidden" name="clinic_no" id="clinic_no" value="${carlos:forHtmlAttribute(editApptModel.clinicNo)}"/>
    <input type="hidden" name="demographic_no" id="demographic_no" value="${carlos:forHtmlAttribute(editApptModel.demographicNo)}"/>
    <input type="hidden" name="asstProvider_no" id="asstProvider_no" value="${carlos:forHtmlAttribute(editApptModel.asstProviderNo)}"/>
    <input type="hidden" name="assgProvider_no" id="assgProvider_no" value="${carlos:forHtmlAttribute(editApptModel.assgProviderNo)}"/>
    <input type="hidden" name="sex" id="sex"/>
    <input type="hidden" name="m_review" id="m_review" value="${carlos:forHtmlAttribute(editApptModel.MReview)}"/>
    <input type="hidden" name="xml_provider" id="xml_provider" value="${carlos:forHtmlAttribute(editApptModel.xmlProvider)}"/>
    <input type="hidden" name="dxCode" id="dxCode" value="${carlos:forHtmlAttribute(editApptModel.dxCode)}"/>
    <input type="hidden" name="dxCode1" id="dxCode1" value="${carlos:forHtmlAttribute(editApptModel.dxCode1)}"/>
    <input type="hidden" name="dxCode2" id="dxCode2" value="${carlos:forHtmlAttribute(editApptModel.dxCode2)}"/>
    <input type="hidden" name="service_code" id="service_code" value="${carlos:forHtmlAttribute(editApptModel.serviceCode)}"/>
    <input type="hidden" name="xml_visittype" id="xml_visittype" value="${carlos:forHtmlAttribute(editApptModel.visitType)}"/>
    <input type="hidden" name="xml_location" id="xml_location" value="${carlos:forHtmlAttribute(editApptModel.location)}"/>
    <input type="hidden" name="xml_vdate" id="xml_vdate" value="${carlos:forHtmlAttribute(editApptModel.visitDate)}"/>

    <input type="hidden" name="checkFlag" id="checkFlag"/>
    <input type="hidden" name="rfcheck" id="rfcheck"/>
    <input type="hidden" name="referralDocName" id="referralDocName"/>
    <input type="hidden" name="referralCode" id="referralCode" value="${carlos:forHtmlAttribute(editApptModel.referralCode)}"/>
    <input type="hidden" name="referralSpet" id="referralSpet"/>
    <input type="hidden" name="site" id="site" value="${carlos:forHtmlAttribute(editApptModel.site)}"/>
    <input type="hidden" name="xml_billtype" id="xml_billtype" value="${carlos:forHtmlAttribute(editApptModel.xmlBilltype)}"/>
    <input type="hidden" name="ohip_version" id="ohip_version" value="V03G"/>
    <input type="hidden" name="hin" id="hin" value="${carlos:forHtmlAttribute(editApptModel.demoHin)}"/>
    <input type="hidden" name="ver" id="ver" value="${carlos:forHtmlAttribute(editApptModel.demoVer)}"/>
    <input type="hidden" name="hc_type" id="hc_type" value="${carlos:forHtmlAttribute(editApptModel.demoHcType)}"/>
    <input type="hidden" name="start_time" id="start_time" value="${carlos:forHtmlAttribute(editApptModel.startTime)}"/>
    <input type="hidden" name="demographic_dob" id="demographic_dob" value="${carlos:forHtmlAttribute(editApptModel.demoDob)}"/>
    <input type="hidden" name="url_back" id="url_back">

    <c:forEach var="__svc" items="${editApptModel.serviceFields}">
    <c:choose>
    <c:when test="${__svc.checkedVariant}">
    <input type="hidden" name="${carlos:forHtmlAttribute(__svc.name)}" id="${carlos:forHtmlAttribute(__svc.name)}" value="checked"/>
    </c:when>
    <c:otherwise>
    <input type="hidden" name="${carlos:forHtmlAttribute(__svc.name)}" id="${carlos:forHtmlAttribute(__svc.name)}" value="${carlos:forHtmlAttribute(__svc.value)}"/>
    <input type="hidden" name="${carlos:forHtmlAttribute(__svc.unitName)}" id="${carlos:forHtmlAttribute(__svc.unitName)}" value="${carlos:forHtmlAttribute(__svc.unitValue)}"/>
    </c:otherwise>
    </c:choose>
    </c:forEach>
    <input type="hidden" name="services_checked" id="services_checked" value="${carlos:forHtmlAttribute(editApptModel.servicesCheckedNum)}">
    <input type="hidden" name="curBillForm" id="curBillForm" value="${carlos:forHtmlAttribute(editApptModel.curBillForm)}"/>
    <input type="hidden" name="billForm" id="billForm" value="${carlos:forHtmlAttribute(editApptModel.billForm)}"/>
    <center>
        <p>
            Do you want to edit the billing?
        <p>
            <input type="submit" name="submit2" value="Yes"/>
            <input type="button" name="close" value="No" data-on-click="close-window"/>
    </center>
</form>
</c:otherwise>
</c:choose>
</body>
</html>
