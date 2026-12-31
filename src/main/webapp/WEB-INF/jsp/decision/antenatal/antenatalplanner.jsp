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
    The planner of care during a pregnancy: the risks on the left, and beside them the checklist with a date for each
    week, counted from the expected day of birth in the antenatal record. The plan that was saved last is ticked.

    demographicNo, formId  the patient, checked by AntenatalPlannerController, and the antenatal record (0: not saved yet)
--%>
<%@ page import="java.util.Properties,
                 io.github.carlos_emr.carlos.commn.dao.AntenatalReportDao,
                 io.github.carlos_emr.carlos.commn.dao.DesapriskDao,
                 io.github.carlos_emr.carlos.commn.model.Desaprisk,
                 io.github.carlos_emr.carlos.decision.AntenatalConfigLocation,
                 io.github.carlos_emr.carlos.decision.AntenatalPlanner,
                 io.github.carlos_emr.carlos.decision.AntenatalPlannerCheckedFields,
                 io.github.carlos_emr.carlos.decision.PlannerSelections,
                 io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<jsp:useBean id="risks" class="io.github.carlos_emr.carlos.decision.DesAntenatalPlannerRisks_99_12" scope="page"/>
<jsp:useBean id="checklist" class="io.github.carlos_emr.carlos.decision.DesAntenatalPlannerChecklist_99_12" scope="page"/>
<%
    int patient = (Integer) request.getAttribute("demographicNo");
    int formId = (Integer) request.getAttribute("formId");
    DesapriskDao desapriskDao = SpringUtils.getBean(DesapriskDao.class);
%>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Antenatal Planner</title>
    <script type="text/javascript" language="Javascript">
        function onExit() {
            if (confirm("Are you sure you wish to exit without saving your changes?") == true) {
                window.close();
            }
            return (false);
        }

        function popupPage(vheight, vwidth, varpage) { //open a new popup window
            var page = "" + varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=5,left=5";//360,680
            var popup = window.open(page, "editxml", windowprops);
        }
    </script>
</head>
<body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
<form name="planner" method="post" action="${pageContext.request.contextPath}/decision/antenatal/antenatalplannerSave">
    <input type="hidden" name="demographic_no" value="${demographicNo}"/>
    <input type="hidden" name="formId" value="${formId}"/>
    <%
        AntenatalReportDao.PlannerRow plannerRow = AntenatalPlanner.find(SpringUtils.getBean(AntenatalReportDao.class),
                formId, patient);
        String finalEDB = AntenatalPlanner.deliveryDate(plannerRow);
        String riskFileLocation = AntenatalConfigLocation.readableResourceLocation(
                AntenatalConfigLocation.RISK_FILE_NAME,
                application.getResource(
                        "/decision/antenatal/" + AntenatalConfigLocation.RISK_FILE_NAME));

        //get the risk data from table desaprisk for other risk factors
        Desaprisk darp = desapriskDao.search(formId, patient);
        Properties riskDataBean = new Properties();
        String checkedFieldsJson = "[]";

        if (darp != null) {
            String risk_content = darp.getRiskContent();
            String checklist_content = darp.getChecklistContent();
            checkedFieldsJson = AntenatalPlannerCheckedFields.toJsonArray(risk_content, checklist_content);

            riskDataBean = PlannerSelections.savedRisks(risks.getRiskName(riskFileLocation), risk_content);
        }
    %>
    <div id="checked_fields" data-checked-fields="<carlos:encode value='<%= checkedFieldsJson %>' context="htmlAttribute"/>" hidden></div>
    <table bgcolor='silver' width='100%'>
        <tr>
            <td align="left">
                <input type="submit" value=" Save "/>
                <input type="submit" value="Save and Exit" formaction="${pageContext.request.contextPath}/decision/antenatal/antenatalplannerSaveAndExit"/>
                <input type="button" value="  Exit  " onclick="return onExit();"/>
                <input type="button" value="Print"
                       onclick="popupPage(700,800,'${pageContext.request.contextPath}/decision/antenatal/antenatalplannerprint?demographic_no=${demographicNo}&amp;formId=${formId}');"/>
            </td>
            <td align="right">
                <a href=# onClick="popupPage(600,930,'<%= request.getContextPath() %>/decision/antenatal/obarriskedit_99_12');return false;">Edit OB Risks</a> |
                <a href=# onClick="popupPage(600,930,'<%= request.getContextPath() %>/decision/antenatal/obarchecklistedit_99_12');return false;">Edit CheckList</a>
            </td>
        </tr>
    </table>

    <table bgcolor='silver' width='100%'>
        <tr>
            <td width="10%" valign='top'>
                <%
                    out.println(risks.doStuff(riskFileLocation));
                %>
            </td>
            <td>
                    <%
    AntenatalPlanner.apply(plannerRow, riskDataBean);
    if (finalEDB == null) {
        out.println("************No EDB, no check list!**************");
    } else {
        riskDataBean.setProperty("finalEDB", finalEDB);
        String checklistName = "desantenatalplannerchecklist_99_12.xml";
        String checklistLocation = AntenatalConfigLocation.readableResourceLocation(checklistName,
                application.getResource("/decision/antenatal/" + checklistName));
        out.println(checklist.doStuff(checklistLocation, riskDataBean));
    }
%>
        </tr>
    </table>
    <table bgcolor='silver' width='100%'>
        <tr>
            <td align="left">
                <input type="submit" value=" Save "/>
                <input type="submit" value="Save and Exit" formaction="${pageContext.request.contextPath}/decision/antenatal/antenatalplannerSaveAndExit"/>
                <input type="button" value="  Exit  " onclick="return onExit();"/>
                <input type="button" value="Print"
                       onclick="popupPage(700,800,'${pageContext.request.contextPath}/decision/antenatal/antenatalplannerprint?demographic_no=${demographicNo}&amp;formId=${formId}');"/>
            </td>
            <td align="right">
                <a href=# onClick="popupPage(600,930,'<%= request.getContextPath() %>/decision/antenatal/obarriskedit_99_12');return false;">Edit OB Risks</a> |
                <a href=# onClick="popupPage(600,930,'<%= request.getContextPath() %>/decision/antenatal/obarchecklistedit_99_12');return false;">Edit CheckList</a>
            </td>
        </tr>
    </table>

</form>
<script type="text/javascript">
    (function () {
        var dataEl = document.getElementById("checked_fields");
        if (!dataEl || !dataEl.dataset.checkedFields) {
            return;
        }
        var ids;
        try {
            ids = JSON.parse(dataEl.dataset.checkedFields);
        } catch (e) {
            return;
        }
        if (!Array.isArray(ids)) {
            return;
        }
        for (var i = 0; i < ids.length; i++) {
            if (typeof ids[i] !== "string") {
                continue;
            }
            var ele = document.getElementById(ids[i]);
            if (ele && ele.type === "checkbox") {
                ele.checked = true;
            }
        }
    })();
</script>
</body>
</html>
