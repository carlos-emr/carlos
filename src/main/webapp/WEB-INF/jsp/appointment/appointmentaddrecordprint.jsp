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
    if (!"POST".equalsIgnoreCase(request.getMethod())) {
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
        return;
    }
%>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentWrite2Action" %>
<%@ page
        import="java.sql.*, java.util.*, io.github.carlos_emr.carlos.commn.OtherIdManager, io.github.carlos_emr.carlos.demographic.data.*, io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.event.EventService" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%@page import="io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Appointment" %>
<%@page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicMerged" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%
    OscarAppointmentDao appointmentDao = (OscarAppointmentDao) SpringUtils.getBean(OscarAppointmentDao.class);

    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null
            || loggedInInfo.getLoggedInProviderNo().isBlank()) {
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
        return;
    }
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    </head>
    <body>
    <center>
        <table border="0" cellspacing="0" cellpadding="0" width="90%">
            <tr bgcolor="#486ebd">
                <th align="CENTER"><font face="Helvetica" color="#FFFFFF">
                    <fmt:message key="appointment.addappointment.msgMainLabel"/></font></th>
            </tr>
        </table>
        <%

            String createDateTime = UtilDateUtilities.DateToString(new java.util.Date(), "yyyy-MM-dd HH:mm:ss");
            Appointment a = new Appointment();
            a.setProviderNo(request.getParameter("provider_no"));
            a.setAppointmentDate(ConversionUtils.fromDateString(request.getParameter("appointment_date")));
            a.setStartTime(ConversionUtils.fromTimeStringNoSeconds(request.getParameter("start_time")));
            a.setEndTime(ConversionUtils.fromTimeStringNoSeconds(request.getParameter("end_time")));
            a.setName(request.getParameter("keyword"));
            a.setNotes(request.getParameter("notes"));
            a.setReason(request.getParameter("reason"));
            a.setLocation(request.getParameter("location"));
            a.setResources(request.getParameter("resources"));
            a.setType(request.getParameter("type"));
            a.setStyle(request.getParameter("style"));
            a.setBilling(request.getParameter("billing"));
            a.setStatus(request.getParameter("status"));
            a.setCreateDateTime(ConversionUtils.fromTimestampString(createDateTime));
            a.setCreator(loggedInInfo.getLoggedInProviderNo());
            a.setRemarks(request.getParameter("remarks"));
            a.setReasonCode(Integer.parseInt(request.getParameter("reasonCode")));
            int demographicNo = io.github.carlos_emr.carlos.demographic.PatientReadAccess.requestedPatient(request, false);
            if (demographicNo > 0) {
                ViewAppointmentWrite2Action.requirePatient(request, demographicNo);
                DemographicMerged dmDAO = new DemographicMerged();
                int head = Integer.parseInt(dmDAO.getHead(Integer.toString(demographicNo)));
                if (head <= 0) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    return;
                }
                a.setDemographicNo(head);
            } else {
                a.setDemographicNo(0);
            }
            ViewAppointmentWrite2Action.requireAppointment(request, a);
            if (a.getDemographicNo() > 0) {
                DemographicData demData = new DemographicData();
                Demographic demo = demData.getDemographic(loggedInInfo, Integer.toString(a.getDemographicNo()));
                a.setName(demo.getLastName() + "," + demo.getFirstName());
            }

            a.setProgramId(Integer.parseInt((String) request.getSession().getAttribute("programId_oscarView")));
            a.setUrgency((request.getParameter("urgency") != null) ? request.getParameter("urgency") : "");

            appointmentDao.persist(a);


            int rowsAffected = 1;
            if (rowsAffected == 1) {
        %>
        <p>
        <h1><fmt:message key="appointment.addappointment.msgAddSuccess"/></h1>

        <script LANGUAGE="JavaScript">
            self.opener.refresh();
            <c:set var="__enc_1"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("provider_no")) %>' context="uriComponent"/></c:set>
            <c:set var="__enc_2"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("appointment_date")) %>' context="uriComponent"/></c:set>
            popupPage(350, 750, '<%= request.getContextPath() %>/report/ViewReportdaysheet?dsmode=new&provider_no=<carlos:encode value='${__enc_1}' context="javaScript"/>&sdate=<carlos:encode value='${__enc_2}' context="javaScript"/>');
            self.close();
        </script>
        <%

            Integer apptNo = a.getId();
            if (apptNo != null) {
                String mcNumber = request.getParameter("appt_mc_number");
                OtherIdManager.saveIdAppointment(apptNo, "appt_mc_number", mcNumber);

                EventService eventService = SpringUtils.getBean(EventService.class); //Add Appointment and print preview
                eventService.appointmentCreated(this, apptNo.toString(), request.getParameter("provider_no"));

            }
        } else {
        %>
        <p>
        <h1><fmt:message key="appointment.addappointment.msgAddFailure"/></h1>

        <%
            }
        %>
        <p></p>
        <hr width="90%"/>
        <form>
            <input type="button" value="<fmt:message key="global.btnClose"/>" onClick="window.close();">
        </form>
    </center>
    </body>
</html>
