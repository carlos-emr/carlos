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
    <carlos:stylesheet href="/css/billing/CA/BC/billingManageReferralDoc.css"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingManageReferralDoc.js" defer="defer"/>
</head>
<body>
<h3><fmt:message key="admin.admin.ManageReferralDoc"/></h3>
<div class="container-fluid" data-start="billing.bc.manageReferralDoc">
    <form action="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingManageReferralDoc"
          class="d-flex flex-wrap align-items-center gap-2"
          name="referralDocform" id="referralDocform">
        Last Name: <input type="text" name="lastname" value="${carlos:forHtmlAttribute(param.lastname)}"/>
        <select name="limit" class="form-select" title="limit results">
            <option value="10" ${param.limit eq '10' ? 'selected="selected"' : ''}>10</option>
            <option value="50" ${param.limit eq '50' ? 'selected="selected"' : ''}>50</option>
            <option value="100" ${param.limit eq '100' ? 'selected="selected"' : ''}>100</option>
        </select>
        <input class="btn btn-primary" type="submit" value="Search"/>
        <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingAddReferralDoc"
           class="contentLink btn btn-info">Add Doctor</a>
    </form>

    <table class="table table-striped table-sm table-hover">
        <thead>
        <tr>
            <th>Billing#</th>
            <th>Last Name</th>
            <th>First Name</th>
            <th>Specialty</th>
            <th>Address1</th>
            <th>Address2</th>
            <th>City</th>
            <th>Province</th>
            <th>Postal</th>
            <th>Phone</th>
            <th>Fax</th>
        </tr>
        </thead>
        <tbody>
        <c:forEach var="billingReferral" items="${doctors}">
            <tr>
                <td>
                    <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingAddReferralDoc?id=${carlos:forUriComponent(billingReferral.billingreferralNo)}"
                       class="contentLink"><carlos:encode value="${billingReferral.referralNo}"/></a>
                </td>
                <td><carlos:encode value="${billingReferral.lastName}"/></td>
                <td><carlos:encode value="${billingReferral.firstName}"/></td>
                <td><carlos:encode value="${billingReferral.specialty}"/></td>
                <td><carlos:encode value="${billingReferral.address1}"/></td>
                <td><carlos:encode value="${billingReferral.address2}"/></td>
                <td><carlos:encode value="${billingReferral.city}"/></td>
                <td><carlos:encode value="${billingReferral.province}"/></td>
                <td><carlos:encode value="${billingReferral.postal}"/></td>
                <td><carlos:encode value="${billingReferral.phone}"/></td>
                <td><carlos:encode value="${billingReferral.fax}"/></td>
            </tr>
        </c:forEach>
        </tbody>
    </table>
</div>
</body>
</html>
