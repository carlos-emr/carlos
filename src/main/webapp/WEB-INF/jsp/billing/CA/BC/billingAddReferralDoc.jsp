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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.ManageReferralDoc"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingAddReferralDoc.js" defer="defer"/>
</head>
<body>
<%-- The Administration shell already carries the script when it loads this panel. --%>
<c:if test="${header['X-Requested-With'] ne 'XMLHttpRequest'}">
    <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
</c:if>
<h3><fmt:message key="admin.admin.ManageReferralDoc"/></h3>

<div class="container-fluid card card-body bg-body-tertiary">
    <c:if test="${not empty Error}">
        <div class="alert alert-danger">
            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
            <carlos:encode value="${Error}"/>
        </div>
    </c:if>

    <%-- The doctor whom the list opened, or what was typed if the save was refused. The form posts the id back, so
         AddReferralDoc updates the row instead of adding another; a new doctor has none. --%>
    <form name="AddReferralDocForm" id="addReferralDocform"
          action="${pageContext.request.contextPath}/billing/CA/BC/AddReferralDoc" method="post"
          data-start="billing.bc.addReferralDoc">
        <c:if test="${not empty doctor and not empty doctor.id()}">
            <input type="hidden" name="id" value="${carlos:forHtmlAttribute(doctor.id())}"/>
        </c:if>
        <fieldset>
            <legend><c:choose><c:when test="${empty doctor or empty doctor.id()}">Add</c:when><c:otherwise>Update</c:otherwise></c:choose> Referral Doctor</legend>
            <label for="referral_no">Billing #:</label><input type="text" name="referral_no" id="referral_no" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.referral_no())}" /><br>
            <label for="last_name">Last Name:</label><input type="text" name="last_name" id="last_name" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.last_name())}" /> <label for="first_name">First Name:</label><input type="text" name="first_name" id="first_name" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.first_name())}" /><br/>
            <label for="specialty">Specialty:</label><input type="text" name="specialty" id="specialty" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.specialty())}" /><br/>
            <label for="address1">Address 1:</label><input type="text" name="address1" id="address1" size="30" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.address1())}" /><br/>
            <label for="address2">Address 2:</label><input type="text" name="address2" id="address2" size="30" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.address2())}" /><br/>
            <label for="city">City:</label><input type="text" name="city" id="city" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.city())}" />
            <label for="province">Province:</label><input type="text" name="province" id="province" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.province())}" /><br/>
            <label for="postal">Postal:</label><input type="text" name="postal" id="postal" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.postal())}" /><br/>
            <label for="phone">Phone:</label><input data-carlos-phone="phone" type="text" name="phone" id="phone" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.phone())}" />
            <label for="fax">Fax:</label><input data-carlos-phone="fax" type="text" name="fax" id="fax" value="${carlos:forHtmlAttribute(empty doctor ? '' : doctor.fax())}" /><br/>
            <input class="btn btn-primary" type="submit" value="Save"/>
        </fieldset>
    </form>
</div>
</body>
</html>
