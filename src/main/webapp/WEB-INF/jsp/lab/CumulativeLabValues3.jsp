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

<%-- ========== PAGE IMPORTS ========== --%>

<%@ page import="java.util.*" %>

<%@ page import="io.github.carlos_emr.carlos.lab.ca.on.*" %>
<%@ page import="io.github.carlos_emr.carlos.util.*" %>

<%@ page import="io.github.carlos_emr.carlos.lab.ca.all.util.CumulativeLabValuesComparator" %>
<%@ page import="org.jdom2.*" %>

<%@ page import="org.jdom2.input.*" %>
<%@ page import="java.io.InputStream" %>
<%@ page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.PatientRecordAccess" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.PatientReadAccess" %>

<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>


<%-- ========== TAGLIB DECLARATIONS ========== --%>
<%@ taglib uri="jakarta.tags.core"      prefix="c"   %>
<%@ taglib uri="jakarta.tags.fmt"       prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn"  %>
<%@ taglib uri="carlos"                 prefix="carlos" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld"  prefix="oscar"    %>
<%@ taglib uri="/WEB-INF/security.tld"   prefix="security" %>

<%-- ========== SECURITY CHECK ========== --%>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_lab" rights="r" reverse="<%=true%>">
    <%authed = false;%>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_lab");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%-- ========== BUSINESS LOGIC ========== --%>
<%
    String demographic_no = request.getParameter("demographic_no");
    final Integer patient;
    try {
        patient = Integer.valueOf(demographic_no);
        if (patient <= 0) throw new IllegalArgumentException("Invalid patient");
    } catch (IllegalArgumentException invalidPatient) {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return;
    }
    SecurityInfoManager security = SpringUtils.getBean(SecurityInfoManager.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    PatientRecordAccess.require(security, loggedInInfo, demographic_no, "_lab", "r");
    PatientReadAccess.requirePatient(security, loggedInInfo, patient, "_lab", SecurityInfoManager.READ);

    LinkedHashMap<String, String> nameMap = new LinkedHashMap<>();
    List<String> idList = new ArrayList<>();
    Map<String, LinkedHashMap<String, Hashtable>> measIdMap = new HashMap<>();
    List<Hashtable<String, String>> dateList = new ArrayList<>();

    try {
        InputStream is = application.getResource("/WEB-INF/measurements.xml").openStream();
        SAXBuilder saxParser = io.github.carlos_emr.carlos.utility.XmlUtils.createSecureSAXBuilder();
        Document doc = saxParser.build(is);
        is.close();

        Element root = doc.getRootElement();
        List items = root.getChildren();

        for (int i = 0; i < items.size(); i++) {
            Element elem = (Element) items.get(i);
            String loinc_code = elem.getAttributeValue("loinc_code");
            String name       = elem.getAttributeValue("name");

            if (!loinc_code.equalsIgnoreCase("NULL")) {
                LinkedHashMap<String, Hashtable> idMap = new LinkedHashMap<>();
                ArrayList labList = CommonLabTestValues.findValuesByLoinc(demographic_no, loinc_code);
                for (int j = 0; j < labList.size(); j++) {
                    Hashtable h  = (Hashtable) labList.get(j);
                    String date  = (String) h.get("date");
                    String id    = (String) h.get("lab_no");
                    String key   = id + "|" + date;
                    idMap.putIfAbsent(key, h);
                    if (!idList.contains(key)) {
                        idList.add(key);
                        Hashtable<String, String> dateIdHash = new Hashtable<>();
                        dateIdHash.put("date", date);
                        dateIdHash.put("id",   id);
                        dateIdHash.put("key",  key);
                        dateList.add(dateIdHash);
                    }
                }
                if (!labList.isEmpty()) {
                    measIdMap.put(loinc_code, idMap);
                    nameMap.put(loinc_code, name);
                }
            } else if (nameMap.isEmpty() && !"NULL".equalsIgnoreCase(name)) {
                nameMap.put("NULL" + i, name);
            } else if (!nameMap.isEmpty()) {
                String[] nameMapKeys = nameMap.keySet().toArray(new String[0]);
                String lastKey = nameMapKeys[nameMapKeys.length - 1];
                if (lastKey.startsWith("NULL") && ("NULL".equalsIgnoreCase(name) || !nameMap.get(lastKey).equalsIgnoreCase("NULL"))) {
                    nameMap.remove(lastKey);
                    if (nameMapKeys.length > 1) {
                        lastKey = nameMapKeys[nameMapKeys.length - 2];
                        if (nameMap.get(lastKey) != null && nameMap.get(lastKey).equalsIgnoreCase("NULL") && name.equalsIgnoreCase("NULL")) {
                            nameMap.remove(lastKey);
                        }
                    }
                }
                nameMap.put("NULL" + i, name);
            }
        }

        if (!nameMap.isEmpty()) {
            String[] nameMapKeys = nameMap.keySet().toArray(new String[0]);
            if (nameMapKeys[nameMapKeys.length - 1].startsWith("NULL")) {
                nameMap.remove(nameMapKeys[nameMapKeys.length - 1]);
            }
        }

    } catch (Exception ex) {
        MiscUtils.getLogger().error("Error loading cumulative lab values", ex);
    }

    CumulativeLabValuesComparator comp = new CumulativeLabValuesComparator();
    Collections.sort(dateList, comp);

    // Pre-format column header dates once so the view stays scriptlet-free
    for (Hashtable<String, String> dateEntry : dateList) {
        String rawDate   = dateEntry.get("date");
        Date   labDate   = UtilDateUtilities.StringToDate(rawDate, "yyyy-MM-dd HH:mm:ss");
        String formatted = (labDate != null) ? UtilDateUtilities.DateToString(labDate, "dd MMM yy") : rawDate;
        dateEntry.put("formattedDate", formatted);
    }

    // Build a flat, view-friendly row list: one map per data or section-header row
    List<Map<String, Object>> tableRows = new ArrayList<>();
    for (Map.Entry<String, String> entry : nameMap.entrySet()) {
        String loincCode = entry.getKey();
        String testName  = entry.getValue();
        Map<String, Object> row = new HashMap<>();
        row.put("loincCode",  loincCode);
        row.put("testName",   testName);
        row.put("isSection",  loincCode.startsWith("NULL"));

        if (!loincCode.startsWith("NULL")) {
            LinkedHashMap<String, Hashtable> idMap = measIdMap.get(loincCode);
            String latestVal  = "";
            String latestDate = "";
            String latestAbn  = "N";
            boolean latestText = false;
            if (idMap != null && !idMap.isEmpty()) {
                Hashtable ht = idMap.get(idMap.keySet().iterator().next());
                latestText = CommonLabTestValues.isTextResult(ht);
                latestVal  = StringUtils.noNull((String) ht.get("result"));
                latestDate = StringUtils.noNull((String) ht.get("date"));
                latestAbn  = StringUtils.noNull((String) ht.get("abn"));
                if (latestDate.length() >= 10) {
                    latestDate = latestDate.substring(0, 10);
                }
            }
            row.put("latestVal",  latestVal);
            row.put("latestDate", latestDate);
            row.put("latestAbn",  latestAbn);
            // A final word result filed as text (#6122) is labelled, so it is not read as a number.
            row.put("latestText", latestText);

            // One cell map per dated column, in sorted date order
            List<Map<String, String>> cells = new ArrayList<>();
            for (Hashtable<String, String> dateEntry : dateList) {
                String collection = dateEntry.get("key");
                String cellVal = "";
                String cellAbn = "N";
                boolean cellText = false;
                if (idMap != null) {
                    Hashtable ht = idMap.get(collection);
                    if (ht != null) {
                        cellVal = StringUtils.noNull((String) ht.get("result"));
                        cellAbn = StringUtils.noNull((String) ht.get("abn"));
                        cellText = CommonLabTestValues.isTextResult(ht);
                    }
                }
                Map<String, String> cell = new HashMap<>();
                cell.put("val", cellVal);
                cell.put("abn", cellAbn);
                cell.put("text", String.valueOf(cellText));
                cells.add(cell);
            }
            row.put("cells", cells);
        }
        tableRows.add(row);
    }

    pageContext.setAttribute("demographicNo", demographic_no);
    pageContext.setAttribute("dateList",      dateList);
    pageContext.setAttribute("tableRows",     tableRows);
    pageContext.setAttribute("ctx",           request.getContextPath());
    pageContext.setAttribute("providerNo",    session.getAttribute("user"));
%>

<%-- ========== BUNDLE (single, pre-DOCTYPE) ========== --%>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="lab.cumulativeLab3.unknownFlag" var="unknownFlag"/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <title><fmt:message key="lab.cumulativeLab3.pageTitle"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>

    <style>
        body { padding: 0.75rem; }
        /* Keep headers and dates compact. Full observations may wrap inside their cells. */
        #cumulativeLabTable th,
        #cumulativeLabTable td { white-space: nowrap; font-size: 0.8rem; }
        #cumulativeLabTable .lab-result-cell { white-space: normal; }
        .lab-result-value {
            display: inline-block;
            max-inline-size: 24ch;
            overflow-wrap: break-word;
            vertical-align: top;
        }
        /* Section-header rows (e.g. "Hematology") */
        .lab-section-header > td {
            font-weight: 600;
            background-color: #e8eaf6;
            padding: 0.2rem 0.4rem;
        }
        /* Abnormal value highlighting */
        td.abn-Y, td.abn-H { color: #d32f2f; font-weight: 600; }
        td.abn-A, td.abn-L { color: #e65100; font-weight: 600; }
        .dataTables_wrapper .dataTables_filter,
        .dataTables_wrapper .dataTables_info,
        .dataTables_wrapper .dataTables_paginate { font-size: 0.8rem; }
    </style>
</head>
<body>

<div class="d-flex align-items-center justify-content-between mb-2 pb-2 border-bottom">
    <span class="fw-semibold small">
        <oscar:nameage demographicNo="${carlos:forHtmlAttribute(demographicNo)}"/>
    </span>
    <span class="small text-muted">
        <a href="<%=request.getContextPath()%>/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a>
        &nbsp;|&nbsp;
        <a href="<%=request.getContextPath()%>/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
    </span>
</div>

<div class="table-responsive">
    <p class="alert alert-info" data-carlos-lab-grid-scope="measurements">
        <fmt:message key="lab.measurementGrid.scope"/>
    </p>
    <table id="cumulativeLabTable" class="table table-sm table-bordered table-hover">
        <thead class="table-light">
            <tr>
                <th><fmt:message key="lab.cumulativeLab3.colTest"/></th>
                <th><fmt:message key="lab.cumulativeLab3.colLatestValue"/></th>
                <th><fmt:message key="lab.cumulativeLab3.colLastDone"/></th>
                <c:forEach items="${dateList}" var="dateEntry">
                    <th>
                        <a href="#"
                           data-seg-id="${carlos:forHtmlAttribute(dateEntry['id'])}"
                           title="${carlos:forHtmlAttribute(dateEntry['date'])}"
                           data-provider-no="${carlos:forHtmlAttribute(providerNo)}"
                           onclick="reportWindow('${carlos:forJavaScriptAttribute(ctx)}/lab/CA/ALL/ViewLabDisplay?segmentID=' + this.dataset.segId + '&amp;providerNo=' + this.dataset.providerNo); return false;">
                            ${carlos:forHtml(dateEntry['formattedDate'])}
                        </a>
                    </th>
                </c:forEach>
            </tr>
        </thead>
        <tbody>
            <c:forEach items="${tableRows}" var="row">
                <c:choose>
                    <c:when test="${row['isSection']}">
                        <c:choose>
                            <c:when test="${row['testName'] eq 'NULL'}">
                                <tr class="lab-section-header">
                                    <td colspan="${3 + fn:length(dateList)}">&nbsp;</td>
                                </tr>
                            </c:when>
                            <c:otherwise>
                                <tr class="lab-section-header">
                                    <td colspan="${3 + fn:length(dateList)}">${carlos:forHtml(row['testName'])}</td>
                                </tr>
                            </c:otherwise>
                        </c:choose>
                    </c:when>
                    <c:otherwise>
                        <tr>
                            <td>${carlos:forHtml(row['testName'])}</td>
                            <td class="lab-result-cell abn-${carlos:forHtmlAttribute(row['latestAbn'])}"><span class="lab-result-value">${carlos:forHtml(row['latestVal'])}</span><c:if test="${row['latestText']}"> <span class="badge text-bg-light border" data-carlos-lab-text-result="true"><fmt:message key="lab.measurement.textResult"/></span></c:if><c:if test="${row['latestAbn'] eq 'U'}"> <abbr title="${carlos:forHtmlAttribute(unknownFlag)}">?</abbr></c:if></td>
                            <td>${carlos:forHtml(row['latestDate'])}</td>
                            <c:forEach items="${row['cells']}" var="cell">
                                <td class="lab-result-cell abn-${carlos:forHtmlAttribute(cell['abn'])}"><span class="lab-result-value">${carlos:forHtml(cell['val'])}</span><c:if test="${cell['text'] eq 'true'}"> <span class="badge text-bg-light border" data-carlos-lab-text-result="true"><fmt:message key="lab.measurement.textResult"/></span></c:if><c:if test="${cell['abn'] eq 'U'}"> <abbr title="${carlos:forHtmlAttribute(unknownFlag)}">?</abbr></c:if></td>
                            </c:forEach>
                        </tr>
                    </c:otherwise>
                </c:choose>
            </c:forEach>
        </tbody>
    </table>
</div>

<script>

    function reportWindow(page) {
        var props = 'height=660,width=960,location=no,scrollbars=yes,menubar=no,toolbar=no,resizable=yes,top=0,left=0';
        var popup = window.open(page, 'labreport', props);
        if (popup) { popup.focus(); }
    }
</script>

</body>
</html>
