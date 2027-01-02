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
        <title><fmt:message key="admin.admin.manageTeleplan"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>

        <style type="text/css">
            input[type="submit"] {
                margin-bottom: 10px;
            }
        </style>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    </head>

    <body>
    <h3><fmt:message key="admin.admin.manageTeleplan"/></h3>

    <div class="container-fluid card card-body bg-body-tertiary">

        <div class="alert alert-info">
            Teleplan
            Last Sequence # = <carlos:encode value="${page.lastSequenceNumber}"/>   Current Datacenter #
            = <carlos:encode value="${page.dataCenterId}"/>
        </div>


        <c:if test="${not empty page.error}">
            <div class="alert alert-danger">
                <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                <carlos:encode value="${page.error}"/>
            </div>
        </c:if>

        <c:if test="${not empty page.message}">
            <div class="alert alert-success alert-dismissible" role="status">
                <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                <div style="white-space: pre-line"><carlos:encode value="${page.message}"/></div>
            </div>
        </c:if>

        <c:if test="${page.canWriteBilling}">
            <c:if test="${page.billingSuperuser}">
                <h4>Manually Set Sequence #</h4>
                <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanSetSequenceNumber" method="post">
                    Sequence #: <input type="text" name="num"/>
                    <input class="btn btn-secondary" type="submit" value="save"/>
                </form>
            </c:if>

            <c:if test="${page.billingSuperuser}">
                <h4>Set Teleplan UserName Password</h4>
                <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanSetUserNameAndPassword" method="post">
                    <label for="teleplanUser">Username:</label> <input type="text" name="user" id="teleplanUser" required/>
                    <label for="teleplanPassword">Password:</label> <input type="password" name="pass" id="teleplanPassword" required/>
                    <input class="btn btn-secondary" type="submit" value="save"/>
                </form>
            </c:if>

            <c:if test="${page.userNameStored}">

                <c:if test="${page.billingSuperuser}">
                    <h4>Get Teleplan Sequence #</h4>
                    <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanFetchSequenceNumber" method="post">
                        <input class="btn btn-secondary" type="submit" value="Get Teleplan Sequence #"/>
                    </form>
                </c:if>

                <h4>Update Billing Codes</h4>
                <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanFetchBillingCodes" method="post">
                    <input class="btn btn-secondary" type="submit" value="update"/>
                </form>

                <h4>Update Explanatory Codes</h4>
                <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanUpdateExplanatoryCodes" method="post">
                    <input class="btn btn-secondary" type="submit" value="update"/>
                </form>

                <h4>Update MSP ICD9 Codes</h4>
                <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanUpdateDiagnosticCodes" method="post">
                    <input class="btn btn-secondary" type="submit" value="update"/>
                </form>

                <c:if test="${page.billingSuperuser}">
                    <h4>Change Teleplan Password</h4>
                    <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanChangePassword" method="post">
                        <label for="changedPassword">New Password:</label> <input type="password" name="newpass" id="changedPassword" required/>
                        <label for="confirmedPassword">Confirm Password:</label> <input type="password" name="confpass" id="confirmedPassword" required/>
                        <input class="btn btn-secondary" type="submit" value="save"/>
                    </form>
                </c:if>

                <%-- Overwrites the stored Teleplan password, so only for the billing superuser, as the controller requires. --%>
                <c:if test="${page.billingSuperuser}">
                    <h4>Set Teleplan Password</h4>
                    <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanSetPassword" method="post">
                        <label for="storedPassword">New Password:</label> <input type="password" name="newpass" id="storedPassword" required/>
                        <input class="btn btn-secondary" type="submit" value="save"/>
                    </form>
                </c:if>

                <%-- The remittance import needs the billing administration right, as the controller requires. --%>
                <c:if test="${page.canFetchRemittance}">
                    <h4>Get Remittance</h4>
                    <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanFetchRemittance" method="post">
                        <input class="btn btn-secondary" type="submit" value="Get Remittance"/>
                    </form>
                </c:if>
            </c:if>
        </c:if>
    </div>
    </body>
</html>
