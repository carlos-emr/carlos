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
    The checklist of the annual review for the printer, with what was ticked in the plan that was saved last.

    demographicNo, formId  the patient, checked by AnnualReviewController, and the annual form (0: not saved yet)
--%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp"
         import="java.io.StringReader,
                 java.util.ArrayList,
                 java.util.List,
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
    <title>Planner</title>
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    <style type="text/css">
        @media print {
            /* Force background colors and borders to print */
            * {
                -webkit-print-color-adjust: exact !important;
                print-color-adjust: exact !important;
                color-adjust: exact !important;
            }

            /* Hide print button when printing */
            input[type="button"] {
                display: none;
            }

            /* Ensure tables print correctly */
            table {
                page-break-inside: avoid;
            }

            /* Preserve all colors */
            body, td, th {
                color: black;
            }
        }

        @media screen {
            /* Ensure colors show on screen too */
            * {
                -webkit-print-color-adjust: exact;
                print-color-adjust: exact;
            }
        }
    </style>
</head>
<body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
<%

    DesAnnualReviewPlan darp = desAnnualReviewPlanDao.search(formId, patient);

    if (darp != null) {
        String checklist_content = darp.getChecklistContent();
%>
<script type="application/json" id="checked_fields"><%
        // Generate a JSON array of checked field names server-side to avoid DOM-based XSS
        // (js/xss-through-dom: prevents DOM text from being re-parsed as HTML/XML in JS)
        List<String> checkedFieldNames = new ArrayList<>();
        try {
            String combinedXml = "<planner>"
                    + (checklist_content != null ? checklist_content : "")
                    + "</planner>";
            DocumentBuilderFactory dbFactory = XmlUtils.createSecureDocumentBuilderFactory();
            DocumentBuilder db = dbFactory.newDocumentBuilder();
            Document xmlDoc = db.parse(new InputSource(new StringReader(combinedXml)));
            NodeList children = xmlDoc.getDocumentElement().getChildNodes();
            for (int ci = 0; ci < children.getLength(); ci++) {
                Node child = children.item(ci);
                if (child.getNodeType() == Node.ELEMENT_NODE
                        && "checked".equals(child.getTextContent())) {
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
        out.print(checkedJson.toString());
%></script>

<%
    }

    //find the age and sex of the patient from demographic table
    Demographic d = demographicDao.getDemographic(String.valueOf(patient));
    int age = 0;
    String sex = null, patientName = null;
    if (d != null) {
        age = UtilDateUtilities.calcAge(d.getYearOfBirth(), d.getMonthOfBirth(), d.getDateOfBirth());
        sex = d.getSex();
        patientName = d.getFormattedName();
    }
    Properties riskDataBean = PlannerSelections.annualReview(
            risks.getRiskName(riskLocation), darp, age, sex);

%>
<table bgcolor='silver' width='100%' cellspacing=0 cellpadding=0>
    <tr>
        <td style="color: blue"><%= SafeEncode.forHtmlContent(patientName) %> <%= SafeEncode.forHtmlContent(sex) %> <%= SafeEncode.forHtmlContent(Integer.toString(age)) %></td>
        <td align="right">
            <input type="button" value="Print" onclick="window.print();"/>
            <input type="button" value="  Exit  " onclick="window.close();"/>
        </td>
    </tr>
</table>

<%
    out.println(checklist.doStuff(checklistLocation, riskDataBean));
%>

</body>
</html>
