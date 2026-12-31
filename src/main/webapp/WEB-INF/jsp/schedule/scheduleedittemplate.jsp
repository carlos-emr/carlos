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

<%

%>
<%@ page import="java.nio.charset.StandardCharsets" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page
        import="java.util.*, java.net.*, io.github.carlos_emr.*, java.lang.*"
        errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%-- Messages written into JavaScript strings. Each is captured here (var= writes nothing) and
     encoded where it is used: a translation may contain a quote (French "vos données d'entrée"),
     which ended the string, so the script failed to parse in that language. --%>
<fmt:message key="schedule.scheduleedittemplate.msgCheckInput" var="checkInputMessage"/>


<jsp:useBean id="myTempBean" class="io.github.carlos_emr.ScheduleTemplateBean" scope="page"/>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ScheduleTemplate" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao" %>
<%
    ScheduleTemplateDao scheduleTemplateDao = SpringUtils.getBean(ScheduleTemplateDao.class);
    ScheduleTemplateCodeDao scheduleTemplateCodeDao = SpringUtils.getBean(ScheduleTemplateCodeDao.class);
    // The buttons post these words in every language; only their labels are translated.
    String opEdit = "Edit";
    String opSave = "Save";
    String opDelete = "Delete";
%>
<% //save or delete the settings
    int rowsAffected = 0;
    CarlosProperties props = CarlosProperties.getInstance();
    int STEP = request.getParameter("step") != null && !request.getParameter("step").equals("") ? Integer.parseInt(request.getParameter("step")) : (props.getProperty("template_time", "").length() > 0 ? Integer.parseInt(props.getProperty("template_time", "")) : 15);
    boolean isPublic = "Public".equals(request.getParameter("providerid"));
    boolean isNameRefused = false;
    if (request.getParameter("dboperation") != null && (request.getParameter("dboperation").equals(opSave) || request.getParameter("dboperation").equals(opDelete))) {
        boolean isSave = request.getParameter("dboperation").equals(opSave);
        String typedName = request.getParameter("name");
        if (typedName != null) {
            // A public template is stored under "P:" and its name. The key of the table does not tell capitals from
            // small letters, and its name column holds 20 characters: a longer name would lose its end there.
            String storedName = !isPublic ? typedName
                    : "P:" + (typedName.regionMatches(true, 0, "P:", 0, 2) ? typedName.substring(2) : typedName);
            isNameRefused = isSave && isPublic && storedName.length() > 20;

            if (!isNameRefused) {
                // A public template from elsewhere may be stored without "P:". It goes by the name it has.
                boolean isRemoved = scheduleTemplateDao.remove(new ScheduleTemplatePrimaryKey(request.getParameter("providerid"), typedName));
                if (!storedName.equals(typedName) && (isSave || !isRemoved)) {
                    scheduleTemplateDao.remove(new ScheduleTemplatePrimaryKey(request.getParameter("providerid"), storedName));
                }
            }

            if (isSave && !isNameRefused) {
                ScheduleTemplate scheduleTemplate = new ScheduleTemplate();
                scheduleTemplate.setId(new ScheduleTemplatePrimaryKey());
                scheduleTemplate.getId().setName(storedName);
                scheduleTemplate.getId().setProviderNo(request.getParameter("providerid"));
                scheduleTemplate.setSummary(request.getParameter("summary"));
                scheduleTemplate.setTimecode(SxmlMisc.createDataString(request, "timecode", "_", 300));
                scheduleTemplateDao.persist(scheduleTemplate);
            }
        }
    }

%>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="schedule.scheduleedittemplate.title"/></title>
        <!--link rel="stylesheet" href="<%= request.getContextPath() %>/www.css" /-->

        <script language="JavaScript">
            <!--
            function setfocus() {
                this.focus();
                document.addtemplatecode.name.focus();
                document.addtemplatecode.name.select();
            }

            function go() {
                var s = document.reportform.startDate.value.replace('/', '-');
                s = s.replace('/', '-');
                var e = document.reportform.endDate.value.replace('/', '-');
                e = e.replace('/', '-');
                var u = '<%= request.getContextPath() %>/report/ViewReportedblist?startDate=' + encodeURIComponent(s) + '&endDate=' + encodeURIComponent(e);
                popupPage(600, 750, u);
            }

            function upCaseCtrl(ctrl) {
                ctrl.value = ctrl.value.toUpperCase();
            }

            function checkInput() {
                if (document.schedule.holiday_name.value == "") {
                    alert('${carlos:forJavaScript(checkInputMessage)}');
                    return false;
                } else {
                    return true;
                }
            }

            function changeGroup(s) {
                var newGroupNo = s.options[s.selectedIndex].value;
                newGroupNo = s.options[s.selectedIndex].value;
                self.location.href = "${pageContext.request.contextPath}/schedule/EditTemplate?providerid=<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providerid")) %>' context="uriComponent"/>&providername=<%=URLEncoder.encode(StringUtils.noNull(request.getParameter("providername")), StandardCharsets.UTF_8)%>&step=" + newGroupNo;

            }

            //-->
        </script>
    </head>
    <body bgcolor="ivory" bgproperties="fixed" onLoad="setfocus()"
          topmargin="0" leftmargin="0" rightmargin="0">

    <table border="0" width="100%">
        <tr>
            <td width="50" bgcolor="#009966">&nbsp;</td>
            <td align="center">

                <form name="addtemplatecode1" method="post"
                      action="${pageContext.request.contextPath}/schedule/EditTemplate">
                    <table width="100%" border="0" cellspacing="0" cellpadding="5">
                        <input type="hidden" name="dboperation" value="">
                        <input type="hidden" name="step" value="">
                        <tr bgcolor="#CCFFCC">
                            <td nowrap>
                                <p><fmt:message key="schedule.scheduleedittemplate.formProvider"/>: <carlos:encode value='<%= StringUtils.noNull(request.getParameter("providername")) %>' context="html"/>
                                </p>
                            </td>
                            <td align='right'><select name="name">
                                <%
                                    boolean bEdit = request.getParameter("dboperation") != null && request.getParameter("dboperation").equals(opEdit) ? true : false;

                                    if (bEdit) {
                                        // A provider without a template has nothing in the list that could be opened.
                                        List<ScheduleTemplate> chosen = scheduleTemplateDao.findByProviderNoAndName(request.getParameter("providerid"), request.getParameter("name"));
                                        bEdit = !chosen.isEmpty();
                                        for (ScheduleTemplate st : chosen) {
                                            myTempBean.setScheduleTemplateBean(st.getId().getProviderNo(), st.getId().getName(), st.getSummary(), st.getTimecode());
                                        }
                                    } else if (isNameRefused) {
                                        // The form keeps what was typed, so that only the name has to be changed.
                                        bEdit = true;
                                        myTempBean.setScheduleTemplateBean(request.getParameter("providerid"), request.getParameter("name"),
                                                request.getParameter("summary"), SxmlMisc.createDataString(request, "timecode", "_", 300));
                                    }

                                    for (ScheduleTemplate st : scheduleTemplateDao.findByProviderNo(request.getParameter("providerid"))) {

                                %>
                                <option value="<carlos:encode value='<%= st.getId().getName() %>' context="htmlAttribute"/>"><carlos:encode value='<%= st.getId().getName() + " |" + st.getSummary() %>'/>
                                </option>
                                <%
                                    }
                                %>
                            </select> <input type="hidden" name="providerid"
                                             value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providerid")) %>' context="htmlAttribute"/>"> <input
                                    type="hidden" name="providername"
                                    value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providername")) %>' context="htmlAttribute"/>">
                            <td align='right'><input type="button"
                                                     value='<fmt:message key="schedule.scheduleedittemplate.btnEdit"/>'
                                                     onclick="document.forms['addtemplatecode1'].dboperation.value='<%= opEdit %>'; document.forms['addtemplatecode1'].submit();">
                            </td>
                        </tr>
                    </table>
                </form>

                <form name="addtemplatecode2" method="post"
                      action="${pageContext.request.contextPath}/schedule/EditTemplate">
                    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="95%">
                        <tr>
                            <td width="50%" align="right">&nbsp; <select name="step1"
                                                                         onChange="changeGroup(this)">
                                <% for (int i = 5; i < 35; i += 5) {
                                    if (i == 25) continue;%>
                                <option value="<%=i%>" <%=STEP == i ? "selected" : ""%>><%=i%>
                                </option>
                                <% } %>
                            </select> <input type="hidden" name="providerid"
                                             value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providerid")) %>' context="htmlAttribute"/>"> <input
                                    type="hidden" name="providername"
                                    value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providername")) %>' context="htmlAttribute"/>"> <input
                                    type="button" value='<fmt:message key="encounter.Index.btnGo"/>'
                                    onclick="document.forms['addtemplatecode1'].step.value=document.forms[1].step1.options[document.forms[1].step1.selectedIndex].value; document.forms['addtemplatecode1'].submit();">
                            </td>
            </td>
        </tr>
    </table>
    </form>
    <form name="addtemplatecode" method="post"
          action="${pageContext.request.contextPath}/schedule/EditTemplate">
        <table width="95%" border="1" cellspacing="0" cellpadding="2"
               bgcolor="silver">
            <tr bgcolor="#FOFOFO" align="center">
                <td colspan=3><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                    color="red"><fmt:message key="schedule.scheduleedittemplate.msgMainLabel"/></font></td>
            </tr>
            <% if (isNameRefused) { %>
            <tr bgcolor='ivory'>
                <td colspan="3"><span role="alert" style="color: red"><fmt:message key="schedule.scheduleedittemplate.msgPublicNameTooLong"/></span></td>
            </tr>
            <% } %>
            <tr bgcolor='ivory'>
                <td nowrap><fmt:message key="schedule.scheduleedittemplate.formTemplateName"/>:
                </td>
                <td><input type="text" name="name" size="30" maxlength="20"
                        value="<carlos:encode value='<%= bEdit ? myTempBean.getName() : "" %>' context="htmlAttribute"/>">
                    <span style="font-size: x-small"><% if (isPublic) { %><fmt:message key="schedule.scheduleedittemplate.msgPublicNameLength"/><% } else { %><fmt:message key="schedule.scheduleedittemplate.msgLessTwentyChars"/><% } %></span></td>
                <td></td>
            </tr>
            <tr bgcolor='ivory'>
                <td><fmt:message key="schedule.scheduleedittemplate.formSummary"/>:
                </td>
                <td><input type="text" name="summary" size="30" maxlength="30"
                        value="<carlos:encode value='<%= bEdit ? myTempBean.getSummary() : "" %>' context="htmlAttribute"/>"></td>
                <td nowrap><a href=#
                              title="	<%
					
					List<ScheduleTemplateCode> stcs = scheduleTemplateCodeDao.findAll();
					Collections.sort(stcs,ScheduleTemplateCode.CodeComparator);
					
   for (ScheduleTemplateCode stc:stcs) {   %>
 <carlos:encode value='<%= String.valueOf(stc.getCode()) + " - " + stc.getDescription() %>' context="htmlAttribute"/>  <%}	%>
             "><fmt:message key="schedule.scheduleedittemplate.formTemplateCode"/></a></td>
            </tr>
            <tr bgcolor='ivory'>
                <td colspan='3' align='center'>
                    <table>
                        <%
                            int cols = 4, rows = 6, step = bEdit ? myTempBean.getStep() : STEP;

                            int icols = 60 / step, n = 0;
                            for (int i = 0; i < rows; i++) {
                        %>
                        <tr>
                            <% for (int j = 0; j < cols; j++) { %>
                            <td bgcolor='silver'><%=(n < 10 ? "0" : "") + n + ":00"%>
                            </td>
                            <% for (int k = 0; k < icols; k++) { %>
                            <td><input type="text"
                                       name="timecode<%=i*(cols*icols)+j*icols+k%>" size="1"
                                       maxlength="1"
                                    value="<carlos:encode value='<%= bEdit ? String.valueOf(myTempBean.getTimecodeCharAt(i * (cols * icols) + j * icols + k)) : "" %>' context="htmlAttribute"/>">
                            </td>
                            <% }
                                n++;
                            }%>
                        </tr>
                        <%} %>
                    </table>
                </td>
            </tr>
        </table>


        <table width="100%" border="0" cellspacing="0" cellpadding="2"
               bgcolor="silver">
            <tr bgcolor="#FOFOFO">
                <td><input type="button"
                           value='<fmt:message key="schedule.scheduleedittemplate.btnDelete"/>'
                           onclick="document.forms['addtemplatecode'].dboperation.value='<%= opDelete %>'; document.forms['addtemplatecode'].submit();">
                </td>
                <td align="right"><input type="hidden" name="providerid"
                                         value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providerid")) %>' context="htmlAttribute"/>"> <input
                        type="hidden" name="providername"
                        value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providername")) %>' context="htmlAttribute"/>"> <input
                        type="hidden" name="dboperation" value=""> <input
                        type="button"
                        value='<fmt:message key="schedule.scheduleedittemplate.btnSave"/>'
                        onclick="document.forms['addtemplatecode'].dboperation.value='<%= opSave %>'; document.forms['addtemplatecode'].submit();">
                    <input type="button" name="Button"
                           value='<fmt:message key="global.btnExit"/>'
                           onclick="window.close()"></td>
            </tr>
        </table>
    </form>

    </td>
    </tr>
    </table>

    </body>
</html>
