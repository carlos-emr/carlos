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


<%@ page import="io.github.carlos_emr.carlos.utility.ScreenInput" %>
<%@ page
         errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="demographic.demographicprintdemographic.title"/></title>
        <style>
            .print-controls { position: fixed; top: 8px; right: 8px; z-index: 3; }
            .print-controls input { display: block; margin-bottom: 4px; }
            @media print {
                .print-controls { display: none; }
                body { background: white; }
            }
        </style>
        <script language="JavaScript">
            <!--


            //-->
        </script>
    </head>
    <body bgcolor="ivory" onLoad="setfocus()" topmargin="0" leftmargin="0"
          rightmargin="0">
    <%
        int left, top, height, gap;
        int[] copies = new int[5];
        try {
            left = Integer.parseInt(request.getParameter("left"));
            top = Integer.parseInt(request.getParameter("top"));
            height = Integer.parseInt(request.getParameter("height"));
            gap = Integer.parseInt(request.getParameter("gap"));
            for (int label = 1; label <= copies.length; label++) {
                if ("checked".equals(request.getParameter("label" + label + "checkbox"))) {
                    copies[label - 1] = Integer.parseInt(request.getParameter("label" + label + "no"));
                }
            }
        } catch (NumberFormatException invalid) {
            ScreenInput.badRequest(response, out, "Supply numeric left, top, height, gap and selected label counts.");
            return;
        }

        for (int i = 0; i < copies[0]; i++) {
    %>
    <div class="label-block"
         STYLE="position:absolute; visibility:visible; z-index:2; left:<%=left%>px; top:<%=top+i*(height+gap)%>px; width:400px; height:100px;">
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td><font face="Courier New, Courier, mono" size="2"><b><carlos:encode value='<%= StringUtils.noNull(request.getParameter("last_name")) %>' context="html"/>
                    ,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("first_name")) %>' context="html"/>
                </b><br>
                    &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("hin")) %>' context="html"/><br>
                    &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("dob")) %>' context="html"/>&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("sex")) %>' context="html"/><br>
                    <br>
                    <b><carlos:encode value='<%= StringUtils.noNull(request.getParameter("last_name")) %>' context="html"/>,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("first_name")) %>' context="html"/>
                    </b><br>
                    &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("hin")) %>' context="html"/><br>
                    &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("dob")) %>' context="html"/>&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("sex")) %>' context="html"/><br>
                </font></td>
            </tr>
        </table>
    </div>

    <%
        }
        for (int i = 0; i < copies[1]; i++) {
    %>

    <div class="label-block"
         STYLE="position:absolute; visibility:visible; z-index:2; left:<%=left%>px; top:<%=top+copies[0]*(height+gap)+i*(height+gap)%>px; width:400px; height:100px;">
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td><font face="Courier New, Courier, mono" size="2"><b><carlos:encode value='<%= StringUtils.noNull(request.getParameter("last_name")) %>' context="html"/>
                    ,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("first_name")) %>' context="html"/>&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("chart_no")) %>' context="html"/>
                </b><br><carlos:encode value='<%= StringUtils.noNull(request.getParameter("address")) %>' context="html"/><br><carlos:encode value='<%= StringUtils.noNull(request.getParameter("city")) %>' context="html"/>
                    ,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("province")) %>' context="html"/>,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("postal")) %>' context="html"/><br>
                    <fmt:message key="demographic.demographiclabelprintsetting.msgHome"/>:&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("phone")) %>' context="html"/>
                    <br><carlos:encode value='<%= StringUtils.noNull(request.getParameter("dob")) %>' context="html"/>&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("sex")) %>' context="html"/>
                    <br><carlos:encode value='<%= StringUtils.noNull(request.getParameter("hin")) %>' context="html"/><br>
                    <fmt:message key="demographic.demographiclabelprintsetting.msgBus"/>:<carlos:encode value='<%= StringUtils.noNull(request.getParameter("phone2")) %>' context="html"/>&nbsp;<fmt:message key="demographic.demographiclabelprintsetting.msgDr"/>&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providername")) %>' context="html"/>
                    <br>
                </font></td>
            </tr>
        </table>
    </div>
    <%
        }
        for (int i = 0; i < copies[2]; i++) {
    %>

    <div class="label-block"
         STYLE="position:absolute; visibility:visible; z-index:2; left:<%=left%>px; top:<%=top+(copies[0]+copies[1])*(height+gap)+i*(height+gap)%>px; width:400px; height:100px;">
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td><font face="Courier New, Courier, mono" size="2"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("last_name")) %>' context="html"/>
                    ,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("first_name")) %>' context="html"/><br><carlos:encode value='<%= StringUtils.noNull(request.getParameter("address")) %>' context="html"/>
                    <br><carlos:encode value='<%= StringUtils.noNull(request.getParameter("city")) %>' context="html"/>,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("province")) %>' context="html"/>
                    ,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("postal")) %>' context="html"/><br>
                </font></td>
            </tr>
        </table>
    </div>
    <%
        }
        for (int i = 0; i < copies[3]; i++) {
    %>

    <div class="label-block"
         STYLE="position:absolute; visibility:visible; z-index:2; left:<%=left%>px; top:<%=top+(copies[0]+copies[1]+copies[2])*(height+gap)+i*(height+gap)%>px; width:400px; height:100px;">
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td><font face="Courier New, Courier, mono"
                          size="2"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("first_name")) %>' context="html"/>&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("last_name")) %>' context="html"/>
                    <br><carlos:encode value='<%= StringUtils.noNull(request.getParameter("address")) %>' context="html"/><br><carlos:encode value='<%= StringUtils.noNull(request.getParameter("city")) %>' context="html"/>
                    ,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("province")) %>' context="html"/>,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("postal")) %>' context="html"/><br>
                </font></td>
            </tr>
        </table>
    </div>
    <%
        }
        for (int i = 0; i < copies[4]; i++) {
    %>
    <div class="label-block"
         STYLE="position:absolute; visibility:visible; z-index:2; left:<%=left%>px; top:<%=top+(copies[0]+copies[1]+copies[2]+copies[3])*(height+gap)+i*(height+gap)%>px; width:400px; height:100px;">
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td><font face="Courier New, Courier, mono"
                          size="2"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("chart_no")) %>' context="html"/>&nbsp;&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("last_name")) %>' context="html"/>
                    ,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("first_name")) %>' context="html"/><br><carlos:encode value='<%= StringUtils.noNull(request.getParameter("address")) %>' context="html"/>
                    <br><carlos:encode value='<%= StringUtils.noNull(request.getParameter("city")) %>' context="html"/>,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("province")) %>' context="html"/>
                    ,&nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("postal")) %>' context="html"/><br>
                    <carlos:encode value='<%= StringUtils.noNull(request.getParameter("dob")) %>' context="html"/>&nbsp;&nbsp; <carlos:encode value='<%= StringUtils.noNull(request.getParameter("age")) %>' context="html"/>&nbsp;
                    <carlos:encode value='<%= StringUtils.noNull(request.getParameter("sex")) %>' context="html"/> &nbsp;<carlos:encode value='<%= StringUtils.noNull(request.getParameter("hin")) %>' context="html"/><br>
                    <carlos:encode value='<%= StringUtils.noNull(request.getParameter("phone")) %>' context="html"/>&nbsp;&nbsp; <carlos:encode value='<%= StringUtils.noNull(request.getParameter("phone2")) %>' context="html"/><br>
                </font></td>
            </tr>
        </table>
    </div>
    <%
        }
    %>
    <div class="print-controls">
        <input type="button" value="<fmt:message key='global.btnPrint'/>" onClick="window.print();">
        <input type="button" value="<fmt:message key='global.btnBack'/>"
               onClick="history.go(-1);return false;">
    </div>

    </body>
</html>
