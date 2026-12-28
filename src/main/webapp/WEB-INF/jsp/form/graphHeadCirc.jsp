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

<%@ page
        import="io.github.carlos_emr.carlos.form.*, io.github.carlos_emr.carlos.util.*, java.util.Date" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRourkeRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecordFactory" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>


<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title>Head Circumference Graph</title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <link rel="stylesheet" type="text/css" media="screen"
              href="form/rourkeStyle.css">
        <link rel="stylesheet" type="text/css" media="print" href="${pageContext.request.contextPath}/form/print.css">
    </head>

    <% 
        /* There will be a whole bunch of logic here to determine which graph I should display, based on sex, and either hc or height */
        String formClass = "Rourke";
        String formLink = "formrourke1.jsp";

        int demoNo = Integer.parseInt(request.getParameter("demographic_no"));
        int formId = Integer.parseInt(request.getParameter("formId"));
        FrmRecord rec = (new FrmRecordFactory()).factory(formClass);
        java.util.Properties props = ((FrmRourkeRecord) rec).getGraph(demoNo, formId);

        String red = "form/graphics/redMark.gif";
        String blue = "form/graphics/blueMark.gif";
        String chart = ((FrmRourkeRecord) rec).isFemale(demoNo) == true ? "form/graphics/girlHeadCirc36m.jpg" : "form/graphics/boyHeadCirc36m.jpg";
    %>

    <%! double age(String dob, String today) {
        double age = -1;

        try {
            Date tToday = UtilDateUtilities.StringToDate(today, "yyyy/MM/dd");
            Date tDob = (UtilDateUtilities.StringToDate(dob, "yyyy/MM/dd"));

            age = (tToday.getTime() - tDob.getTime()) / (1000 * 3600 * 24);
            age = age / 30.4375; // the approximate number of days in a month
        } catch (Exception ex) {
        }
        return age;
    }
    %>

    <script language="JavaScript" type="text/javascript">
        <!--


        var ageZeroLine = 0.1665;
        var ageShift = 16.42;
        var hcThirtyLine = 0.5475;
        var hcShift = 22.35;
        var lengthFiftyLine = 0.219;
        var lengthShift = 9.855;
        var wOneLine = 0.841;
        var weightShift = 26.85;

        function addControl(controlString) {
            var anchor = document.anchors[0];
            anchor.innerHTML = anchor.innerHTML + controlString;
        }

        /** The text of the record as HTML, because the labels are written into the page as HTML. */
        function asHtml(text) {
            return String(text).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
        }

        function fPercent(x, y, name) {
            var s = '<div ID="top" style="position:absolute; z-index:2; visibility:visible; left:' + x + '%; top:' + y + '%;">'
                + asHtml(name)
                + '</div>';
            addControl(s);
        }

        /* month requires the childs age in months,
            length requires the childs weight in kg
        */
        function fWeight(length, weight, name) {
            var w = document.chart.width;
            var h = document.chart.height;
            var xShift = lengthFiftyLine * w;
            var yShift = wOneLine * h;
            x = eval(xShift + ((length - 50) * lengthShift));
            y = eval(yShift + ((1 - weight) * weightShift));

            var s = '<div ID="weight" STYLE="position:absolute; visibility:visible; left:' + x + 'px; top:' + y + 'px;"> '
                + name
                + '</div>';
            addControl(s);
        }

        /* month requires the child's age in months,
            hc requires the child's head circumference in cm
        */
        function fHeadCirc(month, hc, name) {
            var w = document.chart.width;
            var h = document.chart.height;
            var xShift = ageZeroLine * w;
            var yShift = hcThirtyLine * h;
            x = eval(xShift + (month * ageShift));
            y = eval(yShift + ((30 - hc) * hcShift));

            var s = '<div ID="hc" STYLE="position:absolute; visibility:visible; left:' + x + 'px; top:' + y + 'px;"> '
                + name
                + '</div>';
            addControl(s);
        }

        function size() {
            alert("size: " + document.chart.width);
        }

        function graphHC(age, hc) {
            // Age comes from the server as a number. Zero is the birth measurement.
            if (Number.isFinite(age) && hc !== "" && isInteger(hc)) {
                if ((hc >= 28) && (hc < 54) && (age >= 0) && (age < 38)) {
                    fHeadCirc(age, hc, "<img src='<%=red%>'>");
                }
            }
        }

        function graphWeight(length, w) {
            if ((w != "") && (length != "") && isInteger(w) && isInteger(length)) {
                if ((w > 0) && (w < 23) && (length > 44) && (length < 105)) {
                    fWeight(length, w, "<img src='<%=blue%>'>");
                }
            }
        }

        function isInteger(s) {
            var i;
            for (i = 0; i < s.length; i++) {
                // Check that current character is number.
                var c = s.charAt(i);
                if (c == ".") return true;
                if (((c < "0") || (c > "9"))) return false;
            }
            // All characters are numbers.
            return true;
        }

        function graphChart() {
            fPercent(65, 7.9, "<%=SafeEncode.forJavaScript(props.getProperty("pName", ""))%>");

            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("birthDate"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("headCirc", ""))%>");
            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("date1w"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("hc1w", ""))%>");
            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("date2w"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("hc2w", ""))%>");
            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("date1m"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("hc1m", ""))%>");
            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("date2m"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("hc2m", ""))%>");
            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("date4m"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("hc4m", ""))%>");
            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("date6m"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("hc6m", ""))%>");
            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("date9m"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("hc9m", ""))%>");
            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("date12m"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("hc12m", ""))%>");
            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("date18m"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("hc18m", ""))%>");
            graphHC(<%=age(props.getProperty("birthDate"),props.getProperty("date2y"))%>, "<%=SafeEncode.forJavaScript(props.getProperty("hc2y", ""))%>");

            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("length", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("birthWeight", ""))%>");
            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("ht1w", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("wt1w", ""))%>");
            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("ht2w", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("wt2w", ""))%>");
            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("ht1m", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("wt1m", ""))%>");
            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("ht2m", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("wt2m", ""))%>");
            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("ht4m", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("wt4m", ""))%>");
            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("ht6m", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("wt6m", ""))%>");
            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("ht9m", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("wt9m", ""))%>");
            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("ht12m", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("wt12m", ""))%>");
            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("ht18m", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("wt18m", ""))%>");
            graphWeight("<%=SafeEncode.forJavaScript(props.getProperty("ht2y", ""))%>", "<%=SafeEncode.forJavaScript(props.getProperty("wt2y", ""))%>");
        }

        //-->
    </SCRIPT>


    <body class="graph">
    <img name="chart" src="<%=chart%>" onLoad="javascript:graphChart();"
         border="0"
         style="position: absolute; width: 943px; z-index: 0; top: 0; left: 0;"/>
    <a name="ctls" id="ctls"></a>
    <span class="hidePrint" class="Header"> <input type="button"
                                                   value="print" onclick="javascript:window.print();"
                                                   style="position: relative; width: 100px;"/> <input type="button"
                                                                                                      value="exit"
                                                                                                      onclick="javascript: window.close();"
                                                                                                      style="position: relative; width: 100px;"/> </span>
    </body>
</html>
