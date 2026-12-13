<%--
    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>


<%@ include file="/taglibs.jsp" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="java.util.Calendar" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/struts-tags" prefix="s" %>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>

    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

    <title>Facility Messages</title>
</head>

<script>
    function openBrWindow(theURL, winName, features) {
        window.open(theURL, winName, features);
    }

</script>
<body>
<body>
<table border="0" cellspacing="0" cellpadding="0" width="100%"
       bgcolor="#CCCCFF">
    <tr class="subject">
        <th colspan="4">CARLOS</th>
    </tr>

    <tr>
        <td class="searchTitle" colspan="4">Facility Message Editor</td>
    </tr>
</table>

<br/>
<s:set var="messageForm" scope="page" value="facility_message"/>
<form name="facilityMessageForm" action="${pageContext.request.contextPath}/FacilityMessage" method="post">
    <input type="hidden" name="method" value="save"/>
    <input type="hidden" name="id" id="id" value="${carlos:forHtmlAttribute(messageForm.id)}"/>
    <table width="60%" border="0" cellpadding="0" cellspacing="1"
           bgcolor="#C0C0C0">
        <tr>
            <td class="fieldTitle"><label for="expiryDay">Expiry Day:</label>&nbsp;</td>
            <td class="fieldValue"><input type="text" id="expiryDay" name="facility_message.expiry_day"
                                          value="${carlos:forHtmlAttribute(messageForm.expiry_day)}"/> <%
                Calendar rightNow = Calendar.getInstance();
                int year = rightNow.get(Calendar.YEAR);
                int month = rightNow.get(Calendar.MONTH) + 1;
                int day = rightNow.get(Calendar.DAY_OF_MONTH);
                String formattedDate = year + "-" + month + "-" + day;
            %> <a href="#"
                  onClick="openBrWindow('<%= request.getContextPath() %>/calendar/oscarCalendarPopup?type=caisi&openerForm=facilityMessageForm&amp;openerElement=facility_message.expiry_day&amp;year=<%=year %>&amp;month=<%=month %>','','width=300,height=300')"><img
                    border="0" src="images/calendar.jpg"/></a></td>
            <td></td>
        </tr>
        <tr>
            <td class="fieldTitle">Expiry Time:&nbsp;</td>
            <td class="fieldValue"><label for="expiryHour">Hour:</label> <select
                    name="expiry_hour" id="expiryHour">
                <c:forEach var="hour" begin="0" end="23">
                    <option value="${hour}" ${hour == (empty messageForm.expiry_hour ? 1 : messageForm.expiry_hour) ? 'selected' : ''}>${hour}</option>
                </c:forEach>
            </select> &nbsp;&nbsp; <label for="expiryMinute">Minute:</label> <select
                    name="expiry_minute" id="expiryMinute">
                <c:forEach var="minute" begin="0" end="59">
                    <option value="${minute}" ${minute == messageForm.expiry_minute ? 'selected' : ''}>${minute}</option>
                </c:forEach>
            </select></td>
            <td></td>
        </tr>
        <tr>
            <td class="fieldTitle"><label for="facilityMessageText">Message</label>&nbsp;</td>
            <td colspan="2" class="fieldValue"><input type="text" size="60" id="facilityMessageText"
                                                          name="facility_message.message"
                                                          value="${carlos:forHtmlAttribute(messageForm.message)}"/></td>
        </tr>

        <tr>
            <td class="fieldTitle"><label for="facilityId">Facility</label>&nbsp;</td>
            <td>
                <%
                    String role = (String) request.getAttribute("issueRole");
                    pageContext.setAttribute("issue_role", role);
                %> <select name="facility_message.facilityId" id="facilityId">
                <option value="0">&nbsp;</option>
                <c:forEach var="facility" items="${facilities}" varStatus="status">
                    <c:choose>
                        <c:when
                                test="${facility.id == messageForm.facilityId}">
                            <option value="${carlos:forHtmlAttribute(facility.id)}" selected>${carlos:forHtml(facility.name)}</option>
                        </c:when>
                        <c:otherwise>
                            <option value="${carlos:forHtmlAttribute(facility.id)}">${carlos:forHtml(facility.name)}</option>
                        </c:otherwise>
                    </c:choose>
                </c:forEach>
            </select></td>
        </tr>

        <tr>
            <td class="fieldTitle"><label for="programId">Program</label>&nbsp;</td>
            <td>
                <select name="facility_message.programId" id="programId">
                    <option value=""></option>
                    <c:forEach var="program" items="${programs}" varStatus="status">
                        <c:choose>
                            <c:when
                                    test="${program.id == messageForm.programId}">
                                <option value="${carlos:forHtmlAttribute(program.id)}" selected>${carlos:forHtml(program.name)}</option>
                            </c:when>
                            <c:otherwise>
                                <option value="${carlos:forHtmlAttribute(program.id)}">${carlos:forHtml(program.name)}</option>
                            </c:otherwise>
                        </c:choose>

                    </c:forEach>
                </select>
            </td>
        </tr>


        <tr>
            <td class="fieldValue" colspan="3"><input type="submit" name="submit" value="Save"/>
                <input type="button" value="Cancel"
                       onclick="location.href='FacilityMessage'"/></td>
        </tr>
    </table>
</form>
</body>
</html>
