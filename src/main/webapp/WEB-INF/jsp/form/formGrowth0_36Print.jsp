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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<fmt:setBundle basename="oscarResources"/>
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

<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" import="java.util.*" %>
<%@ page import="org.apache.commons.lang3.StringUtils" %>
<%
    int nS = 1;
    int nE = 10;
    int n = 1;
    if (request.getParameter("print") != null) {
        if ("1".equals(request.getParameter("print"))) {
        } else if ("2".equals(request.getParameter("print"))) {
            n = 2;
            nS = 1 + (n - 1) * nE;
            nE = nS + nE - 1;
        } else if ("3".equals(request.getParameter("print"))) {
            n = 3;
            nS = 1 + (n - 1) * nE;
            nE = nS + nE - 1;
        } else if ("4".equals(request.getParameter("print"))) {
            n = 4;
            nS = 1 + (n - 1) * nE;
            nE = nS + nE - 1;
        } else if ("5".equals(request.getParameter("print"))) {
            n = 5;
            nS = 1 + (n - 1) * nE;
            nE = nS + nE - 1;
        } else if ("6".equals(request.getParameter("print"))) {
            n = 6;
            nS = 1 + (n - 1) * nE;
            nE = nS + nE - 1;
        } else if ("15".equals(request.getParameter("print"))) { // for 1-5
            n = 1;
            nS = 1;
            nE = 5;
        } else if ("25".equals(request.getParameter("print"))) { // for 6-10
            n = 2;
            nS = 6;
            nE = 10;
        } else if ("35".equals(request.getParameter("print"))) {
            n = 3;
            nS = 11;
            nE = 15;
        } else if ("45".equals(request.getParameter("print"))) {
            n = 4;
            nS = 16;
            nE = 20;
        }
    }

    String[] cfgGraphic = null;
    if (request.getParameterValues("__cfgGraphicFile") != null) {
        cfgGraphic = request.getParameterValues("__cfgGraphicFile");
    }

    //response.sendRedirect(request.getContextPath() + "/form/createpdf");
%>
<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Strict//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd">
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title><fmt:message key="form.growth0_36.title"/></title>
    <script type="text/javascript" language="JavaScript">
        function go() {
            if (document.all) {
                <% if(cfgGraphic.length>1) {%>
                <c:set var="__enc_1"><carlos:encode value='<%= cfgGraphic[0] %>' context="uriComponent"/></c:set>
                <c:set var="__enc_2"><carlos:encode value='<%= cfgGraphic[1] %>' context="uriComponent"/></c:set>
                document.all.growth.action = "<%= request.getContextPath() %>/form/createpdf?__cfgGraphicFile=<carlos:encode value='${__enc_1}' context="javaScript"/>&__cfgGraphicFile=<carlos:encode value='${__enc_2}' context="javaScript"/>";
                <% }else{%>
                <c:set var="__enc_3"><carlos:encode value='<%= StringUtils.defaultString(request.getParameter("__cfgGraphicFile")) %>' context="uriComponent"/></c:set>
                document.all.growth.action = "<%= request.getContextPath() %>/form/createpdf?__cfgGraphicFile=<carlos:encode value='${__enc_3}' context="javaScript"/>";
                <% }%>
                document.all.growth.submit();
            } else {
                <% if(cfgGraphic.length>1) {%>
                <c:set var="__enc_4"><carlos:encode value='<%= cfgGraphic[0] %>' context="uriComponent"/></c:set>
                <c:set var="__enc_5"><carlos:encode value='<%= cfgGraphic[1] %>' context="uriComponent"/></c:set>
                document.getElementById('growth').action = "<%= request.getContextPath() %>/form/createpdf?__cfgGraphicFile=<carlos:encode value='${__enc_4}' context="javaScript"/>&__cfgGraphicFile=<carlos:encode value='${__enc_5}' context="javaScript"/>";
                <% }else{%>
                <c:set var="__enc_6"><carlos:encode value='<%= StringUtils.defaultString(request.getParameter("__cfgGraphicFile")) %>' context="uriComponent"/></c:set>
                document.getElementById('growth').action = "<%= request.getContextPath() %>/form/createpdf?__cfgGraphicFile=<carlos:encode value='${__enc_6}' context="javaScript"/>";
                <%                 
}%>
                document.getElementById('growth').submit();
            }
//	        document.growth.action="<%= request.getContextPath() %>/form/createpdf";
//	        document.growth.submit();
        }
    </script>
</head>
<body onload='window.setTimeout("go()",1000);'>
<form id="growth" name="growth" action="<%= request.getContextPath() %>/form/createpdf" method="post">
    <%
        Properties prop = new Properties();
        for (Enumeration e = request.getParameterNames(); e.hasMoreElements(); ) {
            String temp = e.nextElement().toString();
            if ("submit".equals(temp) || "__cfgGraphicFile".equals(temp)) continue;
            if (temp.matches("date_\\d+|age_\\d+|length_\\d+|weight_\\d+|comment_\\d+|headCirc_\\d+")) {
                prop.setProperty(temp, request.getParameter(temp));
                continue;
            }
    %>
    <input type="hidden" name="<carlos:encode value='<%= temp %>' context="htmlAttribute"/>"
           value="<carlos:encode value='<%= request.getParameter(temp) %>' context="htmlAttribute"/>"/><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
    <%
        }
    %>
    <%
        for (Enumeration e = prop.propertyNames(); e.hasMoreElements(); ) {
            String temp = e.nextElement().toString();
            String[] str = temp.split("date_|age_|length_|weight_|comment_|headCirc_");
            int nC = Integer.parseInt(str[1]);
            if (nC >= nS && nC <= nE) {
                // swap: set tempName = 1 - 7
                nC = nC - ((n - 1) * (nE - nS + 1));
                String newName = temp.substring(0, temp.indexOf("_") + 1) + nC;
                String newValue = prop.getProperty(temp, "");
                // 1-7 change to nS-nE
                String baseName = temp;
                String baseValue = prop.getProperty(newName, "");
                prop.setProperty(newName, newValue);
                prop.setProperty(baseName, baseValue);
            }
        }

        for (Enumeration e = prop.propertyNames(); e.hasMoreElements(); ) {
            String temp = e.nextElement().toString();
    %>
    <input type="hidden" name="<carlos:encode value='<%= temp %>' context="htmlAttribute"/>"
           value="<carlos:encode value='<%= prop.getProperty(temp, "") %>' context="htmlAttribute"/>"/>
    <%
        }
    %>
    <!--input type="submit" value="<fmt:message key="global.save"/>" onclick="go()" style="width: 120px;"/-->
    One second ......
</form>
</body>
</html>
