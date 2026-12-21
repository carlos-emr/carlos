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
    Modifications by CARLOS Contributors, 2026.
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

<%@ page import="io.github.carlos_emr.carlos.form.*, io.github.carlos_emr.carlos.form.data.*" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecordFactory" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String formClass = "InternetAccess";
    String formLink = "formInternetAccess.jsp";

    int demoNo = Integer.parseInt(request.getParameter("demographic_no"));
    int formId = Integer.parseInt(request.getParameter("formId"));
    int provNo = Integer.parseInt((String) session.getAttribute("user"));
    FrmRecord rec = (new FrmRecordFactory()).factory(formClass);
    java.util.Properties props = rec.getFormRecord(LoggedInInfo.getLoggedInInfoFromSession(request), demoNo, formId);

    //FrmData fd = new FrmData();    String resource = fd.getResource(); resource = resource + "ob/riskinfo/";

    //get project_home
    String project_home = request.getContextPath().substring(1);
%>
<%
    boolean bView = false;
    if (request.getParameter("view") != null && request.getParameter("view").equals("1")) bView = true;
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="form.internetAccess.title"/></title>
        <base href="<%= request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort() + request.getContextPath() + "/" %>">
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    </head>


    <script type="text/javascript" language="Javascript">

        var choiceFormat = new Array(6, 7, 8, 9, 16, 17);
        var allNumericField = new Array(14, 15);
        var allMatch = null;
        var action = "/<%=project_home%>/form/formname";

    </script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/form/formScripts.js">

    </script>


    <body bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0"
          onload="window.resizeTo(768,768)">
    <!--
    @oscar.formDB Table="formAdf"
    @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
    @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
    @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
    @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
    @oscar.formDB Field="formEdited" Type="timestamp"
    -->
    <form action="${pageContext.request.contextPath}/form/formname" method="post">
        <input type="hidden" name="demographic_no"
               value="<%= FormPropertyEncoder.propAttr(props, "demographic_no", "0") %>"/>
        <input type="hidden" name="formCreated"
               value="<%= FormPropertyEncoder.propAttr(props, "formCreated") %>"/>
        <input type="hidden" name="form_class" value="<%=formClass%>"/>
        <input type="hidden" name="form_link" value="<%=formLink%>"/>
        <input type="hidden" name="formId" value="<%=formId%>"/>
        <input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="0" cellpadding="0" width="740px"
               height="95%">
            <tr>
                <td>
                    <table border="0" cellspacing="0" cellpadding="0" width="740px"
                           height="10%">
                        <tr>
                            <th class="subject"><fmt:message key="form.internetAccess.title"/></th>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0" height="85%"
                           width="740px" id="page1">
                        <tr>
                            <td colspan="2" valign="top">
                                <table width="740px" height="200px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="5%" valign="top" align="right">1.</td>
                                        <td valign="top"><fmt:message key="form.internetAccess.q1"/></td>
                                    </tr>
                                    <tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="computerY" <%= props.getProperty("computerY", "") %> />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="computerN" <%= props.getProperty("computerN", "") %> />
                                            <fmt:message key="global.no"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td width="5%" valign="top" align="right">2.</td>
                                        <td valign="top"><fmt:message key="form.internetAccess.q2"/></td>
                                    </tr>
                                    <tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="internetY" <%= props.getProperty("internetY", "") %> />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="internetN" <%= props.getProperty("internetN", "") %> />
                                            <fmt:message key="global.no"/>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td width="5%" valign="top" align="right">2.</td>
                                        <td valign="top"><fmt:message key="form.internetAccess.q3"/></td>
                                    </tr>
                                    <tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="internetHome" <%= props.getProperty("internetHome", "") %> />
                                            <fmt:message key="form.internetAccess.home"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="internetWork" <%= props.getProperty("internetWork", "") %> />
                                            <fmt:message key="form.internetAccess.work"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="internetOther"
                                                <%= props.getProperty("internetOther", "") %> /><label for="internet-other-location"> <fmt:message key="form.internetAccess.other"/>; <fmt:message key="form.internetAccess.stable.specifyWhere"/> </label><input type="text" size="20" id="internet-other-location" name="internetOtherTx"
                                                          value='<%= FormPropertyEncoder.propAttr(props, "internetOtherTx") %>'/></td>
                                    </tr>

                                    <tr>
                                        <td width="5%" valign="top" align="right">3.</td>
                                        <td valign="top"><fmt:message key="form.internetAccess.q4"/></td>
                                    </tr>
                                    <tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%">a. Daily: <input type="text" size="10"
                                                                         name="timeDaily"
                                                                         value='<%= FormPropertyEncoder.propAttr(props, "timeDaily") %>'/>
                                            <fmt:message key="form.internetAccess.hours"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%">b. Weekly: <input type="text" size="10"
                                                                          name="timeWeekly"
                                                                          value='<%= FormPropertyEncoder.propAttr(props, "timeWeekly") %>'/>
                                            <fmt:message key="form.internetAccess.hours"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td width="5%" valign="top" align="right">4.</td>
                                        <td valign="top"><fmt:message key="form.internetAccess.q5"/></td>
                                    </tr>
                                    <tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="infoY" <%= props.getProperty("infoY", "") %> /> <fmt:message key="global.yes"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="infoN" <%= props.getProperty("infoN", "") %> /> <fmt:message key="global.no"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>

            <tr>
                <td valign="top">
                    <table class="Head" class="hidePrint" height="5%">
                        <tr>
                            <td align="left">
                                <%
                                    if (!bView) {
                                %> <input type="submit" value="<fmt:message key='global.save'/>"
                                          onclick="javascript: return onSave();"/> <input type="submit"
                                                                                          value="<fmt:message key='global.saveExit'/>"
                                                                                          onclick="javascript: return onSaveExit();"/>
                                <%
                                    }
                                %> <input type="button" value="<fmt:message key='global.btnExit'/>"
                                          onclick="javascript:return onExit();"/> <input type="button"
                                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                                         onclick="javascript:window.print();"/>
                            </td>
                            <td style="text-align: right">Study ID: <%= FormPropertyEncoder.propHtml(props, "studyID", "N/A") %>
                                <input type="hidden" name="studyID"
                                       value="<%= FormPropertyEncoder.propAttr(props, "studyID", "N/A") %>"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
