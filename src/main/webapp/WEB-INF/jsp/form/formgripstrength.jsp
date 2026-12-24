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

<%@ page import="io.github.carlos_emr.carlos.util.*, io.github.carlos_emr.carlos.form.*, io.github.carlos_emr.carlos.form.data.*" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecordFactory" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%
    String formClass = "GripStrength";
    String formLink = "formgripstrength.jsp";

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
        <title><fmt:message key="form.gripStrength.title"/></title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    </head>


    <script type="text/javascript" language="Javascript">

        var choiceFormat = null;
        var allNumericField = new Array(6, 7, 8, 9, 10, 11, 12, 13);
        var allMatch = null;

        var action = "/<%=project_home%>/form/formname";
        var domValues = new Array(6, 8, 10);
        var nonDomValues = new Array(7, 9, 11);
        var domResult = 12;
        var nonDomResult = 13;

        function calScore(values, result) {
            var score = 0;
            for (var i = 0; i < values.length; i++) {
                var item = values[i];
                score = score + eval(document.forms[0].elements[item].value);
            }
            document.forms[0].elements[result].value = score / (values.length);
        }

        function checkBeforeSave() {
            if (isFormCompleted(6, 13, 0, 8) == true)
                return true;

            return false;
        }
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
               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("demographic_no", "0")) %>"/>
        <input type="hidden" name="formCreated"
               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("formCreated", "")) %>"/>
        <input type="hidden" name="form_class" value="<%=formClass%>"/>
        <input type="hidden" name="form_link" value="<%=formLink%>"/>
        <input type="hidden" name="formId" value="<%=formId%>"/>
        <!--input type="hidden" name="provider_no" value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("provNo")) %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="provNo" value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("provNo")) %>' context="htmlAttribute"/>" /-->
        <input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="0" cellpadding="0" width="740px"
               height="710px">
            <tr>
                <td>
                    <table border="0" cellspacing="0" cellpadding="0" width="740px">
                        <tr>
                            <th class="subject"><fmt:message key="form.gripStrength.title"/></th>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0" height="660px"
                           width="740px" id="page1">
                        <tr>
                            <td valign="top" colspan="2">
                                <table width="100%" height="300px" border="0" cellspacing="1px"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="2"><fmt:message key="form.gripStrength.time1"/></th>
                                    </tr>
                                    <tr class="title">
                                        <th align="center"><font style="font-size: 85%">
                                            <fmt:message key="form.gripStrength.dominantLimb"/> </font></th>
                                        <th align="center"><font style="font-size: 85%">
                                            <fmt:message key="form.gripStrength.nonDominantLimb"/> </font></th>
                                    </tr>
                                    <tr>
                                        <td bgcolor="white" align="center">1 = <input type="text"
                                                                                      onchange="javascript: calScore(domValues, domResult);"
                                                                                      name="dom1"
                                                                                      value="<%= SafeEncode.forHtmlAttribute(props.getProperty("dom1", "")) %>"/>
                                        </td>
                                        <td bgcolor="white" align="center">1 = <input type="text"
                                                                                      onchange="javascript: calScore(nonDomValues, nonDomResult);"
                                                                                      name="nonDom1"
                                                                                      value="<%= SafeEncode.forHtmlAttribute(props.getProperty("nonDom1", "")) %>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td bgcolor="white" align="center">2 = <input type="text"
                                                                                      onchange="javascript: calScore(domValues, domResult);"
                                                                                      name="dom2"
                                                                                      value="<%= SafeEncode.forHtmlAttribute(props.getProperty("dom2", "")) %>"/>
                                        </td>
                                        <td bgcolor="white" align="center">2 = <input type="text"
                                                                                      onchange="javascript: calScore(nonDomValues, nonDomResult);"
                                                                                      name="nonDom2"
                                                                                      value="<%= SafeEncode.forHtmlAttribute(props.getProperty("nonDom2", "")) %>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td bgcolor="white" align="center">3 = <input type="text"
                                                                                      onchange="javascript: calScore(domValues, domResult);"
                                                                                      name="dom3"
                                                                                      value="<%= SafeEncode.forHtmlAttribute(props.getProperty("dom3", "")) %>"/>
                                        </td>
                                        <td bgcolor="white" align="center">3 = <input type="text"
                                                                                      onchange="javascript: calScore(nonDomValues, nonDomResult);"
                                                                                      name="nonDom3"
                                                                                      value="<%= SafeEncode.forHtmlAttribute(props.getProperty("nonDom3", "")) %>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td bgcolor="white" align="center"><fmt:message key="form.gripStrength.average"/> = <input
                                                type="text" readonly="true" name="domAvg"
                                                value="<%= SafeEncode.forHtmlAttribute(props.getProperty("domAvg", "")) %>"/></td>
                                        <td bgcolor="white" align="center"><fmt:message key="form.gripStrength.average"/> = <input
                                                type="text" readonly="true" name="nonDomAvg"
                                                value="<%= SafeEncode.forHtmlAttribute(props.getProperty("nonDomAvg", "")) %>"/></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table class="Head" class="hidePrint">
                        <tr>
                            <td align="left">
                                <%
                                    if (!bView) {
                                %> <input type="submit" value="<fmt:message key='global.save'/>"
                                          onclick="javascript: return onSave();"/> <input type="submit"
                                                                                          value="<fmt:message key='global.saveExit'/>"
                                                                                          onclick="javascript:if(checkBeforeSave()==true) return onSaveExit(); else return false;"/>
                                <%
                                    }
                                %> <input type="button" value="<fmt:message key='global.btnExit'/>"
                                          onclick="javascript:return onExit();"/> <input type="button"
                                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                                         onclick="javascript:window.print();"/>
                            </td>
                            <td align="right"><fmt:message key="form.gripStrength.studyId"/> <%= SafeEncode.forHtmlContent(props.getProperty("studyID", "N/A")) %>
                                <input type="hidden" name="studyID"
                                       value="<%= SafeEncode.forHtmlAttribute(props.getProperty("studyID", "N/A")) %>"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
