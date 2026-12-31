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

<%@page import="io.github.carlos_emr.carlos.utility.SessionConstants" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ProviderPreference" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Appointment" %>
<%@page import="io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict" %>
<%@page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.MyGroupDao" %>

<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ScheduleDate" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%
    OscarAppointmentDao appointmentDao = (OscarAppointmentDao) SpringUtils.getBean(OscarAppointmentDao.class);
    MyGroupDao myGroupDao = SpringUtils.getBean(MyGroupDao.class);
    ScheduleDateDao scheduleDateDao = SpringUtils.getBean(ScheduleDateDao.class);
%>
<%
    String curProvider_no = request.getParameter("provider_no");
    ProviderPreference providerPreference = (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
    String mygroupno = providerPreference.getMyGroupNo();
    boolean bEdit = request.getParameter("appointment_no") != null ? true : false;
%>
<%@ page
        import="java.util.*, io.github.carlos_emr.*, io.github.carlos_emr.carlos.util.*"
        errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilMisc" %>
<%@ page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@ page import="io.github.carlos_emr.MyDateFormat" %>
<%@ page import="org.owasp.csrfguard.CsrfGuard" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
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

    <form name="groupappt" method="POST"
          action="<%=request.getContextPath() %>/appointment/appointmentgrouprecordsAdd">
        <%-- One save per rendering (FormSubmissionGuard): a repeat of a saved group action ends as that save did. --%>
        <input type="hidden" name="<%= FormSubmissionGuard.PARAMETER %>"
               value="<carlos:encode value='<%= FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.APPOINTMENT_GROUP, null) %>' context="htmlAttribute"/>">

        <%
            Properties otherAppt = new Properties();
            String eApptDate = request.getParameter("appointment_date");
            String eStartTime = MyDateFormat.getTimeXX_XX_XX(request.getParameter("start_time"));
            String eEndTime = MyDateFormat.getTimeXX_XX_XX(request.getParameter("end_time"));
            String eName = request.getParameter("keyword");

            if (bEdit) {
                Appointment appt = appointmentDao.find(Integer.parseInt(request.getParameter("appointment_no")));
                if (appt != null) {
                    eApptDate = ConversionUtils.toDateString(appt.getAppointmentDate());
                    eStartTime = ConversionUtils.toTimeStringNoSeconds(appt.getStartTime());
                    eEndTime = ConversionUtils.toTimeStringNoSeconds(appt.getEndTime());
                    // A program can book time through the web service without a name.
                    eName = appt.getName() == null ? "" : appt.getName();
                }
            }

            String temp = "";
            String appt = "";
            String dotStr = "";
            boolean bOne = false;
            boolean bTwo = false;

            List<Appointment> otherAppts = appointmentDao.search_otherappt(ConversionUtils.fromDateString(eApptDate), ConversionUtils.fromTimeStringNoSeconds(eStartTime), ConversionUtils.fromTimeStringNoSeconds(eEndTime),
                    ConversionUtils.fromTimeStringNoSeconds(eStartTime), ConversionUtils.fromTimeStringNoSeconds(eStartTime));

            for (Appointment other : otherAppts) {
                bOne = false;
                bTwo = false;

                if (eStartTime.equals(String.valueOf(ConversionUtils.toTimeStringNoSeconds(other.getStartTime()))) && eEndTime.equals(String.valueOf(ConversionUtils.toTimeStringNoSeconds(other.getEndTime()))) &&
                        eName.equals(other.getName() == null ? "" : other.getName())) {
                    if (other.getDemographicNo() != 0) {
                        bOne = true;
                    } else {
                        bTwo = true;
                    }
                }
                if (other.getDemographicNo() != 0) dotStr = "";
                else dotStr = ".";

                if (bOne) otherAppt.setProperty(other.getProviderNo() + "one", "checked");
                if (bTwo) otherAppt.setProperty(other.getProviderNo() + "two", "checked");
                if (bOne || bTwo) {
                    otherAppt.setProperty(other.getProviderNo() + "apptno", String.valueOf(other.getId()));
                    otherAppt.setProperty(other.getProviderNo() + "apptversion", other.getEditVersion());
                    appt += "<b>" + String.valueOf(ConversionUtils.toTimeStringNoSeconds(other.getStartTime())).substring(0, 5) + "-" + String.valueOf(ConversionUtils.toTimeStringNoSeconds(other.getEndTime())).substring(0, 5) + "|"
                            + dotStr + SafeEncode.forHtml(other.getName() == null ? "" : other.getName()) + "</b>|";
                } else {
                    appt += String.valueOf(ConversionUtils.toTimeStringNoSeconds(other.getStartTime())).substring(0, 5) + "-" + String.valueOf(ConversionUtils.toTimeStringNoSeconds(other.getEndTime())).substring(0, 5) + "|"
                            + dotStr + SafeEncode.forHtml(other.getName() == null ? "" : other.getName()) + "|";
                }

                if (!String.valueOf(other.getProviderNo()).equals(temp)) {
                    otherAppt.setProperty(other.getProviderNo() + "appt", appt);
                    temp = String.valueOf(other.getProviderNo());
                    appt = "";
                } else {
                    if (otherAppt.getProperty(other.getProviderNo() + "appt") != null)
                        appt = otherAppt.getProperty(other.getProviderNo() + "appt") + "<br>" + appt;
                    otherAppt.setProperty(other.getProviderNo() + "appt", appt);
                    appt = "";
                }
            }


            String csrfTokenName = CsrfGuard.getInstance().getTokenName();
            for (Enumeration e = request.getParameterNames(); e.hasMoreElements(); ) {
                temp = e.nextElement().toString();
                if (temp.equals("search_mode") || temp.equals("chart_no") || temp.equals(csrfTokenName)
                        || temp.equals(FormSubmissionGuard.PARAMETER))
                    continue;
                out.println("<input type=\"hidden\" name=\"" + SafeEncode.forHtmlAttribute(temp) + "\" value=\"" + SafeEncode.forHtmlAttribute(request.getParameter(temp) == null ? "" : request.getParameter(temp)) + "\">");
            }
        %>

        <div class="d-flex justify-content-between align-items-center bg-light border rounded p-2 mb-2">
            <div class="d-flex align-items-center gap-2">
                <span class="badge bg-secondary"><carlos:encode value='<%= eApptDate == null ? "" : eApptDate %>' context="html"/></span>
                <span class="badge bg-info text-dark"><carlos:encode value='<%= eStartTime == null ? "" : eStartTime %>' context="html"/> - <carlos:encode value='<%= eEndTime == null ? "" : eEndTime %>' context="html"/></span>
                <span class="fw-bold"><carlos:encode value='<%= UtilMisc.toUpperLowerCase(eName == null ? "" : eName) %>' context="html"/></span>
            </div>
            <span class="badge bg-primary"><fmt:message key="appointment.appointmentgrouprecords.legendGroup"/> <carlos:encode value='<%= mygroupno %>' context="html"/></span>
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
            <%

                int i = 0;
                boolean bDefProvider = false;
                boolean bAvailProvider = false;
                boolean bLooperCon = false;

                List<Provider> gps = myGroupDao.search_groupprovider(mygroupno);
                for (int j = 0; j < 2; j++) {
                    for (Provider provider : gps) {
                        i++;


                        ScheduleDate sd = scheduleDateDao.findByProviderNoAndDate(provider.getProviderNo(), ConversionUtils.fromDateString(request.getParameter("appointment_date")));

                        bAvailProvider = (sd != null) ? true : false;
                        if (bAvailProvider == bLooperCon) continue;

                        bDefProvider = curProvider_no.equals(provider.getProviderNo()) ? true : false;
            %>
            <tr class="<%=bDefProvider?"provider-current":(bAvailProvider?"provider-available":"provider-unavailable")%>">
                <td class="text-end"><carlos:encode value='<%= provider.getFormattedName() %>' context="html"/></td>
                <td class="text-center">
                    <input type="checkbox" class="form-check-input" name="one<%=i%>"
                           value="<%=i%>"
                        <%=bEdit ? (otherAppt.getProperty(provider.getProviderNo()+"one")
		!= null ? otherAppt.getProperty(provider.getProviderNo()+"one") : "") : (bDefProvider? "checked":"")%>
                           onclick="onCheck(this)">
                    <input type="hidden" name="provider_no<%=i%>" value="<carlos:encode value='<%= provider.getProviderNo() %>' context="htmlAttribute"/>">
                    <input type="hidden" name="last_name<%=i%>" value="<carlos:encode value='<%= provider.getLastName() %>' context="htmlAttribute"/>">
                    <input type="hidden" name="first_name<%=i%>" value="<carlos:encode value='<%= provider.getFirstName() %>' context="htmlAttribute"/>">
                    <% if (otherAppt.getProperty(provider.getProviderNo() + "apptno") != null) {%>
                    <input type="hidden" name="appointment_no<%=i%>"
                           value="<%=otherAppt.getProperty(provider.getProviderNo()+"apptno")%>">
                    <%-- The version this row was listed at; a group edit refuses a row changed since. --%>
                    <input type="hidden" name="<%= AppointmentEditConflict.ROW_PARAMETER_PREFIX %><%=i%>"
                           value="<carlos:encode value='<%= otherAppt.getProperty(provider.getProviderNo() + "apptversion", "") %>' context="htmlAttribute"/>">
                    <% } %>
                </td>
                <td class="text-center">
                    <input type="checkbox" class="form-check-input" name="two<%=i%>"
                           value="<%=i%>"
                        <%=bEdit ? (otherAppt.getProperty(provider.getProviderNo()+"two")
		!= null ? otherAppt.getProperty(provider.getProviderNo()+"two") : "") : ""%>
                           onclick="onCheck(this)">
                </td>
                <td><%=otherAppt.getProperty(provider.getProviderNo() + "appt")
                        != null ? otherAppt.getProperty(provider.getProviderNo() + "appt") : ""%>
                </td>
            </tr>
            <%
                    }
                    bLooperCon = true;
                }
            %>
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
                <% if (bEdit) { %>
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
                <% } else { %>
                <fmt:message key="appointment.appointmentgrouprecords.btnAddGroupAppt" var="btnAddGroupAppt"/>
                <input type="submit" class="btn btn-primary btn-sm"
                       value="${carlos:forHtmlAttribute(btnAddGroupAppt)}">
                <% } %>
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
