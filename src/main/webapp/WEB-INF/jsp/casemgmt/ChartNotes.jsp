<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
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
<%--
    ChartNotes.jsp — Renders the clinical notes panel inside the encounter page.

    Rendered as the CaseManagementView "ajaxView" result into the encounter
    layout's #notCPP container: on chart open through viewFullChart(false), and
    again on every filter or save reload. newEncounterLayout.jsp must never also
    include it server-side; that produced two note panels per chart. Displays
    filtered and sorted clinical notes for a patient, with inline editing, issue
    assignment, and template insertion. Patient-specific links (Browse Notes) use
    the patient this request carries; the login-wide EctSessionBean supplies entry
    metadata only when it belongs to this chart's patient (issue #4556).

    The 1 MB buffer (page directive + response.setBufferSize) prevents Tomcat 11
    from truncating large AJAX forward responses. Without it, the
    CsrfGuardScriptInjectionFilter's CaptureResponseWrapper can overflow the
    default 8 KB JSP buffer during forward dispatch, causing silent truncation
    of the notes HTML.

    @since 2006-01-01
--%>

<%@page buffer="1024kb" %>
<% response.setBufferSize(1024 * 1024); %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>


<%@include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<fmt:setLocale value="<%= LocaleUtils.resolveBundleLocale(request) %>"/>
<fmt:setBundle basename="oscarResources"/>
<%@taglib uri="/WEB-INF/caisi-tag.tld" prefix="caisi" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>


<%@page import="java.util.List, java.util.Set, java.util.Iterator, java.text.SimpleDateFormat, java.util.Date" %>

<%@page import="io.github.carlos_emr.carlos.casemgmt.web.formbeans.*" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.model.*" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.*" %>








<%@page import="io.github.carlos_emr.carlos.model.security.Secrole" %>




<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>


<%@page import="io.github.carlos_emr.CarlosProperties" %>
<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>


<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>


<%@page import="io.github.carlos_emr.carlos.casemgmt.web.CheckBoxBean" %>
<%@page import="io.github.carlos_emr.carlos.managers.ProgramManager2" %>
<%@ page import="io.github.carlos_emr.carlos.managers.DemographicManager" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext" %>
<%@ page import="io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.*" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>

<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_casemgmt.notes" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_casemgmt.notes");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

    String chartPatientNo;
    try {
        chartPatientNo = EncounterPatientContext.requireDemographicNo(request);
    } catch (IllegalArgumentException invalidPatient) {
        response.sendError(400);
        return;
    }
    String demoNo = chartPatientNo;
    String demographicNo = chartPatientNo;
    String privateConsentEnabledProperty = CarlosProperties.getInstance().getProperty("privateConsentEnabled");
    boolean privateConsentEnabled = privateConsentEnabledProperty != null && privateConsentEnabledProperty.equals("true");
    DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
    Demographic demographic = demographicManager.getDemographic(loggedInInfo, Integer.parseInt(demoNo));
    DemographicExt infoExt = demographicManager.getDemographicExt(loggedInInfo, Integer.parseInt(demoNo), "informedConsent");
    pageContext.setAttribute("demographic", demographic);
    // Calculators drop-down beside Filter: only the calculators the clinic has switched on
    // (Administration > eChart > eChart Display Settings). Sex and age go to CARLOS's own
    // calculators only; EchartCalculator.url never adds them to an outside site's address.
    pageContext.setAttribute("chartCalculators",
            SpringUtils.getBean(EchartCalculatorResolver.class).enabledCalculators());
    pageContext.setAttribute("chartPatientSex", demographic == null ? null : demographic.getSex());
    pageContext.setAttribute("chartPatientAge", demographic == null ? null : demographic.getAge());
    boolean showPopup = false;
    if (infoExt == null || !"yes".equalsIgnoreCase(infoExt.getValue())) {
        showPopup = true;
    }

    ProgramManager2 programManager2 = SpringUtils.getBean(ProgramManager2.class);

    boolean showConsentsThisTime = false;
    String[] privateConsentPrograms = CarlosProperties.getInstance().getProperty("privateConsentPrograms", "").split(",");
    ProgramProvider pp = programManager2.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
    if (pp != null) {
        for (int x = 0; x < privateConsentPrograms.length; x++) {
            if (privateConsentPrograms[x].equals(pp.getProgramId().toString())) {
                showConsentsThisTime = true;
            }
        }
    }

    try {
        Facility facility = loggedInInfo.getCurrentFacility();

        String pId = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.resolve(request);
        if (pId == null) {
            pId = "";
        }

        EctSessionBean bean = EncounterPatientContext.entryOrLoggedIn(request, loggedInInfo, chartPatientNo);
        // Encounter metadata belongs to the explicitly named chart.
        pageContext.setAttribute("chartPatientNo", chartPatientNo);

        // This chart's own entry provider: the patient's remembered entry, or the logged-in provider
        // when this login has not entered the chart. The login-wide bean's belongs to whichever chart
        // was entered last, so taking it only when it was this chart's still changed the same chart's
        // edit warnings with the order its windows were opened in (issue #4673).
        String provNo = EncounterPatientContext.entryProvider(request, loggedInInfo, chartPatientNo);
        String dateFormat = "dd-MMM-yyyy H:mm";
        SimpleDateFormat jsfmt = new SimpleDateFormat("MMM dd, yyyy");
        Date dToday = new Date();
        String strToday = jsfmt.format(dToday);
        String frmName = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(request, demographicNo);
        CaseManagementEntryFormBean cform = (CaseManagementEntryFormBean) session.getAttribute(frmName);
        if (request.getParameter("caseManagementEntryForm") == null) {
            request.setAttribute("caseManagementEntryForm", cform);
        }
%>

<%-- Shared libraries for the standalone route (casemgmt/ViewChartNotes). When this fragment is
     inserted into #notCPP by CarlosAjax/update(), external <script src> tags are stripped and
     not re-loaded (Prototype evalScripts semantics); only the inline scripts below run. --%>
<script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-3.7.1.min.js"></script>
<script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui-1.14.2.min.js"></script>
<script type="text/javascript">jQuery.noConflict();</script>
<link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui-1.14.2.min.css">
<!-- Prototype.js/Scriptaculous removed — using prototype-compat.js shim + carlos-ajax.js (Phase 4d migration) -->
<!-- jQuery.noConflict() frees $ for the Prototype shim; use jQuery() or jQuery.ajax() for jQuery calls -->
<script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/prototype-compat.js" type="text/javascript"></script>
<script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/carlos-ajax.js" type="text/javascript"></script>
<!-- vanilla JS autocomplete select box (replaces Scriptaculous Autocompleter.SelectBox) -->
<script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/select.js" type="text/javascript"></script>
<script>
    // A standalone response needs the same initial context as the full chart layout.
    // Fragments inserted into an existing chart retain the containing window's context.
    if (typeof window.carlosChartContext === 'undefined') {
        window.carlosChartContext = '<%= SafeEncode.forJavaScript(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request)) %>';
    }
</script>
<script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/newCaseManagementView.js.jsp?v=<%= System.currentTimeMillis() %>"></script>
<script type="text/javascript">
    ctx = "${carlos:forJavaScript(ctx)}";
    imgPrintgreen.src = ctx + "/encounter/graphics/printerGreen.png"; //preload green print image so firefox will update properly
    providerNo = "<%=provNo%>";
    demographicNo = "<carlos:encode value='<%= demographicNo %>' context="javaScriptBlock"/>";
    case_program_id = "<%=pId%>";

    <caisi:isModuleLoad moduleName="caisi">
    caisiEnabled = true;
    </caisi:isModuleLoad>

    <%
    CarlosProperties props = CarlosProperties.getInstance();
    String requireIssue = props.getProperty("caisi.require_issue","true");
    if(requireIssue != null && requireIssue.equals("false")) {
    //require issue is false%>
    requireIssue = false;
    <% } %>

    <%
        String requireObsDate = props.getProperty("caisi.require_observation_date","true");
        if(requireObsDate != null && requireObsDate.equals("false")) {
        //do not need observation date%>
    requireObsDate = false;
    <% } %>


    strToday = "<%=strToday%>";

    notesIncrement = parseInt("<%=CarlosProperties.getInstance().getProperty("num_loaded_notes", "20") %>");

    jQuery(document).ready(function () {
        // Resets the pagination state an earlier render of this fragment left behind, loads
        // the newest page and arms the scroll poll; see notesLoadFirstPage() in
        // newCaseManagementView.js.jsp.
        notesLoadFirstPage();
    });

    <% if( request.getAttribute("NoteLockError") != null ) { %>
    alert("<carlos:encode value='<%= String.valueOf(request.getAttribute("NoteLockError")) %>' context="javaScriptBlock"/>");
    <%}%>

</script>
<div id="topContent">
    <form name="caseManagementViewForm" action="${pageContext.request.contextPath}/CaseManagementView" method="post">
        <% if (io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request) != null) { %>
        <input type="hidden" name="chartContext" value="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request)) %>"/>
        <% } %>
        <input type="hidden" name="demographicNo" value="<carlos:encode value='<%= demographicNo %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="providerNo" value="<%=provNo%>"/>
        <input type="hidden" name="tab" value="Current Issues"/>
        <input type="hidden" name="hideActiveIssue" id="hideActiveIssue"/>
        <input type="hidden" name="ectWin.rowOneSize" id="rowOneSize"/>
        <input type="hidden" name="ectWin.rowTwoSize" id="rowTwoSize"/>
        <input type="hidden" name="chain" value="list">
        <input type="hidden" name="method" value="view">
        <input type="hidden" id="check_issue" name="check_issue">
        <%-- Today uses an ISO server day so the print calendars can format it in the chart locale. --%>
        <input type="hidden" id="serverDate" value="<%=strToday%>"
               data-print-date="<carlos:encode value='<%=dToday.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()%>' context="htmlAttribute"/>">
        <input type="hidden" id="resetFilter" name="resetFilter" value="false">

        <div id="filteredresults">
            <c:if test="${not empty caseManagementViewForm.filter_providers}">
                <fieldset class="filterresult">
                    <legend><fmt:message key="encounter.providers.title"/></legend>
                    <c:forEach var="filter_provider" items="${caseManagementViewForm.filter_providers}" varStatus="status">
                        <c:choose>
                            <c:when test="${filter_provider == 'a'}">All</c:when>
                            <c:otherwise>
                                <c:forEach var="provider" items="${providers}">
                                    <c:if test="${filter_provider == provider.providerNo}">
                                        ${provider.formattedName}<br>
                                    </c:if>
                                </c:forEach>
                            </c:otherwise>
                        </c:choose>
                    </c:forEach>
                </fieldset>
            </c:if>
        
            <c:if test="${not empty caseManagementViewForm.filter_roles}">
                <fieldset class="filterresult">
                    <legend><fmt:message key="encounter.roles.title"/></legend>
                    <c:forEach var="filter_role" items="${caseManagementViewForm.filter_roles}" varStatus="status">
                        <c:choose>
                            <c:when test="${filter_role == 'a'}">All</c:when>
                            <c:otherwise>
                                <c:forEach var="role" items="${roles}">
                                    <c:if test="${filter_role == role.id}">
                                        ${role.name}<br>
                                    </c:if>
                                </c:forEach>
                            </c:otherwise>
                        </c:choose>
                    </c:forEach>
                </fieldset>
            </c:if>
        
            <c:if test="${not empty caseManagementViewForm.note_sort}">
                <fieldset class="filterresult">
                    <legend><fmt:message key="encounter.sort.title"/></legend>
                    ${caseManagementViewForm.note_sort}<br>
                </fieldset>
            </c:if>
        
            <c:if test="${not empty caseManagementViewForm.issues}">
                <fieldset class="filterresult">
                    <legend><fmt:message key="encounter.issues.title"/></legend>
                    <c:forEach var="filter_issue" items="${caseManagementViewForm.issues}" varStatus="status">
                        <c:choose>
                            <c:when test="${filter_issue == 'a'}">All</c:when>
                            <c:when test="${filter_issue == 'n'}">None</c:when>
                            <c:otherwise>
                                <c:forEach var="issue" items="${cme_issues}">
                                    <c:if test="${filter_issue == issue.issue.id}">
                                        ${issue.issueDisplay.description}<br>
                                    </c:if>
                                </c:forEach>
                            </c:otherwise>
                        </c:choose>
                    </c:forEach>
                </fieldset>
            </c:if>
        </div>        
        <button type="button" id="quickChart" onclick="return viewFullChart(fullChart !== 'true');"><fmt:message key="encounter.fullChart.msg"/></button>
        <button type="button" id="notesFilterToggle" aria-controls="filter" aria-expanded="false"
                onclick="return showFilter();"><fmt:message key="encounter.Filter.title"/></button>
        <%-- Calculators drop-down (moved here from the chart header). Each entry opens its calculator
             in a popup from THIS window, so a CARLOS calculator's "paste to note" reaches the open
             note through window.opener. The last argument marks an outside site, which is opened
             without an opener. Buttons, not links: the addresses can carry the patient's sex
             and age, and are never exposed as a followable URL. Behaviour (open/close, Escape,
             click-away) lives in newCaseManagementView.js.jsp, because this panel is inserted by
             script and its own inline scripts would not run. Hidden entirely when the clinic has
             switched every calculator off. --%>
        <c:if test="${not empty chartCalculators}">
            <style>
                .chart-calculator-item:hover, .chart-calculator-item:focus { background: #e9ecef !important; outline: none; }
            </style>
            <span class="chart-calculators" style="position:relative;display:inline-block;">
                <button type="button" id="chartCalculatorsToggle" aria-haspopup="true" aria-expanded="false"
                        aria-controls="chartCalculatorsMenu"
                        onclick="return toggleChartCalculators();"><fmt:message key="encounter.calculators.button"/> &#9662;</button>
                <span id="chartCalculatorsMenu" role="menu" hidden
                      style="position:absolute;left:0;top:100%;z-index:1000;min-width:240px;background:#fff;border:1px solid #adb5bd;border-radius:4px;box-shadow:0 2px 8px rgba(0,0,0,0.15);padding:4px 0;">
                    <c:forEach var="calculator" items="${chartCalculators}">
                        <button type="button" role="menuitem" class="chart-calculator-item"
                                style="display:block;width:100%;text-align:left;border:0;background:none;padding:4px 12px;white-space:nowrap;"
                                onclick="return openChartCalculator(${calculator.popupHeight}, ${calculator.popupWidth}, '${carlos:forJavaScriptAttribute(calculator.url(pageContext.request.contextPath, chartPatientSex, chartPatientAge))}', '${carlos:forJavaScriptAttribute(calculator.windowName)}', ${calculator.external});"><fmt:message key="${calculator.labelKey}"/></button>
                    </c:forEach>
                </span>
            </span>
        </c:if>
        <%-- CDS source links, for a patient with imported CDS clinical notes or additional categories
             only; the tag emits no markup for anyone else. They share this row's free space, so the
             notes below start at the same place for every patient. --%>
        <source:cdsChartSourceLinks demographicNo="<%= demographicNo %>"/>
        <div id="filter" style="display:none;margin-top: 5px; margin-left: 5px;margin-right: 5px;">
            <input type="button" value="Hide" onclick="return filter(false);"/>
            <input type="button" value="<fmt:message key="encounter.resetFilter.title"/>"
                   onclick="return filter(true);"/>

            <table style="border-collapse:collapse;width:100%;">
                <tr>
                    <th>
                        <fmt:message key="encounter.providers.title"/>
                    </th>
                    <th>
                        Role
                    </th>
                    <th>
                        <fmt:message key="encounter.sort.title"/>
                    </th>
                    <th>
                        <fmt:message key="encounter.issues.title"/>
                    </th>
                </tr>
                <tr>
                    <td style="border-left:solid #ddddff 3px">
                        <div style="height:150px;overflow:auto">
                            <ul style="padding:0;margin:0;list-style:none inside none">
                                <li>
                                    <input type="checkbox" name="filter_providers" value="a" onclick="filterCheckBox(this)" />
                                    <fmt:message key="encounter.sortAll.title"/>
                                </li>
                                <%
                                    @SuppressWarnings("unchecked")
                                    Set<Provider> providers = (Set<Provider>) request.getAttribute("providers");

                                    // Layout includes may not carry standalone CaseManagementView filter collections.
                                    String providerNo;
                                    Provider prov;
                                    if (providers != null) {
                                        Iterator<Provider> iter = providers.iterator();
                                        while (iter.hasNext()) {
                                            prov = iter.next();
                                            providerNo = prov.getProviderNo();
                                %>
                                <li>
                                    <input type="checkbox" name="filter_providers" value="<%= providerNo %>" onclick="filterCheckBox(this)" /><carlos:encode value='<%= prov.getFormattedName() %>' context="html"/>
                                </li>
                                <%
                                        }
                                    }
                                %>
                            </ul>
                        </div>
                    </td>
                    <td style="border-left:solid #ddddff 3px">
                        <div style="height:150px;overflow:auto">
                            <ul style="padding:0;margin:0;list-style:none inside none">
                                <li>
                                    <input type="checkbox" name="filter_roles" value="a" onclick="filterCheckBox(this)" />
                                    <fmt:message key="encounter.sortAll.title"/>
                                </li>
                                <%
                                    @SuppressWarnings("unchecked")
                                    List roles = (List) request.getAttribute("roles");
                                    if (roles != null) {
                                        for (int num = 0; num < roles.size(); ++num) {
                                            Secrole role = (Secrole) roles.get(num);
                                %>
                                <li>
                                    <input type="checkbox" name="filter_roles" value="<%=String.valueOf(role.getId())%>" onclick="filterCheckBox(this)" />
                                    <carlos:encode value='<%= role.getName() %>' context="html"/>
                                </li>
                                <%
                                        }
                                    }
                                %>
                            </ul>
                        </div>
                    </td>
                    <td style="border-left:solid #ddddff 3px">
                        <div style="height:150px;overflow:auto">
                            <ul style="padding:0;margin:0;list-style:none inside none">
                                <li><input type="radio" name="note_sort" value="observation_date_asc"/>
                                    <fmt:message key="encounter.sortDateAsc.title"/>
                                </li>
                                <li><input type="radio" name="note_sort" value="observation_date_desc"/>
                                    <fmt:message key="encounter.sortDateDesc.title"/>
                                </li>
                                <li><input type="radio" name="note_sort" value="providerName"/>
                                    <fmt:message key="encounter.provider.title"/>
                                </li>
                                <li><input type="radio" name="note_sort" value="programName"/>
                                    <fmt:message key="encounter.program.title"/>
                                </li>
                                <li><input type="radio" name="note_sort" value="roleName"/>
                                    <fmt:message key="encounter.role.title"/>
                                </li>
                            </ul>
                        </div>
                    </td>
                    <td style="border-left:solid #ddddff 3px;">
                        <div style="height:150px;overflow:auto">
                            <ul style="padding:0;margin:0;list-style:none inside none">
                                <li>
                                    <input type="checkbox" name="issues" value="a" onclick="filterCheckBox(this)" />
                                    <fmt:message key="encounter.sortAll.title"/>
                                </li>
                                <li>
                                    <input type="checkbox" name="issues" value="n" onclick="filterCheckBox(this)" />None
                                </li>

                                <%
                                    @SuppressWarnings("unchecked")
                                    List issues = (List) request.getAttribute("cme_issues");
                                    if (issues != null) {
                                        for (int num = 0; num < issues.size(); ++num) {
                                            CheckBoxBean issue_checkBoxBean = (CheckBoxBean) issues.get(num);
                                %>
                                <li>
                                    <input type="checkbox" name="issues" value="<%=String.valueOf(issue_checkBoxBean.getIssue().getId())%>"
                                                   onclick="filterCheckBox(this)" />
                                    <%=issue_checkBoxBean.getIssueDisplay().getResolved().equals("resolved") ? "* " : ""%> <carlos:encode value='<%= issue_checkBoxBean.getIssueDisplay().getDescription() %>' context="html"/>
                                </li>
                                <%
                                        }
                                    }
                                %>
                            </ul>
                        </div>
                    </td>
                </tr>
            </table>
        </div>

        <div id="encounterTools">
            <%
                if (privateConsentEnabled && showPopup && showConsentsThisTime) {
            %>
            <div id="informedConsentDiv" style="background-color: orange; padding: 5px; font-weight: bold;">
                <oscar:oscarPropertiesCheck value="true" property="STUDENT_PARTICIPATION_CONSENT">
                    <input type="checkbox" value="" name="studentParticipationConsentCheck"
                           id="studentParticipationConsentCheck"
                           onClick="return doStudentParticipationCheck('<carlos:encode value='<%= demoNo %>' context="javaScriptAttribute"/>');"/>
                    <label for="studentParticipationConsentCheck"><fmt:message key="casemgmt.chartnotes.studentParticipationConsent"/></label>
                </oscar:oscarPropertiesCheck>
                <oscar:oscarPropertiesCheck value="false" property="STUDENT_PARTICIPATION_CONSENT">
                    <input type="checkbox" value="" name="informedConsentCheck" id="informedConsentCheck"
                           onClick="return doInformedConsent('<carlos:encode value='<%= demoNo %>' context="javaScriptAttribute"/>');"/>
                    <label for="informedConsentCheck"><fmt:message key="casemgmt.chartnotes.informedConsent"/></label>
                </oscar:oscarPropertiesCheck>
            </div>
            <%
                }
            %>
            <fieldset>
                <%-- Legend and placeholder were literal English here, so this panel stayed in
                     English on a translated chart (reported by phc007). Both resolve from the
                     browser locale like the rest of the page now. The placeholder has to go
                     through a var + EL attribute because an attribute value cannot hold a tag.

                     The label image's alt is the input's accessible name, so it carries the
                     legend ("Quick Open"), not the placeholder: the placeholder is a hint list
                     ending in an ellipsis, and a screen reader would otherwise announce that
                     list as the field's name.

                     The input's size follows the placeholder's own length (two characters of
                     slack, which shows the English hint whole at 24), so a translated hint is
                     not cut off; it never drops below the original 16, so a short translation
                     still leaves room to type a template name. --%>
                <legend><fmt:message key="encounter.templateSearch.legend"/></legend>

                <fmt:message key="encounter.templateSearch.legend" var="templateSearchLegend"/>
                <fmt:message key="encounter.templateSearch.namePlaceholder" var="templateNamePlaceholder"/>
                <label for="enTemplate"><img alt="${carlos:forHtmlAttribute(templateSearchLegend)}"
                     src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/edit-find.png"></label>
                <input id="enTemplate" placeholder="${carlos:forHtmlAttribute(templateNamePlaceholder)}"
                       size="${fn:length(templateNamePlaceholder) gt 14 ? fn:length(templateNamePlaceholder) + 2 : 16}"
                       type="text" value=""
                       onkeypress="return grabEnterGetTemplate(event)">

                <div class="enTemplate_name_auto_complete" id="enTemplate_list" style="z-index: 1; display: none">
                    &nbsp;
                </div>
            </fieldset>

        </div>
    </form>
</div>


<%-- Insert smart note templates here --%>
<div style="display:none;" id="templateContainer">
    <div id="templatePlaceholder">
        <%-- place holder --%>
    </div>
</div>
<%-- Insert smart note templates here --%>
<form name="caseManagementEntryForm" id="caseManagementEntryForm" action="<%=request.getContextPath()%>/CaseManagementEntry" method="post">
        <% if (io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request) != null) { %>
        <input type="hidden" name="chartContext" value="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request)) %>"/>
        <% } %>
    <input type="hidden" name="demographicNo" value="<carlos:encode value='<%= demographicNo %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="includeIssue" value="off"/>
    <%
        String apptNo = request.getParameter("appointmentNo");
        if (apptNo == null || apptNo.equals("") || apptNo.equals("null")) {
            apptNo = "0";
        }

        String apptDate = request.getParameter("appointmentDate");
        if (apptDate == null || apptDate.equals("") || apptDate.equals("null")) {
            apptDate = UtilDateUtilities.getToday("yyyy-MM-dd");
        }

        String startTime = request.getParameter("start_time");
        if (startTime == null || startTime.equals("") || startTime.equals("null")) {
            startTime = "00:00:00";
        }

        String apptProv = request.getParameter("apptProvider");
        if (apptProv == null || apptProv.equals("") || apptProv.equals("null")) {
            apptProv = "none";
        }

        String provView = request.getParameter("providerview");
        if (provView == null || provView.equals("") || provView.equals("null")) {
            provView = provNo;
        }
    %>

    <input type="hidden" name="appointmentNo" value="<carlos:encode value='<%= apptNo %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="appointmentDate" value="<carlos:encode value='<%= apptDate %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="start_time" value="<carlos:encode value='<%= startTime %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="billRegion"
                 value="<%=(CarlosProperties.getInstance().getProperty("billregion","")).trim().toUpperCase()%>"/>
    <input type="hidden" name="apptProvider" value="<carlos:encode value='<%= apptProv %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="providerview" value="<carlos:encode value='<%= provView %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="toBill" id="toBill" value="false">
    <input type="hidden" name="from" value="casemgmt">
    <input type="hidden" name="method" value="save">
    <input type="hidden" name="change_diagnosis" value="${carlos:forHtmlAttribute(change_diagnosis)}">
    <input type="hidden" name="changeDiagnosisIssueId" value="${carlos:forHtmlAttribute(changeDiagnosisIssueId)}">
    <input type="hidden" name="newIssueId" id="newIssueId">
    <input type="hidden" name="newIssueName" id="newIssueName">
    <input type="hidden" name="ajax" value="false">
    <input type="hidden" name="chain" value="">
    <input type="hidden" name="caseNote.program_no" value="<%=pId%>">
    <input type="hidden" name="noteId" value="0">
    <input type="hidden" name="note_edit" value="">
    <input type="hidden" name="sign" value="off">
    <input type="hidden" name="verify" value="off">
    <input type="hidden" name="forceNote" value="false">
    <input type="hidden" name="newNoteIdx" value="">
    <input type="hidden" name="notes2print" id="notes2print" value="">
    <input type="hidden" name="printCPP" id="printCPP" value="false">
    <input type="hidden" name="printRx" id="printRx" value="false">
    <input type="hidden" name="printLabs" id="printLabs" value="false">
    <input type="hidden" name="printPreventions" id="printPreventions" value="false">
    <input type="hidden" name="printAllergies" id="printAllergies" value="false">
    <input type="hidden" name="encType" id="encType" value="">
    <input type="hidden" name="pType" id="pType" value="">
    <input type="hidden" name="pStartDate" id="pStartDate" value="">
    <input type="hidden" name="pEndDate" id="pEndDate" value="">

    <span id="notesLoading">
		<img src="${carlos:forHtmlAttribute(ctx)}/images/DMSLoader.gif">Loading Notes...
	</span>
    <%-- Shown by notesLoader() when a notes fetch rendered nothing (issue #3609); the link
         asks for the batch again and re-arms the scroll poll. Hidden until then. --%>
    <span id="notesLoadFailed" role="alert" style="display: none;">
        <fmt:message key="encounter.Index.msgNotesLoadFailed"/>
        <button type="button" onclick="notesRetryLoad();"><fmt:message key="encounter.Index.btnRetryLoadNotes"/></button>
    </span>


    <div id="issueList"
         style="background-color: #FFFFFF; height: 440px; width: 350px; position: absolute; z-index: 1; display: none; overflow: auto;">
        <table id="issueTable" class="enTemplate_name_auto_complete"
               style="position: relative; left: 0; display: none;">
            <tr>
                <td style="height: 430px; vertical-align: bottom;">
                    <div class="enTemplate_name_auto_complete" id="issueAutocompleteList"
                         style="position: relative; left: 0; display: none;"></div>
                </td>
            </tr>
        </table>
    </div>
    <div id="encMainDivWrapper">
        <div id="encMainDiv" data-chart-patient="<carlos:encode value='<%= demographicNo %>' context='htmlAttribute'/>">

        </div>
    </div>
    <div id='control-panel'>
        <div class="row">

            <div id="form-control-panel">
                <div id="save-sign-bill-buttons">
                    <%-- "Display eChart Timer" in the provider's eChart preferences (on by default).
                         setTime() in newEncounterLayout.js.jsp tolerates the button's absence. --%>
                    <% if (SpringUtils.getBean(EchartDisplayPreferenceResolver.class)
                            .resolve(loggedInInfo.getLoggedInProviderNo()).showTimer()) { %>
                    <button type="button" onclick="pasteTimer()" id="aTimer"
                            title="<fmt:message key="encounter.Index.pasteTimer"/>">00:00
                    </button>
                    <button type="button" id="toggleTimer" onclick="toggleATimer(this)"
                            title='<fmt:message key="encounter.Index.toggleTimer"/>'>
                        <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" fill="currentColor"
                             class="bi bi-pause-fill" viewBox="0 0 16 16">
                            <path d="M5.5 3.5A1.5 1.5 0 0 1 7 5v6a1.5 1.5 0 0 1-3 0V5a1.5 1.5 0 0 1 1.5-1.5m5 0A1.5 1.5 0 0 1 12 5v6a1.5 1.5 0 0 1-3 0V5a1.5 1.5 0 0 1 1.5-1.5"></path>
                        </svg>
                    </button>
                    <% } %>
                    <%
                        try {
                        if (facility != null && facility.isEnableGroupNotes()) {
                    %>
                    <input type='image'
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/group-gnote.png" id="groupNoteImg"
                           onclick="event.preventDefault();event.stopPropagation();return selectGroup(document.forms['caseManagementEntryForm'].elements['caseNote.program_no'].value,document.forms['caseManagementEntryForm'].elements['demographicNo'].value);"
                           title='<fmt:message key="encounter.Index.btnGroupNote"/>'>
                    <% }
                        if (facility != null && facility.isEnablePhoneEncounter()) {
                    %>
                    <input type='image' src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/attach.png"
                           id="attachNoteImg"
                           onclick="event.preventDefault();event.stopPropagation();return assign(document.forms['caseManagementEntryForm'].elements['caseNote.program_no'].value,document.forms['caseManagementEntryForm'].elements['demographicNo'].value);"
                           title='<fmt:message key="encounter.Index.btnAttachNote"/>'>
                    <% }
                        } catch (Exception facilityEx) {
                            io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().error("Facility check error in ChartNotes.jsp", facilityEx);
                        }
                    %>
                    <input type='image'
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/media-floppy.png" id="saveImg"
                           onclick="event.preventDefault();event.stopPropagation();return saveNoteAjax('save', 'list');"
                           title='<fmt:message key="encounter.Index.btnSave"/>'>
                    <input type='image'
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/document-new.png" id="newNoteImg"
                           onclick="newNote(event); return false;"
                           title='<fmt:message key="encounter.Index.btnNew"/>'>
                    <input type='image'
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/note-save.png" id="signSaveImg"
                           onclick="document.forms['caseManagementEntryForm'].sign.value='on';event.preventDefault();event.stopPropagation();return savePage('saveAndExit', '');"
                           title='<fmt:message key="encounter.Index.btnSignSave"/>'>
                    <input type='image'
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/verify-sign.png" id="signVerifyImg"
                           onclick="document.forms['caseManagementEntryForm'].sign.value='on';document.forms['caseManagementEntryForm'].verify.value='on';event.preventDefault();event.stopPropagation();return savePage('saveAndExit', '');"
                           title='<fmt:message key="encounter.Index.btnSign"/>'>
                    <%
                        // A chart entered from the messenger hides Bill; another window's entry must not.
                        if (bean.source == null) {
                    %>
                    <input type='image'
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/dollar-sign-icon.png"
                           onclick="document.forms['caseManagementEntryForm'].sign.value='on';document.forms['caseManagementEntryForm'].toBill.value='true';event.preventDefault();event.stopPropagation();return savePage('saveAndExit', '');"
                           title='<fmt:message key="encounter.Index.btnBill"/>'>
                    <%
                        }
                    %>


                    <input type='image'
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/system-log-out.png"
                           onclick='closeEnc(event);return false;' title='<fmt:message key="global.btnExit"/>'>
                    <input type='image'
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/document-print.png"
                           onclick="return printSetup(event);"
                           title='<fmt:message key="encounter.Index.btnPrint"/>' id="imgPrintEncounter">
            </div>
                </div>
        </div>
        <div class="row">
            <div id="note-control-panel">
                <c:if test="${not empty chartPatientNo}">
                <button type="button"
                        onclick="popupPage(500,200,'noteBrowser${carlos:forJavaScriptAttribute(chartPatientNo)}',chartActionUrl('/casemgmt/ViewNoteBrowser?demographic_no=${carlos:forJavaScriptAttribute(carlos:forUriComponent(chartPatientNo))}&FirstTime=1'));">
                    <fmt:message key="encounter.Index.BrowseNotes"/></button>
                </c:if>
                <button type="button" onclick="notesLoadAll();"><fmt:message key="encounter.Index.btnLoadAllNotes"/></button>
                <button type="button" onclick="toggleFullViewForAll();"><fmt:message key="encounter.Index.btneExpandLoadedNotes"/></button>
                <button type="button" onclick="toggleCollapseViewForAll();"><fmt:message key="encounter.Index.btnCollapseLoadedNotes"/></button>
            </div>
        </div>
    </div>

</form>

<script type="text/javascript">
    jQuery(function () {
        initializeIssueAutocomplete(document);
    });
</script>

<%
    } catch (Exception e) {
        MiscUtils.getLogger().error("Unexpected error.", e);
    }
    try { out.flush(); } catch (java.io.IOException flushEx) {
        MiscUtils.getLogger().debug("Failed to flush ChartNotes.jsp output", flushEx);
    }
%>
