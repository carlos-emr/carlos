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

--%>
<%--
    Administration > Update Patient Provider.
    Model: page (UpdateDemographicProviderViewModel).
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
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.btnUpdatePatientProvider"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    </head>

    <body>
    <div class="container-fluid">
        <h3><fmt:message key="admin.admin.btnUpdatePatientProvider"/></h3>
        <c:if test="${page.changed ne null}">
            <carlos:encode value="${page.changed}"/>
            <fmt:message key="admin.updatedemographicprovider.msgRecords"/><br>
        </c:if>

        <!-- for MRP -->
        <div class="card card-body bg-body-tertiary">
            <form name="ADDMRP" method="post"
                  action="${pageContext.request.contextPath}/admin/UpdateDemographicProviderMrp">
                <table class="table table-striped table-sm" role="presentation">
                    <tr>
                        <td><b><fmt:message key="admin.updatedemographicprovider.msgMrp"/></b></td>
                    </tr>
                    <%@ include file="updatedemographicproviderFields.jspf" %>
                </table>
            </form>
        </div>

        <!-- for nurse -->
        <div class="card card-body bg-body-tertiary">
            <form name="ADDAPPT1" method="post"
                  action="${pageContext.request.contextPath}/admin/UpdateDemographicProviderNurse">
                <table class="table table-striped table-sm" role="presentation">
                    <tr>
                        <td><b><fmt:message key="admin.updatedemographicprovider.msgNurse"/></b></td>
                    </tr>
                    <%@ include file="updatedemographicproviderFields.jspf" %>
                </table>
            </form>
        </div>

        <!-- for midwife -->
        <div class="card card-body bg-body-tertiary">
            <form name="ADDAPPT2" method="post"
                  action="${pageContext.request.contextPath}/admin/UpdateDemographicProviderMidwife">
                <table class="table table-striped table-sm" role="presentation">
                    <tr>
                        <td><b><fmt:message key="admin.updatedemographicprovider.msgMidwife"/></b></td>
                    </tr>
                    <%@ include file="updatedemographicproviderFields.jspf" %>
                </table>
            </form>
        </div>

        <!-- for resident -->
        <div class="card card-body bg-body-tertiary">
            <form name="ADDAPPT" method="post"
                  action="${pageContext.request.contextPath}/admin/UpdateDemographicProviderResident">
                <table class="table table-striped table-sm" role="presentation">
                    <tr>
                        <td><b><fmt:message key="admin.updatedemographicprovider.msgResident"/></b></td>
                    </tr>
                    <%@ include file="updatedemographicproviderFields.jspf" %>
                </table>
            </form>
        </div>
    </div>
    </body>
</html>
