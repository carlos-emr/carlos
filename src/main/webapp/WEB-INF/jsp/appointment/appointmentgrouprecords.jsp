<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

<%@page import="io.github.carlos_emr.carlos.utility.SessionConstants" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ProviderPreference" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Appointment" %>
<%@page import="io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict" %>
<%@page import="io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentGroupSubmission" %>
<%@page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.MyGroupDao" %>

<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ScheduleDate" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%
    AppointmentArchiveDao appointmentArchiveDao = (AppointmentArchiveDao) SpringUtils.getBean(AppointmentArchiveDao.class);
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
        import="java.util.*, java.sql.*, io.github.carlos_emr.*, io.github.carlos_emr.carlos.util.*, io.github.carlos_emr.carlos.commn.OtherIdManager"
        errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.appt.location.AppointmentLocationResolver" %>
<%@ page import="io.github.carlos_emr.carlos.appt.location.AppointmentLocationUnavailableException" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilMisc" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@ page import="io.github.carlos_emr.MyDateFormat" %>
<%@ page import="org.owasp.csrfguard.CsrfGuard" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice" %>
<%@ page import="io.github.carlos_emr.carlos.appointment.reminder.GroupUpdateReminders" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="carlos" prefix="carlos" %>


<%
    // Resolve the posted location once, before the first archive, delete or persist, and give every
    // member that one validated snapshot (#3982). The form was posted by one appointment's edit
    // popup, so Group Update resolves it against that appointment (appointment_no), as the Repeat
    // page does: leaving its location unchanged keeps it even if its item was disabled since, and a
    // provider ticked for the first time gets it too. Resolving against each member's own row would
    // refuse that member, and with it the whole update. Add Group books new appointments, which may
    // only choose an active location. A location disabled while this page was open refuses the
    // whole group before anything is written.
    AppointmentLocationResolver.ResolvedLocation groupLocation = null;
    String groupOperation = request.getParameter("groupappt");
    if ("Add Group Appointment".equals(groupOperation) || "Group Update".equals(groupOperation)) {
        int anchorNo = "Group Update".equals(groupOperation)
                ? org.apache.commons.lang3.math.NumberUtils.toInt(request.getParameter("appointment_no"), 0) : 0;
        Appointment groupAnchor = anchorNo > 0 ? appointmentDao.find(anchorNo) : null;
        try {
            groupLocation = AppointmentLocationResolver.resolvePostedLocation(groupAnchor, request);
        } catch (AppointmentLocationUnavailableException ex) {
            io.github.carlos_emr.carlos.utility.ErrorPageMessage.sendError(request, response,
                    HttpServletResponse.SC_CONFLICT, AppointmentLocationUnavailableException.MESSAGE_KEY);
            return;
        }
    }
    if (request.getParameter("groupappt") != null) {
        boolean bSucc = false;
        if (request.getParameter("groupappt").equals("Add Group Appointment")) {
            try {
                io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentGroupAccess.requireSelection(
                        request, io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request),
                        SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class), appointmentDao,
                        SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao.class));
            } catch (SecurityException | jakarta.ws.rs.ForbiddenException denied) {
                response.sendError(403);
                return;
            }
            String[] param = new String[20];
            int rowsAffected = 0, datano = 0;
            StringBuffer strbuf = null;
            String createdDateTime = UtilDateUtilities.DateToString(new java.util.Date(), "yyyy-MM-dd HH:mm:ss");
            String userName = (String) session.getAttribute("userlastname") + ", " + (String) session.getAttribute("userfirstname");

            param[1] = request.getParameter("appointment_date");
            param[2] = MyDateFormat.getTimeXX_XX_XX(request.getParameter("start_time"));
            param[3] = MyDateFormat.getTimeXX_XX_XX(request.getParameter("end_time"));
            param[4] = request.getParameter("keyword");
            param[5] = request.getParameter("notes");
            param[6] = request.getParameter("reason");
            param[7] = request.getParameter("location");
            param[8] = request.getParameter("resources");
            param[9] = request.getParameter("type");
            param[10] = request.getParameter("style");
            param[11] = request.getParameter("billing");
            param[12] = request.getParameter("status");
            param[13] = createdDateTime;   //request.getParameter("createdatetime");
            param[14] = userName;  //request.getParameter("creator");
            param[15] = request.getParameter("remarks");
            param[17] = (String) request.getSession().getAttribute("programId_oscarView");
            param[18] = request.getParameter("urgency");
            param[19] = request.getParameter("reasonCode");

            String[] param2 = new String[7];
            // #5887: the bookings made here, so the Email Reminder box can be recorded on one of them.
            java.util.List<Appointment> groupBookings = new java.util.ArrayList<>();
            for (Enumeration e = request.getParameterNames(); e.hasMoreElements(); ) {
                strbuf = new StringBuffer(e.nextElement().toString());
                if (strbuf.toString().indexOf("one") == -1 && strbuf.toString().indexOf("two") == -1)
                    continue;
                datano = Integer.parseInt(request.getParameter(strbuf.toString()));


                Appointment a = new Appointment();
                a.setProviderNo(request.getParameter("provider_no" + datano));
                a.setAppointmentDate(ConversionUtils.fromDateString(request.getParameter("appointment_date")));
                a.setStartTime(ConversionUtils.fromTimeStringNoSeconds(request.getParameter("start_time")));
                a.setEndTime(ConversionUtils.fromTimeStringNoSeconds(request.getParameter("end_time")));
                a.setName(request.getParameter("keyword"));
                a.setNotes(request.getParameter("notes"));
                a.setReason(request.getParameter("reason"));
                groupLocation.applyTo(a);
                a.setResources(request.getParameter("resources"));
                a.setType(request.getParameter("type"));
                a.setStyle(request.getParameter("style"));
                a.setBilling(request.getParameter("billing"));
                a.setStatus(request.getParameter("status"));
                a.setCreateDateTime(new java.util.Date());
                a.setCreator(userName);
                a.setRemarks(request.getParameter("remarks"));

                if (!(request.getParameter("demographic_no").equals("")) && strbuf.toString().indexOf("one") != -1) {
                    a.setDemographicNo(Integer.parseInt(request.getParameter("demographic_no")));
                } else {
                    a.setDemographicNo(0);
                }

                a.setProgramId(Integer.parseInt((String) request.getSession().getAttribute("programId_oscarView")));
                a.setUrgency(request.getParameter("urgency"));
                a.setReasonCode(Integer.parseInt(request.getParameter("reasonCode")));

                // Each booking commits on its own: from the first one on, this rendering's token
                // (claimed by the gate, see AppointmentGroupSubmission) is spent even if a later one fails.
                AppointmentGroupSubmission.storageStarted(request);
                appointmentDao.persist(a);
                groupBookings.add(a);
                rowsAffected = 1;
                // Booked: audited under the appointment and its patient, like the Add Appointment popup.
                io.github.carlos_emr.carlos.log.LogAction.addLog(
                        io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request),
                        io.github.carlos_emr.carlos.log.LogConst.ADD, io.github.carlos_emr.carlos.log.LogConst.CON_APPT,
                        String.valueOf(a.getId()), a.getDemographicNo() > 0 ? String.valueOf(a.getDemographicNo()) : null, null);


                param2[0] = param[0]; //provider_no
                param2[1] = param[1]; //appointment_date
                param2[2] = param[2]; //start_time
                param2[3] = param[3]; //end_time
                param2[4] = param[13]; //createdatetime
                param2[5] = param[14]; //creator
                param2[6] = param[16]; //demographic_no

                int demographicNo = 0;
                if (!(request.getParameter("demographic_no").equals("")) && strbuf.toString().indexOf("one") != -1) {
                    demographicNo = Integer.parseInt(request.getParameter("demographic_no"));
                }

                Appointment appt = appointmentDao.search_appt_no(request.getParameter("provider_no" + datano), ConversionUtils.fromDateString(request.getParameter("appointment_date")),
                        ConversionUtils.fromTimeStringNoSeconds(request.getParameter("start_time")), ConversionUtils.fromTimeStringNoSeconds(request.getParameter("end_time")),
                        ConversionUtils.fromTimestampString(createdDateTime), userName, demographicNo);

                if (appt != null) {
                    Integer apptNo = appt.getId();
                    String mcNumber = request.getParameter("appt_mc_number");
                    OtherIdManager.saveIdAppointment(apptNo, "appt_mc_number", mcNumber);
                }
            }
            // One reminder for the group: the patient is booked with several providers at the same time.
            AppointmentReminderChoice.recordForGroup(request, LoggedInInfo.getLoggedInInfoFromSession(request),
                    groupBookings, curProvider_no);
            if (rowsAffected == 1) bSucc = true;
        }

        if (request.getParameter("groupappt").equals("Group Update") || request.getParameter("groupappt").equals("Group Cancel") ||
                request.getParameter("groupappt").equals("Group Delete")) {
            // The three group edits write the fields of the Edit Appointment form this page was opened from
            // (Group Update removes each ticked appointment and books it again from them). They run in one
            // transaction that locks target providers before the selected appointments and
            // refuses the whole action (HTTP 409, nothing written) when one of them was changed or removed by
            // someone else in the meantime; see AppointmentEditConflict.
            org.springframework.transaction.PlatformTransactionManager groupTxManager =
                    SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class);
            org.springframework.transaction.TransactionStatus groupTx = groupTxManager.getTransaction(
                    new org.springframework.transaction.support.DefaultTransactionDefinition());
            boolean groupTxEnded = false;
            // One entry per appointment written ({action, appointment id, patient or null, data}),
            // turned into audit rows only once the whole group action has committed.
            java.util.List<String[]> groupAudit = new java.util.ArrayList<String[]>();
            try {
            boolean selectionPresent;
            try {
                selectionPresent = io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentGroupAccess.requireSelection(
                        request, io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request),
                        SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class), appointmentDao,
                        SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao.class));
            } catch (SecurityException | jakarta.ws.rs.ForbiddenException denied) {
                groupTxManager.rollback(groupTx);
                groupTxEnded = true;
                response.sendError(403);
                return;
            }
            if (!selectionPresent || AppointmentEditConflict.staleUnderLock(appointmentDao, request)) {
                groupTxManager.rollback(groupTx);
                groupTxEnded = true;
                AppointmentEditConflict.refuse(request, response);
                pageContext.forward(AppointmentEditConflict.VIEW);
                return;
            }
            int rowsAffected = 0, datano = 0;
            StringBuffer strbuf = null;
            String createdDateTime = UtilDateUtilities.DateToString(new java.util.Date(), "yyyy-MM-dd HH:mm:ss");
            String userName = (String) session.getAttribute("userlastname") + ", " + (String) session.getAttribute("userfirstname");
            // #5887: Group Update books each appointment again under a new number. Its reminder goes with it,
            // and the Edit form's Email Reminder box applies to the appointment it was opened for.
            LoggedInInfo groupUser = LoggedInInfo.getLoggedInInfoFromSession(request);
            int editedNo = org.apache.commons.lang3.math.NumberUtils.toInt(request.getParameter("appointment_no"), 0);
            Appointment editedBooking = null;
            // The reminder steps wait until this transaction has committed: inside it, a reminder that cannot be
            // stored would roll back every booking of the group (GroupUpdateReminders).
            GroupUpdateReminders groupReminders = new GroupUpdateReminders(request, groupUser);

            for (Enumeration e = request.getParameterNames(); e.hasMoreElements(); ) {
                strbuf = new StringBuffer(e.nextElement().toString());
                if (strbuf.toString().indexOf("one") == -1 && strbuf.toString().indexOf("two") == -1) continue;
                datano = Integer.parseInt(request.getParameter(strbuf.toString()));

                if (request.getParameter("groupappt").equals("Group Cancel")) {
                    Appointment appt = appointmentDao.find(Integer.parseInt(request.getParameter("appointment_no" + datano)));
                    if (appt != null) {
                        appointmentArchiveDao.archiveAppointment(appt);
                        appt.setStatus("C");
                        // appointment.lastupdateuser is varchar(6) and holds a provider number everywhere else. The display
                        // name used to go here: a permissive sql_mode cut it to six characters of "Last, First", and a strict
                        // one refused the update, so Group Cancel failed (issue #3151).
                        appt.setLastUpdateUser((String) session.getAttribute("user"));
                        appointmentDao.merge(appt);
                        rowsAffected = 1;
                        groupAudit.add(new String[]{io.github.carlos_emr.carlos.log.LogConst.UPDATE, String.valueOf(appt.getId()),
                                appt.getDemographicNo() > 0 ? String.valueOf(appt.getDemographicNo()) : null, "status=C"});
                    }
                }

                //delete the selected appts
                if (request.getParameter("groupappt").equals("Group Delete")) {
                    if (request.getParameter("appointment_no" + datano) != null) {
                        Appointment appt = appointmentDao.find(Integer.parseInt(request.getParameter("appointment_no" + datano)));
                        if (appt != null) {
                            appointmentArchiveDao.archiveAppointment(appt);
                            appointmentDao.remove(appt.getId());
                            rowsAffected = 1;
                            groupAudit.add(new String[]{io.github.carlos_emr.carlos.log.LogConst.DELETE, String.valueOf(appt.getId()),
                                    appt.getDemographicNo() > 0 ? String.valueOf(appt.getDemographicNo()) : null, null});

                        }
                    }
                }

                if (request.getParameter("groupappt").equals("Group Update")) {
                    Integer replacedNo = null;
                    if (request.getParameter("appointment_no" + datano) != null) {
                        Appointment appt = appointmentDao.find(Integer.parseInt(request.getParameter("appointment_no" + datano)));
                        if (appt != null) {
                            appointmentArchiveDao.archiveAppointment(appt);
                            appointmentDao.remove(appt.getId());
                            replacedNo = appt.getId();
                            rowsAffected = 1;
                            groupAudit.add(new String[]{io.github.carlos_emr.carlos.log.LogConst.DELETE, String.valueOf(appt.getId()),
                                    appt.getDemographicNo() > 0 ? String.valueOf(appt.getDemographicNo()) : null, null});

                        }
                    }

                    String[] paramu = new String[20];
                    paramu[0] = request.getParameter("provider_no" + datano);
                    paramu[1] = request.getParameter("appointment_date");
                    paramu[2] = MyDateFormat.getTimeXX_XX_XX(request.getParameter("start_time"));
                    paramu[3] = MyDateFormat.getTimeXX_XX_XX(request.getParameter("end_time"));
                    paramu[4] = request.getParameter("keyword");
                    paramu[5] = request.getParameter("notes");
                    paramu[6] = request.getParameter("reason");
                    paramu[7] = request.getParameter("location");
                    paramu[8] = request.getParameter("resources");
                    paramu[9] = request.getParameter("type");
                    paramu[10] = request.getParameter("style");
                    paramu[11] = request.getParameter("billing");
                    paramu[12] = request.getParameter("status");
                    paramu[13] = createdDateTime;   //request.getParameter("createdatetime");
                    paramu[14] = userName;  //request.getParameter("creator");
                    paramu[15] = request.getParameter("remarks");
                    paramu[17] = (String) request.getSession().getAttribute("programId_oscarView");
                    paramu[18] = request.getParameter("urgency");
                    paramu[19] = request.getParameter("reasonCode");

                    Appointment a = new Appointment();
                    a.setProviderNo(request.getParameter("provider_no" + datano));
                    a.setAppointmentDate(ConversionUtils.fromDateString(request.getParameter("appointment_date")));
                    a.setStartTime(ConversionUtils.fromTimeStringNoSeconds(request.getParameter("start_time")));
                    a.setEndTime(ConversionUtils.fromTimeStringNoSeconds(request.getParameter("end_time")));
                    a.setName(request.getParameter("keyword"));
                    a.setNotes(request.getParameter("notes"));
                    a.setReason(request.getParameter("reason"));
                    groupLocation.applyTo(a);
                    a.setResources(request.getParameter("resources"));
                    a.setType(request.getParameter("type"));
                    a.setStyle(request.getParameter("style"));
                    a.setBilling(request.getParameter("billing"));
                    a.setStatus(request.getParameter("status"));
                    a.setCreateDateTime(new java.util.Date());
                    a.setCreator(userName);
                    a.setRemarks(request.getParameter("remarks"));

                    if (!(request.getParameter("demographic_no").equals("")) && strbuf.toString().indexOf("one") != -1) {
                        a.setDemographicNo(Integer.parseInt(request.getParameter("demographic_no")));
                    } else {
                        a.setDemographicNo(0);
                    }

                    a.setProgramId(Integer.parseInt((String) request.getSession().getAttribute("programId_oscarView")));
                    a.setUrgency(request.getParameter("urgency"));
                    a.setReasonCode(Integer.parseInt(request.getParameter("reasonCode")));

                    appointmentDao.persist(a);
                    rowsAffected = 1;
                    groupReminders.moveReminders(replacedNo, a);
                    if (replacedNo != null && replacedNo == editedNo) {
                        editedBooking = a;
                    }
                    groupAudit.add(new String[]{io.github.carlos_emr.carlos.log.LogConst.ADD, String.valueOf(a.getId()),
                            a.getDemographicNo() > 0 ? String.valueOf(a.getDemographicNo()) : null, null});

                    if (rowsAffected == 1) {

                        int demographicNo = 0;
                        if (!(request.getParameter("demographic_no").equals("")) && strbuf.toString().indexOf("one") != -1) {
                            demographicNo = Integer.parseInt(request.getParameter("demographic_no"));
                        }


                        Appointment appt = appointmentDao.search_appt_no(request.getParameter("provider_no" + datano), ConversionUtils.fromDateString(request.getParameter("appointment_date")),
                                ConversionUtils.fromTimeStringNoSeconds(request.getParameter("start_time")), ConversionUtils.fromTimeStringNoSeconds(request.getParameter("end_time")),
                                ConversionUtils.fromTimestampString(createdDateTime), userName, demographicNo);


                        if (appt != null) {
                            Integer apptNo = appt.getId();
                            String mcNumber = request.getParameter("appt_mc_number");
                            OtherIdManager.saveIdAppointment(apptNo, "appt_mc_number", mcNumber);
                        }
                    }
                }
                if (rowsAffected != 1) break;
            }
            if (request.getParameter("groupappt").equals("Group Update")) {
                // The box belongs to the appointment Edit was opened for: rebooked here, or left as it was.
                Appointment edited = editedBooking != null ? editedBooking
                        : editedNo > 0 ? appointmentDao.find(editedNo) : null;
                groupReminders.recordAfterGroupUpdate(edited);
            }
            if (rowsAffected == 1) bSucc = true;
            // The token's claim learns whether these writes commit or roll back; a press that wrote
            // nothing leaves this rendering free to be submitted again.
            if (bSucc) AppointmentGroupSubmission.storageStarted(request);
            groupTxManager.commit(groupTx);
            groupTxEnded = true;
            for (String[] entry : groupAudit) {
                io.github.carlos_emr.carlos.log.LogAction.addLog(
                        io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request),
                        entry[0], io.github.carlos_emr.carlos.log.LogConst.CON_APPT, entry[1], entry[2], entry[3]);
            }
            // Committed: the bookings are saved. A reminder step that fails now is logged and shown below;
            // it never undoes a booking.
            groupReminders.runAfterCommit();
            } finally {
                // An exception part-way through leaves nothing half-applied. A commit that failed has
                // already completed the transaction; rolling it back again would replace its cause.
                if (!groupTxEnded && !groupTx.isCompleted()) groupTxManager.rollback(groupTx);
            }
        }

        if (bSucc) {
            // The writes are durable: a repeat of this rendering ends on this result page without writing.
            AppointmentGroupSubmission.saved(request);
        }
        if (bSucc && AppointmentReminderChoice.notRecorded(request)) {
            // #5887: the bookings are saved but a reminder was not: say so, and leave the window open to read it.
%>
<h1><fmt:message key="appointment.appointmentgrouprecords.msgAddSuccess"/></h1>
<p role="alert" id="reminderNotRecorded"><fmt:message key="appointment.reminder.notRecorded"/></p>
<button type="button" onclick="self.close()"><fmt:message key="global.btnClose"/></button>
<script LANGUAGE="JavaScript">
    self.opener.refresh();
</script>
<%
        } else if (bSucc) {
%>
<h1><fmt:message key="appointment.appointmentgrouprecords.msgAddSuccess"/></h1>
<script LANGUAGE="JavaScript">
    <%@ include file="refreshScheduleAndClose.jspf" %>
</script>
<%
} else {
%>
<p>
<h1><fmt:message key="appointment.appointmentgrouprecords.msgAddFailure"/></h1>

<%
        }
        return;
    } // if (request.getParameter("groupappt") != null)
%>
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

            function onExit() {
                if (confirm("<fmt:message key="appointment.appointmentgrouprecords.msgExitConfirmation"/>")) {
                    window.close()
                }
            }

            var saveTemp = 0;

            function onButDelete() {
                saveTemp = 1;
            }

            function onSub() {
                if (saveTemp == 1) {
                    return (confirm("<fmt:message key="appointment.appointmentgrouprecords.msgDeleteConfirmation"/>"));
                }
            }
        </script>
    </head>

    <body onLoad="setfocus()">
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
          action="<%=request.getContextPath() %>/appointment/appointmentgrouprecords" onSubmit="return onSub();">
        <input type="hidden" name="groupappt" value="">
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
                    eName = appt.getName();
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
                        eName.equals(other.getName())) {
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
                if (temp.equals("dboperation") || temp.equals("displaymode") || temp.equals("search_mode") || temp.equals("chart_no") || temp.equals(csrfTokenName)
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
                <input type="button" class="btn btn-primary btn-sm"
                       onclick="document.forms['groupappt'].groupappt.value='Group Update'; document.forms['groupappt'].submit();"
                       value="${carlos:forHtmlAttribute(btnGroupUpdate)}">
                <input type="button" class="btn btn-secondary btn-sm"
                       onclick="document.forms['groupappt'].groupappt.value='Group Cancel'; document.forms['groupappt'].submit();"
                       value="${carlos:forHtmlAttribute(btnGroupCancel)}">
                <input type="button" class="btn btn-danger btn-sm"
                       onclick="if(!confirm('${carlos:forJavaScript(msgDeleteConfirmation)}')){return false;} document.forms['groupappt'].groupappt.value='Group Delete'; document.forms['groupappt'].submit();"
                       value="${carlos:forHtmlAttribute(btnGroupDelete)}">
                <% } else { %>
                <fmt:message key="appointment.appointmentgrouprecords.btnAddGroupAppt" var="btnAddGroupAppt"/>
                <input type="button" class="btn btn-primary btn-sm"
                       onclick="document.forms['groupappt'].groupappt.value='Add Group Appointment'; document.forms['groupappt'].submit();"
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
