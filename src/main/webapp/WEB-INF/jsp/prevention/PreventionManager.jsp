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
    Prevention notification settings: the global notification switch and the disabled prevention types
    used by the appointment day sheet. PreventionSettingsController hands over the preventions, the
    disabled ones (disabledPreventions) and the revision, and stores the two forms.
    @since 2026-07-07
--%>

<%@page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@page import="java.util.HashMap" %>
<%@page import="java.util.List" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>



<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_prevention" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_prevention");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!DOCTYPE html>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="oscarprevention.index.oscarpreventiontitre"/> - <fmt:message key="admin.admin.preventionNotification.title"/></title>

        <style type="text/css">

            body, td {
                font-size: 10pt;
                font-family: "Arial", Verdana;
            }

            h3 {
                margin-bottom: 1px;
                font-size: 16pt;
                font-family: "Arial", Verdana;
            }


            table.legend {
                border: 0;
                padding-top: 10px;
                width: 370px;
            }

            table.legend td {
                font-size: 8;
                text-align: left;
            }

            table.colour_codes {
                width: 8px;
                height: 10px;
                border: 1px solid #999999;
            }

        </style>
    </head>

    <body>

    <%
        @SuppressWarnings("unchecked")
        List<HashMap<String, String>> prevList = (List<HashMap<String, String>>) request.getAttribute("preventions");
        @SuppressWarnings("unchecked")
        List<String> listMatches = (List<String>) request.getAttribute("disabledPreventions");
        String revision = (String) request.getAttribute("revision");
        String getStatus = listMatches.contains("master") ? "master" : "false";

        String masterOff;
        String masterOn;
        String stopSign;
        String rowBgcolor;
        String isDisabled;

        if ("master".equals(getStatus)) {
            masterOff = "checked";
            masterOn = "";
            stopSign = "images/stop_sign_grey.png";
            rowBgcolor = "#F2F2F2";
            isDisabled = "disabled";
        } else {
            masterOff = "";
            masterOn = "checked";
            stopSign = "images/stop_sign.png";
            rowBgcolor = "#D7FFD7";
            isDisabled = "";
        }

    %>
    <!-- main table other table wrapper -->
    <table width="530" align="center" cellpadding="0" cellspacing="0">
        <tr>
            <td>
                <!-- Master Control: to enable or disable stop sign warnings -->
                <h3>Appointment <fmt:message key="admin.admin.preventionNotification.title"/>:</h3>
                These settings will set the "stop sign" notifications you see displayed on the appointment screen.

                <form name="masterForm" action="<%=request.getContextPath()%>/prevention/SavePreventionNotificationSwitch" method="post">
                    <input type="hidden" name="revision" value="<%= SafeEncode.forHtmlAttribute(revision) %>">
                    <table bgcolor="#666666" cellspacing="0" cellpadding="0" border="0" width="530">
                        <td>
                            <table cellspacing="1" cellpadding="6" border="0" width="530">

                                <tr bgcolor="<%=rowBgcolor%>">
                                    <td valign="middle" align="center" width="40"><img src="<%=stopSign%>"
                                                                                       border="0"></img></td>
                                    <td width="260">
                                        <div title="This is a global setting that will affect all users."> Display on
                                            Appointment Screen
                                        </div>
                                    </td>
                                    <td align="center">
                                        <table width="240">
                                            <td width="50%"><input type="radio" name="master_radio"
                                                                   value="false" <%=masterOn%> > Enabled
                                            </td>
                                            <td width="50%"><input type="radio" name="master_radio"
                                                                   value="master" <%=masterOff%>
                                                                   onClick="return confirm('Are you sure you want to disable this option?\n\nThis will disable all prevention notifications from displaying on the appointment screen.');">
                                                Disabled
                                            </td>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </table>
                    <p align="right"><input type="submit" value="Save"></input></p>
                </form>
            </td>
        </tr> <!-- end row / new row main wrapper table -->
        <tr>
            <td>
                <hr bgcolor="#666666" width="530" align="left"></hr>

                <!-- Customize each prevention warnings/reminders -->
                <h3>Customize <fmt:message key="admin.admin.preventionNotification.title"/>:</h3>
                To customize the notifications below, "Display on Appointment Screen" must be enabled.

                <form name="prevForm" action="<%=request.getContextPath()%>/prevention/SavePreventionNotificationSelection" method="post">
                    <input type="hidden" name="revision" value="<%= SafeEncode.forHtmlAttribute(revision) %>">
                    <table bgcolor="#666666" cellspacing="0" cellpadding="0" border="0" width="530">
                        <td>

                            <table cellspacing="1" cellpadding="6" border="0" width="530">

                                <%
                                    for (int e = 0; e < prevList.size(); e++) {
                                        HashMap<String, String> h = prevList.get(e);
                                        String prevName = h.get("name");
                                        String prevDesc = h.get("desc");


                                        if (listMatches.contains(prevName)) {
                                            masterOff = "checked";
                                            masterOn = "";
                                            stopSign = "images/stop_sign_grey.png";
                                            rowBgcolor = "#F2F2F2";
                                        }
                                %>
                                <tr bgcolor="<%=rowBgcolor%>">
                                    <td valign="middle" align="center" width="40"><img src="<%=stopSign%>"
                                                                                       border="0"></img></td>
                                    <td width="260">
                                        <div title="<%= SafeEncode.forHtmlAttribute(prevDesc) %>"><%= SafeEncode.forHtmlContent(prevName) %>
                                        </div>
                                    </td>
                                    <td align="center">
                                        <table width="240">
                                            <tr>
                                                <td width="50%"><input type="radio" name="onOff<%=e%>"
                                                                       value="0" <%=isDisabled%> <%=masterOn%>> Enabled
                                                </td>
                                                <td width="50%"><input type="radio" name="onOff<%=e%>"
                                                                       value="<%= SafeEncode.forHtmlAttribute(prevName) %>" <%=isDisabled%> <%=masterOff%>>
                                                    Disabled
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>

                                <%
                                        if (!getStatus.equals("master")) {
                                            masterOff = "";
                                            masterOn = "checked";
                                            stopSign = "images/stop_sign.png";
                                            rowBgcolor = "#D7FFD7";
                                        }

                                    }%>
                            </table>
                        </td>
                    </table>
                    <p align="right"><input type="submit" value="Save Custom" <%=isDisabled%> ></input></p>
                </form>

                <!-- end of main wrapper table -->

            </td>
        </tr>
    </table>

    <script type="text/javascript" src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
    <script>
        $(document).ready(function () {
            // resizeIframe lives on the admin shell that frames this page. A page opened
            // standalone, or framed by a different shell, has no such function, and an
            // unguarded call throws out of the jQuery ready callback as
            // "parent.parent.resizeIframe is not a function" (reported on alpha10).
            if (parent && parent.parent && typeof parent.parent.resizeIframe === 'function') {
                parent.parent.resizeIframe($('html').height());
            }

        });
    </script>
    </body>
</html>
