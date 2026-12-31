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
    The checklist of the pregnancy for the printer, with what was ticked in the plan that was saved last.

    demographicNo, formId  the patient, checked by AntenatalPlannerController, and the antenatal record (0: not saved yet)
--%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp"
         import="java.util.Properties,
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
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>Antenatal Planner</title>
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
</head>
<body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
<%
    AntenatalReportDao.PlannerRow plannerRow = AntenatalPlanner.find(SpringUtils.getBean(AntenatalReportDao.class),
            formId, patient);
    String finalEDB = AntenatalPlanner.deliveryDate(plannerRow);
    String patientName = plannerRow == null ? null : plannerRow.patientName();
    //get the risk data from table desaprisk for other risk factors
    Desaprisk darp = desapriskDao.search(formId, patient);
    Properties riskDataBean = new Properties();
    String checkedFieldsJson = "[]";

    if (darp != null) {
        String risk_content = darp.getRiskContent();
        String checklist_content = darp.getChecklistContent();
        checkedFieldsJson = AntenatalPlannerCheckedFields.toJsonArray(risk_content, checklist_content);

        String riskFileLocation = AntenatalConfigLocation.readableResourceLocation(
                AntenatalConfigLocation.RISK_FILE_NAME,
                application.getResource(
                        "/decision/antenatal/" + AntenatalConfigLocation.RISK_FILE_NAME));
        riskDataBean = PlannerSelections.savedRisks(risks.getRiskName(riskFileLocation), risk_content);
    }
%>
<div id="checked_fields" data-checked-fields="<carlos:encode value='<%= checkedFieldsJson %>' context="htmlAttribute"/>" hidden></div>
<table bgcolor='silver' width='100%' cellspacing=0 cellpadding=0>
    <tr>
        <td><font color='blue'><carlos:encode value='<%= patientName %>' context="html"/> | EDB: <carlos:encode value='<%= finalEDB %>' context="html"/>
        </font></td>
        <td align="right">
            <input type="button" value="Print" onclick="window.print();"/>
            <input type="button" value="  Exit  " onclick="window.close();"/>
        </td>
    </tr>
</table>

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
