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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_appointment" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_appointment");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ page import="java.util.Enumeration" %>
<%@ page import="io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict" %>
<%@ page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="org.owasp.csrfguard.CsrfGuard" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilMisc" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlot" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="carlos" prefix="carlos" %>


<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="appointment.appointmentgrouprecords.title"/></title>
        <style>
            .provider-current { background-color: var(--carlos-bg-light, #e8f0fe); }
            .provider-available { background-color: #f8f9fa; }
            .provider-unavailable { background-color: #e9ecef; }
        </style>
        <script type="text/javascript">
            function onCheck(a) {
                if (a.checked) {
                    var s;
                    if (a.name.indexOf("one") != -1) {
                        s = "two" + a.name.substring(3);
                    } else {
                        s = "one" + a.name.substring(3);
                    }
                    unCheck(s);
                }
            }

            function unCheck(s) {
                for (var i = 0; i < document.groupappt.elements.length; i++) {
                    if (document.groupappt.elements[i].name == s) {
                        document.groupappt.elements[i].checked = false;
                    }
                }
            }

            function isCheck(s) {
                for (var i = 0; i < document.groupappt.elements.length; i++) {
                    if (document.groupappt.elements[i].name == s) {
                        return (document.groupappt.elements[i].checked);
                    }
                }
            }

            function checkAll(col, value, opo) {
                var f = document.groupappt.elements;
                for (var i = 0; i < document.groupappt.elements.length; i++) {
                    if (value == 'true') {
                        if (document.groupappt.elements[i].name.indexOf(col) != -1) {
                            var tar = document.groupappt.elements[i].name;
                            var oposite = opo + tar.substring(3);
                            if (isCheck(oposite)) continue;
                            document.groupappt.elements[i].checked = true;
                        }
                    } else {
                        if (document.groupappt.elements[i].name.indexOf(col) != -1) {
                            document.groupappt.elements[i].checked = false;
                        }
                    }
                }
                return false;
            }

        </script>
    </head>

    <body>
    <div class="container-fluid p-3">

        <div class="page-header-bar">
            <h4 class="page-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" class="page-header-icon">
                    <path d="M7 14s-1 0-1-1 1-4 5-4 5 3 5 4-1 1-1 1zm4-6a3 3 0 1 0 0-6 3 3 0 0 0 0 6m-5.784 6A2.24 2.24 0 0 1 5 13c0-1.355.68-2.75 1.936-3.72A6.3 6.3 0 0 0 5 9c-4 0-5 3-5 4s1 1 1 1zM4.5 8a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5"/>
                </svg>
                &nbsp;<fmt:message key="appointment.appointmentgrouprecords.msgLabel"/>
            </h4>
        </div>

    <%-- The Enter key in a check box would press the first button: nothing is booked, changed or removed that way. --%>
    <form name="groupappt" method="POST"
          onkeydown="return event.key !== 'Enter' || event.target.tagName !== 'INPUT' || /^(submit|button|image|reset|file|color)$/.test(event.target.type);"
          action="<%=request.getContextPath() %>/appointment/appointmentgrouprecordsAdd">
        <%-- One save per rendering (FormSubmissionGuard): a repeat of a saved group action ends as that save did. --%>
        <input type="hidden" name="<%= FormSubmissionGuard.PARAMETER %>"
               value="<carlos:encode value='<%= FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.APPOINTMENT_GROUP, null) %>' context="htmlAttribute"/>">

        <%
            String csrfTokenName = CsrfGuard.getInstance().getTokenName();
            for (Enumeration<String> e = request.getParameterNames(); e.hasMoreElements(); ) {
                String temp = e.nextElement();
                if (temp.equals("search_mode") || temp.equals("chart_no") || temp.equals(csrfTokenName)
                        || temp.equals(FormSubmissionGuard.PARAMETER))
                    continue;
                out.println("<input type=\"hidden\" name=\"" + SafeEncode.forHtmlAttribute(temp) + "\" value=\"" + SafeEncode.forHtmlAttribute(request.getParameter(temp) == null ? "" : request.getParameter(temp)) + "\">");
            }
        %>

        <div class="d-flex justify-content-between align-items-center bg-light border rounded p-2 mb-2">
            <div class="d-flex align-items-center gap-2">
                <span class="badge bg-secondary"><carlos:encode value="${slot.date}"/></span>
                <span class="badge bg-info text-dark"><carlos:encode value="${slot.start} - ${slot.end}"/></span>
                <span class="fw-bold"><carlos:encode value='<%= UtilMisc.toUpperLowerCase(((AppointmentGroupSlot) request.getAttribute("slot")).name()) %>'/></span>
            </div>
            <span class="badge bg-primary"><fmt:message key="appointment.appointmentgrouprecords.legendGroup"/> <carlos:encode value="${group}"/></span>
        </div>

        <div class="d-flex gap-3 mb-2 small">
            <span><span class="d-inline-block border rounded px-2 me-1 provider-current">&nbsp;</span> <fmt:message key="appointment.appointmentgrouprecords.legendCurrentProvider"/></span>
            <span><span class="d-inline-block border rounded px-2 me-1 provider-available">&nbsp;</span> <fmt:message key="appointment.appointmentgrouprecords.legendAvailable"/></span>
            <span><span class="d-inline-block border rounded px-2 me-1 provider-unavailable">&nbsp;</span> <fmt:message key="appointment.appointmentgrouprecords.legendUnavailable"/></span>
        </div>

        <table class="table table-sm table-bordered mb-0">
            <thead class="table-light">
            <tr>
                <th style="width:30%"><fmt:message key="appointment.appointmentgrouprecords.msgProviderName"/></th>
                <th style="width:11%" class="text-center"><fmt:message key="appointment.appointmentgrouprecords.msgFirstAppointment"/></th>
                <th style="width:11%" class="text-center"><fmt:message key="appointment.appointmentgrouprecords.msgSecondAppointment"/></th>
                <th style="width:48%"><fmt:message key="appointment.appointmentgrouprecords.msgExistedAppointment"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="line" items="${slot.lines}" varStatus="row">
            <c:set var="current" value="${line.provider.providerNo eq param.provider_no}"/>
            <c:set var="own" value="${line.own()}"/>
            <tr class="${current ? 'provider-current' : line.available ? 'provider-available' : 'provider-unavailable'}">
                <td class="text-end"><carlos:encode value="${line.provider.formattedName}"/></td>
                <td class="text-center">
                    <input type="checkbox" class="form-check-input" name="one${row.count}" value="${row.count}"
                           ${(stored ? line.bookedForThePatient() : current) ? 'checked' : ''}
                           onclick="onCheck(this)">
                    <input type="hidden" name="provider_no${row.count}" value="${carlos:forHtmlAttribute(line.provider.providerNo)}">
                    <input type="hidden" name="last_name${row.count}" value="${carlos:forHtmlAttribute(line.provider.lastName)}">
                    <input type="hidden" name="first_name${row.count}" value="${carlos:forHtmlAttribute(line.provider.firstName)}">
                    <c:if test="${not empty own}">
                    <input type="hidden" name="appointment_no${row.count}" value="${own.appointmentNo}">
                    <%-- The version this row was listed at; a group edit refuses a row changed since. --%>
                    <input type="hidden" name="<%= AppointmentEditConflict.ROW_PARAMETER_PREFIX %>${row.count}"
                           value="${carlos:forHtmlAttribute(own.version)}">
                    </c:if>
                </td>
                <td class="text-center">
                    <input type="checkbox" class="form-check-input" name="two${row.count}" value="${row.count}"
                           ${line.bookedWithoutPatient() ? 'checked' : ''}
                           onclick="onCheck(this)">
                </td>
                <td>
                    <%-- A dot before the name marks a booking without the record of a patient. --%>
                    <c:forEach var="booking" items="${line.bookings}" varStatus="position">
                        <c:if test="${not position.first}"><br></c:if>
                        <c:set var="text" value="${booking.start}-${booking.end}|${booking.withPatient ? '' : '.'}${booking.name}"/>
                        <c:choose>
                            <c:when test="${booking.own}"><b><carlos:encode value="${text}"/></b>|</c:when>
                            <c:otherwise><carlos:encode value="${text}"/>|</c:otherwise>
                        </c:choose>
                    </c:forEach>
                </td>
            </tr>
            </c:forEach>
            </tbody>
            <tfoot>
            <tr class="table-light">
                <td class="text-end" colspan="2">
                    <a href="#" onClick='checkAll("one", "true", "two"); return false;'><fmt:message key="appointment.appointmentgrouprecords.btnCheckAll"/></a>
                    | <a href="#" onClick='checkAll("one", "false", "two"); return false;'><fmt:message key="appointment.appointmentgrouprecords.btnClearAll"/></a>
                </td>
                <td colspan="2">
                    <a href="#" onClick='checkAll("two", "true", "one"); return false;'><fmt:message key="appointment.appointmentgrouprecords.btnCheckAll"/></a>
                    | <a href="#" onClick='checkAll("two", "false", "one"); return false;'><fmt:message key="appointment.appointmentgrouprecords.btnClearAll"/></a>
                </td>
            </tr>
            </tfoot>
        </table>

        <div class="d-flex justify-content-between align-items-center mt-3">
            <div>
                <c:choose>
                <c:when test="${stored}">
                <fmt:message key="appointment.appointmentgrouprecords.btnGroupUpdate" var="btnGroupUpdate"/>
                <fmt:message key="appointment.appointmentgrouprecords.btnGroupCancel" var="btnGroupCancel"/>
                <fmt:message key="appointment.appointmentgrouprecords.msgDeleteConfirmation" var="msgDeleteConfirmation"/>
                <fmt:message key="appointment.appointmentgrouprecords.btnGroupDelete" var="btnGroupDelete"/>
                <input type="submit" class="btn btn-primary btn-sm"
                       formaction="<%=request.getContextPath() %>/appointment/appointmentgrouprecordsUpdate"
                       value="${carlos:forHtmlAttribute(btnGroupUpdate)}">
                <input type="submit" class="btn btn-secondary btn-sm"
                       formaction="<%=request.getContextPath() %>/appointment/appointmentgrouprecordsCancel"
                       value="${carlos:forHtmlAttribute(btnGroupCancel)}">
                <input type="submit" class="btn btn-danger btn-sm"
                       formaction="<%=request.getContextPath() %>/appointment/appointmentgrouprecordsDelete"
                       onclick="return confirm('${carlos:forJavaScriptAttribute(msgDeleteConfirmation)}');"
                       value="${carlos:forHtmlAttribute(btnGroupDelete)}">
                </c:when>
                <c:otherwise>
                <fmt:message key="appointment.appointmentgrouprecords.btnAddGroupAppt" var="btnAddGroupAppt"/>
                <input type="submit" class="btn btn-primary btn-sm"
                       value="${carlos:forHtmlAttribute(btnAddGroupAppt)}">
                </c:otherwise>
                </c:choose>
                <fmt:message key="global.btnBack" var="btnBack"/>
                <input type="button" class="btn btn-secondary btn-sm"
                       value="${carlos:forHtmlAttribute(btnBack)}"
                       onClick="window.history.go(-1);return false;">
            </div>
        </div>

    </form>
    </div>
    </body>
</html>
