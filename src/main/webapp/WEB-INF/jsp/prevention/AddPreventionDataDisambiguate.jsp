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
    AddPreventionDataDisambiguate.jsp - Prevention Vaccine Picker Popup

    Shown when a prevention type maps to more than one Canadian Vaccine Catalogue (CVC)
    immunization. Lists each matching CVC immunization by picklist name so the user can
    choose which one to record, then links on to the AddPreventionData popup with the
    chosen SNOMED concept ID.

    Features:
      - Lists each usable SNOMED concept once and flags unavailable mappings
      - Offers the configured prevention without a code if no vaccine is available
      - Header shows the patient's name, sex and age (age calculated at today's date)
      - Each choice links to /prevention/ViewAddPreventionData with snomedId, prevention,
        demographic_no and prevResultDesc carried forward
      - About/License footer links are tagged js-popup and opened by popupLink.js in a
        script-opened window, so the target pages' window.close() still works

    Request Parameters:
      - demographic_no  (String) patient demographic identifier
      - prevention      (String) prevention type name used to look up CVC mappings
      - prevResultDesc  (String, optional) result description passed through to the entry form

    Security:
      - Served through the ViewAddPreventionDataDisambiguateController gate
      - Requires '_prevention' read privilege; redirects to securityError if absent

    @since 2018-06-01 (BIS transfer work), popupLink.js About/License fix 2026-08-31
--%>



<%@page import="io.github.carlos_emr.carlos.commn.model.CVCMapping" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.CVCMappingDao" %>


<%@page import="io.github.carlos_emr.carlos.commn.model.CVCImmunization" %>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>

<%@ page
        import="io.github.carlos_emr.carlos.demographic.data.DemographicData, java.text.SimpleDateFormat, java.util.*, io.github.carlos_emr.carlos.prevention.*, io.github.carlos_emr.carlos.util.*" %>


<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>



<%@ page import="io.github.carlos_emr.carlos.prevention.PreventionData" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_prevention" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_prevention");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%

    CVCImmunizationDao cvcImmunizationDao = SpringUtils.getBean(CVCImmunizationDao.class);

    String prevention = request.getParameter("prevention");
    String demographicNo = request.getParameter("demographic_no");
    String prevResultDesc = request.getParameter("prevResultDesc");

    CVCMappingDao cvcMappingDao = SpringUtils.getBean(CVCMappingDao.class);

    List<CVCMapping> mappings = cvcMappingDao.findMultipleByOscarName(prevention);
    Map<String, String> choices = new LinkedHashMap<>();
    Set<String> names = new HashSet<>();
    Set<String> repeatedNames = new HashSet<>();
    boolean unavailable = mappings.isEmpty();
    for (CVCMapping mapping : mappings) {
        String code = mapping.getCvcSnomedId();
        if (code == null || code.isBlank()) {
            unavailable = true;
            continue;
        }
        if (choices.containsKey(code)) {
            continue;
        }
        CVCImmunization vaccine = cvcImmunizationDao.findBySnomedConceptId(code);
        if (vaccine == null || !code.equals(vaccine.getSnomedConceptId())
                || vaccine.getPicklistName() == null || vaccine.getPicklistName().isBlank()) {
            unavailable = true;
            continue;
        }
        String name = vaccine.getPicklistName().strip();
        choices.put(code, name);
        if (!names.add(name)) {
            repeatedNames.add(name);
        }
    }

//calc age at time of prevention
    String dateFmt = "yyyy-MM-dd HH:mm";
    String prevDate = UtilDateUtilities.getToday(dateFmt);
    Date dob = PreventionData.getDemographicDateOfBirth(LoggedInInfo.getLoggedInInfoFromSession(request), Integer.valueOf(demographicNo));
    SimpleDateFormat fmt = new SimpleDateFormat(dateFmt);
    Date dateOfPrev = fmt.parse(prevDate);
    String age = UtilDateUtilities.calcAgeAtDate(dob, dateOfPrev);
    DemographicData demoData = new DemographicData();
    String[] demoInfo = demoData.getNameAgeSexArray(LoggedInInfo.getLoggedInInfoFromSession(request), Integer.valueOf(demographicNo));
    String nameage = demoInfo[0] + ", " + demoInfo[1] + " " + demoInfo[2] + " " + age;


%>


<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>
            <fmt:message key="oscarprevention.index.oscarpreventiontitre"/>
        </title><!--I18n-->
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css">
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>

        <script type="text/javascript" src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>

        <style type="text/css">
            div.ImmSet {
                background-color: #ffffff;
            }

            div.ImmSet h2 {
            }

            div.ImmSet ul {
            }

            div.ImmSet li {
            }

            div.ImmSet li a {
                text-decoration: none;
                color: blue;
            }

            div.ImmSet li a:hover {
                text-decoration: none;
                color: red;
            }

            div.ImmSet li a:visited {
                text-decoration: none;
                color: blue;
            }


            /
            /
            /
            /
            /
            /
            /
            /
            div.prevention {
                background-color: #999999;
            }

            div.prevention fieldset {
                width: 35em;
                font-weight: bold;
            }

            div.prevention legend {
                font-weight: bold;
            }

            /
            /
            /
            /
            /
            /
            /
            /
        </style>


        <style type="text/css">
            table.outline {
                margin-top: 50px;
                border-bottom: 1pt solid #888888;
                border-left: 1pt solid #888888;
                border-top: 1pt solid #888888;
                border-right: 1pt solid #888888;
            }

            table.grid {
                border-bottom: 1pt solid #888888;
                border-left: 1pt solid #888888;
                border-top: 1pt solid #888888;
                border-right: 1pt solid #888888;
            }

            td.gridTitles {
                border-bottom: 2pt solid #888888;
                font-weight: bold;
                text-align: center;
            }

            td.gridTitlesWOBottom {
                font-weight: bold;
                text-align: center;
            }

            td.middleGrid {
                border-left: 1pt solid #888888;
                border-right: 1pt solid #888888;
                text-align: center;
            }


            label {
                float: left;
                width: 120px;
                font-weight: bold;
            }

            label.checkbox {
                float: left;
                width: 116px;
                font-weight: bold;
            }

            label.fields {
                float: left;
                width: 80px;
                font-weight: bold;
            }

            span.labelLook {
                font-weight: bold;

            }

            input, textarea, select {

            / / margin-bottom: 5 px;
            }

            textarea {
                width: 450px;
                height: 100px;
            }


            .boxes {
                width: 1em;
            }

            #submitbutton {
                margin-left: 120px;
                margin-top: 5px;
                width: 90px;
            }

            br {
                clear: left;
            }
        </style>

    </head>

    <body class="BodyStyle" vlink="#0000FF">
    <!--  -->
    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" width="100">
                <fmt:message key="oscarprevention.index.oscarpreventiontitre"/>
            </td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td>
                            <carlos:encode value='<%= nameage %>' context="html"/>
                        </td>
                        <td>&nbsp;

                        </td>
                        <td style="text-align:right">
                            <%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn" valign="top">


                &nbsp;

            </td>
            <td valign="top" class="MainTableRightColumn">
                <% if (unavailable) { %>
                    <p role="alert"><fmt:message key="prevention.cvc.unavailable"/></p>
                <% } %>
                <% if (!choices.isEmpty()) { %>
                    <h4><fmt:message key="prevention.cvc.choose"/></h4>
                <% } %>
                <ul>
                    <% for (Map.Entry<String, String> choice : choices.entrySet()) { %>
                    <li>
                        <a href="${pageContext.request.contextPath}/prevention/ViewAddPreventionData?snomedId=<carlos:encode value='<%= choice.getKey() %>' context="uriComponent"/>&amp;prevention=<carlos:encode value='<%= prevention %>' context="uriComponent"/>&amp;demographic_no=<carlos:encode value='<%= demographicNo %>' context="uriComponent"/>&amp;prevResultDesc=<carlos:encode value='<%= prevResultDesc %>' context="uriComponent"/>"><carlos:encode value='<%= choice.getValue() %>' context="html"/><% if (repeatedNames.contains(choice.getValue())) { %> (SNOMED CT <carlos:encode value='<%= choice.getKey() %>' context="html"/>)<% } %></a>
                    </li>
                    <% } %>
                    <% if (choices.isEmpty()) { %>
                    <li>
                        <a href="${pageContext.request.contextPath}/prevention/ViewAddPreventionData?prevention=<carlos:encode value='<%= prevention %>' context="uriComponent"/>&amp;demographic_no=<carlos:encode value='<%= demographicNo %>' context="uriComponent"/>&amp;prevResultDesc=<carlos:encode value='<%= prevResultDesc %>' context="uriComponent"/>"><fmt:message key="prevention.cvc.configured"/></a>
                    </li>
                    <% } %>
                </ul>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">
                &nbsp;
            </td>
            <td class="MainTableBottomRowRightColumn" valign="top">
                &nbsp;
            </td>
        </tr>
    </table>

    </body>
</html>
