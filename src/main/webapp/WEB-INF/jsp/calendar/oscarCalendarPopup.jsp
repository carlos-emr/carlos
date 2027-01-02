<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ page import="io.github.carlos_emr.carlos.utility.ScreenInput" %>
<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>

<%
    //
%>
<%@ page
        import="java.util.*, io.github.carlos_emr.*" %>
<%@ page import="io.github.carlos_emr.DateInMonthTable" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    //to prepare calendar display
    String type = request.getParameter("type");
    if (type == null || type.isBlank()) {
        ScreenInput.badRequest(response, out, "A calendar type is required.");
        return;
    }
    int year, month, delta;
    try {
        year = Integer.parseInt(request.getParameter("year"));
        month = Integer.parseInt(request.getParameter("month"));
        delta = request.getParameter("delta") == null ? 0 : Integer.parseInt(request.getParameter("delta"));
    } catch (NumberFormatException invalid) {
        ScreenInput.badRequest(response, out, "Supply a numeric year and month and, optionally, a numeric delta.");
        return;
    }
    if (month < 1 || month > 12) {
        ScreenInput.badRequest(response, out, "Calendar month must be between 1 and 12.");
        return;
    }
    GregorianCalendar now = new GregorianCalendar(year, month - 1, 1);
    String openerForm = request.getParameter("openerForm");
    String openerElement = request.getParameter("openerElement");
    now.add(Calendar.MONTH, delta);
    year = now.get(Calendar.YEAR);
    month = now.get(Calendar.MONTH) + 1;
%>


<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="billing.billingCalendarPopup.title"/></title>
        <script language="JavaScript">
            <!--

            function typeInDate(year1, month1, day1) {
                self.close();
                opener.document.serviceform.xml_vdate.value = year1 + "-" + month1 + "-" + day1;


            }

            function typeSrvDate(year1, month1, day1) {
                self.close();
                opener.document.serviceform.xml_appointment_date.value = year1 + "-" + month1 + "-" + day1;

            }

            // Writes the picked day into the opener's field: the named form's element, or else the first field with
            // that name (the CAISI message editors are plain forms since the Struts 1 tags went).
            function typeCaisiDate(form_name, element_name, year1, month1, day1) {
                var doc = opener && !opener.closed ? opener.document : null;
                var form = doc ? doc.forms.namedItem(form_name) : null;
                var field = form ? form.elements.namedItem(element_name) : null;
                if (!field && doc) {
                    field = doc.getElementsByName(element_name)[0] || null;
                }
                if (field) {
                    field.value = year1 + "-" + month1 + "-" + day1;
                }
                self.close();
            }

            //-->
        </script>
    </head>
    <body bgcolor="ivory" onLoad="setfocus()">
    <%
        now.add(Calendar.DATE, -1);
        DateInMonthTable aDate = new DateInMonthTable(year, month - 1, 1);
        int[][] dateGrid = aDate.getMonthDateGrid();
    %>
    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
        <tr>
            <td BGCOLOR="#FFD7C4" width="50%" align="center"><a
                    href="<%= request.getContextPath() %>/calendar/oscarCalendarPopup?year=<%=year%>&month=<%=month%>&delta=-1&type=<carlos:encode value='<%= type %>' context="uriComponent"/>&openerForm=<carlos:encode value='<%= openerForm %>' context="uriComponent"/>&openerElement=<carlos:encode value='<%= openerElement %>' context="uriComponent"/>">
                &nbsp;&nbsp;<img src="<%= request.getContextPath() %>/images/previous.gif" WIDTH="10" HEIGHT="9"
                                 BORDER="0" ALT="View Last Month" vspace="2"> <fmt:message key="billing.billingCalendarPopup.btnLast"/>&nbsp;&nbsp; </a> <b><span
                    CLASS=title><%=year%>-<%=month%></span></b> <a
                    href="<%= request.getContextPath() %>/calendar/oscarCalendarPopup?year=<%=year%>&month=<%=month%>&delta=1&type=<carlos:encode value='<%= type %>' context="uriComponent"/>&openerForm=<carlos:encode value='<%= openerForm %>' context="uriComponent"/>&openerElement=<carlos:encode value='<%= openerElement %>' context="uriComponent"/>">
                &nbsp;&nbsp;<fmt:message key="billing.billingCalendarPopup.btnNext"/>
                <img src="<%= request.getContextPath() %>/images/next.gif" WIDTH="10" HEIGHT="9" BORDER="0"
                     ALT="View Next Month" vspace="2">&nbsp;&nbsp;</a></td>
        </TR>
    </table>
    <p>
    <table width="100%" border="1" cellspacing="0" cellpadding="2"
           bgcolor="silver">
        <tr bgcolor="#FOFOFO" align="center">
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                    color="red"><fmt:message key="billing.billingCalendarPopup.msgSun"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="billing.billingCalendarPopup.msgMon"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="billing.billingCalendarPopup.msgTue"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="billing.billingCalendarPopup.msgWed"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="billing.billingCalendarPopup.msgThu"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="billing.billingCalendarPopup.msgFri"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                    color="green"><fmt:message key="billing.billingCalendarPopup.msgSat"/></font></td>
        </tr>

        <%
            for (int i = 0; i < dateGrid.length; i++) {
                out.println("<tr>");
                for (int j = 0; j < 7; j++) {
                    if (dateGrid[i][j] == 0) out.println("<td></td>");
                    else {
                        now.add(Calendar.DATE, 1);

                        if (type.compareTo("admission") == 0) {
        %>
        <td align="center" bgcolor='#FBECF3'><a href="#"
                                                onClick="typeInDate(<%=year%>,<%=month%>,<%= dateGrid[i][j] %>)">
            <%= dateGrid[i][j] %>
        </a></td>
        <% } else if (type.equals("caisi")) {
        %>
        <td align="center" bgcolor='#FBECF3'><a href="#"
                                                onClick="typeCaisiDate('<carlos:encode value='<%= openerForm %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= openerElement %>' context="javaScriptAttribute"/>',<%=year%>,<%=month%>,<%= dateGrid[i][j] %>)">
            <%= dateGrid[i][j] %>
        </a></td>
        <%
        } else {
        %>
        <td align="center" bgcolor='#FBECF3'><a href="#"
                                                onClick="typeSrvDate(<%=year%>,<%=month%>,<%= dateGrid[i][j] %>)">
            <%= dateGrid[i][j] %>
        </a></td>
        <%
                        }

                    }

                }
                out.println("</tr>");
            }
        %>

    </table>
    <table width="100%" border="0" cellspacing="0" cellpadding="0">
        <tr>
            <td>&nbsp;</td>
        </tr>
        <tr>
            <td bgcolor="#FFD7C4">
                <div align="center"><input type="button" name="Cancel"
                                           value=" <fmt:message key="billing.billingCalendarPopup.btnExit"/> "
                                           onClick="window.close()"></div>
            </td>
        </tr>
    </table>

    </body>
</html>
