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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>


<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_form" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_form");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ page import="io.github.carlos_emr.carlos.util.*, io.github.carlos_emr.carlos.form.*, io.github.carlos_emr.carlos.form.data.*" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.data.FrmData" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecordFactory" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%
    String formClass = "ImmunAllergy";
    String formLink = "formimmunallergy.jsp";

    int demoNo = Integer.parseInt(request.getParameter("demographic_no"));
    int formId = Integer.parseInt(request.getParameter("formId"));
    int provNo = Integer.parseInt((String) session.getAttribute("user"));
    FrmRecord rec = (new FrmRecordFactory()).factory(formClass);
    java.util.Properties props = rec.getFormRecord(LoggedInInfo.getLoggedInInfoFromSession(request), demoNo, formId);

    FrmData fd = new FrmData();
    String resource = fd.getResource();
    resource = resource + "ob/riskinfo/";
    //props.setProperty("c_lastVisited", "pg1");

    //get project_home
    String project_home = getServletContext().getRealPath("/");
    String sep = project_home.substring(project_home.length() - 1);
    project_home = project_home.substring(0, project_home.length() - 1);
    project_home = project_home.substring(project_home.lastIndexOf(sep) + 1);
%>
<%
    boolean bView = false;
    if (request.getParameter("view") != null && request.getParameter("view").equals("1")) bView = true;
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key='form.immunAllergy.title'/></title>
        <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/form/arStyle.css">
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    </head>

    <script type="text/javascript" language="Javascript">

        function onCheck(a, groupName) {
            if (a.checked) {
                var s = groupName;
                unCheck(s);
                a.checked = true;
            }
        }

        function unCheck(s) {
            for (var i = 0; i < document.forms[0].elements.length; i++) {
                if (document.forms[0].elements[i].name.indexOf(s) != -1 && document.forms[0].elements[i].name.indexOf(s) < 1) {
                    document.forms[0].elements[i].checked = false;
                }
            }
        }

        function isChecked(s) {
            for (var i = 0; i < document.forms[0].elements.length; i++) {
                if (document.forms[0].elements[i].name == s) {
                    if (document.forms[0].elements[i].checked) {
                        return true;
                    } else {
                        return false;
                    }
                }
            }
        }

        function onCheckMaster(a, groupName) {
            if (!a.checked) {
                var s = groupName;
                unCheck(s);
                //a.checked = false;
            }
        }

        function onCheckSlave(a, masterName) {
            if (a.checked) {
                if (!isChecked(masterName)) {
                    a.checked = false;
                } else {
                    a.checked = true;
                }
            }
        }


        function reset() {
            document.forms[0].target = "apptProviderSearch";
            document.forms[0].action = "${pageContext.request.contextPath}/form/SaveForm";
        }

        function onPrint() {
            window.print();
            return false;
        }

        function onSave() {
            document.forms[0].submit.value = "save";
            document.forms[0].action = "${pageContext.request.contextPath}/form/SaveForm";
            var ret = checkAllDates();
            if (ret == true) {
                reset();
                document.forms[0].target = "_self";
                ret = confirm("<fmt:message key='global.msgWannaSave'/>");
            }
            return ret;
        }

        function onSaveExit() {
            document.forms[0].submit.value = "exit";
            var ret = checkAllDates();
            if (ret == true) {
                reset();
                document.forms[0].action = "${pageContext.request.contextPath}/form/SaveFormAndClose";
                document.forms[0].target = "_self";
                ret = confirm("<fmt:message key='global.msgSaveExit'/>");
            }
            return ret;
        }

        function popupPage(varpage) {
            windowprops = "height=700,width=960" +
                ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=no,screenX=50,screenY=50,top=20,left=20";
            var popup = window.open(varpage, "ar2", windowprops);
            if (popup.opener == null) {
                popup.opener = self;
            }
        }

        function popPage(varpage, pageName) {
            windowprops = "height=700,width=960" +
                ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=no,screenX=50,screenY=50,top=20,left=20";
            var popup = window.open(varpage, pageName, windowprops);
            //if (popup.opener == null) {
            //    popup.opener = self;
            //}
            popup.focus();
        }

        function popupFixedPage(vheight, vwidth, varpage) {
            var page = "" + varpage;
            windowprop = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=10,screenY=0,top=0,left=0";
            var popup = window.open(page, "planner", windowprop);
        }

        /**
         * DHTML date validation script. Courtesy of SmartWebby.com (http://www.smartwebby.com/dhtml/)
         */
// Declaring valid date character, minimum year and maximum year
        var dtCh = "/";
        var minYear = 1900;
        var maxYear = 9900;

        function isInteger(s) {
            var i;
            for (i = 0; i < s.length; i++) {
                // Check that current character is number.
                var c = s.charAt(i);
                if (((c < "0") || (c > "9"))) return false;
            }
            // All characters are numbers.
            return true;
        }

        function stripCharsInBag(s, bag) {
            var i;
            var returnString = "";
            // Search through string's characters one by one.
            // If character is not in bag, append to returnString.
            for (i = 0; i < s.length; i++) {
                var c = s.charAt(i);
                if (bag.indexOf(c) == -1) returnString += c;
            }
            return returnString;
        }

        function daysInFebruary(year) {
            // February has 29 days in any year evenly divisible by four,
            // EXCEPT for centurial years which are not also divisible by 400.
            return (((year % 4 == 0) && ((!(year % 100 == 0)) || (year % 400 == 0))) ? 29 : 28);
        }

        function DaysArray(n) {
            for (var i = 1; i <= n; i++) {
                this[i] = 31
                if (i == 4 || i == 6 || i == 9 || i == 11) {
                    this[i] = 30
                }
                if (i == 2) {
                    this[i] = 29
                }
            }
            return this
        }

        function isDate(dtStr) {
            var daysInMonth = DaysArray(12)
            var pos1 = dtStr.indexOf(dtCh)
            var pos2 = dtStr.indexOf(dtCh, pos1 + 1)
            var strMonth = dtStr.substring(0, pos1)
            var strDay = dtStr.substring(pos1 + 1, pos2)
            var strYear = dtStr.substring(pos2 + 1)
            strYr = strYear
            if (strDay.charAt(0) == "0" && strDay.length > 1) strDay = strDay.substring(1)
            if (strMonth.charAt(0) == "0" && strMonth.length > 1) strMonth = strMonth.substring(1)
            for (var i = 1; i <= 3; i++) {
                if (strYr.charAt(0) == "0" && strYr.length > 1) strYr = strYr.substring(1)
            }
            month = parseInt(strMonth)
            day = parseInt(strDay)
            year = parseInt(strYr)
            if (pos1 == -1 || pos2 == -1) {
                return "format"
            }
            if (month < 1 || month > 12) {
                return "month"
            }
            if (day < 1 || day > 31 || (month == 2 && day > daysInFebruary(year)) || day > daysInMonth[month]) {
                return "day"
            }
            if (strYear.length != 4 || year == 0 || year < minYear || year > maxYear) {
                return "year"
            }
            if (dtStr.indexOf(dtCh, pos2 + 1) != -1 || isInteger(stripCharsInBag(dtStr, dtCh)) == false) {
                return "date"
            }
            return true
        }


        function checkTypeIn(obj) {
            if (!checkTypeNum(obj.value)) {
                alert("<fmt:message key='global.msgTypeANumber'/>");
            }
        }

        function valDate(dateBox) {
            try {
                var dateString = dateBox.value;
                if (dateString == "") {
                    //alert('dateString'+dateString);
                    return true;
                }
                var dt = dateString.split('/');
                //var y = dt[2];  var m = dt[1];  var d = dt[0];
                var y = dt[0];
                var m = dt[1];
                var d = dt[2];
                var orderString = m + '/' + d + '/' + y;
                var pass = isDate(orderString);

                if (pass != true) {
                    alert('Invalid ' + pass + ' in field ' + dateBox.name);
                    dateBox.focus();
                    return false;
                }
            } catch (ex) {
                alert('<fmt:message key='global.msgInvalidDatePrefix'/>' + dateBox.name);
                dateBox.focus();
                return false;
            }
            return true;
        }

        function checkAllDates() {
            var b = true;
            if (valDate(document.forms[0].dateAdmin) == false) {
                b = false;
            } else if (valDate(document.forms[0].expiDate) == false) {
                b = false;
            }

            return b;
        }
    </script>

    <body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1"
          onLoad="setfocus()">
    <!--
    @oscar.formDB Table="formImmunAllergy"
    @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
    @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
    @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
    @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
    @oscar.formDB Field="formEdited" Type="timestamp"
    -->
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post">
        <input type="hidden" name="demographic_no"
               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("demographic_no", "0")) %>"/>
        <input type="hidden" name="formCreated"
               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("formCreated", "")) %>"/>
        <input type="hidden" name="form_class" value="<%=formClass%>"/>
        <input type="hidden" name="form_link" value="<%=formLink%>"/>
        <input type="hidden" name="formId" value="<%=formId%>"/>
        <!--input type="hidden" name="provider_no" value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("provNo")) %>' context="htmlAttribute"/>" /-->
        <!--input type="hidden" name="provNo" value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("provNo")) %>' context="htmlAttribute"/>" /-->
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head" class="hidePrint">
            <tr>
                <td align="left">
                    <%
                        if (!bView) {
                    %> <input type="submit" value="<fmt:message key='global.save'/>"
                              onclick="javascript:return onSave();"/> <input type="submit"
                                                                             value="<fmt:message key='global.saveExit'/>"
                                                                             onclick="javascript:return onSaveExit();"/> <%
                    }
                %> <input type="submit" value="<fmt:message key='global.btnExit'/>"
                          onclick="javascript:return onExit();"/> <input type="button"
                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                         onclick="javascript:return onPrint();"/></td>
            </tr>
        </table>

        <table width="100%" border="0" cellspacing="3" cellpadding="0">
            <tr>
                <th><%=bView ? "<font color='yellow'>" : ""%><fmt:message key='form.immunAllergy.viewPage'/><%=bView ? "</font>" : ""%>
                    <fmt:message key='form.immunAllergy.heading'/> <carlos:encode value='<%= props.getProperty("c_surname", "") %>' context="html"/>,
                    <carlos:encode value='<%= props.getProperty("c_givenName", "") %>' context="html"/> )
                </th>
                <input type="hidden" name="c_surname" size="30"
                       value="<carlos:encode value='<%= props.getProperty("c_surname", "") %>' context="htmlAttribute"/>" maxlength="30"
                       @oscar.formDB/>
                <input type="hidden" name="c_givenName" size="30"
                       value="<carlos:encode value='<%= props.getProperty("c_givenName", "") %>' context="htmlAttribute"/>" maxlength="30"
                       @oscar.formDB/>
            </tr>
        </table>


        <center>


            <table width="80%" border="1" cellspacing="0" cellpadding="0">
                <tr>
                    <td align="right" width="50%"><fmt:message key='form.immunAllergy.dateOfAdministration'/></td>
                    <td><input type="text" name="dateAdmin" size="10" maxlength="10"
                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("dateAdmin", "")) %>" @oscar.formDB
                               dbType="date"/></td>
                </tr>
                <tr>
                    <td align="right"><fmt:message key='form.immunAllergy.tradeName'/></td>
                    <td><input type="text" name="tradeName" size="30" maxlength="50"
                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("tradeName", "")) %>" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td align="right"><fmt:message key='form.immunAllergy.manufacturer'/></td>
                    <td><input type="text" name="manufacturer" size="30"
                               maxlength="50" value="<%= SafeEncode.forHtmlAttribute(props.getProperty("manufacturer", "")) %>"
                               @oscar.formDB/></td>
                </tr>
                <tr>
                    <td align="right"><fmt:message key='form.immunAllergy.lotNumber'/></td>
                    <td><input type="text" name="lot" size="30" maxlength="50"
                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("lot", "")) %>" @oscar.formDB/></td>
                </tr>
                <tr>
                    <td align="right"><fmt:message key='form.immunAllergy.expiryDate'/></td>
                    <td><input type="text" name="expiDate" size="10" maxlength="10"
                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("expiDate", "")) %>" @oscar.formDB
                               dbType="date"/></td>
                </tr>
            </table>

            <table width="80%" border="1" cellspacing="0" cellpadding="2">

                <tr>
                    <td align="right" valign="top" width="50%"><fmt:message key='form.immunAllergy.doseAdministration'/></td>
                    <td><input type="checkbox" name="doseAdminSC"
                            <%= props.getProperty("doseAdminSC", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> SC<br>
                        <input type="checkbox" name="doseAdminIM"
                                <%= props.getProperty("doseAdminIM", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> IM<br>
                        <input type="checkbox" name="doseAdminml"
                                <%= props.getProperty("doseAdminml", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> ml <input type="text" name="doseAdminTxtml"
                                                               size="10" maxlength="10"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("doseAdminTxtml", "")) %>"
                                                               @oscar.formDB/>

                    </td>
                </tr>
                <tr>
                    <td align="right" valign="top"><fmt:message key='form.immunAllergy.location'/></td>
                    <td><input type="checkbox" name="locLtDel"
                            <%= props.getProperty("locLtDel", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.leftDeltoid'/><br>
                        <input type="checkbox" name="locRtDel"
                                <%= props.getProperty("locRtDel", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.rightDeltoid'/><br>
                        <input type="checkbox" name="locLtDelOUQ"
                                <%= props.getProperty("locLtDelOUQ", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.leftGluteal'/><br>
                        <input type="checkbox" name="locRtDelOUQ"
                                <%= props.getProperty("locRtDelOUQ", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.rightGluteal'/><br>
                        <input type="checkbox" name="locOther"
                                <%= props.getProperty("locOther", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.otherLocation'/>
                    </td>
                </tr>
                <tr>
                    <td align="right" valign="top"><fmt:message key='form.immunAllergy.instructions'/></td>
                    <td><input type="checkbox" name="InstrStay20"
                            <%= props.getProperty("InstrStay20", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.waitingArea'/><br>
                        <input type="checkbox" name="InstrExpectLoc"
                                <%= props.getProperty("InstrExpectLoc", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.localTenderness'/><br>
                        <input type="checkbox" name="InstrFU"
                                <%= props.getProperty("InstrFU", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.followUp'/>
                    </td>
                </tr>
                <tr>
                    <td align="right" valign="top"><fmt:message key='form.immunAllergy.atDischarge'/></td>
                    <td><input type="checkbox" name="disChNoComp"
                            <%= props.getProperty("disChNoComp", "") %> @oscar.formDB
                               dbType="tinyint(1)"/> <fmt:message key='form.immunAllergy.noComplications'/>
                    </td>
                </tr>
            </table>

            <fmt:message key='form.immunAllergy.dateFormatNote'/>
        </center>

    </form>
    </body>
</html>
