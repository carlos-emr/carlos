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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="org.apache.commons.lang3.StringUtils" %>
<%@ page import="io.github.carlos_emr.Misc" %>
<%@ page import="io.github.carlos_emr.SxmlMisc" %>
<%@ page import="io.github.carlos_emr.carlos.appointment.service.DaySheetQuery" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow" %>
<%@ page import="io.github.carlos_emr.carlos.providers.ProviderNameResolver" %>
<%@ page import="io.github.carlos_emr.carlos.report.gate.DaySheetViewModel" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<%
    DaySheetViewModel daySheet = (DaySheetViewModel) request.getAttribute("daySheet");
    DaySheetQuery query = daySheet.query();
    boolean bDob = daySheet.withBirthDate();
    ProviderNameResolver recordedNames = ProviderNameResolver.forPage(request);
    int count = 0;
    boolean bFistL = true; //first line in a table for TH
    String strTemp = "";
    String dateTemp = "";
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="report.reportdaysheet.title"/></title>
        <!-- Prototype.js removed — using vanilla JS (Phase 1c migration) -->

        <script language="JavaScript">
            function hideOnSource() {
                var selfBooked = document.getElementById('onlySelfBooked');
                document.querySelectorAll('tr.oscar').forEach(function(el) {
                    el.style.display = selfBooked.checked ? 'none' : '';
                });
            }
        </script>

        <style type="text/css" media="print">
            .searchBox { display: none; }
        </style>
    </head>
    <body>
    <div class="container">
    <div class="searchBox">

        <div style="background:#f5f5f5; padding:8px 15px; border-bottom:1px solid #ddd; margin-bottom:10px;">
            <h4 style="margin:0; font-size:18px; display:inline-block;">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" style="vertical-align:text-bottom">
                    <path d="M1 2.5A1.5 1.5 0 0 1 2.5 1h3A1.5 1.5 0 0 1 7 2.5v3A1.5 1.5 0 0 1 5.5 7h-3A1.5 1.5 0 0 1 1 5.5zM2.5 2a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 1h3A1.5 1.5 0 0 1 15 2.5v3A1.5 1.5 0 0 1 13.5 7h-3A1.5 1.5 0 0 1 9 5.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zM1 10.5A1.5 1.5 0 0 1 2.5 9h3A1.5 1.5 0 0 1 7 10.5v3A1.5 1.5 0 0 1 5.5 15h-3A1.5 1.5 0 0 1 1 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 9h3a1.5 1.5 0 0 1 1.5 1.5v3a1.5 1.5 0 0 1-1.5 1.5h-3A1.5 1.5 0 0 1 9 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5z"/>
                </svg>
                &nbsp;<fmt:message key="report.reportdaysheet.msgMainLabel"/>
            </h4>
            <span style="margin-left:15px;">
                <input type="checkbox" onclick="hideOnSource();" id="onlySelfBooked"/>
                <fmt:message key="report.reportdaysheet.msgSelfBookedCheck"/>
            </span>
            <span style="float:right;">
                <span style="margin-right:10px; font-size:12px; color:#888;"><%=daySheet.printedAt()%></span>
                <input type="button" class="btn btn-sm btn-secondary" value="<fmt:message key="report.reportdaysheet.btnPrint"/>" onClick="window.print()">
                <input type="button" class="btn btn-sm btn-secondary" value="<fmt:message key="global.btnExit"/>" onClick="window.close()">
            </span>
        </div>

    </div>

    <% if (daySheet.acknowledged()) { %>
    <div role="status" class="alert alert-info searchBox">
        <fmt:message key="report.reportdaysheet.msgAcknowledged">
            <fmt:param value="<%=daySheet.rows().size()%>"/>
            <fmt:param value="<%=daySheet.skipped()%>"/>
        </fmt:message>
    </div>
    <% } %>
    <%
        if (daySheet.offersAcknowledgement()) {
    %>
    <form method="post" action="${ctx}/report/ReportDaySheetAcknowledge" class="searchBox">
        <input type="hidden" name="provider_no" value="<%=SafeEncode.forHtmlAttribute(query.provider())%>"/>
        <input type="hidden" name="sdate" value="<%=SafeEncode.forHtmlAttribute(query.start())%>"/>
        <input type="hidden" name="edate" value="<%=SafeEncode.forHtmlAttribute(query.end())%>"/>
        <input type="hidden" name="orderby" value="<%=SafeEncode.forHtmlAttribute(query.sort())%>"/>
        <input type="hidden" name="rosteredStatus" value="<%=query.nonRosteredOnly()%>"/>
        <c:if test="${not empty daySheet.query.fromHour}">
            <input type="hidden" name="sTime" value="${carlos:forHtmlAttribute(daySheet.query.fromHour)}"/>
        </c:if>
        <c:if test="${not empty daySheet.query.untilHour}">
            <input type="hidden" name="eTime" value="${carlos:forHtmlAttribute(daySheet.query.untilHour)}"/>
        </c:if>
        <input type="hidden" name="displayedAppointmentCount" value="<%=daySheet.rows().size()%>"/>
        <% for (AppointmentDaySheetRow displayedRow : daySheet.rows()) { %>
        <input type="hidden" name="displayedAppointment" value="<%=SafeEncode.forHtmlAttribute(displayedRow.appointmentNo() + ":" + displayedRow.editVersion())%>"/>
        <% } %>
        <button type="submit" class="btn btn-sm btn-primary"><fmt:message key="report.reportdaysheet.btnAcknowledge"/></button>
    </form>
    <%
        }
        for (AppointmentDaySheetRow appointmentRow : daySheet.rows()) {
            if (!strTemp.equals(appointmentRow.providerNo()) || !dateTemp.equals(appointmentRow.date())) { //new providers for a new table
                strTemp = appointmentRow.providerNo();
                dateTemp = appointmentRow.date();
                bFistL = true;
                out.println("</table>");
            }
            if (bFistL) {
                bFistL = false;
                String encodedProviderNo = SafeEncode.forUriComponent(query.provider());
                String encodedSdate = SafeEncode.forUriComponent(query.start());
                String encodedEdate = SafeEncode.forUriComponent(query.end());
                String encodedDsmode = query.newOnly() ? "&dsmode=new" : "&dsmode=all";
                String sortBaseUrl = request.getContextPath() + "/report/ViewReportdaysheet?provider_no=" + encodedProviderNo + "&sdate=" + encodedSdate + "&edate=" + encodedEdate;
                if (query.fromHour() != null) sortBaseUrl += "&sTime=" + SafeEncode.forUriComponent(query.fromHour());
                if (query.untilHour() != null) sortBaseUrl += "&eTime=" + SafeEncode.forUriComponent(query.untilHour());
                if (query.nonRosteredOnly()) sortBaseUrl += "&rosteredStatus=true";
    %>
    <div class="section-header" style="font-weight:bold; font-size:14px; padding:6px 10px; background:#eee; border-bottom:1px solid #ddd; margin:15px 0 0 0;">
        <carlos:encode value='<%= recordedNames.label(appointmentRow.providerNo()) + " - " + dateTemp + (query.fromHour() != null ? (" " + query.fromTime() + "-" + query.untilTime()) : "") %>' context="html"/>
    </div>
    <table class="table table-sm table-bordered table-striped" style="font-size:13px; margin-bottom:0;">
        <thead>
        <tr>
            <th style="width:6%"><a href="<%=sortBaseUrl%>&orderby=start_time<%= encodedDsmode %>"><fmt:message key="report.reportdaysheet.msgAppointmentTime"/></a></th>
            <th style="width:15%"><a href="<%=sortBaseUrl%>&orderby=name<%= encodedDsmode %>"><fmt:message key="report.reportdaysheet.msgPatientLastName"/></a></th>
            <th style="width:10%"><a href="<%=sortBaseUrl%>&orderby=phone<%= encodedDsmode %>"><fmt:message key="report.reportdaysheet.msgPhone"/></a></th>
            <th style="width:3%"><a href="<%=sortBaseUrl%>&orderby=sex<%= encodedDsmode %>"><fmt:message key="report.reportdaysheet.msgGender"/></a></th>
            <th style="width:9%"><a href="<%=sortBaseUrl%>&orderby=hin<%= encodedDsmode %>"><fmt:message key="report.reportdaysheet.msgHealthCard"/></a></th>
            <th style="width:5%"><a href="<%=sortBaseUrl%>&orderby=ver<%= encodedDsmode %>"><fmt:message key="report.reportdaysheet.msgVersion"/></a></th>
            <th style="width:6%"><a href="<%=sortBaseUrl%>&orderby=chart_no<%= encodedDsmode %>"><fmt:message key="report.reportdaysheet.msgChartNo"/></a></th>
            <% if (!bDob) {%>
            <th style="width:6%"><a href="<%=sortBaseUrl%>&orderby=roster_status<%= encodedDsmode %>"><fmt:message key="report.reportdaysheet.msgRosterStatus"/></a></th>
            <% } else {%>
            <th style="width:10%"><fmt:message key="report.reportdaysheet.msgDob"/></th>
            <% }%>
            <th><fmt:message key="report.reportdaysheet.msgBookingStatus"/></th>
            <th style="width:30%"><fmt:message key="report.reportdaysheet.msgComments"/></th>
        </tr>
        </thead>
        <tbody>
        <%
            }
            count++;
        %>
        <tr class="<%=appointmentRow.bookingSource()==null?"oscar":"self"%>" id="r<%=count %>">
            <td title="<carlos:encode value='<%= "End Time: "+appointmentRow.endTime() %>' context="htmlAttribute"/>"><carlos:encode value='<%= appointmentRow.startTime().substring(0, 5) %>' context="html"/></td>
            <td><%=appointmentRow.name() == null ? "." : ""%><carlos:encode value='<%= Misc.toUpperLowerCase(appointmentRow.name()) %>' context="html"/></td>
            <td><carlos:encode value='<%= appointmentRow.phone() == null ? "" : appointmentRow.phone() %>' context="html"/></td>
            <td><carlos:encode value='<%= appointmentRow.sex() == null ? "" : appointmentRow.sex() %>' context="html"/></td>
            <td><carlos:encode value='<%= appointmentRow.hin() == null ? "" : appointmentRow.hin() %>' context="html"/></td>
            <td><carlos:encode value='<%= appointmentRow.ver() == null ? "" : appointmentRow.ver() %>' context="html"/></td>
            <td><carlos:encode value='<%= appointmentRow.chartNo() == null ? "" : appointmentRow.chartNo() %>' context="html"/></td>
            <% if (!bDob) {%>
            <td><carlos:encode value='<%= appointmentRow.rosterStatus() == null ? "" : appointmentRow.rosterStatus() %>' context="html"/></td>
            <% } else {
                String dob = appointmentRow.dob();
            %>
            <td><carlos:encode value='<%= dob == null ? "" : dob %>' context="html"/></td>
            <% }%>
            <td>
                <%if (appointmentRow.bookingSource() == null) {%>
                &nbsp;
                <%} else {%>
                <fmt:message key="report.reportdaysheet.msgSelfBooked"/>
                <%}%>
            </td>
            <td>
                <% if (appointmentRow.doctorNo() != null && !StringUtils.trimToEmpty(appointmentRow.doctorNo()).equals("") && !StringUtils.trimToEmpty(appointmentRow.doctorNo()).equals(StringUtils.trimToEmpty(appointmentRow.providerNo()))) {
                    String doc_first_name = StringUtils.trimToEmpty(appointmentRow.doctorFirstName());
                    char initial = 0x20;
                    if (doc_first_name.length() > 0) {
                        initial = doc_first_name.charAt(0);
                    }
                %>
                [<carlos:encode value='<%= StringUtils.trimToEmpty(appointmentRow.doctorLastName()) %>' context="html"/>, <carlos:encode value='<%= String.valueOf(initial) %>' context="html"/>]
                &nbsp; <% } %> <% if (bDob && StringUtils.trimToEmpty(appointmentRow.familyDoctor()) != null) {
                String rd = SxmlMisc.getXmlContent(StringUtils.trimToEmpty(appointmentRow.familyDoctor()), "rd");
                rd = rd != null ? rd : "";
            %> [<carlos:encode value='<%= rd %>' context="html"/>]&nbsp; <% } %> <carlos:encode value='<%= StringUtils.trimToEmpty(appointmentRow.reason()) %>' context="html"/>&nbsp;
            </td>
        </tr>
        <%
            }
        %>
        </tbody>
    </table>

    </div>
    </body>
</html>
