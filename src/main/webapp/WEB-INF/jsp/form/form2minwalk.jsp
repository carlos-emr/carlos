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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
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

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.form.*, io.github.carlos_emr.carlos.form.data.*" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecordFactory" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String formClass = "2MinWalk";
    String formLink = "form2minwalk.jsp";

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
        <title><fmt:message key="form.2MinWalk.stable.title"/></title>
        <base href="<%= request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort() + request.getContextPath() + "/" %>">
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    </head>


    <script type="text/javascript" language="Javascript">

        var choiceFormat = new Array(7, 11, 16, 20);
        var allNumericField = null;
        var allMatch = null;
        var action = "/<%=project_home%>/form/formname";

        function checkBeforeSave() {
            var distance = document.forms[0].elements[6].value;
            var re1 = new RegExp('^[0-9][0-9][0-9][0-9]\\.[0-9]$');
            var re2 = new RegExp('^[0-9][0-9][0-9]\\.[0-9]$');
            var re3 = new RegExp('^[0-9][0-9]\\.[0-9]$');
            var re4 = new RegExp('^[0-9]\\.[0-9]$');
            var match1 = document.forms[0].elements[6].value.match(re1);
            var match2 = document.forms[0].elements[6].value.match(re2);
            var match3 = document.forms[0].elements[6].value.match(re3);
            var match4 = document.forms[0].elements[6].value.match(re4);
            if (match1 || match2 || match3 || match4) {
                if (isFormCompleted(6, 21, 2, 3) == true) {
                    return true;
                }
            } else {
                alert("<fmt:message key="form.2MinWalk.stable.msgDistanceFormat"/>");
                return false;
            }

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
                            <th class="subject"><fmt:message key="form.2MinWalk.stable.heading"/></th>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0" height="85%"
                           width="740px" id="page1">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="5"><fmt:message key="form.2MinWalk.stable.section.walk"/></th>
                                    </tr>
                                    <tr>
                                        <td valign="top" align="right">
                                            <ul aria-hidden="true" style="margin: 0; padding: 0; list-style-position: inside"><li></li></ul>
                                        </td>
                                        <td valign="top" colspan="4">"Please walk as quickly and as
                                            safely as possible for 2 minutes. I will let you know when the
                                            time is up."
                                        </td>
                                    </tr>
                                    <tr>
                                        <td valign="top" align="right">
                                            <ul aria-hidden="true" style="margin: 0; padding: 0; list-style-position: inside"><li></li></ul>
                                        </td>
                                        <td valign="top" colspan="4">Assessor should time and
                                            measure the distance the respondent walks
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="4"><fmt:message key="form.2MinWalk.distance"/>: <input type="text" size="10"
                                                                         name="distance"
                                                                         value="<%= FormPropertyEncoder.propAttr(props, "distance") %>"/>
                                            <fmt:message key="form.2MinWalk.stable.unitMeter"/>
                                        </td>
                                    </tr>
                                    <tr class="title">
                                        <th colspan="5"><fmt:message key="form.2MinWalk.section.lowerExtremityFunctionTest"/></th>
                                    </tr>
                                    <tr>
                                        <th>1.</th>
                                        <th colspan="4" class="question" id="walk-balance"><fmt:message key="form.2MinWalk.balance"/></th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q1tried"
                                                <%= props.getProperty("Q1tried", "") %> /></td>
                                        <td width="40%"><fmt:message key="form.2MinWalk.triedButUnable"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q1FullTandem3To9"
                                                <%= props.getProperty("Q1FullTandem3To9", "") %> /></td>
                                        <td style="width: 55%"><fmt:message key="form.2MinWalk.stable.fullTandem3To9Secs"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q1SideBySide10"
                                                <%= props.getProperty("Q1SideBySide10", "") %> /></td>
                                        <td style="width: 40%"><fmt:message key="form.2MinWalk.stable.sideBySide10Secs"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q1FullTandem10"
                                                <%= props.getProperty("Q1FullTandem10", "") %> /></td>
                                        <td style="width: 55%"><fmt:message key="form.2MinWalk.stable.fullTandem10Secs"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q1SemiTandem10"
                                                <%= props.getProperty("Q1SemiTandem10", "") %> /></td>
                                        <td style="width: 40%"><fmt:message key="form.2MinWalk.stable.semiTandem10Secs"/></td>
                                        <td width="5%"></td>
                                        <td width="55%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="4">
                                            <label id="walk-comments-1-label" for="walk-comments-1"><fmt:message key="form.2MinWalk.stable.comments"/></label>
                                            <input type="text" size="80" id="walk-comments-1"
                                                   name="Q1Cmt" aria-labelledby="walk-balance walk-comments-1-label"
                                                   value="<%= FormPropertyEncoder.propAttr(props, "Q1Cmt") %>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th>2.</th>
                                        <th colspan="4" class="question" id="walk-measured" lang="en">Measured Walk (May use
                                            walking aids)
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="4">
                                            <ul style="margin: 0; padding: 0; list-style-position: inside">
                                                <li>Measure 8 feet (But allow 10 feet in which they can
                                                    walk)
                                                </li>
                                                <li><fmt:message key="${param.formId gt 0 ? 'form.2MinWalk.unmarked.walkPrompt' : 'form.2MinWalk.stable.walkPrompt'}"/></li>
                                                <li><fmt:message key="${param.formId gt 0 ? 'form.2MinWalk.unmarked.beginTiming' : 'form.2MinWalk.stable.beginTiming'}"/></li>
                                                <li><fmt:message key="form.2MinWalk.stable.recordSeconds"/></li>
                                                <li>Repeat walk</li>
                                            </ul>
                                            <br>
                                            * Should begin with feet together and end when both feet past the
                                            end of the ruler
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="2">Time 1:<input type="text" size="10"
                                                                      name="Q2time1"
                                                                      value="<%= FormPropertyEncoder.propAttr(props, "Q2time1") %>"/>
                                        </td>
                                        <td width="5%" align="right"></td>
                                        <td width="55%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="2">Time 2:<input type="text" size="10"
                                                                      name="Q2time2"
                                                                      value="<%= FormPropertyEncoder.propAttr(props, "Q2time2") %>"/>
                                        </td>
                                        <td width="5%" align="right"></td>
                                        <td width="55%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="4">
                                            <span hidden id="walk-measured-section"><fmt:message key="form.2MinWalk.section.measuredWalk"/></span>
                                            <label id="walk-comments-2-label" for="walk-comments-2"><fmt:message key="form.2MinWalk.stable.comments"/></label>
                                            <input type="text" size="80" id="walk-comments-2"
                                                   name="Q2Cmt" aria-labelledby="walk-measured-section walk-comments-2-label"
                                                   value="<%= FormPropertyEncoder.propAttr(props, "Q2Cmt") %>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th>3.</th>
                                        <th colspan="4" class="question" id="walk-stands" lang="en">Chair Stands</th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="4">
                                            <ul style="margin: 0; padding: 0; list-style-position: inside">
                                                <li>Armless at front and straight backed chair 18" high and
                                                    16" deep
                                                </li>
                                                <li><fmt:message key="${param.formId gt 0 ? 'form.2MinWalk.unmarked.standPrompt' : 'form.2MinWalk.stable.standPrompt'}"/></li>
                                                <li>If they are not able to stand unaided, code "Can't
                                                    stand"
                                                </li>
                                                <li><fmt:message key="${param.formId gt 0 ? 'form.2MinWalk.unmarked.recordUnsafe' : 'form.2MinWalk.stable.recordUnsafe'}"/></li>
                                            </ul>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q3Unable"
                                                <%= props.getProperty("Q3Unable", "") %> /></td>
                                        <td style="width: 40%"><fmt:message key="${param.formId gt 0 ? 'form.2MinWalk.unmarked.unableToStand' : 'form.2MinWalk.stable.unableToStand'}"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q3From11To13s"
                                                <%= props.getProperty("Q3From11To13s", "") %> /></td>
                                        <td width="55%">(11.2 - 13.6 seconds)</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q3LessThan16s"
                                                <%= props.getProperty("Q3LessThan16s", "") %> /></td>
                                        <td width="40%">(Greater than or equal to 16.7 seconds)</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q3LessThan11s"
                                                <%= props.getProperty("Q3LessThan11s", "") %> /></td>
                                        <td width="55%">(Less than or equal to 11.1 seconds)</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q3From13To16s"
                                                <%= props.getProperty("Q3From13To16s", "") %> /></td>
                                        <td width="40%">(13.7 - 16.6 seconds)</td>
                                        <td width="5%"></td>
                                        <td width="55%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="4">
                                            <span hidden id="walk-stands-section"><fmt:message key="form.2MinWalk.section.chairStands"/></span>
                                            <label id="walk-comments-3-label" for="walk-comments-3"><fmt:message key="form.2MinWalk.stable.comments"/></label>
                                            <input type="text" size="80" id="walk-comments-3"
                                                   name="Q3Cmt" aria-labelledby="walk-stands-section walk-comments-3-label"
                                                   value="<%= FormPropertyEncoder.propAttr(props, "Q3Cmt") %>"/>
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
                                          onclick="javascript: if(checkBeforeSave()==true) return onSave(); else return false;"/>
                                <input type="submit" value="<fmt:message key='global.saveExit'/>"
                                       onclick="javascript:if(checkBeforeSave()==true) return onSaveExit(); else return false;"/>
                                <%
                                    }
                                %> <input type="button" value="<fmt:message key='global.btnExit'/>"
                                          onclick="javascript:return onExit();"/> <input type="button"
                                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                                         onclick="javascript:window.print();"/>
                            </td>
                            <td style="text-align: right"><fmt:message key="form.common.studyId"/>: <%= FormPropertyEncoder.propHtml(props, "studyID", "N/A") %>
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
