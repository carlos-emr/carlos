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
<%--
    Displays active RH workflow records and workflow help links.
    Features: workflow listing and About/License windows within the application context.
    Parameters: no workflow-type request parameter is consumed; this page uses RH.
    Authentication is enforced by the existing workflow entry point; each row links its patient.
    @since 2026-09-19
--%>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page
        import="io.github.carlos_emr.carlos.demographic.data.*, java.util.*, io.github.carlos_emr.carlos.util.*, io.github.carlos_emr.carlos.workflow.*" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString" %>
<%@ page import="io.github.carlos_emr.carlos.workflow.WorkFlowDS" %>
<%@ page import="io.github.carlos_emr.carlos.workflow.WorkFlowFactory" %>
<%@ page import="io.github.carlos_emr.carlos.workflow.WorkFlowInfo" %>
<%@ page import="io.github.carlos_emr.carlos.workflow.WorkFlow" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ page import="io.github.carlos_emr.carlos.utility.TableSortValues" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%

    String provider = (String) session.getAttribute("user");


%>


<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title>WorkFlow</title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

        <link rel="stylesheet" type="text/css"
              href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css">
        <link rel="stylesheet" type="text/css" media="all"
              href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>
        <script language="javascript" type="text/javascript"
                src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>


        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

        <script type="text/javascript">
            var denominator_fields = new Array();
            var denom_xtras;
            denominator_fields[denominator_fields.length] = "denominator_provider_no";


            function processExtraFields(t) {
                var currentDenom = t.options[t.selectedIndex].value;
                //Hide all extra denom fields
                for (i = 0; i < denominator_fields.length; i++) {
                    document.getElementById(denominator_fields[i]).style.display = 'none';
                }
                try {
                    var fields_to_turn_on = denom_xtras[currentDenom];

                    //get list of extra
                    for (i = 0; i < fields_to_turn_on.length; i++) {
                        document.getElementById(fields_to_turn_on[i]).style.display = '';
                    }
                } catch (e) {
                    alert(e);
                }


            }
        </script>

        <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
    </head>

    <body class="BodyStyle" vlink="#0000FF">
    <!-- -->
    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" width="100">workFlow</td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td><%=  request.getAttribute("name") != null ? request.getAttribute("name") : ""%>
                        </td>
                        <td>&nbsp;</td>
                        <td style="text-align: right"><a
                                href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn" valign="top">&nbsp;</td>
            <td valign="top" class="MainTableRightColumn">

                <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

                <%


                    String workflowType = "RH";//request.getParameter("workflowType");
                    //WorkFlowState workFlow = new WorkFlowState();
                    WorkFlowFactory flowFactory = new WorkFlowFactory();
                    WorkFlow flow = flowFactory.getWorkFlow(workflowType);
                    ArrayList<Hashtable> activeList = flow.getActiveWorkFlowList();

                    if (activeList != null && activeList.size() > 0) {
                        DemographicNameAgeString deName = DemographicNameAgeString.getInstance();
                        List<Hashtable> workList = deName.readableRows(LoggedInInfo.getLoggedInInfoFromSession(request), activeList, "demographic_no");
                        if (workList.size() < activeList.size()) {
                %>
                <div class="alert alert-warning" role="status" id="restrictedPatientsOmitted">
                    <fmt:message key="report.msgRestrictedPatientsOmitted"/>
                </div>
                <%      } %>

                <table data-carlos-table class="carlos-sort-arrows tabular_list results" id="results_table">
                    <thead>
                    <tr>
                        <th scope="col"><span data-table-sort>Type</span></th>
                        <th scope="col"><span data-table-sort>Create Date</span></th>
                        <th scope="col"><span data-table-sort>Demographic</span></th>
                        <th scope="col"><span data-table-sort>EDD</span></th>
                        <th scope="col"><span data-table-sort>State</span></th>
                        <th scope="col"><span data-table-sort>Weeks</span></th>
                        <th scope="col"><span data-table-sort>Next Appt</span></th>
                    </tr>
                    </thead>
                    <tbody>
                    <%
                        WorkFlowDS wfDS = flow.getWorkFlowDS();

                        for (int j = 0; j < workList.size(); j++) {
                            Hashtable h = workList.get(j);
                          Map<String, String> demoHash = deName.getNameAgeSexHashtable(LoggedInInfo.getLoggedInInfoFromSession(request), ""+h.get("demographic_no"));
                            String colour = "";

                            WorkFlowInfo wfi = flow.executeRules(wfDS, h);
                            colour = wfi.getColour();
                            Date dueDate = (Date) h.get("completion_date");
                            String gestAge = dueDate == null ? "" : String.valueOf(UtilDateUtilities.calculateGestationAge(new Date(), dueDate));
                    %>
                    <tr style="background-color: <%=colour%>">
                        <td><a
                                href="<carlos:encode value='<%= request.getContextPath() + flow.getLink(""+h.get("demographic_no"),""+h.get("ID")) %>' context="htmlAttribute"/>"
                                target="_blank"><%=h.get("workflow_type")%>
                        </a></td>
                        <td data-sort-type="date" data-sort-value="<carlos:encode value='<%= TableSortValues.value(h.get("create_date_time")) %>' context="htmlAttribute"/>"><%=h.get("create_date_time")%>
                        </td>
                        <td><a
                                href="javascript: function myFunction() {return false; }"
                                onclick="popup(700,1000,'<%= request.getContextPath() %>/demographic/DemographicEdit?demographic_no=<%=(String) h.get("demographic_no")%>','master')"
					title="Master File"> <carlos:encode value='<%= demoHash.get("lastName") %>' context="html"/>, <carlos:encode value='<%= demoHash.get("firstName") %>' context="html"/>
                        </a></td>
                        <td data-sort-type="date" data-sort-value="<carlos:encode value='<%= TableSortValues.value(dueDate) %>' context="htmlAttribute"/>"><%=h.get("completion_date")%>
                        </td>
                        <td><%=flow.getState("" + h.get("current_state"))%>
                        </td>
                        <td data-sort-type="number" data-sort-value="<carlos:encode value='<%= gestAge %>' context="htmlAttribute"/>"><%=gestAge%>
                        </td>
                        <c:set var="__enc_1"><carlos:encode value='<%= (String) h.get("demographic_no") %>' context="htmlAttribute"/></c:set>
                        <c:set var="nextAppointment"><oscar:nextAppt demographicNo="${__enc_1}" /></c:set>
                        <td data-sort-type="date" data-sort-value="<carlos:encode value='<%= TableSortValues.dateValue((String) pageContext.getAttribute("nextAppointment")) %>' context="htmlAttribute"/>">
                            ${carlos:forHtml(nextAppointment)}
                        </td>
                    </tr>
                    <%}%>
                    </tbody>
                </table>
                <%} else {%>
                <div>None in List</div>
                <%}%>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
            <td class="MainTableBottomRowRightColumn" valign="top">&nbsp;</td>
        </tr>
    </table>

    <script type="text/javascript">
        //Calendar.setup( { inputField : "asOfDate", ifFormat : "%Y-%m-%d", showsTime :false, button : "date", singleClick : true, step : 1 } );


    </script>
    </body>
</html>
