<%--

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page
        import="io.github.carlos_emr.carlos.form.*, io.github.carlos_emr.carlos.form.data.*, java.util.*, io.github.carlos_emr.carlos.util.*" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<fmt:setBundle basename="oscarResources"/>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmBCINRRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.data.FrmData" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecordFactory" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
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

<%
    String formClass = "BCINR";
    String formLink = "formbcinr.jsp";

    int demoNo = Integer.parseInt(request.getParameter("demographic_no"));
    int formId = Integer.parseInt(request.getParameter("formId"));
    int provNo = Integer.parseInt((String) session.getAttribute("user"));
    FrmRecord rec = (new FrmRecordFactory()).factory(formClass);
    java.util.Properties props = rec.getFormRecord(LoggedInInfo.getLoggedInInfoFromSession(request), demoNo, formId);
    FrmData fd = new FrmData();
    String lastLabDate = ((FrmBCINRRecord) rec).getLastLabDate(demoNo, formId);

    //get project_home
    String project_home = request.getContextPath().substring(1);
    boolean bSync = false;
    if (!props.getProperty("c_surname_cur", "").equals("") && !(props.getProperty("c_surname_cur", "").equals(props.getProperty("c_surname", ""))
            && props.getProperty("c_givenName_cur", "").equals(props.getProperty("c_givenName", ""))
            && props.getProperty("c_address_cur", "").equals(props.getProperty("c_address", ""))
            && props.getProperty("c_city_cur", "").equals(props.getProperty("c_city", ""))
            && props.getProperty("c_province_cur", "").equals(props.getProperty("c_province", ""))
            && props.getProperty("c_postal_cur", "").equals(props.getProperty("c_postal", ""))
            //&& props.getProperty("c_phn_cur", "").equals(props.getProperty("c_phn", ""))
            && props.getProperty("c_phone1_cur", "").trim().equals(props.getProperty("c_phone1", "").trim())
            && props.getProperty("c_phone2_cur", "").trim().equals(props.getProperty("c_phone2", "").trim())
    )) {
        bSync = true;
    }
%>
<%
    boolean bView = false;
    if (request.getParameter("view") != null && request.getParameter("view").equals("1")) bView = true;
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title>INR</title>
        <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/form/bcArStyle.css">
        <!-- calendar stylesheet -->
        <link rel="stylesheet" type="text/css" media="all"
              href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>

        <!-- main calendar program -->
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>

        <!-- language for the calendar -->
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key='global.javascript.calendar'/>"></script>

        <!-- the following script defines the Calendar.setup helper function, which makes
               adding a calendar a matter of 1 or 2 lines of code. -->
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>
        <base href="<%= request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort() + request.getContextPath() + "/" %>">
    </head>

    <script type="text/javascript" language="Javascript">
        function reset() {
            document.forms[0].target = "";
            document.forms[0].action = "/<%=project_home%>/form/formname";
        }

        function onPrint() {
            document.forms[0].submit.value = "print";
            var ret = checkAllDates();
            if (ret == true) {
                document.forms[0].action = "<%= request.getContextPath() %>/form/createpdf?__title=British+Columbia+Labour+and+Birth+Summary+Record&__cfgfile=bclbPrintCfgPg1&__template=bcbirthsummary";
                document.forms[0].target = "_blank";
            }
            return ret;
        }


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


        function onSave() {
            document.forms[0].submit.value = "save";
            var ret = checkAllDates();
            if (ret == true) {
                ret = checkAllTimes();
            }
            if (ret == true) {
                reset();
                ret = confirm("<fmt:message key='global.msgWannaSave'/>");
            }
            return ret;
        }

        function onSaveExit() {
            document.forms[0].submit.value = "exit";
            var ret = checkAllDates();
            if (ret == true) {
                ret = checkAllTimes();
            }
            if (ret == true) {
                reset();
                ret = confirm("<fmt:message key='global.msgSaveExit'/>");
            }
            return ret;
        }

        function popupPage(varpage) {
            windowprops = "height=700,width=960" +
                ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=no,screenX=50,screenY=50,top=20,left=20";
            var popup = window.open(varpage, "inr2", windowprops);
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

        function syncDemo() {
            document.forms[0].c_surname.value = "<%=SafeEncode.forJavaScript(props.getProperty("c_surname_cur", ""))%>";
            document.forms[0].c_givenName.value = "<%=SafeEncode.forJavaScript(props.getProperty("c_givenName_cur", ""))%>";
            document.forms[0].c_address.value = "<%=SafeEncode.forJavaScript(props.getProperty("c_address_cur", ""))%>";
            document.forms[0].c_city.value = "<%=SafeEncode.forJavaScript(props.getProperty("c_city_cur", ""))%>";
            document.forms[0].c_province.value = "<%=SafeEncode.forJavaScript(props.getProperty("c_province_cur", ""))%>";
            document.forms[0].c_postal.value = "<%=SafeEncode.forJavaScript(props.getProperty("c_postal_cur", ""))%>";
            document.forms[0].c_phn.value = "<%=SafeEncode.forJavaScript(props.getProperty("c_phn_cur", ""))%>";
            document.forms[0].c_phone1.value = "<%=SafeEncode.forJavaScript(props.getProperty("c_phone1_cur", ""))%>";
            document.forms[0].c_phone2.value = "<%=SafeEncode.forJavaScript(props.getProperty("c_phone2_cur", ""))%>";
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
                var y = dt[2];
                var m = dt[1];
                var d = dt[0];
                //var y = dt[0];  var m = dt[1];  var d = dt[2];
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

        function valTime(dateBox) {
            try {
                var dateString = dateBox.value;
                if (dateString == "") {
                    //alert('dateString'+dateString);
                    return true;
                }
                var dt = dateString.split(':');
                var m = dt[1];
                var h = dt[0];
                var pass = false;
                if (h >= 0 && h <= 23 && m >= 0 && m <= 59) {
                    pass = true;
                }

                if (pass != true) {
                    alert('Invalid data in field ' + dateBox.name);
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
            // This form's own date boxes (dateStart, date<n> and repeat<n>), dd/mm/yyyy as their calendars fill
            // them in. The check used to name the Labour and Birth Summary's fields, which this form does not
            // have, so it threw on every Save and the form posted with none of its dates checked.
            var elements = document.forms[0].elements;
            for (var i = 0; i < elements.length; i++) {
                if (/^(date|repeat)/.test(elements[i].name || '') && valDate(elements[i]) == false) {
                    return false;
                }
            }
            return true;
        }

        function checkAllTimes() {
            // This form has no time boxes. The check used to name the Labour and Birth Summary's time
            // fields, which this form does not have.
            return true;
        }

        function calToday(field) {
            var calDate = new Date();
            varMonth = calDate.getMonth() + 1;
            varMonth = varMonth > 9 ? varMonth : ("0" + varMonth);
            varDate = calDate.getDate() > 9 ? calDate.getDate() : ("0" + calDate.getDate());
            field.value = varDate + '/' + (varMonth) + '/' + calDate.getFullYear();
        }
    </script>

    <body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1"
          onLoad="setfocus()">
    <!--
    @oscar.formDB Table="formBCINR"
    @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
    @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
    @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
    @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
    @oscar.formDB Field="formEdited" Type="timestamp"
    -->
    <form action="${pageContext.request.contextPath}/form/formname" method="post">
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
                                                                         onclick="javascript:window.print();return false;"/>
                </td>
            </tr>
        </table>

        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td width="50%" valign="top">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <th><font size="+2"><fmt:message key="form.bcINR.title"/></font></th>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="1">
                        <tr>
                            <td><fmt:message key="form.bcINR.givenName"/> <input type="text" name="c_givenName"
                                                   size="12" maxlength="30"
                                                   value="<%= SafeEncode.forHtmlAttribute(props.getProperty("c_givenName", "")) %>" @oscar.formDB/>
                                <fmt:message key="form.bcINR.surname"/> <input type="text" name="c_surname" size="12"
                                                maxlength="30" value="<%= SafeEncode.forHtmlAttribute(props.getProperty("c_surname", "")) %>"
                                                @oscar.formDB/> <br/>
                                <fmt:message key="form.bcINR.phone1"/> <input type="text" name="c_phone1" size="20"
                                                 maxlength="40" value="<%= SafeEncode.forHtmlAttribute(props.getProperty("c_phone1", "")) %>"
                                                 @oscar.formDB/> <br/>
                                <fmt:message key="form.bcINR.phone2"/> <input type="text" name="c_phone2" size="20"
                                                 maxlength="40" value="<%= SafeEncode.forHtmlAttribute(props.getProperty("c_phone2", "")) %>"
                                                 @oscar.formDB/> <br/>
                                <fmt:message key="form.bcINR.phone3"/> <input type="text" name="c_phone3" size="20"
                                                 maxlength="20" value="<%= SafeEncode.forHtmlAttribute(props.getProperty("c_phone3", "")) %>"
                                                 @oscar.formDB/> <br/>
                                <b><font size="+1"><fmt:message key="form.bcINR.indication"/></font></b> <input type="text"
                                                                                 name="indication" size="20"
                                                                                 maxlength="30"
                                                                                 value="<%= SafeEncode.forHtmlAttribute(props.getProperty("indication", "")) %>"
                                                                                 @oscar.formDB/>
                                <br/>
                                <fmt:message key="form.bcINR.targetInrRange"/><br>
                                <input type="checkbox" name="targetINR1"
                                        <%= props.getProperty("targetINR1", "") %> @oscar.formDB
                                       dbType="tinyint(1)"/> 2.0-3.0 &nbsp;&nbsp; <input type="checkbox"
                                                                                         name="targetINR2"
                                        <%= props.getProperty("targetINR2", "") %> @oscar.formDB
                                                                                         dbType="tinyint(1)"/> 2.5-3.5
                                &nbsp;&nbsp; <input type="checkbox"
                                                    name="targetINR3"
                                        <%= props.getProperty("targetINR3", "") %> @oscar.formDB
                                                    dbType="tinyint(1)"/> <fmt:message key="form.bcINR.other"/> <input type="text"
                                                                                       name="targetINROther" size="6"
                                                                                       maxlength="30"
                                                                                       value="<%= SafeEncode.forHtmlAttribute(props.getProperty("targetINROther", "")) %>"
                                                                                       @oscar.formDB/> <br/>
                                <fmt:message key="form.bcINR.duration"/> <input type="checkbox" name="duration1"
                                        <%= props.getProperty("duration1", "") %> @oscar.formDB
                                                 dbType="tinyint(1)"/> <fmt:message key="form.bcINR.duration3Months"/> &nbsp;&nbsp; <input type="checkbox"
                                                                                                 name="duration2"
                                        <%= props.getProperty("duration2", "") %> @oscar.formDB
                                                                                                 dbType="tinyint(1)"/>
                                <fmt:message key="form.bcINR.durationLifelong"/> &nbsp;&nbsp; <input
                                        type="checkbox" name="duration3"
                                        <%= props.getProperty("duration3", "") %> @oscar.formDB
                                        dbType="tinyint(1)"/> <fmt:message key="form.bcINR.other"/> <input type="text"
                                                                           name="durationOther" size="10" maxlength="30"
                                                                           value="<%= SafeEncode.forHtmlAttribute(props.getProperty("durationOther", "")) %>"
                                                                           @oscar.formDB/> <br/>
                                <fmt:message key="form.bcINR.dateStarted"/> <input type="text" name="dateStart" id="dateStart"
                                                     size="10" maxlength="10"
                                                     value="<%= SafeEncode.forHtmlAttribute(props.getProperty("dateStart", "")) %>" @oscar.formDB
                                                     dbType="date"/> <img src="<%= request.getContextPath() %>/images/cal.gif" id="dateStart_cal">
                                <br/>
                                <fmt:message key="form.bcINR.coumadinStrengthOnHand"/> <input type="text" name="coumadin"
                                                                  size="20" maxlength="20"
                                                                  value="<%= SafeEncode.forHtmlAttribute(props.getProperty("coumadin", "")) %>"
                                                                  @oscar.formDB/>
                                <br/>
                                <fmt:message key="form.bcINR.otherAnticoagulant"/> <input type="text" name="anticoagulant"
                                                            size="20" maxlength="20"
                                                            value="<%= SafeEncode.forHtmlAttribute(props.getProperty("anticoagulant", "")) %>"
                                                            @oscar.formDB/> <br/>
                                <fmt:message key="form.bcINR.tabletStrengths"/> <br/>
                                1-pink &nbsp; 2-lavender &nbsp; 2.5-green &nbsp; 3-tan &nbsp;
                                4-blue &nbsp; <br/>
                                5-peach &nbsp; 6-teal &nbsp; 7-yellow &nbsp; 10-white
                            </td>
                        </tr>
                    </table>

                </td>
                <td valign="top">


                    <table width="100%" border="1" cellspacing="0" cellpadding="2">
                        <tr>
                            <th valign="top" colspan="2"><fmt:message key="form.bcINR.dosageAdjustmentsForWarfarin"/>
                                <fmt:message key="form.bcINR.maintenanceTargetInr"/>
                            </th>
                        </tr>
                        <tr>
                            <th width="20%">INR</th>
                            <th><fmt:message key="form.bcINR.dosageAdjustment"/></th>
                        </tr>
                        <tr>
                            <td>&nbsp; &lt; 1.5</td>
                            <td><fmt:message key="form.bcINR.increase20"/></td>
                        </tr>
                        <tr>
                            <td>&nbsp; 1.5 - 1.9</td>
                            <td><fmt:message key="form.bcINR.increase10"/></td>
                        </tr>
                        <tr>
                            <td>&nbsp; 2.0 - 3.0</td>
                            <td><fmt:message key="form.bcINR.noChange"/></td>
                        </tr>
            </tr>
            <tr>
                <td>&nbsp; 3.1 - 3.9</td>
                <td><fmt:message key="form.bcINR.noChangeRecheckOneWeek"/><br/>
                    <fmt:message key="form.bcINR.decrease10to20"/>
                </td>
            </tr>
            </tr>
            <tr>
                <td>&nbsp; 4.0 - 5.0</td>
                <td><fmt:message key="form.bcINR.omitOneDose"/></td>
            </tr>
            </tr>
            <tr>
                <td>&nbsp; &gt; 5.0</td>
                <td><fmt:message key="form.bcINR.see"/> <br/>
                    <a href=#
                       onclick='popupPage("http://www.healthservices.gov.bc.ca/msp/protoguides/gps/overanticoag.pdf"); return false;'>
                        http://www.healthservices.gov.bc.ca/msp/<br/>
                        protoguides/gps/overanticoag.pdf</a></td>
            </tr>
            <tr>
                <td colspan="2"><fmt:message key="form.bcINR.note"/></td>
            </tr>
        </table>

        </td>
        </tr>
        </table>

        <center>
            <table width="80%" border="1" cellspacing="0" cellpadding="1">
                <tr>
                    <th><fmt:message key="form.bcINR.date"/></th>
                    <th>INR</th>
                    <th><fmt:message key="form.bcINR.wasOn"/></th>
                    <th><fmt:message key="form.bcINR.changeTo"/></th>
                    <th><fmt:message key="form.bcINR.repeat"/></th>
                    <th><fmt:message key="form.bcINR.notified"/></th>
                    <th><fmt:message key="form.bcINR.bill"/></th>
                </tr>

                <%
                    Vector vecR = (new FrmBCINRRecord()).getINRLabData(demoNo);
                    // get rid of the old lab data
                    for (int i = 0; i < vecR.size(); i = i + 2) {
                        String tempDate = (String) vecR.get(i);
                        Date dateVec = UtilDateUtilities.StringToDate(tempDate, "dd/MM/yyyy");
                        Date dateStart = UtilDateUtilities.StringToDate(lastLabDate, "dd/MM/yyyy");
                        if (dateVec.compareTo(dateStart) <= 0) {
                            vecR.remove(i);
                            vecR.remove(i);
                        }
                    }

                    for (int i = 1; i < 21; i++) {
                        String bgcolor = "";
                        String labDate = props.getProperty("date" + i, "");
                        if (labDate.length() == 10) {
                            if (vecR.contains(labDate)) {
                                int nv = vecR.indexOf(labDate);
                                vecR.remove(nv);
                                vecR.remove(nv);
                            }
                        } else {
                            if (vecR.size() > 0 && formId != 0) {
                                bgcolor = "bgcolor='pink'";
                                props.setProperty("date" + i, (String) vecR.get(0));
                                props.setProperty("inr" + i, (String) vecR.get(1));
                                vecR.remove(0);
                                vecR.remove(0);
                            }
                        }
                %>
                <tr align="center" <%=bgcolor %>>
                    <td><input type="text" name="date<%=i %>" id="date<%=i %>"
                               class="spe" onDblClick="calToday(this)" size="10" maxlength="10"
                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("date"+i, "")) %>"
                               readonly @oscar.formDB dbType="date"/> <img src="<%= request.getContextPath() %>/images/cal.gif"
                                                                           id="date<%=i %>_cal"></td>
                    <td><input type="text" name="inr<%=i %>" style="width: 100%"
                               size="6" maxlength="6" value="<%= SafeEncode.forHtmlAttribute(props.getProperty("inr"+i, "")) %>"
                               @oscar.formDB/></td>
                    <td><input type="text" name="wason<%=i %>" style="width: 100%"
                               size="10" maxlength="20"
                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("wason"+i, "")) %>" @oscar.formDB/></td>
                    <td><input type="text" name="changeto<%=i %>"
                               style="width: 100%" size="10" maxlength="20"
                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("changeto"+i, "")) %>" @oscar.formDB/>
                    </td>
                    <td><input type="text" name="repeat<%=i %>" id="repeat<%=i %>"
                               size="10" maxlength="10"
                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("repeat"+i, "")) %>" @oscar.formDB
                               dbType="date"/> <img src="<%= request.getContextPath() %>/images/cal.gif" id="repeat<%=i %>_cal">
                    </td>
                    <td><input type="checkbox" name="notified<%=i %>"
                            <%= props.getProperty("notified" + i, "") %> @oscar.formDB
                               dbType="tinyint(1)"/></td>
                    <td><input type="text" name="bill<%=i %>" style="width: 100%"
                               size="10" maxlength="20"
                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("bill"+i, "")) %>" @oscar.formDB/></td>
                </tr>
                <% } %>

            </table>
        </center>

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
                          onclick="javascript:return onExit();"/>
                    <!-- input type="submit" value="<fmt:message key="global.btnPrint"/>" onclick="javascript:return onPrint();return false()"/ -->
                    <input type="button" value="<fmt:message key='global.btnPrint'/>"
                           onclick="javascript:window.print();return false;"/></td>
            </tr>
        </table>

    </form>
    <br>
    <br>
    <br>
    <br>
    <br>
    <br>
    <script type="text/javascript">
        Calendar.setup({
            inputField: "dateStart",
            ifFormat: "%d/%m/%Y",
            showsTime: false,
            button: "dateStart_cal",
            singleClick: true,
            step: 1
        });
        <%  for(int i=1; i<21; i++) { %>
        Calendar.setup({
            inputField: "date<%=i %>",
            ifFormat: "%d/%m/%Y",
            showsTime: false,
            button: "date<%=i %>_cal",
            singleClick: true,
            step: 1
        });
        <% } %>
        <%  for(int i=1; i<21; i++) { %>
        Calendar.setup({
            inputField: "repeat<%=i %>",
            ifFormat: "%d/%m/%Y",
            showsTime: false,
            button: "repeat<%=i %>_cal",
            singleClick: true,
            step: 1
        });
        <% } %>
    </script>
    </body>
</html>
