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

<%@ page import="io.github.carlos_emr.carlos.carlosrx.RxPageResolver" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicListSearch" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.PatientReadAccess" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>

<%--
    Displays the general patient search and recently viewed patient list.
    Features: search result navigation, pagination, and patient selection links.
    Parameters: keyword, search_mode, displaymode, dboperation, ptstatus, orderby,
    limit1 (offset), and limit2 (page size) preserve the current search context.
    Search ordering and merged-record exclusion happen before database pagination;
    one extra matching patient determines whether Next is available.
    Access: requires _search read access. Recent-patient loading excludes missing
    or merged records before pagination and skips records removed during rendering;
    audit history is retained. Patient-specific access remains with destination actions.
    @since 2026.08 (recent-patient corrections and contract documentation)
--%>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_search" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_search");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!DOCTYPE HTML>
<%@page import="java.nio.charset.StandardCharsets" %>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.OscarLogDao" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<%
//     Boolean isMobileOptimized = session.getAttribute("mobileOptimized") != null;

    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    String rxEntryPath = RxPageResolver.prescribe(loggedInInfo);
    Set<Integer> deniedPatients = PatientReadAccess.deniedPatientsFromRequest(request,
            SpringUtils.getBean(SecurityInfoManager.class), loggedInInfo, "_demographic", SecurityInfoManager.READ);

    GregorianCalendar now = new GregorianCalendar();
    int curYear = now.get(Calendar.YEAR);
    int curMonth = (now.get(Calendar.MONTH) + 1);
    int curDay = now.get(Calendar.DAY_OF_MONTH);
    String curProvider_no = (String) session.getAttribute("user");

    // Load "Open Encounter in Tab" preference
    boolean openEncounterInTab = false;
    if (curProvider_no != null) {
        UserPropertyDAO upDao = SpringUtils.getBean(UserPropertyDAO.class);
        UserProperty tabProp = upDao.getProp(curProvider_no, UserProperty.ENCOUNTER_OPEN_IN_TAB);
        openEncounterInTab = tabProp != null && "yes".equalsIgnoreCase(tabProp.getValue());
    }
%>


<%@ page import="java.util.*, java.net.URLEncoder, io.github.carlos_emr.*, io.github.carlos_emr.carlos.util.*" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicMerged" %>

<%@ page import="io.github.carlos_emr.Misc" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@ page import="io.github.carlos_emr.carlos.providers.ProviderNameResolver" %>

<%
    ProviderNameResolver recordedNames = ProviderNameResolver.forPage(request);
    String strOffset = "0";
    String strLimit = "18";
    String deepColor = "#CCCCFF", weakColor = "#EEEEFF";
    if (request.getParameter("limit1") != null) {
        strOffset = request.getParameter("limit1");
    }
    if (request.getParameter("limit2") != null) {
        strLimit = request.getParameter("limit2");
    }

    int offset;
    int limit;
    try {
        offset = Integer.parseInt(strOffset);
    } catch (NumberFormatException e) {
        offset = 0;
    }
    try {
        limit = Integer.parseInt(strLimit);
    } catch (NumberFormatException e) {
        limit = 18;
    }

    limit = Math.clamp(limit, 1, 500);
    offset = Math.clamp(offset, 0, Integer.MAX_VALUE - limit - 1);
    strOffset = String.valueOf(offset);
    strLimit = String.valueOf(limit);

    String displayMode = request.getParameter("displaymode");
    String dboperation = request.getParameter("dboperation");
    // Search terms are bound as data by the DAO. Apply output encoding only when rendering them.
    String keyword = request.getParameter("keyword");
    String orderBy = request.getParameter("orderby");

    String ptStatus = request.getParameter("ptstatus") == null ? "active" : request.getParameter("ptstatus");
    ;

    java.util.ResourceBundle oscarResources = io.github.carlos_emr.carlos.utility.LocaleUtils.getBundle(request.getLocale());
    String noteReason = oscarResources.getString("encounter.noteReason.TelProgress");

    if (CarlosProperties.getInstance().getProperty("disableTelProgressNoteTitleInEncouterNotes") != null
            && CarlosProperties.getInstance().getProperty("disableTelProgressNoteTitleInEncouterNotes").equals("yes")) {
        noteReason = "";
    }

%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="demographic.demographicsearchresults.title"/></title>

        <link rel="stylesheet" type="text/css" media="all"
              href="${pageContext.request.contextPath}/demographic/searchdemographicstyle.css"/>

        <style> .deep {
            background-color: <%= deepColor %>;
        }

        .weak {
            background-color: <%= weakColor %>;
        } </style>

        <script type="text/javascript">

            var openEncounterInTab = <%=openEncounterInTab%>;

            function showHideItem(id) {
                if (document.getElementById(id).style.display == 'inline')
                    document.getElementById(id).style.display = 'none';
                else
                    document.getElementById(id).style.display = 'inline';
            }

            function setfocus() {
                document.titlesearch.keyword.focus();
                document.titlesearch.keyword.select();
            }

            // Search validation is supplied by zdemographicfulltitlesearch.jsp below.

            function popup(vheight, vwidth, varpage) {
                var page = varpage;
                if (openEncounterInTab) { return popupTab(page); }
                windowprops = "height="
                    + vheight
                    + ",width="
                    + vwidth
                    + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
                var popup = window.open(varpage, "<fmt:message key="global.oscarRx"/>_________________$tag________________________________demosearch", windowprops);
                if (popup != null) {
                    if (popup.opener == null) {
                        popup.opener = self;
                    }
                    popup.focus();
                }
            }

            function popupEChart(vheight, vwidth, varpage) { //open a new popup window
                var page = "" + varpage;
                if (openEncounterInTab) { return popupTab(page); }
                windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=20,left=20";
                var popup = window.open(page, "encounter", windowprops);
                if (popup != null) {
                    if (popup.opener == null) {
                        popup.opener = self;
                    }
                    popup.focus();
                }
            }

            /**
             * Writes the selected patient back to the messenger compose/view form in the
             * opener window and closes this search popup.
             *
             * Uses direct DOM access (same pattern as the appointment search popup) rather
             * than a server-side redirect through DemographicLinkMsg, which was unreliable
             * after multi-hop popup navigation. Always defined; only called from onclick
             * links rendered when fromMessenger=true, so harmless in non-messenger contexts.
             *
             * @param {string} keyword   - Patient display name (Last, First)
             * @param {string} demoNo    - Patient demographic number
             */
            function selectForMessenger(keyword, demoNo) {
                try {
                    if (window.opener && !window.opener.closed) {
                        window.opener.document.forms[0].demographic_no.value = demoNo;
                        window.opener.document.forms[0].selectedDemo.value = keyword;
                        window.opener.document.forms[0].keyword.value = keyword;
                    }
                } catch (e) {
                    // cross-window DOM access failed; popup will still close
                }
                window.close();
            }
        </SCRIPT>
    </head>


    <body onLoad="setfocus()">
    <div class="container">
        <div id="demographicSearch" style="margin-bottom: 10px;">
            <h2 style="margin:auto 15px;">
                <svg xmlns="http://www.w3.org/2000/svg" width="20" height="20" fill="currentColor" class="bi bi-search"
                     viewBox="0 0 16 16">
                    <path d="M11.742 10.344a6.5 6.5 0 1 0-1.397 1.398h-.001q.044.06.098.115l3.85 3.85a1 1 0 0 0 1.415-1.414l-3.85-3.85a1 1 0 0 0-.115-.1zM12 6.5a5.5 5.5 0 1 1-11 0 5.5 5.5 0 0 1 11 0"></path>
                </svg>
                Search Patient
            </h2>
            <a href="javascript:void(0)" onclick="showHideItem('demographicSearch');" id="cancelButton"
               class="leftButton top"> <fmt:message key="global.btnCancel"/> </a>
            <%@ include file="zdemographicfulltitlesearch.jsp" %>
        </div>


<form id="search-sort" method="post" action="${pageContext.request.contextPath}/demographic/DemographicSearch">
    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
    <c:forTokens var="searchField" items="keyword,search_mode,displaymode,dboperation,fromMessenger,outofdomain" delims=",">
        <input type="hidden" name="${carlos:forHtmlAttribute(searchField)}" value="${carlos:forHtmlAttribute(param[searchField])}"/>
    </c:forTokens>
    <input type="hidden" name="limit2" value="<%=limit%>"/>
    <input type="hidden" name="ptstatus" value="${carlos:forHtmlAttribute(empty param.ptstatus ? 'active' : param.ptstatus)}"/>
    <input type="hidden" name="limit1" value="0"/>
</form>
<form id="search-page" method="post" action="${pageContext.request.contextPath}/demographic/DemographicSearch">
    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
    <c:forTokens var="searchField" items="keyword,search_mode,displaymode,dboperation,fromMessenger,outofdomain" delims=",">
        <input type="hidden" name="${carlos:forHtmlAttribute(searchField)}" value="${carlos:forHtmlAttribute(param[searchField])}"/>
    </c:forTokens>
    <input type="hidden" name="limit2" value="<%=limit%>"/>
    <input type="hidden" name="ptstatus" value="${carlos:forHtmlAttribute(empty param.ptstatus ? 'active' : param.ptstatus)}"/>
    <c:forTokens var="searchField" items="orderby" delims=",">
        <input type="hidden" name="${carlos:forHtmlAttribute(searchField)}" value="${carlos:forHtmlAttribute(param[searchField])}"/>
    </c:forTokens>
</form>
        <div id="searchResults">
            <a href="javascript:void(0)" onclick="showHideItem('demographicSearch');" id="searchPopUpButton"
               class="rightButton top">Search</a>

            <i><fmt:message key="demographic.demographicsearchresults.msgSearchKeys"/></i> : ${carlos:forHtml(param.keyword)}

            <div class="table-responsive">
            <table id="patientResults" class="table table-sm table-striped">
                <tr class="tableHeadings deep">


                    <% if (fromMessenger) {%>
                    <!-- leave blank -->
                    <th class="demoIdSearch">
                        <button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="demographic_no"><fmt:message key="demographic.demographicsearchresults.btnDemoNo"/></button>
                    </th>
                    <%} else {%>
                    <th class="demoIdSearch">
                        <button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="demographic_no"><fmt:message key="demographic.demographicsearchresults.btnDemoNo"/></button>
                    </th>
                    <th class="links"><fmt:message key="demographic.demographicsearchresults.module"/></th>

                    <%}%>
                    <th class="name"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="last_name"><fmt:message key="demographic.demographicsearchresults.btnDemoName"/></button>
                    </th>
                    <th class="chartNo"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="chart_no"><fmt:message key="demographic.demographicsearchresults.btnChart"/></button>
                    </th>
                    <th class="sex"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="sex"><fmt:message key="demographic.demographicsearchresults.btnSex"/></button>
                    </th>
                    <th class="dob"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="dob"><fmt:message key="demographic.demographicsearchresults.btnDOB"/> <span class="dateFormat"><fmt:message key="demographic.demographicsearchresults.btnDOBFormat"/></span></button>
                    </th>
                    <th class="doctor"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="provider_no"><fmt:message key="demographic.demographicsearchresults.btnDoctor"/></button>
                    </th>
                    <th class="rosterStatus"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="roster_status"><fmt:message key="demographic.demographicsearchresults.btnRosSta"/></button>
                    </th>
                    <th class="patientStatus"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="patient_status"><fmt:message key="demographic.demographicsearchresults.btnPatSta"/></button>
                    </th>
                    <th class="phone"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="phone"><fmt:message key="demographic.demographicsearchresults.btnPhone"/></button>
                    </th>
                </tr>

<%!
	DemographicDao demographicDao = SpringUtils.getBean(DemographicDao.class);
        OscarLogDao oscarLogDao = SpringUtils.getBean(OscarLogDao.class);
	CaseManagementManager caseManagementManager = SpringUtils.getBean(CaseManagementManager.class);

%>
                <%
                    String providerNo = loggedInInfo.getLoggedInProviderNo();
                    boolean outOfDomain = true;


                    if (searchMode == null) {
                        searchMode = "search_name";
                    }
                    if (orderBy == null) {
                        orderBy = "last_name";
                    }


                    List<Demographic> demoList = null;
                    boolean hasNextPage = false;

                    if (Boolean.TRUE.equals(request.getAttribute("showRecentPatients"))) {
                        int mostRecentPatientListSize = Integer.parseInt(CarlosProperties.getInstance().getProperty("MOST_RECENT_PATIENT_LIST_SIZE", "3"));
                        List<Integer> results = oscarLogDao.getRecentDemographicsAccessedByProvider(providerNo, 0, mostRecentPatientListSize, deniedPatients);
                        demoList = new ArrayList<Demographic>();
                        if (results != null && !results.isEmpty()) {
                            Map<Integer, Demographic> byId = new HashMap<Integer, Demographic>(results.size() * 2);
                            // The audit list can be larger than a single demographic lookup allows.
                            int batchSize = DemographicDao.MAX_SEARCH_RESULT_SIZE;
                            for (int start = 0; start < results.size(); start += batchSize) {
                                int end = Math.min(start + batchSize, results.size());
                                for (Demographic d : demographicDao.getDemographics(results.subList(start, end))) {
                                    if (d != null && d.getDemographicNo() != null) {
                                        byId.put(d.getDemographicNo(), d);
                                    }
                                }
                            }
                            for (Integer r : results) {
                                // A patient can disappear after the recent-ID query.
                                Demographic recentPatient = byId.get(r);
                                if (recentPatient != null) demoList.add(recentPatient);
                            }
                        }

                    } else {
                        demoList = doSearch(demographicDao, searchMode, ptStatus, keyword, limit, offset, orderBy, providerNo, outOfDomain, deniedPatients);
                        hasNextPage = demoList.size() > limit;
                        if (hasNextPage) demoList = demoList.subList(0, limit);
                    }

                    boolean toggleLine = false;

                    if (demoList == null) {
                        out.println("Your Search Returned No Results!!!");
                    } else {

                        if (Boolean.TRUE.equals(request.getAttribute("showRecentPatients"))) {
                            if (orderBy.equals("last_name")) {
                                Collections.sort(demoList, Demographic.LastNameComparator);
                            } else if (orderBy.equals("last_name, first_name")) {
                                Collections.sort(demoList, Demographic.LastAndFirstNameComparator);
                            } else if (orderBy.equals("demographic_no")) {
                                Collections.sort(demoList, Demographic.DemographicNoComparator);
                            } else if (orderBy.equals("chart_no")) {
                                Collections.sort(demoList, Demographic.ChartNoComparator);
                            } else if (orderBy.equals("sex")) {
                                Collections.sort(demoList, Demographic.SexComparator);
                            } else if (orderBy.equals("dob")) {
                                Collections.sort(demoList, Demographic.DateOfBirthComparator);
                            } else if (orderBy.equals("provider_no")) {
                                Collections.sort(demoList, Demographic.ProviderNoComparator);
                            } else if (orderBy.equals("roster_status")) {
                                Collections.sort(demoList, Demographic.RosterStatusComparator);
                            } else if (orderBy.equals("patient_status")) {
                                Collections.sort(demoList, Demographic.PatientStatusComparator);
                            } else if (orderBy.equals("phone")) {
                                Collections.sort(demoList, Demographic.PhoneComparator);
                            }


                        }

                    // Batch-load active merge pointers once for the page instead of N per-row getHead() queries.
                    List<Integer> pageDemoNos = new ArrayList<Integer>(demoList.size());
                    for (Demographic demo : demoList) {
                        if (demo.getDemographicNo() != null && !deniedPatients.contains(demo.getDemographicNo())) {
                            pageDemoNos.add(demo.getDemographicNo());
                        }
                    }
                    Map<Integer, Integer> mergedToByDemo = new HashMap<Integer, Integer>();
                    if (!pageDemoNos.isEmpty()) {
                        io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao dmBatchDao =
                                SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao.class);
                        for (io.github.carlos_emr.carlos.commn.model.DemographicMerged mergeRow : dmBatchDao.findCurrentByDemographicNos(pageDemoNos)) {
                            if (mergeRow != null && mergeRow.getDemographicNo() > 0 && mergeRow.getMergedTo() > 0) {
                                mergedToByDemo.putIfAbsent(mergeRow.getDemographicNo(), mergeRow.getMergedTo());
                            }
                        }
                    }
                    DemographicMerged dmDAO = new DemographicMerged();

                    // Hoist invariant per-role UI privilege checks out of the row loop.
                    boolean canReadEChart = false;
                    boolean canReadRx = false;
                    boolean canReadTickler = false;
                    boolean canReadCon = false;
                    %><security:oscarSec roleName="<%=roleName$%>" objectName="_eChart" rights="r"><% canReadEChart = true; %></security:oscarSec><%
                    %><security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="r"><% canReadRx = true; %></security:oscarSec><%
                    %><security:oscarSec roleName="<%=roleName$%>" objectName="_tickler" rights="r"><% canReadTickler = true; %></security:oscarSec><%
                    %><security:oscarSec roleName="<%=roleName$%>" objectName="_con" rights="r"><% canReadCon = true; %></security:oscarSec><%

                    for (Demographic demo : demoList) {
                        if (deniedPatients.contains(demo.getDemographicNo())) continue;


                        String dem_no = demo.getDemographicNo().toString();
                        Integer mergedParent = mergedToByDemo.get(demo.getDemographicNo());
                        String head = mergedParent == null ? dem_no : dmDAO.getHead(dem_no);

                        if (head != null && !head.equals(dem_no)) {
                            //skip non head records
                            continue;
                        }

                %>
                <tr class="<%=toggleLine?"even":"odd"%>">
                    <td class="demoIdSearch">

                        <%

                            if (fromMessenger) {
                                String messengerPatientName = Misc.toUpperLowerCase(demo.getLastName() + ", " + demo.getFirstName());
                        %>
                        <a href="javascript:void(0)"
                           onclick="selectForMessenger('<carlos:encode value='<%= messengerPatientName %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= dem_no %>' context="javaScriptAttribute"/>')"><carlos:encode value='<%= demo.getDemographicNo().toString() %>' context="html"/>
                        </a></td>
                    <%
                    } else {
                    %>
                    <c:set var="__enc_1"><carlos:encode value='<%= head != null ? head : dem_no %>' context="uriComponent"/></c:set>
                    <a title="Master Demographic File" href="javascript:void(0)"
                       onclick="popup(800,1200,'DemographicEdit?demographic_no=<carlos:encode value='${__enc_1}' context="javaScriptAttribute"/>')"><carlos:encode value='<%= dem_no %>' context="html"/>
                    </a></td>

                    <!-- Rights -->
                    <td class="links"><% if (canReadEChart) { %>
                        <c:set var="__enc_2"><carlos:encode value='<%= StringUtils.noNull(curProvider_no) %>' context="uriComponent"/></c:set>
                        <c:set var="__enc_3"><carlos:encode value='<%= dem_no %>' context="uriComponent"/></c:set>
                        <a class="encounterBtn" title="Encounter" href="javascript:void(0)"
                           onclick="popupEChart(800,1200,'${carlos:forJavaScript(ctx)}/encounter/IncomingEncounter?providerNo=<carlos:encode value='${__enc_2}' context="javaScriptAttribute"/>&appointmentNo=&demographicNo=<carlos:encode value='${__enc_3}' context="javaScriptAttribute"/>&curProviderNo=&reason=<carlos:encode value='<%= URLEncoder.encode(noteReason, StandardCharsets.UTF_8) %>' context="javaScriptAttribute"/>&encType=&curDate=<%=""+curYear%>-<%=""+curMonth%>-<%=""+curDay%>&appointmentDate=&startTime=&status=');return false;">E</a>
                    <% } %> <!-- Rights --> <% if (canReadRx) { %>
			<c:set var="__enc_4"><carlos:encode value='<%= StringUtils.noNull(demo.getProviderNo()) %>' context="uriComponent"/></c:set>
			<c:set var="__enc_5"><carlos:encode value='<%= dem_no %>' context="uriComponent"/></c:set>
			<button type="button" class="rxBtn" title="Prescriptions" onclick="popup(800,1200,'${carlos:forJavaScript(ctx)}<%= io.github.carlos_emr.carlos.utility.SafeEncode.forJavaScriptAttribute(rxEntryPath) %>?providerNo=<carlos:encode value='${__enc_4}' context="javaScriptAttribute"/>&demographicNo=<carlos:encode value='${__enc_5}' context="javaScriptAttribute"/>')">Rx</button>
			<% } %>
			<% if (canReadTickler) { %>
			<c:set var="__enc_6"><carlos:encode value='<%= dem_no %>' context="uriComponent"/></c:set>
			<a class="ticklerBtn" title="Tickler"  href="javascript:void(0)" onclick="popup(800,1200,'${carlos:forJavaScript(ctx)}/tickler/ViewTicklerMain?demoview=<carlos:encode value='${__enc_6}' context="javaScriptAttribute"/>')">T</a>
			<% } %>
			<% if (canReadCon) { %>
			<c:set var="__enc_7"><carlos:encode value='<%= dem_no %>' context="uriComponent"/></c:set>
			<a class="consultBtn" title="Consultation"  href="javascript:void(0)" onclick="popup(800,1200,'${carlos:forJavaScript(ctx)}/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests?de=<carlos:encode value='${__enc_7}' context="javaScriptAttribute"/>')">C</a>
			<% } %>
		</td>

                    <%
                        }
                    %>


                        <td class="name"><carlos:encode value='<%= Misc.toUpperLowerCase(demo.getLastName() + ", " + Misc.toUpperLowerCase(demo.getFirstName()) + (demo.getMiddleNames() != null && !demo.getMiddleNames().isEmpty() ? " " + Misc.toUpperLowerCase(demo.getMiddleNames()) : "")) %>' context="html"/>
                        </td>

                    <td class="chartNo"><carlos:encode value='<%= demo.getChartNo() == null || demo.getChartNo().equals("") ? " " : demo.getChartNo() %>' context="html"/>
                    </td>
                    <td class="sex"><carlos:encode value='<%= demo.getSex() == null ? "" : demo.getSex() %>' context="html"/>
                    </td>
                    <td class="dob"><carlos:encode value='<%= demo.getFormattedDob() == null ? "" : demo.getFormattedDob() %>' context="html"/>
                    </td>
                    <td class="doctor"><%
                        String doctorName = recordedNames.name(demo.getProviderNo());
                        String providerShortName = Misc.getShortStr(doctorName.isEmpty() ? null : doctorName, "_", 12)
                                + recordedNames.inactiveMark(demo.getProviderNo());
                        %><carlos:encode value='<%= providerShortName %>' context="html"/>
                    </td>
                    <td class="rosterStatus"><carlos:encode value='<%= demo.getRosterStatus() == null || demo.getRosterStatus().equals("") ? " " : demo.getRosterStatus() %>' context="html"/>
                    </td>
                    <td class="patientStatus"><carlos:encode value='<%= demo.getPatientStatus() == null || demo.getPatientStatus().equals("") ? " " : demo.getPatientStatus() %>' context="html"/>
                    </td>
                    <td class="phone"><carlos:encode value='<%= demo.getPhone() == null || demo.getPhone().equals("") ? " " : demo.getPhone() %>' context="html"/>
                    </td>
                </tr>
                <%

                            toggleLine = !toggleLine;
                        }
                    }
                %>
            </table>
            </div>
            <%


                int nLastPage = 0, nNextPage = 0;
                nNextPage = Integer.parseInt(strLimit) + Integer.parseInt(strOffset);
                nLastPage = Integer.parseInt(strOffset) - Integer.parseInt(strLimit);

                if (nLastPage >= 0) {
            %>
            <button type="submit" class="btn btn-link p-0" form="search-page" name="limit1" value="<%=nLastPage%>">
                <fmt:message key="demographic.demographicsearchresults.btnLastPage"/></button> <%
            }
            if (hasNextPage) {
                if (nLastPage >= 0) {
        %> | <% } %>
            <button type="submit" class="btn btn-link p-0" form="search-page" name="limit1" value="<%=nNextPage%>">
                <fmt:message key="demographic.demographicsearchresults.btnNextPage"/></button>
            <%
                }
            %>
            <br>
            <div class="createNew">
                <form method="post" action="${pageContext.request.contextPath}/demographic/ViewDemographicAddARecordHtm">
<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
<c:forTokens var="searchField" items="search_mode,keyword" delims=",">
        <input type="hidden" name="${carlos:forHtmlAttribute(searchField)}" value="${carlos:forHtmlAttribute(param[searchField])}"/>
    </c:forTokens>
<button type="submit" class="btn btn-link p-0" title="<fmt:message key="demographic.search.btnCreateNewTitle"/>"><fmt:message key="demographic.search.btnCreateNew"/></button>
</form>
            </div>




        </div>
    </div>
    </body>
</html>
<%!

    List<Demographic> doSearch(DemographicDao demographicDao, String searchMode, String ptstatus, String keyword, int limit, int offset, String orderBy, String providerNo, boolean outOfDomain, Set<Integer> deniedPatients) {
        CarlosProperties props = CarlosProperties.getInstance();
        String pstatus = props.getProperty("inactive_statuses", "IN, DE, IC, ID, MO, FI");
        pstatus = pstatus.replaceAll("'", "").replaceAll("\\s", "");
        List<String> stati = Arrays.asList(pstatus.split(","));


        // search_band_number is a DemographicDao search mode of its own, so every record carrying the number is listed.
        List<String> statuses = "active".equals(ptstatus) || "inactive".equals(ptstatus) ? stati : null;
        return demographicDao.searchForPatientList(new DemographicListSearch(searchMode, keyword, orderBy,
                statuses, "active".equals(ptstatus), offset, limit, deniedPatients), providerNo, outOfDomain);
    }

%>
