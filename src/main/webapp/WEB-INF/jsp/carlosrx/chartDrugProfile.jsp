<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page
        import="java.util.*, io.github.carlos_emr.carlos.demographic.data.*" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


<%
    String labType = StringUtils.noNull(request.getParameter("labType"));
    String demographicNo = StringUtils.noNull(request.getParameter("demographic_no"));
    String testName = StringUtils.noNull(request.getParameter("testName"));
    String identifier = request.getParameter("identifier");
    if (identifier == null) {
        identifier = "NULL";
    }

    DemographicData dData = new DemographicData();

    Demographic demographic = dData.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo);


    RxPrescriptionData prescriptData = new RxPrescriptionData();
    RxPrescriptionData.Prescription[] arr = {};
    arr = prescriptData.getUniquePrescriptionsByPatient(Integer.parseInt(demographicNo));

    StringBuffer sb = new StringBuffer();
    Hashtable h = new Hashtable();
    String drugForGraph = "";
    // The Med List form posts selectionSubmitted. An unticked checkbox sends nothing, so without
    // it "every box cleared" was indistinguishable from the first visit and graphed (and ticked)
    // every product again (#5004). Only the first visit defaults to all non-custom products.
    boolean selectionSubmitted = "true".equals(request.getParameter("selectionSubmitted"));
    if (selectionSubmitted || request.getParameterValues("drug") != null) {
        String[] drugs = request.getParameterValues("drug");
        if (drugs == null) {
            drugs = new String[0];
        }
        for (String d : drugs) {
            sb.append("&drug=" + SafeEncode.forUriComponent(d));
            h.put(d, "drug");
        }
    } else {
        for (int idx = 0; idx < arr.length; ++idx) {
            RxPrescriptionData.Prescription drug = arr[idx];
            if (!drug.isCustom()) {
                sb.append("&drug=" + SafeEncode.forUriComponent(drug.getRegionalIdentifier()));
                h.put(drug.getRegionalIdentifier(), "drug");
            }
        }
    }
    drugForGraph = sb.toString();


%>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">
<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>

<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath()%>/js/global.js"></script>
    <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    <title><fmt:message key="oscarRx.chartDrugProfile.title"/></title>
    <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css">
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    <style>
        :where(.rx-report, .rx-report-header) > tbody > tr > td { padding: 0; }
        .rx-report-header > tbody > tr > td { padding: 3px; }
    </style>
</head>

<script language="JavaScript">
    function getComment() {
        var commentVal = prompt('<fmt:message key="oscarMDS.segmentDisplay.msgComment"/>', '');
        document.acknowledgeForm.comment.value = commentVal;
        return true;
    }

    function popupStart(vheight, vwidth, varpage, windowname) {
        var page = varpage;
        windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
        var popup = window.open(varpage, windowname, windowprops);
    }
</script>

<body>
<table role="presentation" class="rx-report" style="width: 100%; height: 100%; border-spacing: 0">
    <tr>
        <td style="vertical-align: top">

            <table role="presentation" class="rx-report-header" style="width: 100%; border-spacing: 0; background-color: black">
                <tr>
                    <td class="Cell" style="width: 66%; text-align: left">
                        <div style="color:white;margin-left:5px;" class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                    </td>
                    <td style="text-align: right">

                        <input type="button" value="<fmt:message key="global.btnClose"/>" onClick="window.close()"/>
                        <input type="button" value="<fmt:message key="global.btnPrint"/>" onClick="window.print()"/>


                    </td>
                </tr>
            </table>


            <fmt:message key="clinical.graph.alt" var="graphAlt"/>
            <img id="measurementGraph" alt="${carlos:forHtmlAttribute(graphAlt)}" src="<%= request.getContextPath() %>/encounter/GraphMeasurements?method=ChartMeds&demographic_no=<carlos:encode value='<%= demographicNo %>' context="uriComponent"/><%=drugForGraph%>"/>
            <p id="graphUnavailable" hidden role="alert"><fmt:message key="clinical.graph.unavailable"/>
                <button type="button" onclick="window.location.reload()"><fmt:message key="clinical.graph.retry"/></button>
            </p>
            <script data-carlos-graph-recovery>
                (function () {
                    const image = document.getElementById('measurementGraph');
                    const warning = document.getElementById('graphUnavailable');
                    if (!image || !warning) throw new Error('Graph recovery markup is missing');
                    image.addEventListener('error', function () { warning.hidden = false; });
                    // A cached failure may finish before the listener is attached.
                    if (image.complete && image.naturalWidth === 0) warning.hidden = false;
                }());
            </script>


            <fieldset>
                <legend>Med List</legend>
                <form action="<%= request.getContextPath() %>/carlosrx/ViewChartDrugProfile">
                    <input type="hidden" name="labType" value="<carlos:encode value='<%= labType %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="demographic_no" value="<carlos:encode value='<%= demographicNo %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="testName" value="<carlos:encode value='<%= testName %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="identifier" value="<carlos:encode value='<%= identifier %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="selectionSubmitted" value="true"/>
                    <input type="submit" value="Add Meds to Graph"/>
                    <ul>
                        <%


                            if (arr != null) {
                                MiscUtils.getLogger().debug("ARR " + arr.length);
                            }

                            long now = System.currentTimeMillis();
                            long month = 1000L * 60L * 60L * 24L * 30L;
                            for (int idx = 0; idx < arr.length; ++idx) {
                                RxPrescriptionData.Prescription drug = arr[idx];
                                if (drug.isArchived()) {
                                    continue;
                                }

                                if (drug.isCustom()) {
                                    continue;
                                }
                                String styleColor = "";
                                if (drug.isCurrent() && (drug.getEndDate().getTime() - now <= month)) {
                                    styleColor = "style=\"color:orange;font-weight:bold;\"";
                                } else if (drug.isCurrent()) {
                                    styleColor = "style=\"color:red;\"";
                                }
                        %>
                        <li><label><input type="checkbox"  <%=getChecked(h, drug.getRegionalIdentifier())%> name="drug"
                                   value="<carlos:encode value='<%= drug.getRegionalIdentifier() %>' context="htmlAttribute"/>"/> <carlos:encode value='<%= drug.getFullOutLine().replaceAll(";", " ") %>' context="html"/></label>
                        </li>
                        <%
                            }
                        %>
                    </ul>
                    <input type="submit" value="Add Meds to Graph"/>
                </form>
            </fieldset>
        </td>
    </tr>
</table>
<h5>Note: This tool does not chart custom drugs</h5>
</body>
</html>

<%!
    String getChecked(Hashtable h, String reg) {
        if (reg == null || reg.isEmpty()) {
            return "";
        }
        if (h != null && h.containsKey(reg)) {
            return "checked";
        }
        return "";
    }
%>
