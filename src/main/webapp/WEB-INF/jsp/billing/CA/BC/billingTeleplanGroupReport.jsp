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

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.billing,_billing" rights="r"
                   reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin.billing&type=_billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    String user_no = (String) session.getAttribute("user");
%>

<%@ page import="java.util.*, java.sql.*, io.github.carlos_emr.carlos.util.*,io.github.carlos_emr.*" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ include file="/WEB-INF/jsp/admin/dbconnection.jsp" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.model.BillActivity" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao" %>
<%@page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.SxmlMisc" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewBillingTeleplanGroupReport2Action" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    BillActivityDao billActivityDao = SpringUtils.getBean(BillActivityDao.class);
    BcTeleplanAccessValidator.Scope teleplanScope =
            (BcTeleplanAccessValidator.Scope) request.getAttribute(ViewBillingTeleplanGroupReport2Action.SCOPE_ATTRIBUTE);
    if (teleplanScope == null) {
        teleplanScope = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of(), java.util.Set.of());
    }
    BcTeleplanAccessValidator.Scope generateScope =
            (BcTeleplanAccessValidator.Scope) request.getAttribute(ViewBillingTeleplanGroupReport2Action.GENERATE_SCOPE_ATTRIBUTE);
    if (generateScope == null) {
        generateScope = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of(), java.util.Set.of());
    }
    boolean canGenerateAll = Boolean.TRUE.equals(
            request.getAttribute(ViewBillingTeleplanGroupReport2Action.CAN_GENERATE_ALL_ATTRIBUTE));
%>
<%
    GregorianCalendar now = new GregorianCalendar();
    int curYear = now.get(Calendar.YEAR);
    int curMonth = (now.get(Calendar.MONTH) + 1);
    int curDay = now.get(Calendar.DAY_OF_MONTH);
    String nowDate = String.valueOf(curYear) + "/" + String.valueOf(curMonth) + "/" + String.valueOf(curDay) + " " + now.get(Calendar.HOUR_OF_DAY) + ":" + now.get(Calendar.MINUTE) + ":" + now.get(Calendar.SECOND);

    String[] yearArray = new String[5];
    String thisyear = (request.getParameter("year") == null || request.getParameter("year").compareTo("") == 0) ? String.valueOf(curYear) : request.getParameter("year");

    String yearColor = "";
    yearArray[0] = String.valueOf(curYear);
    yearArray[1] = String.valueOf(curYear - 1);
    yearArray[2] = String.valueOf(curYear - 2);
    yearArray[3] = String.valueOf(curYear - 3);
    yearArray[4] = String.valueOf(curYear - 4);

    if (thisyear.compareTo(yearArray[0]) == 0) yearColor = "#B1D3EF";
    if (thisyear.compareTo(yearArray[1]) == 0) yearColor = "#BBBBBB";
    if (thisyear.compareTo(yearArray[2]) == 0) yearColor = "#CCCCCC";
    if (thisyear.compareTo(yearArray[3]) == 0) yearColor = "#DDDDDD";
    if (thisyear.compareTo(yearArray[4]) == 0) yearColor = "#EEEEEE";

    String monthCode = "";
    if (curMonth == 1) monthCode = "A";
    if (curMonth == 2) monthCode = "B";
    if (curMonth == 3) monthCode = "C";
    if (curMonth == 4) monthCode = "D";
    if (curMonth == 5) monthCode = "E";
    if (curMonth == 6) monthCode = "F";
    if (curMonth == 7) monthCode = "G";
    if (curMonth == 8) monthCode = "H";
    if (curMonth == 9) monthCode = "I";
    if (curMonth == 10) monthCode = "J";
    if (curMonth == 11) monthCode = "K";
    if (curMonth == 12) monthCode = "L";
%>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>Billing Report</title>
    <script language="JavaScript">


        var checkSubmitFlg = false;

        function checkSubmit() {
            if (checkSubmitFlg == true) {
                return false;
            }
            checkSubmitFlg = true;
            document.forms[0].Submit.disabled = true;
            return true;
        }

        function findObj(n, d) { //v4.0
            var p, i, x;
            if (!d) d = document;
            if ((p = n.indexOf("?")) > 0 && parent.frames.length) {
                d = parent.frames[n.substring(p + 1)].document;
                n = n.substring(0, p);
            }
            if (!(x = d[n]) && d.all) x = d.all[n];
            for (i = 0; !x && i < d.forms.length; i++) x = d.forms[i][n];
            for (i = 0; !x && d.layers && i < d.layers.length; i++) x = findObj(n, d.layers[i].document);
            if (!x && document.getElementById) x = document.getElementById(n);
            return x;
        }

        function showHideLayers() { //v3.0
            var i, p, v, obj, args = showHideLayers.arguments;
            for (i = 0; i < (args.length - 2); i += 3) {
                if ((obj = findObj(args[i])) != null) {
                    v = args[i + 2];
                    if (obj.style) {
                        obj = obj.style;
                        v = (v == 'show') ? 'visible' : (v = 'hide') ? 'hidden' : v;
                    }
                    obj.visibility = v;
                }
            }
        }

        //-->
    </script>
</head>

<body bgcolor="#FFFFFF" text="#000000">
<div id="Layer1"
     style="position: absolute; left: 90px; top: 35px; width: 0px; height: 12px; z-index: 1"></div>
<div id="Layer2"
     style="position: absolute; left: 45px; top: 61px; width: 129px; height: 123px; z-index: 2; background-color: #EEEEFF; layer-background-color: #6666FF; border: 1px none #000000; visibility: hidden;">
    <table width="100%" border="0" cellspacing="0" cellpadding="0">
        <tr bgcolor="#DDDDEE">
            <td align='CENTER'><font size="2"
                                     face="Tahoma, Geneva, Arial, Helvetica, san-serif"><strong>Last
                5 Years</strong></font></td>
        </tr>
        <% for (int i = 0; i < 5; i++) { %>
        <tr>
            <td align='CENTER'><font size="2"
                                     face="Tahoma, Geneva, Arial, Helvetica, san-serif"><a
                    href="<%= request.getContextPath() %>/billing/CA/BC/ViewBillingTeleplanGroupReport?year=<%=yearArray[i]%>">YEAR
                <%=yearArray[i]%>
            </a></font></td>
        </tr>
        <% } %>
    </table>
</div>
<table border="0" cellspacing="0" cellpadding="0" width="100%"
       onLoad="setfocus()" rightmargin="0" topmargin="0" leftmargin="0">
    <tr bgcolor="#486ebd">
        <th align='LEFT'><input type='button' name='print' value='Print'
                                onClick='window.print()'></th>
        <th align='CENTER'><font face="Arial, Helvetica, sans-serif"
                                 color="#FFFFFF"> Teleplan Group Report - <carlos:encode value='<%= thisyear %>' context="html"/>
        </font></th>
        <th align='RIGHT'><input type='button' name='close' value='Close'
                                 onClick='window.close()'></th>
    </tr>
</table>


<table width="100%" border="0" bgcolor="#E6F0F7">
    <form name="form1" method="post" action="<%= request.getContextPath() %>/billing/CA/BC/ViewGenTeleplanGroupReport"
          onsubmit="return checkSubmit();">
        <tr>
            <td width="220"><b><font face="Arial, Helvetica, sans-serif"
                                     size="2" color="#003366"><a href="#"
                                                                 onClick="showHideLayers('Layer2','','show');">Show
                Archive</a> </font></b></td>
            <td width="220"><b><font face="Arial, Helvetica, sans-serif"
                                     size="2" color="#003366">Select provider </font></b></td>
            <td width="254"><b><font face="Arial, Helvetica, sans-serif"
                                     size="2" color="#003366"> <select name="providers">
                <% if (canGenerateAll) { %>
                <option value="all">All Providers</option>
                <% } %>
                <%
                    String proFirst = "";
                    String proLast = "";
                    String proOHIP = "";
                    String specialty_code;
                    String billinggroup_no;
                    int Count = 0;
                    for (Provider p : providerDao.getActiveProviders()) {
                        // Offer only practitioner numbers the generator accepts for this caller.
                        if (p.getOhipNo() != null && !p.getOhipNo().isEmpty()
                                && generateScope.permitsOhipNo(p.getOhipNo())) {
                            proFirst = p.getFirstName();
                            proLast = p.getLastName();
                            proOHIP = p.getOhipNo();
                            billinggroup_no = p.getBillingNo();//SxmlMisc.getXmlContent(rslocal.getString("comments"),"<xml_p_billinggroup_no>","</xml_p_billinggroup_no>");
                            specialty_code = SxmlMisc.getXmlContent(p.getComments(), "<xml_p_specialty_code>", "</xml_p_specialty_code>");
                %>
                <option value="<carlos:encode value='<%= StringUtils.noNull(proOHIP) %>' context="htmlAttribute"/>,<carlos:encode value='<%= StringUtils.noNull(specialty_code) %>' context="htmlAttribute"/>|<carlos:encode value='<%= StringUtils.noNull(billinggroup_no) %>' context="htmlAttribute"/>"><carlos:encode value='<%= StringUtils.noNull(proLast) %>' context="html"/>,<carlos:encode value='<%= StringUtils.noNull(proFirst) %>' context="html"/>
                </option>
                <%

                        }
                    }
                %>
            </select> </font></b></td>
            <td width="181"><b><!--<font face="Arial, Helvetica, sans-serif" size="2">Select
        billing center</font>--></b></td>
            <td width="254"><font face="Arial, Helvetica, sans-serif"
                                  size="2"> <!--   <select name="billcenter">


 </select>--></td>
            <td width="277"><font color="#003366"> <input
                    type="submit" name="Submit" value="Create Report"> <input
                    type="hidden" name="monthCode" value="<carlos:encode value='<%= monthCode %>' context="htmlAttribute"/>"> <input
                    type="hidden" name="verCode" value="V03"> <input
                    type="hidden" name="curUser" value="<carlos:encode value='<%= StringUtils.noNull(user_no) %>' context="htmlAttribute"/>"> <input
                    type="hidden" name="curDate" value="<carlos:encode value='<%= nowDate %>' context="htmlAttribute"/>"> </font></td>
        </tr>
        <tr>
            <td colspan="4"><font color="#003366"> <b><font
                    face="Arial, Helvetica, sans-serif" size="2"></font></b> <font
                    face="Arial, Helvetica, sans-serif" size="2"> </font> </font> <font
                    color="#003366"> <b><font
                    face="Arial, Helvetica, sans-serif" size="2"></font></b> <font
                    face="Arial, Helvetica, sans-serif" size="2"> </font> </font></td>
        </tr>
    </form>
</table>
<table width="100%" border="1" cellspacing="0" cellpadding="0">
    <tr bgcolor="<%=yearColor%>">
        <td colspan="6"><font face="Arial, Helvetica, sans-serif"
                              size="2" color="#003366"> <b>Activity List </b></font></td>
    </tr>
    <tr bgcolor="<%=yearColor%>">
        <th width="12%"><font face="Arial, Helvetica, sans-serif"
                              size="2" color="#003366">Provider</font></th>
        <th width="14%"><font face="Arial, Helvetica, sans-serif"
                              size="2" color="#003366">Group Number</font></th>
        <th width="20%"><font face="Arial, Helvetica, sans-serif"
                              size="2" color="#003366">Creation Date </font></th>
        <th width="15%"><font face="Arial, Helvetica, sans-serif"
                              size="2" color="#003366">Claims/Records</font></th>
        <th width="15%"><font face="Arial, Helvetica, sans-serif"
                              size="2" color="blue">MSP Filename</font></th>
        <th><font face="Arial, Helvetica, sans-serif" size="2"
                  color="#003366">HTML Filename</font></th>
    </tr>

    <%
        String pro_ohip = "", pro_group = "", updatedate = "", cr = "", oFile = "", hFile = "";
        String strToday = UtilDateUtilities.DateToString(new java.util.Date(), "yyyy-MM-dd");


        List<BillActivity> bas = billActivityDao.findCurrentByDateRange(ConversionUtils.fromDateString(thisyear + "-01-01 00:00:00"), ConversionUtils.fromDateString(thisyear + "-12-31 23:59:59"));
        // Each link uses the download action's own decision; a shared MSP file is looked up once.
        Map<String, List<BillActivity>> currentByFilename = new HashMap<String, List<BillActivity>>();
        java.util.function.Function<String, List<BillActivity>> currentBatches =
                name -> currentByFilename.computeIfAbsent(name, billActivityDao::findCurrentByFilename);

        for (BillActivity ba : bas) {
            oFile = ba.getOhipFilename();
            hFile = ba.getHtmlFilename();
            // Decide each file independently: in a multi-provider batch the shared MSP file can be out
            // of scope while this provider's own HTML report is still downloadable.
            boolean mspPermitted = BcTeleplanAccessValidator.permitsListedDownload(
                    oFile, BcTeleplanAccessValidator.ReportType.MSP, currentBatches, teleplanScope);
            boolean htmlPermitted = BcTeleplanAccessValidator.permitsListedDownload(
                    hFile, BcTeleplanAccessValidator.ReportType.HTML, currentBatches, teleplanScope);
            if (!mspPermitted && !htmlPermitted) {
                continue;
            }
            pro_ohip = ba.getProviderOhipNo();
            pro_group = ba.getGroupNo();
            updatedate = ConversionUtils.toTimestampString(ba.getUpdateDateTime());
            cr = ba.getClaimRecord();
    %>

    <tr
            bgcolor="<%=updatedate.startsWith(strToday)? "#E6F0F7" : yearColor %>"
            align="center">
        <td><font face="Arial, Helvetica, sans-serif" size="2"
                  color="#003366"><carlos:encode value='<%= pro_ohip %>' context="html"/>
        </font></td>
        <td><font face="Arial, Helvetica, sans-serif" size="2"
                  color="#003366"><carlos:encode value='<%= pro_group %>' context="html"/>
        </font></td>
        <td><font face="Arial, Helvetica, sans-serif" size="2"
                  color="#003366"><carlos:encode value='<%= updatedate %>' context="html"/>
        </font></td>
        <td><font face="Arial, Helvetica, sans-serif" size="2"
                  color="#003366"><carlos:encode value='<%= cr %>' context="html"/>
        </font><font
                face="Arial, Helvetica, sans-serif" size="2" color="#003366"></font></td>
        <td><font face="Arial, Helvetica, sans-serif" size="2"
                  color="#003366"><% if (mspPermitted) { %><a
                href="<%= request.getContextPath() %>/billing/CA/BC/DownloadBilling?filename=<carlos:encode value='<%= oFile %>' context="uriComponent"/>&amp;type=msp"
                target="_blank"><carlos:encode value='<%= oFile %>' context="html"/>
        </a><% } else { %><span title="Shared claim file outside your billing scope">&mdash;</span><% } %></font></td>
        <td><font face="Arial, Helvetica, sans-serif" size="2"
                  color="#003366"><% if (htmlPermitted) { %><a
                href="<%= request.getContextPath() %>/billing/CA/BC/DownloadBilling?filename=<carlos:encode value='<%= hFile %>' context="uriComponent"/>&amp;type=html"
                target="_blank"><carlos:encode value='<%= hFile %>' context="html"/>
        </a><% } else { %><span title="Report outside your billing scope">&mdash;</span><% } %></font></td>
    </tr>
    <%
        }
    %>
</table>
</body>
</html>
