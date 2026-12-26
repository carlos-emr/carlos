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

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.billing,_admin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ page import="java.math.*, java.util.*, java.sql.*" %>
<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao" %>
<%@page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<fmt:setBundle basename="oscarResources"/>

<%
    TeleplanS00Dao teleplanS00Dao = SpringUtils.getBean(TeleplanS00Dao.class);
%>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/billing/billing.css">
    <title>Teleplan Reconcilliation - <fmt:message key="billing.bc.remittance.paidWithExplanation"/></title>
    <script language="JavaScript">

        function popupPage(vheight, vwidth, varpage) { //open a new popup window
            var page = "" + varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
            var popup = window.open(page, "attachment", windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
                popup.focus();
            }
        }
    </script>
</head>

<body bgcolor="#EBF4F5" text="#000000" leftmargin="0" topmargin="0"
      marginwidth="0" marginheight="0">

<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#486ebd">
        <th align='LEFT'><input type='button' name='print' value='Print'
                                onClick='window.print()'></th>
        <th align='CENTER'><font face="Arial, Helvetica, sans-serif"
                                 color="#FFFFFF">Teleplan Reconcilliation - <fmt:message key="billing.bc.remittance.paidWithExplanation"/></font></th>
        <th align='RIGHT'><input type='button' name='close' value='Close'
                                 onClick='window.close()'></th>
    </tr>
</table>
<%
    GregorianCalendar now = new GregorianCalendar();
    int curYear = now.get(Calendar.YEAR);
    int curMonth = (now.get(Calendar.MONTH) + 1);
    int curDay = now.get(Calendar.DAY_OF_MONTH);

    String nowDate = String.valueOf(curYear) + "/" + String.valueOf(curMonth) + "/" + String.valueOf(curDay);
%>

<% String raNo = "", flag = "", plast = "", pfirst = "", pohipno = "", proNo = "";
    String filepath = "", filename = "", header = "", headerCount = "", total = "", paymentdate = "", payable = "", totalStatus = "", deposit = ""; //request.getParameter("filename");
    String transactiontype = "", providerno = "", specialty = "", account = "", patient_last = "", patient_first = "", provincecode = "", hin = "", ver = "", billtype = "", location = "";
    String servicedate = "", serviceno = "", servicecode = "", amountsubmit = "", amountpay = "", amountpaysign = "", explain = "", error = "";
    String proFirst = "", proLast = "", demoFirst = "", demoLast = "", apptDate = "", apptTime = "", checkAccount = "";


    proNo = request.getParameter("proNo");
    raNo = request.getParameter("rano");
    if (raNo.compareTo("") == 0 || raNo == null) {
        flag = "0";
    } else { %>
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#333333">
        <th align='CENTRE'>
            <form action="<%= request.getContextPath() %>/billing/CA/BC/ViewGenTAS00"><input type="hidden" name="rano"
                                               value="<carlos:encode value='<%= StringUtils.noNull(raNo) %>' context="htmlAttribute"/>"> <select name="proNo">
                <option value="all" <%=proNo.equals("all") ? "selected" : ""%>>All
                    Providers
                </option>

                <%
                    ResultSet rsdemo3 = null;
                    ResultSet rsdemo2 = null;
                    for (Object[] result : teleplanS00Dao.search_taprovider(Integer.parseInt(raNo))) {

                        pohipno = (String) result[0];
                        plast = (String) result[1];
                        pfirst = (String) result[2];
                %>
                <option value="<carlos:encode value='<%= StringUtils.noNull(pohipno) %>' context="htmlAttribute"/>" <%=proNo.equals(pohipno) ? "selected" : ""%>><carlos:encode value='<%= StringUtils.noNull(plast) %>' context="html"/>,<carlos:encode value='<%= StringUtils.noNull(pfirst) %>' context="html"/>
                </option>
                <% } %>
            </select> <input type=submit name=submit value=Generate></form>
        </th>
    </tr>
</table>


<% if (proNo.compareTo("") == 0 || proNo.compareTo("all") == 0 || proNo == null) {
    proNo = "%";
}%>
<table width="100%" border="1" cellspacing="0" cellpadding="0"
       bgcolor="#EFEFEF">
    <form>
        <tr>
            <td width="5%" height="16">Office No</td>
            <td width="5%" height="16">Practitioner</td>
            <td width="5%" height="16">Service Code</td>
            <td width="5%" height="16" alight="right">Billed Amount</td>
            <td width="5%" height="16" align="right">Paid Amount</td>
            <td width="2%" height="16">EP1</td>
            <td width="2%" height="16">EP2</td>
            <td width="2%" height="16">EP3</td>
            <td width="2%" height="16">AJC1</td>
            <td width="5%" height="16">AJA1</td>
            <td width="2%" height="16">AJC2</td>
            <td width="5%" height="16">AJA2</td>
            <td width="2%" height="16">AJC3</td>
            <td width="5%" height="16">AJA3</td>
            <td width="2%" height="16">AJC4</td>
            <td width="5%" height="16">AJA4</td>
            <td width="2%" height="16">AJC5</td>
            <td width="5%" height="16">AJA5</td>
            <td width="2%" height="16">AJC6</td>
            <td width="5%" height="16">AJA6</td>
            <td width="2%" height="16">AJC7</td>
            <td width="5%" height="16">AJA7</td>
            <td width="10%" height="16">Status</td>
        </tr>
            <% String[] param = new String[3];
                      
              String[] param0 = new String[2];
              
              for(TeleplanS00 result : teleplanS00Dao.search_taS00(Integer.parseInt(raNo), "S01", proNo)) {
             
                 account = result.getOfficeNo();
                 // A transferred S00 folio belongs to the previous data centre, even when numeric.
                 boolean officeNoLinked = result.getOfficeNo() != null && result.getOfficeNo().matches("\\d+")
                         && !"S00".equals(result.getS00Type());

          %>
        <c:set var="__enc_1"><carlos:encode value='<%= StringUtils.noNull(result.getOfficeNo()) %>' context="uriComponent"/></c:set>
        <tr>
            <td width="5%" height="16"><% if (officeNoLinked) { %><a
                    href="javascript: popupPage(700,750,'<%= request.getContextPath() %>/billing/CA/BC/reprocessBill?billingmaster_no=<carlos:encode value='${__enc_1}' context="javaScriptAttribute"/>')"><% } %><carlos:encode value='<%= StringUtils.noNull(result.getOfficeNo()) %>' context="html"/>
            <% if (officeNoLinked) { %></a><% } %>&nbsp;
            </td>
            <td width="5%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getPractitionerNo()) %>' context="html"/>&nbsp;
            </td>
            <td width="5%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getBillFeeSchedule()) %>' context="html"/>&nbsp;
            </td>
            <td width="5%" height="16" align="right"><carlos:encode value='<%= moneyFormat(result.getBillAmount()) %>' context="html"/>&nbsp;
            </td>
            <td width="5%" height="16" align=right><carlos:encode value='<%= moneyFormat(result.getPaidAmount()) %>' context="html"/>
            </td>
            <td width="2%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getExp1()) %>' context="html"/>&nbsp;
            </td>
            <td width="2%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getExp2()) %>' context="html"/>&nbsp;
            </td>
            <td width="2%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getExp3()) %>' context="html"/>&nbsp;
            </td>
            <td width="2%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getAjc1()) %>' context="html"/>&nbsp;
            </td>
            <td width="5%" height="16"><carlos:encode value='<%= moneyFormat(result.getAja1()) %>' context="html"/>&nbsp;
            </td>
            <td width="2%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getAjc2()) %>' context="html"/>&nbsp;
            </td>
            <td width="5%" height="16"><carlos:encode value='<%= moneyFormat(result.getAja2()) %>' context="html"/>&nbsp;
            </td>
            <td width="2%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getAjc3()) %>' context="html"/>&nbsp;
            </td>
            <td width="5%" height="16"><carlos:encode value='<%= moneyFormat(result.getAja3()) %>' context="html"/>&nbsp;
            </td>
            <td width="2%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getAjc4()) %>' context="html"/>&nbsp;
            </td>
            <td width="5%" height="16"><carlos:encode value='<%= moneyFormat(result.getAja4()) %>' context="html"/>&nbsp;
            </td>
            <td width="2%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getAjc5()) %>' context="html"/>&nbsp;
            </td>
            <td width="5%" height="16"><carlos:encode value='<%= moneyFormat(result.getAja5()) %>' context="html"/>&nbsp;
            </td>
            <td width="2%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getAjc6()) %>' context="html"/>&nbsp;
            </td>
            <td width="5%" height="16"><carlos:encode value='<%= moneyFormat(result.getAja6()) %>' context="html"/>&nbsp;
            </td>
            <td width="2%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getAjc7()) %>' context="html"/>&nbsp;
            </td>
            <%-- <td width="5%" height="16"><e:forHtmlContent value='<%= moneyFormat(result.getAja7()) %>' />&nbsp; </td> --%>
            <td width="5%" height="16"><carlos:encode value='<%= StringUtils.noNull(result.getS00Type()) %>' context="html"/>&nbsp;
            </td>
            <td width="5%" height="16"
                align=right><%=String.valueOf(result.getLineCode()).compareTo("P") == 0 ? "Paid as billed" : String.valueOf(result.getLineCode()).compareTo("R") == 0 ? "Refusal" : String.valueOf(result.getLineCode()).compareTo("H") == 0 ? "Recycle" : ""%>
            </td>
        </tr>
            <% }
       
            
      }%>


</table>


</body>
</html>
<%!

    //convert from COBOL format. See Teleplan 4.3 manual section 1.15
    String convertSignage(String val) {
        String ret = val;

        if (val != null && val.matches(".*[\\}JKLMNOPQR]$")) {

            ret = "-" + val.substring(0, val.length() - 1);

            String lastChar = val.charAt(val.length() - 1) + "";

            if ("}".equals(lastChar)) {
                ret += "0";
            } else if ("J".equals(lastChar)) {
                ret += "1";
            } else if ("K".equals(lastChar)) {
                ret += "2";
            } else if ("L".equals(lastChar)) {
                ret += "3";
            } else if ("M".equals(lastChar)) {
                ret += "4";
            } else if ("N".equals(lastChar)) {
                ret += "5";
            } else if ("O".equals(lastChar)) {
                ret += "6";
            } else if ("P".equals(lastChar)) {
                ret += "7";
            } else if ("Q".equals(lastChar)) {
                ret += "8";
            } else if ("R".equals(lastChar)) {
                ret += "9";
            }

        }

        return ret;
    }

    String moneyFormat(String str) {
        String moneyStr = "0.00";
        str = convertSignage(str);

        if (str != null && !str.isEmpty()) {
            try {
                moneyStr = new java.math.BigDecimal(str).movePointLeft(2).toString();
            } catch (NumberFormatException moneyException) {
                MiscUtils.getLogger().error("Error could not convert " + str + "into big decimal", moneyException);
                moneyStr = str;
            }
        }

        return moneyStr;
    }
%>
