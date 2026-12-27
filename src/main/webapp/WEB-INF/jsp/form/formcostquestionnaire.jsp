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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>


<fmt:setBundle basename="oscarResources"/>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecordFactory" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>


<%
    String formClass = "CostQuestionnaire";
    String formLink = "formcostquestionnaire.jsp";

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
        <title><fmt:message key="form.costQuestionnaire.title"/></title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    </head>


    <script type="text/javascript" language="Javascript">
        var choiceFormat = new Array(6, 7, 10, 11, 30, 31, 34, 35, 37, 38, 42, 43);
        var allNumericField = new Array(8, 9, 12, 13, 14, 15, 16, 17, 18, 19, 20, 22, 23, 25, 26, 28, 29, 32, 33, 36, 39, 40, 41, 44, 46, 48, 50);
        var allMatch = null;
        var action = "/<%=project_home%>/form/formname";

        function backToPage1() {
            document.getElementById('page1').style.display = 'block';
            document.getElementById('page2').style.display = 'none';
            document.getElementById('page3').style.display = 'none';
        }

        function goToPage2() {
            var checkboxes = new Array(6, 7, 10, 11);
            var a = new Array(0, 9999, 23, 26, 29);
            var allInputs = new Array(a);
            var numericFields = new Array(8, 9, 12, 13, 14, 15, 16, 17, 18, 19, 20, 22, 23, 25, 26, 28, 29);
            if (is1CheckboxChecked(0, checkboxes) == true && allAreNumeric(0, numericFields) == true && areInRange(0, allInputs) == true && isFormCompleted(6, 19, 2, 8) == true) {
                document.getElementById('page1').style.display = 'none';
                document.getElementById('page2').style.display = 'block';
                document.getElementById('page3').style.display = 'none';

            }
        }

        function backToPage2() {
            document.getElementById('page1').style.display = 'none';
            document.getElementById('page2').style.display = 'block';
            document.getElementById('page3').style.display = 'none';
        }

        function goToPage3() {
            var checkboxes = new Array(30, 31, 34, 35, 37, 38, 42, 43);
            var numericFields = new Array(32, 33, 36, 39, 40, 41, 44, 46, 48, 50);
            if (is1CheckboxChecked(0, checkboxes) == true && allAreNumeric(0, numericFields) == true && isFormCompleted(30, 50, 4, 0) == true) {
                document.getElementById('page1').style.display = 'none';
                document.getElementById('page2').style.display = 'none';
                document.getElementById('page3').style.display = 'block';

            }
        }

        function checkBeforeSave() {
            if (document.getElementById('page3').style.display == 'block') {
                if (isFormCompleted(51, 64, 1, 0) == true)
                    return true;
            } else {
                if (isFormCompleted(6, 19, 2, 8) == true && isFormCompleted(30, 50, 4, 0) == true && isFormCompleted(51, 64, 1, 0) == true)
                    return true;
            }

            return false;
        }

        function roundCost(index) {
            var originalNb = document.forms[0].elements[index].value;
            var newNb = Math.round(originalNb);
            document.forms[0].elements[index].value = newNb;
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
        <input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="0" cellpadding="0" width="740px"
               height="95%">
            <tr>
                <td>
                    <table border="0" cellspacing="0" cellpadding="0" width="740px"
                           height="10%">
                        <tr>
                            <th class="subject"><fmt:message key="form.costQuestionnaire.title"/></th>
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
                                <table width="740px" height="615px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="7"><fmt:message key="form.costQuestionnaire.providerVisits"/></th>
                                    </tr>
                                    <tr>
                                        <td colspan="7"><fmt:message key="form.costQuestionnaire.question.seenDoctorLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="seenDoctorY" <%= props.getProperty("seenDoctorY", "") %> />
                                        </td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="seenDoctorN" <%= props.getProperty("seenDoctorN", "") %> />
                                        </td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/>:</td>
                                        <td width="25%"><fmt:message key="form.costQuestionnaire.familyPhysician"/></td>
                                        <td width="20%"><fmt:message key="form.costQuestionnaire.numberOfVisits"/></td>
                                        <td width="20%"><input type="text" name="familyPhyVisits"
                                                               size="5" class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("familyPhyVisits", "")) %>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"></td>
                                        <td width="25%"><fmt:message key="form.costQuestionnaire.specialist"/></td>
                                        <td width="20%"><fmt:message key="form.costQuestionnaire.numberOfVisits"/></td>
                                        <td width="20%"><input type="text" name="specialistVisits"
                                                               size="5" class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("specialistVisits", "")) %>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="7">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="7"><fmt:message key="form.costQuestionnaire.question.otherHealthSocialProvidersLastMonths"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="otherProviderY"
                                                <%= props.getProperty("otherProviderY", "") %> /></td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="otherProviderN"
                                                <%= props.getProperty("otherProviderN", "") %> /></td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/>:</td>
                                        <td colspan="3"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"></td>
                                        <td colspan="3">
                                            <table width="100%">
                                                <tr>
                                                    <td width="50%" align="left"><font
                                                            style="font-weight: bold; text-decoration: underline"><fmt:message key="form.costQuestionnaire.label.serviceProviderVisited"/></font></td>
                                                    <td width="40%" align="center"><font
                                                            style="font-weight: bold; text-decoration: underline"><fmt:message key="form.costQuestionnaire.label.numberOfVisits"/></font></td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.visitingNurse"/></td>
                                                    <td align="center"><input type="text" name="visitNurse"
                                                                              size="5" class="textbox"
                                                                              value="<%= SafeEncode.forHtmlAttribute(props.getProperty("visitNurse", "")) %>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.homeMaker"/></td>
                                                    <td align="center"><input type="text" name="homeMaker"
                                                                              size="5" class="textbox"
                                                                              value="<%= SafeEncode.forHtmlAttribute(props.getProperty("homeMaker", "")) %>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.physiotherapist"/></td>
                                                    <td align="center"><input type="text"
                                                                              name="physiotherapist" size="5"
                                                                              class="textbox"
                                                                              value="<%= SafeEncode.forHtmlAttribute(props.getProperty("physiotherapist", "")) %>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.occupationalTherapist"/></td>
                                                    <td align="center"><input type="text" name="therapist"
                                                                              size="5" class="textbox"
                                                                              value="<%= SafeEncode.forHtmlAttribute(props.getProperty("therapist", "")) %>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>Psychologist</td>
                                                    <td align="center"><input type="text" name="psychologist"
                                                                              size="5" class="textbox"
                                                                              value="<%= SafeEncode.forHtmlAttribute(props.getProperty("psychologist", "")) %>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.socialWorker"/></td>
                                                    <td align="center"><input type="text" name="socialWorker"
                                                                              size="5" class="textbox"
                                                                              value="<%= SafeEncode.forHtmlAttribute(props.getProperty("socialWorker", "")) %>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.supportGroup"/></td>
                                                    <td align="center"><input type="text" name="supportGroup"
                                                                              size="5" class="textbox"
                                                                              value="<%= SafeEncode.forHtmlAttribute(props.getProperty("supportGroup", "")) %>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.mealOnWheels"/></td>
                                                    <td align="center"><input type="text" name="mealOnWheels"
                                                                              size="5" class="textbox"
                                                                              value="<%= SafeEncode.forHtmlAttribute(props.getProperty("mealOnWheels", "")) %>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>Other</td>
                                                    <td align="center"><input type="text" name="other"
                                                                              size="5" class="textbox"
                                                                              value="<%= SafeEncode.forHtmlAttribute(props.getProperty("other", "")) %>"/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="7">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="7">Have you used any paid services in the last
                                            <font style="font-weight: bold"> months</font>? (e.g. cleaning,
                                            transportation)
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="6">
                                            <table width="100%">
                                                <tr>
                                                    <td width="40%"><input type="text" name="paidService1"
                                                                           size="40" class="textbox"
                                                                           value="<%= SafeEncode.forHtmlAttribute(props.getProperty("paidService1", "")) %>"/>
                                                    </td>
                                                    <td width="25%"><fmt:message key="form.costQuestionnaire.numberOfHours"/> <input type="text"
                                                                                      name="paidServiceHour1" size="5"
                                                                                      class="textbox"
                                                                                      value="<%= SafeEncode.forHtmlAttribute(props.getProperty("paidServiceHour1", "")) %>"/>
                                                    </td>
                                                    <td width="35%"><fmt:message key="form.costQuestionnaire.label.cost"/> $<input type="text"
                                                                                 onchange="javascript:roundCost('23')"
                                                                                 name="paidServiceCost1"
                                                                                 size="20" class="textbox"
                                                                                 value="<%= SafeEncode.forHtmlAttribute(props.getProperty("paidServiceCost1", "")) %>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><input type="text" name="paidService2" size="40"
                                                               class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("paidService2", "")) %>"/>
                                                    </td>
                                                    <td><fmt:message key="form.costQuestionnaire.numberOfHours"/> <input type="text" name="paidServiceHour2"
                                                                          size="5" class="textbox"
                                                                          value="<%= SafeEncode.forHtmlAttribute(props.getProperty("paidServiceHour2", "")) %>"/>
                                                    </td>
                                                    <td><fmt:message key="form.costQuestionnaire.label.cost"/> $<input type="text"
                                                                     onchange="javascript:roundCost('26')"
                                                                     name="paidServiceCost2"
                                                                     size="20" class="textbox"
                                                                     value="<%= SafeEncode.forHtmlAttribute(props.getProperty("paidServiceCost2", "")) %>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><input type="text" name="paidService3" size="40"
                                                               class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("paidService3", "")) %>"/>
                                                    </td>
                                                    <td><fmt:message key="form.costQuestionnaire.numberOfHours"/> <input type="text" name="paidServiceHour3"
                                                                          size="5" class="textbox"
                                                                          value="<%= SafeEncode.forHtmlAttribute(props.getProperty("paidServiceHour3", "")) %>"/>
                                                    </td>
                                                    <td><fmt:message key="form.costQuestionnaire.label.cost"/> $<input type="text"
                                                                     onchange="javascript:roundCost('29')"
                                                                     name="paidServiceCost3"
                                                                     size="20" class="textbox"
                                                                     value="<%= SafeEncode.forHtmlAttribute(props.getProperty("paidServiceCost3", "")) %>"/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    <tr>
                                        <td colspan="7">
                                            <table height="30">
                                                <tr>
                                                    <td>&nbsp;</td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td></td>
                            <td align="right"><a href="javascript: goToPage2();"><fmt:message key="form.costQuestionnaire.nextPage"/> >></a></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page2">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="615px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="6"><fmt:message key="form.costQuestionnaire.hospitalsEmergency"/></th>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="subtitle"><fmt:message key="form.costQuestionnaire.plannedHospitalizations"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6"><fmt:message key="form.costQuestionnaire.question.plannedHospitalizationLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="plannedHospN" <%= props.getProperty("plannedHospN", "") %> />
                                        </td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="plannedHospY" <%= props.getProperty("plannedHospY", "") %> />
                                        </td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.howManyTimesAdmitted"/></td>
                                        <td width="25%"><input type="text"
                                                               name="plannedHospAdmitted" size="5" class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("plannedHospAdmitted", "")) %>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.totalDaysInHospital"/></td>
                                        <td width="25%"><input type="text" name="plannedHospDays"
                                                               size="5" class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("plannedHospDays", "")) %>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="subtitle"><fmt:message key="form.costQuestionnaire.nursingHome"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6"><fmt:message key="form.costQuestionnaire.question.nursingHomeLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="nursingHomeN" <%= props.getProperty("nursingHomeN", "") %> />
                                        </td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="nursingHomeY" <%= props.getProperty("nursingHomeY", "") %> />
                                        </td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.totalDays"/></td>
                                        <td width="25%"><input type="text" name="nursingHomeDays"
                                                               size="5" class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("nursingHomeDays", "")) %>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="subtitle"><fmt:message key="form.costQuestionnaire.emergencyServices"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6"><fmt:message key="form.costQuestionnaire.question.emergencyRoomLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="emergencyN" <%= props.getProperty("emergencyN", "") %> />
                                        </td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="emergencyY" <%= props.getProperty("emergencyY", "") %> />
                                        </td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.howManyTimesCall911"/></td>
                                        <td width="25%"><input type="text" name="emergency911"
                                                               size="5" class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("emergency911", "")) %>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.howManyTimesEmergency"/></td>
                                        <td width="25%"><input type="text" name="emergency" size="5"
                                                               class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("emergency", "")) %>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.question.ambulanceCount"/></td>
                                        <td width="25%"><input type="text" name="emergencyAmbulance"
                                                               size="5" class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("emergencyAmbulance", "")) %>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="subtitle"><fmt:message key="form.costQuestionnaire.walkInClinics"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6"><fmt:message key="form.costQuestionnaire.question.walkInClinicLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="walkinN" <%= props.getProperty("walkinN", "") %> />
                                        </td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="walkinY" <%= props.getProperty("walkinY", "") %> />
                                        </td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.totalDays"/></td>
                                        <td width="25%"><input type="text" name="walkin" size="5"
                                                               class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("walkin", "")) %>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="subtitle"><fmt:message key="form.costQuestionnaire.specialtyItemsPurchased"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6"><fmt:message key="form.costQuestionnaire.question.specialtyItemsLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="5">
                                            <table width="100%">
                                                <tr>
                                                    <td width="35%"><font
                                                            style="font-weight: bold; text-decoration: underline"><fmt:message key="form.costQuestionnaire.label.itemPurchased"/></font></td>
                                                    <td width="40%"><font
                                                            style="font-weight: bold; text-decoration: underline"><fmt:message key="form.costQuestionnaire.label.cost"/></font>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><input type="text" name="itemPurchased1" size="40"
                                                               class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("itemPurchased1", "")) %>"/>
                                                    </td>
                                                    <td>$<input type="text" name="itemCost1" size="10"
                                                                class="textbox"
                                                                value="<%= SafeEncode.forHtmlAttribute(props.getProperty("itemCost1", "")) %>"/></td>
                                                </tr>
                                                <tr>
                                                    <td><input type="text" name="itemPurchased2" size="40"
                                                               class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("itemPurchased2", "")) %>"/>
                                                    </td>
                                                    <td>$<input type="text" name="itemCost2" size="10"
                                                                class="textbox"
                                                                value="<%= SafeEncode.forHtmlAttribute(props.getProperty("itemCost2", "")) %>"/></td>
                                                </tr>
                                                <tr>
                                                    <td><input type="text" name="itemPurchased3" size="40"
                                                               class="textbox"
                                                               value="<%= SafeEncode.forHtmlAttribute(props.getProperty("itemPurchased3", "")) %>"/>
                                                    </td>
                                                    <td>$<input type="text" name="itemCost3" size="10"
                                                                class="textbox"
                                                                value="<%= SafeEncode.forHtmlAttribute(props.getProperty("itemCost3", "")) %>"/></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><a href="javascript: backToPage1();"><<
                                <fmt:message key="form.costQuestionnaire.previousPage"/></a></td>
                            <td align="right"><a href="javascript: goToPage3();"><fmt:message key="form.costQuestionnaire.nextPage"/> >></a></td>
                        </tr>
                    </table>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page3">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="615px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="2"><fmt:message key="form.costQuestionnaire.employmentInformation"/></th>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><fmt:message key="form.costQuestionnaire.instruction.currentEmploymentStatus"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td>
                                            <table width="80%" class="smallTable" border="0" cellspacing="0"
                                                   cellpadding="0">
                                                <tr>
                                                    <td width="30%" class="row"><input type="checkbox"
                                                                                       class="checkbox" name="employed"
                                                            <%= props.getProperty("employed", "") %> /> <fmt:message key="form.costQuestionnaire.label.employed"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="employedFullTime"
                                                            <%= props.getProperty("employedFullTime", "") %> /> <fmt:message key="form.costQuestionnaire.label.fullTime"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="employedPartTime"
                                                            <%= props.getProperty("employedPartTime", "") %> /> <fmt:message key="form.costQuestionnaire.label.partTime"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td width="30%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="selfEmployed"
                                                            <%= props.getProperty("selfEmployed", "") %> /> <fmt:message key="form.costQuestionnaire.label.selfEmployed"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="selfEmployedFullTime"
                                                            <%= props.getProperty("selfEmployedFullTime", "") %> /> <fmt:message key="form.costQuestionnaire.label.fullTime"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="selfEmployedPartTime"
                                                            <%= props.getProperty("selfEmployedPartTime", "") %> /> <fmt:message key="form.costQuestionnaire.label.partTime"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td width="30%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="unemployed"
                                                            <%= props.getProperty("unemployed", "") %> /> <fmt:message key="form.costQuestionnaire.label.unemployed"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="unemployedAble"
                                                            <%= props.getProperty("unemployedAble", "") %> /> <fmt:message key="form.costQuestionnaire.label.ableToWork"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="unemployedUnable"
                                                            <%= props.getProperty("unemployedUnable", "") %> /> <fmt:message key="form.costQuestionnaire.label.unableToWork"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td width="30%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="disability"
                                                            <%= props.getProperty("disability", "") %> /> <fmt:message key="form.costQuestionnaire.label.onDisability"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="disabilityShortTerm"
                                                            <%= props.getProperty("disabilityShortTerm", "") %> /> <fmt:message key="form.costQuestionnaire.label.shortTerm"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="disabilityLongTerm"
                                                            <%= props.getProperty("disabilityLongTerm", "") %> /> <fmt:message key="form.costQuestionnaire.label.longTerm"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td width="30%" class="row"><input type="checkbox"
                                                                                       class="checkbox" name="retired"
                                                            <%= props.getProperty("retired", "") %> /> <fmt:message key="form.costQuestionnaire.label.retired"/>
                                                    </td>
                                                    <td colspan="2" class="row">&nbsp;</td>
                                                </tr>
                                                <tr>
                                                    <td width="30%"><input type="checkbox" class="checkbox"
                                                                           name="homemakerWithOutPaid"
                                                            <%= props.getProperty("homemakerWithOutPaid", "") %> />
                                                        <fmt:message key="form.costQuestionnaire.label.homemakerWithoutPay"/>
                                                    </td>
                                                    <td colspan="2"></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table height="300">
                                                <tr>
                                                    <td></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><a href="javascript: backToPage2();"><<
                                <fmt:message key="form.costQuestionnaire.previousPage"/></a></td>
                            <td align="right"></td>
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
                                                                                          onclick="javascript:if(checkBeforeSave()==true) return onSaveExit(); else return false;"/>
                                <%
                                    }
                                %> <input type="button" value="<fmt:message key='global.btnExit'/>"
                                          onclick="javascript:return onExit();"/> <input type="button"
                                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                                         onclick="javascript:window.print();"/>
                            </td>
                            <td align="right"><fmt:message key="form.costQuestionnaire.studyId"/>: <%= SafeEncode.forHtmlContent(props.getProperty("studyID", "N/A")) %>
                                <input type="hidden" name="studyID"
                                       value="<%= SafeEncode.forHtmlAttribute(props.getProperty("studyID", "N/A")) %>"/></td>
                        </tr>
                        <tr>
                            <td><font style="font-size: 70%">Adapted from SLU cost
                                questionnaire. May 27, 2002</font></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
