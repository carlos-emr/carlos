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
    The annual review of a patient: the risks on the left, and beside them the checklist that follows from the risks,
    the age and the sex. The plan that was saved last for this form is ticked.

    demographicNo, formId  the patient, checked by AnnualReviewController, and the annual form (0: not saved yet)
--%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp"
         import="java.io.StringReader,
                 java.util.ArrayList,
                 java.util.HashMap,
                 java.util.List,
                 java.util.Map,
                 java.util.Properties,
                 javax.xml.parsers.DocumentBuilder,
                 javax.xml.parsers.DocumentBuilderFactory,
                 org.w3c.dom.Document,
                 org.w3c.dom.Node,
                 org.w3c.dom.NodeList,
                 org.xml.sax.InputSource,
                 io.github.carlos_emr.carlos.commn.dao.DemographicDao,
                 io.github.carlos_emr.carlos.commn.dao.DesAnnualReviewPlanDao,
                 io.github.carlos_emr.carlos.commn.model.Demographic,
                 io.github.carlos_emr.carlos.commn.model.DesAnnualReviewPlan,
                 io.github.carlos_emr.carlos.decision.AnnualReviewConfig,
                 io.github.carlos_emr.carlos.decision.PlannerSelections,
                 io.github.carlos_emr.carlos.util.UtilDateUtilities,
                 io.github.carlos_emr.carlos.utility.SafeEncode,
                 io.github.carlos_emr.carlos.utility.SpringUtils,
                 io.github.carlos_emr.carlos.utility.XmlUtils" %>
<jsp:useBean id="risks"
             class="io.github.carlos_emr.carlos.decision.DesAnnualReviewPlannerRisk" scope="page"/>
<jsp:useBean id="checklist"
             class="io.github.carlos_emr.carlos.decision.DesAnnualReviewPlannerChecklist" scope="page"/>
<%
    int patient = (Integer) request.getAttribute("demographicNo");
    int formId = (Integer) request.getAttribute("formId");
    DemographicDao demographicDao = SpringUtils.getBean(DemographicDao.class);
    DesAnnualReviewPlanDao desAnnualReviewPlanDao = SpringUtils.getBean(DesAnnualReviewPlanDao.class);
    String riskLocation = AnnualReviewConfig.RISK.location(application);
    String checklistLocation = AnnualReviewConfig.CHECKLIST.location(application);
%>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <script type="text/javascript" src="<%= request.getContextPath() %>/decision/annualreview/annualreviewplanner.js"></script>
    <title>ANNUAL HEALTH REVIEW PLANNER</title>
    <script type="text/javascript" language="Javascript">
        function onExit() {
            if (confirm("Are you sure you wish to exit without saving your changes?") == true) {
                window.close();
            }

            return (false);
        }

        function popupPage(vheight, vwidth, varpage) {
            //open a new popup window
            var page = "" + varpage;

            windowprops = "height=" + vheight + ",width=" + vwidth +
                ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=5,left=5";

            //360,680
            var popup = window.open(page, "editxml", windowprops);
        }
    </script>
</head>
<body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
<form name="planner" method="post" action="${pageContext.request.contextPath}/decision/annualreview/annualreviewplannerSave">
    <input type="hidden" name="demographic_no" value="${demographicNo}"/>
    <input type="hidden" name="formId" value="${formId}"/>
    <%
        DesAnnualReviewPlan darp = desAnnualReviewPlanDao.search(formId, patient);
        String risk_content = darp == null ? null : darp.getRiskContent();
        String checklist_content = darp == null ? null : darp.getChecklistContent();

        //find the age and sex of the patient from demographic table
        Demographic d = demographicDao.getDemographic(String.valueOf(patient));
        int age = 0;
        String sex = null;

        if (d != null) {
            age = UtilDateUtilities.calcAge(d.getYearOfBirth(), d.getMonthOfBirth(), d.getDateOfBirth());
            sex = d.getSex();
        }

        Properties riskDataBean = PlannerSelections.annualReview(
                risks.getRiskName(riskLocation), darp, age, sex);
    %>
    <%
        // Generate a JSON array of checked field names server-side to avoid DOM-based XSS
        // (js/xss-through-dom: prevents DOM text from being re-parsed as HTML/XML in JS)
        List<String> checkedFieldNames = new ArrayList<>();
        Map<String, String> savedRiskFields = new HashMap<>();
        try {
            String combinedXml = "<planner>"
                    + (risk_content != null ? risk_content : "")
                    + (checklist_content != null ? checklist_content : "")
                    + "</planner>";
            DocumentBuilderFactory dbFactory = XmlUtils.createSecureDocumentBuilderFactory();
            DocumentBuilder db = dbFactory.newDocumentBuilder();
            Document xmlDoc = db.parse(new InputSource(new StringReader(combinedXml)));
            NodeList children = xmlDoc.getDocumentElement().getChildNodes();
            for (int ci = 0; ci < children.getLength(); ci++) {
                Node child = children.item(ci);
                if (child.getNodeType() != Node.ELEMENT_NODE) continue;
                if (child.getNodeName().startsWith("risk_")) {
                    savedRiskFields.put(child.getNodeName(), child.getTextContent());
                }
                if ("checked".equals(child.getTextContent())) {
                    checkedFieldNames.add(child.getNodeName().toLowerCase());
                }
            }
        } catch (Exception xmlEx) {
            // XML parse failure: checkedFieldNames stays empty, checkboxes won't be pre-checked
        }
        StringBuilder checkedJson = new StringBuilder("[");
        for (int ci = 0; ci < checkedFieldNames.size(); ci++) {
            if (ci > 0) checkedJson.append(",");
            checkedJson.append("\"").append(SafeEncode.forJson(checkedFieldNames.get(ci))).append("\"");
        }
        checkedJson.append("]");
    %>
    <script type="application/json" id="checked_fields"><%= checkedJson.toString() %></script>
    <table bgcolor='silver' width='100%'>
        <tr>
            <td align="left">
                <input type="submit" value=" Save "/>
                <input type="submit" value="Save and Exit" formaction="${pageContext.request.contextPath}/decision/annualreview/annualreviewplannerSaveAndExit"/>
                <input type="button" value="  Exit  " onclick="return onExit();"/>
                <input type="button" value="Print"
                       onclick="popupPage(700,800,'${pageContext.request.contextPath}/decision/annualreview/annualreviewplannerprint?demographic_no=${demographicNo}&amp;formId=${formId}');"/>
            </td>
            <td align="right"><a href=#
                                 onClick="popupPage(600,930,'<%= request.getContextPath() %>/decision/annualreview/riskedit');return false;"> Edit
                Risk </a> | <a href=#
                               onClick="popupPage(600,930,'<%= request.getContextPath() %>/decision/annualreview/checklistedit');return false;">
                Edit CheckList </a></td>
        </tr>
    </table>
    <table bgcolor='silver' width='100%'>
        <tr>
            <td width="20%" valign='top'>
                <%
                    out.println(risks.doStuff(riskLocation, savedRiskFields));
                %>
            </td>
            <td>
            <%
                out.println(checklist.doStuff(checklistLocation, riskDataBean));
            %>

        </tr>
    </table>
    <table bgcolor='silver' width='100%'>
        <tr>
            <td align="left">
                <input type="submit" value=" Save "/>
                <input type="submit" value="Save and Exit" formaction="${pageContext.request.contextPath}/decision/annualreview/annualreviewplannerSaveAndExit"/>
                <input type="button" value="  Exit  " onclick="return onExit();"/>
                <input type="button" value="Print"
                       onclick="popupPage(700,800,'${pageContext.request.contextPath}/decision/annualreview/annualreviewplannerprint?demographic_no=${demographicNo}&amp;formId=${formId}');"/>
            </td>
            <td align="right"><a href=#
                                 onClick="popupPage(600,930,'<%= request.getContextPath() %>/decision/annualreview/riskedit');return false;"> Edit
                Risks </a> | <a href=#
                                onClick="popupPage(600,930,'<%= request.getContextPath() %>/decision/annualreview/checklistedit');return false;">
                Edit CheckList </a></td>
        </tr>
    </table>
</form>
</body>
</html>
