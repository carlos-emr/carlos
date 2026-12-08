<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

    String demographic_no = request.getParameter("demographic_no") != null ? request.getParameter("demographic_no") : ("null");
    String form_no = request.getParameter("formId") != null ? request.getParameter("formId") : ("0");
    String curUser_no = (String) session.getAttribute("user");
%>
<%@ page
        import="java.util.*, io.github.carlos_emr.*, java.lang.*, java.io.*"
        errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<jsp:useBean id="riskDataBean" class="java.util.Properties" scope="page"/>
<jsp:useBean id="risks"
             class="io.github.carlos_emr.carlos.decision.DesAntenatalPlannerRisks_99_12" scope="page"/>
<jsp:useBean id="checklist"
             class="io.github.carlos_emr.carlos.decision.DesAntenatalPlannerChecklist_99_12" scope="page"/>
<%@ include file="/WEB-INF/jsp/admin/dbconnection.jsp" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.decision.AntenatalConfigLocation" %>
<%@ page import="io.github.carlos_emr.carlos.decision.AntenatalPlannerCheckedFields" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Desaprisk" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DesapriskDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.AntenatalReportDao" %>
<%@ page import="io.github.carlos_emr.SxmlMisc" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    DesapriskDao desapriskDao = SpringUtils.getBean(DesapriskDao.class);
%>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>Antenatal Planner</title>
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    <script type="text/javascript" language="Javascript">

    </script>
</head>
<body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
<%
    //get the risk data from formAR1
    String finalEDB = null, wt = null, ht = null;
    String patientName = null;

    int formId = 0;
    try { formId = Integer.parseInt(form_no); } catch (NumberFormatException ignored) { }
    if (formId > 0) {
        AntenatalReportDao.PlannerRow planner = SpringUtils.getBean(AntenatalReportDao.class)
                .findPlanner(formId, Integer.parseInt(demographic_no));
        if (planner != null) {
            finalEDB = planner.edb();
            patientName = planner.patientName();
            wt = planner.weight();
            ht = planner.height();
            for (String flag : planner.checked()) riskDataBean.setProperty(flag, "checked");
        }
    }

    //get the risk data from table desaprisk for other risk factors
    Desaprisk darp = desapriskDao.search(Integer.parseInt(form_no), Integer.parseInt(demographic_no));
    String checkedFieldsJson = "[]";

    if (darp != null) {
        String risk_content = darp.getRiskContent();
        String checklist_content = darp.getChecklistContent();
        checkedFieldsJson = AntenatalPlannerCheckedFields.toJsonArray(risk_content, checklist_content);

        String riskFileLocation = AntenatalConfigLocation.readableResourceLocation(
                AntenatalConfigLocation.RISK_FILE_NAME,
                application.getResource(
                        "/decision/antenatal/" + AntenatalConfigLocation.RISK_FILE_NAME));


        //set the riskdata bean from xml file
        Properties savedar1risk1 = risks.getRiskName(riskFileLocation); //risk_55
        StringBuffer tt;

        for (Enumeration e = savedar1risk1.propertyNames(); e.hasMoreElements(); ) {
            tt = new StringBuffer().append(e.nextElement());
            if (SxmlMisc.getXmlContent(risk_content, "risk_" + tt.toString()) != null) {
                riskDataBean.setProperty(tt.toString(), "checked");
            }
        }
    }
%>
<div id="checked_fields" data-checked-fields="<carlos:encode value='<%= checkedFieldsJson %>' context="htmlAttribute"/>" hidden></div>
<table bgcolor='silver' width='100%' cellspacing=0 cellpadding=0>
    <tr>
        <td><font color='blue'><carlos:encode value='<%= patientName %>' context="html"/> | EDB: <carlos:encode value='<%= finalEDB %>' context="html"/>
        </font></td>
        <td align="right"><input type="button" name="submit"
                                 value="Print" onclick="window.print();"/> <input type="button"
                                                                                  value="  Exit  "
                                                                                  onclick="javascript:window.close();"/>
        </td>
    </tr>
</table>

<%
    if (finalEDB == null || finalEDB == "") out.println("************No EDB, no check list!**************");
    else {
        riskDataBean.setProperty("finalEDB", finalEDB);
        if (wt != null && ht != null && !wt.equals("") && !ht.equals("")) {
            boolean bNum = true;
            for (int ii = 0; ii < wt.length(); ii++) {
                if (wt.charAt(ii) == '.') {
                    ii++;
                    continue;
                }
                if ((wt.charAt(ii) < '0') || (wt.charAt(ii) > '9')) {
                    bNum = false;
                    break;
                }
            }
            for (int ii = 0; ii < ht.length(); ii++) {
                if (ht.charAt(ii) == '.') {
                    ii++;
                    continue;
                }
                if ((ht.charAt(ii) < '0') || (ht.charAt(ii) > '9')) {
                    bNum = false;
                    break;
                }
            }
            if (bNum) {
                if (Float.parseFloat(wt) <= 150 && Float.parseFloat(wt) >= 40 && Float.parseFloat(ht) <= 3 && Float.parseFloat(ht) >= 1) {
                    float bmi = Float.parseFloat(wt) / Float.parseFloat(ht) * Float.parseFloat(ht);
                    if ((bmi > 0) && (bmi < 20)) {
                        riskDataBean.setProperty("97", "checked");
                    }
                    if ((bmi > 19) && (bmi < 26)) {
                        riskDataBean.setProperty("98", "checked");
                    }
                    if (bmi > 25) {
                        riskDataBean.setProperty("99", "checked");
                    }
                }
            }
        }

        String checkListFilePath = application.getRealPath("/decision/antenatal/desantenatalplannerchecklist_99_12.xml");

        File file = new File(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR") + "desantenatalplannerchecklist_99_12.xml");
        if (file.isFile() || file.canRead()) {
            checkListFilePath = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR") + "desantenatalplannerchecklist_99_12.xml";
        }

        out.println(checklist.doStuff(new String(checkListFilePath), riskDataBean));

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
