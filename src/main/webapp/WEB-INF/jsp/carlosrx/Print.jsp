<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
    Shows the patient lookup for prescription printing. The search action supplies searchSurname,
    searchPerformed and searchResults to distinguish an empty search from no matching patients.

    @since 2026-12-26
--%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title>Print Preview</title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

<%-- This is the Rx patient chooser (ViewPrint and searchPatient): it runs before any patient is
     chosen and shows only search results, so it must not depend on per-patient Rx state. Resolving
     a bean here sent a session with no open Rx patient to the error page before the search form (#3908). --%>
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/carlosrx/styles.css">
    </head>
    <body>
    <table role="presentation"
           style="height: 100%; border-collapse: collapse"
           id="AutoNumber1" class="rx-layout">
        <%@ include file="TopLinks.jsp"%><!-- Row One included here-->
        <tr>
            <td></td>
            <td style="width: 100%; height: 100%; border-left: 2px solid #A9A9A9;">
                <table role="presentation"
                       style="height: 100%; border-collapse: collapse" class="rx-layout">
                    <tr>
                        <td style="width: 0%">
                            <div class="DivCCBreadCrumbs"><a href="${pageContext.request.contextPath}/carlosrx/ViewPrint">
                                <fmt:message key="SearchPatient.title"/></a> > <b><fmt:message key="ChoosePatient.title"/></b></div>
                        </td>
                    </tr>

                    <!----Start new rows here-->
                    <tr>
                        <td>
                            <div class="DivContentTitle"><fmt:message key="ChoosePatient.title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><fmt:message key="ChoosePatient.searchAgain"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td><form action="${pageContext.request.contextPath}/carlosrx/searchPatient" method="post" focus="surname">
                            <table role="presentation">
                                <tr>
                                    <td><label for="surname"><fmt:message key="ChoosePatient.textBox"/></label></td>
                                    <td><input type="text" name="surname" id="surname" size="16" maxlength="16"
                                               value="<carlos:encode value='${requestScope.searchSurname}' context='htmlAttribute'/>" />
                                    </td>
                                    <td><input type="submit" name="submit" value="Search" class="ControlPushButton"/></td>
                                </tr>
                            </table>
                        </form></td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><fmt:message key="ChoosePatient.choose"/></div>
                        </td>
                    </tr>
                    <c:if test="${requestScope.searchPerformed == true}">
                        <tr>
                            <td>
                                <c:choose>
                                    <c:when test="${empty requestScope.searchSurname}">
                                        <div><fmt:message key="SearchPatient.surname"/> <fmt:message key="admin.securityrecord.msgIsRequired"/></div>
                                    </c:when>
                                    <c:when test="${empty requestScope.searchResults}">
                                        <div><fmt:message key="ChoosePatient.emptySearch"/></div>
                                    </c:when>
                                </c:choose>
                            </td>
                        </tr>
                    </c:if>
                    <c:if test="${not empty requestScope.searchResults}">
                        <tr>
                            <td>
                                <table class="rx-padded">
                                    <tr>
                                        <th style="text-align: left">Patient</th>
                                        <th style="text-align: left">Sex</th>
                                        <th style="text-align: left">Age</th>
                                        <th style="text-align: left">Chart No.</th>
                                    </tr>
                                    <c:forEach var="patient" items="${requestScope.searchResults}">
                                        <c:url var="choosePatientUrl" value="/carlosrx/prescribe">
                                            <c:param name="demographicNo" value="${patient.demographicNo}"/>
                                        </c:url>
                                        <tr>
                                            <td><a href="${choosePatientUrl}"><carlos:encode value="${patient.surname}" context="html"/>, <carlos:encode value="${patient.firstName}" context="html"/></a></td>
                                            <td><carlos:encode value="${patient.sex}" context="html"/></td>
                                            <td><carlos:encode value="${patient.age}" context="html"/></td>
                                            <td><carlos:encode value="${patient.chartNo}" context="html"/></td>
                                        </tr>
                                    </c:forEach>
                                </table>
                            </td>
                        </tr>
                    </c:if>


                    <!----End new rows here-->

                    <tr style="height: 100%">
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>

        <tr>
            <td
                style="height: 0%; border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
            <td
                style="height: 0%; border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
        </tr>
        <tr>
            <td colspan="2" style="width: 100%; height: 0%">&nbsp;</td>
        </tr>
        <tr>
            <td style="width: 100%; height: 0%; background-color: #DCDCDC; padding: 5px"
                colspan="2"></td>
        </tr>
    </table>

    </body>

</html>
