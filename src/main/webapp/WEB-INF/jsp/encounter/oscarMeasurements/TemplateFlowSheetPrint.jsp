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
<%
    String[] patientParameters = request.getParameterValues("demographic_no");
    String demographic_no = patientParameters != null && patientParameters.length == 1 ? patientParameters[0] : null;
    try {
        if (demographic_no == null || !demographic_no.matches("[1-9][0-9]{0,9}")
                || Integer.parseInt(demographic_no) < 1) {
            response.sendError(400);
            return;
        }
    } catch (NumberFormatException invalidPatient) {
        response.sendError(400);
        return;
    }
%>
<!DOCTYPE html>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<% long startTime = System.currentTimeMillis(); %>
<%@ page
        import="java.util.*, io.github.carlos_emr.carlos.prevention.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.*, java.net.*" %>


<%@ page import="io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao,io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.FlowSheetDrugDao,io.github.carlos_emr.carlos.commn.model.FlowSheetDrug" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementInfo" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean" %>
<%@ page import="io.github.carlos_emr.carlos.prevention.PreventionData" %>
<%@ page import="io.github.carlos_emr.carlos.prevention.Prevention" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>

<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>



<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%
    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
    if (session.getAttribute("userrole") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
%>

<security:oscarSec roleName="<%=roleName$%>" objectName="_flowsheet"
                   rights="r" reverse="<%=true%>">
    "You have no right to access this page!"
    <% response.sendRedirect(request.getContextPath() + "/noRights.html"); %>
</security:oscarSec>


<!--*************************************************************************************
NOTES:
This is all you need to print a single meas
TemplateFlowSheetPrint.jsp?demographic_no=1&template=diab2&printView=true&printHP=LDL&printStyleLDL=all&numEleLDL=&sDateLDL=&eDateLDL=

maybe use jquery/ajax to post this data instead of submitting a form to send ALL data???

*************************************************************************************-->


<%
    String providerNo = (String) session.getAttribute("user");
    boolean printView = false;
    String date = UtilDateUtilities.getToday("yyyy-MM-dd");

    //preset for patient handout
    ArrayList<String> phandout = new ArrayList<String>();
    if (request.getParameter("patientHandout") != null) {
        phandout.add("FGLC");
        phandout.add("A1C");
        phandout.add("TCHD");
        phandout.add("LDL");
        phandout.add("HDL");
        phandout.add("TG");
        phandout.add("BP");
        phandout.add("ACR");
        phandout.add("SCR");
        phandout.add("EYEE");
        phandout.add("FTE");
        phandout.add("FTLS");
        phandout.add("WT");
        phandout.add("WC");
        phandout.add("SMCD");
    }

    /////ITEMS for printing
    if (request.getParameter("printView") != null) {
        printView = true;
    }
    // The view chosen for the page also decides what its printed sheet shows.
    String view = request.getParameter("show");
    boolean lastOnly = "lastOnly".equals(view);
    boolean outOfRange = "outOfRange".equals(view);

    String[] elesToPrint = request.getParameterValues("printHP");

    //For List of measurements Selected Put how they are to be printed
    Hashtable forPrint = new Hashtable();
    if (elesToPrint != null) {
        for (String toPrint : elesToPrint) {
            String printStyle = request.getParameter("printStyle" + toPrint);
            // Prevention checkboxes have no print-style selector; include every value by default.
            if (printStyle == null || printStyle.equals("all")) {
                forPrint.put(toPrint, "all");
            } else if (printStyle != null && printStyle.equals("num")) {
                String numEle = request.getParameter("numEle" + toPrint);
                Integer in = new Integer(Integer.parseInt(numEle));
                forPrint.put(toPrint, in);
            } else if (printStyle != null && printStyle.equals("range")) {
                Date sdate = UtilDateUtilities.StringToDate(request.getParameter("sDate" + toPrint));
                Date edate = UtilDateUtilities.StringToDate(request.getParameter("eDate" + toPrint));
                Hashtable dates = new Hashtable();
                dates.put("sdate", sdate);
                dates.put("edate", edate);
                forPrint.put(toPrint, dates);
            }
        }
    }
    /////

    long startTimeToGetP = System.currentTimeMillis();
    Prevention p = PreventionData.getPrevention(LoggedInInfo.getLoggedInInfoFromSession(request), Integer.valueOf(demographic_no));

    boolean dsProblems = false;

    String temp = request.getParameter("template");

    FlowSheetCustomizationDao flowSheetCustomizationDao = (FlowSheetCustomizationDao) SpringUtils.getBean(FlowSheetCustomizationDao.class);
    FlowSheetDrugDao flowSheetDrugDAO = SpringUtils.getBean(FlowSheetDrugDao.class);

    ////Start
    MeasurementTemplateFlowSheetConfig templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
    String customizationProvider = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo();
    Integer customizationPatient = Integer.valueOf(demographic_no);
    List<FlowSheetCustomization> customizations = flowSheetCustomizationDao.getFlowSheetCustomizations(
            temp, customizationProvider, customizationPatient);
    MeasurementFlowSheet mFlowsheet = templateConfig.getFlowSheet(
            temp, customizationProvider, customizationPatient, customizations);

    MeasurementInfo mi = new MeasurementInfo(demographic_no);
    long startTimeToGetM = System.currentTimeMillis();

    // Decision support reads every item, hidden ones included: a ds_rules file and the item
    // recommendations still cover an item a customization hides, and without its readings an
    // up-to-date hidden item would be reported as never recorded (#4433). Display uses the
    // displayed list.
    mi.getMeasurements(new ArrayList<String>(mFlowsheet.getMeasurementList()));
    mi.getPreventions(LoggedInInfo.getLoggedInInfoFromSession(request), mFlowsheet);

    try {
        mFlowsheet.getMessages(mi);
    } catch (Exception e) {
        //do nothing
    }
    // Which rows apply to this patient is only known once the rules have run.
    ArrayList<String> measurements = new ArrayList<String>(mFlowsheet.getDisplayedMeasurementList(mi));
    ArrayList recList = mi.getList();

    mFlowsheet.sortToCurrentOrder(recList);
    StringBuffer recListBuffer = new StringBuffer();
    for (int i = 0; i < recList.size(); i++) {
        recListBuffer.append("&amp;measurement=" + response.encodeURL((String) recList.get(i)));
    }


    String flowSheet = mFlowsheet.getDisplayName();
    ArrayList<String> warnings = mi.getWarnings();
    ArrayList<String> recomendations = mi.getRecommendations();
    ArrayList comments = new ArrayList();

%>

<html>

    <head>
        <title><oscar:nameage demographicNo="<%=demographic_no%>"/> - <carlos:encode value='<%= flowSheet %>' context="html"/> Custom Print</title><!--I18n-->

        <meta name="viewport" content="width=device-width, user-scalable=false;">

        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
        <link href="<%=request.getContextPath() %>/library/flatpickr/flatpickr.min.css" rel="stylesheet">

        <!-- Fav and touch icons -->
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>

        <style type="text/css">
            div.ImmSet {
                background-color: #ffffff;
                clear: left;
                margin-top: 10px;
            }

            div.ImmSet h2 {
            }

            div.ImmSet h2 span {
                font-size: smaller;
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
        </style>

        <style type="text/css">
            body {
                font-size: 100%
            }

            input[type=checkbox].css-checkbox {
                position: absolute;
                overflow: hidden;
                clip: rect(0 0 0 0);
                height: 1px;
                width: 1px;
                margin: -1px;
                padding: 0;
                border: 0;
            }

            input[type=checkbox].css-checkbox + label.css-label {
                padding-left: 20px;
                height: 15px;
                display: inline-block;
                line-height: 15px;
                background-repeat: no-repeat;
                background-position: 0 0;
                font-size: 15px;
                vertical-align: middle;
                cursor: pointer;
            }

            input[type=checkbox].css-checkbox:checked + label.css-label {
                background-position: 0 -15px;
            }

            .css-label {
                background-image: url(<%=request.getContextPath()%>/images/dark-check-green.png);
            }

            div.leftBox {
                width: 90%;
                margin-top: 2px;
                margin-left: 3px;
                margin-right: 3px;
                float: left;
            }

            span.footnote {
                background-color: #ccccee;
                border: 1px solid #000;
                width: 4px;
            }

            div.leftBox h3 {
                background-color: #ccccff;
                font-size: 8pt;
                font-variant: small-caps;
                font-weight: bold;
                margin-top: 0px;
                padding-top: 0px;
                margin-bottom: 0px;
                padding-bottom: 0px;
            }

            div.leftBox ul {
                font-size: 1.0em;
                list-style: none;
                list-style-type: none;
                list-style-position: outside;
                padding-left: 1px;
                margin-left: 1px;
                margin-top: 0px;
                padding-top: 1px;
                margin-bottom: 0px;
                padding-bottom: 0px;
            }

            div.leftBox li {
                padding-right: 15px;
                white-space: nowrap;
            }

            .DoNotScreen {
                display: none;
            }

            div.headPrevention {
                vertical-align: top;
                display: inline-block;
                width: 20%;
            }

            div.headPrevention p {
                display: inline;
                margin: 0;
                padding: 4px 4px;
                line-height: 1.2;

            }

            div.headPrevention a {
                text-decoration: none;
            }

            .inner {
                display: inline-block;
                width: 70%;
            }

            div.preventionProcedure {
                display: inline-block;
                width: 9em;
                margin-left: 3px;
                margin-bottom: 3px;
            }


            div.preventionProcedure p {
                vertical-align: top;
                font-size: 0.8em;
                font-family: verdana, tahoma, sans-serif;
                background: #F0F0E7;
                margin: 0;
                padding: 1px 2px;
            }

            div.preventionSection {
                position: relative;
                width: 100%;
                margin-top: 5px;
                border-bottom: thin solid #c6c6c6;
            }

            div.preventionSet {
                border: thin solid grey;
                clear: left;
            }

            div.recommendations {
                font-family: verdana, tahoma, sans-serif;
                font-size: 1.2em;
            }

            div.recommendations ul {
                padding-left: 15px;
                margin-left: 1px;
                margin-top: 0px;
                padding-top: 1px;
                margin-bottom: 0px;
                padding-bottom: 0px;
            }

            .module-block {
                position: absolute;
                top: 0;
                left: 0px;
                background-color: #333;
                color: #fff;
                font-size: 20px;
                padding: 6px;
                padding-right: 20px;
            }

            .module-block a {
                text-decoration: none;
                color: #fff;
            }

            .controls {
                display: inline-block;
                padding-right: 20px;

            }

            #scrollToTop {
                position: fixed;
                display: none;
                bottom: 30px;
                right: 15px;
            }

            .input-error {
                border-color: rgba(229, 103, 23, 0.8) !important;
                box-shadow: 0 1px 1px rgba(229, 103, 23, 0.075) inset, 0 0 8px rgba(229, 103, 23, 0.6) !important;
                outline: 0 none !important;

            }

            #wrapper-header {
                padding: 0px;
                margin: 0px;
            }

            #wrapper-content {
                position: relative;
                width: 100%;

            }

            #mtype-list {
                padding-top: 2px;
            }

            .alert {
                display: none;
                position: absolute;
                top: 40px;
                right: 4px;
                z-index: 999;
            }

        </style>


        <!--PRINT CSS-->
        <style type="text/css" media="print">
            .DoNotPrint {
                display: none;
            }

            .inner {
                display: inline-block;
                width: 100%;
            }

            div.headPrevention a:active {
                color: black;
            }

            div.headPrevention a:hover {
                color: black;
            }

            div.headPrevention a:link {
                color: black;
            }

            div.headPrevention a:visited {
                color: black;
            }
        </style>

    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">
    </head>

    <body class="BodyStyle" id="printFlowsheetBody">

    <form action="<%= request.getContextPath() %>/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint" id="flowsheetPrintForm" method="post" class="d-flex flex-wrap align-items-center gap-2">
        <input type="hidden" name="demographic_no" value="<carlos:encode value='<%= demographic_no %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="template" value="<carlos:encode value='<%= temp %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="printView" value="true"/>
        <% if (lastOnly || outOfRange) { %>
        <input type="hidden" name="show" value="<carlos:encode value='<%= view %>' context="htmlAttribute"/>"/>
        <% } %>

        <div id="wrapper-header">

            <div class="module-block DoNotPrint">
                <%if (!printView) {%>
                <%-- The Health Tracker opens this page with &htracker so "back" returns to the
                     tracker rather than dropping the clinician on the plain flowsheet view. --%>
                <%String backRoute = request.getParameter("htracker") != null
                        ? "/encounter/oscarMeasurements/ViewHealthTracker"
                        : "/encounter/oscarMeasurements/ViewTemplateFlowSheet";%>
                <a href="<%= request.getContextPath() %><%= backRoute %>?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&template=<carlos:encode value='<%= temp %>' context="uriComponent"/>"
                   title="go back to <carlos:encode value='<%= temp %>' context="htmlAttribute"/>">&lt;&lt; <carlos:encode value='<%= flowSheet %>' context="html"/>
                </a> <br/>
                <a href="JavaScript:void(0);" class="back" title="go back to <carlos:encode value='<%= flowSheet %>' context="htmlAttribute"/>"></a>

                <%} else {%>
                <a href="JavaScript:void(0);" class="back" title="go back to custom print"> << <carlos:encode value='<%= flowSheet %>' context="html"/> -
                    Print</a>
                <%}%>

            </div><!-- module-block -->

            <div class="card card-body bg-body-tertiary" style="padding-bottom:0px;margin-bottom:0px;">
                <h3><oscar:nameage demographicNo="<%=demographic_no%>"/></h3>
                <% if (printView && (lastOnly || outOfRange)) {
                    boolean ownChoice = forPrint.values().stream().anyMatch(choice -> !"all".equals(choice)); %>
                <%-- A value the view leaves out must not read as one that was never recorded. --%>
                <p id="print-view"><fmt:setBundle basename="oscarResources"/>
                    <% if (outOfRange) { %><fmt:message key="encounter.templateflowsheet.printOutOfRange"/>
                    <% if (ownChoice) { %><fmt:message key="encounter.templateflowsheet.printOwnChoiceToo"/><% } %><% } else { %>
                    <fmt:message key="encounter.templateflowsheet.printLastOnly"/>
                    <% if (ownChoice) { %><fmt:message key="encounter.templateflowsheet.printOwnChoice"/><% } %><% } %></p>
                <% } %>
            </div>

            <!-- VIEW CONTROL -->
            <div class="card card-body bg-body-tertiary DoNotPrint"
                 style="margin:0px;padding-top:2px;padding-bottom:2px;background-color:#c6c6c6;overflow: hidden">

                <%if (!printView) {%>
                <div>
                    <input type="checkbox" name="select-all-chk" id="select-all-chk" class="css-checkbox"
                           value="select-all"/>
                    <label for="select-all-chk" class="css-label">Select All</label>
                </div>

                <div>
                    <input type="checkbox" name="print-comments-chk" id="print-comments-chk" class="css-checkbox"
                           value="print"/>
                    <label for="print-comments-chk" class="css-label">Print Comments <a href="#comments-list"><span
                            class="badge bg-info">view</span></a></label>
                </div>

                <div>
                    <input type="checkbox" name="print-recommendation-chk" id="print-recommendation-chk"
                           class="css-checkbox" value="print"/>
                    <label for="print-recommendation-chk" class="css-label">Print Recommendations <a
                            href="#recommendations-list"><span class="badge bg-info">view</span></a></label>
                </div>
                <%}%>


                <div class="DoNotPrint" style="float:right">

                    <%if (printView) {%>
                    <a href="JavaScript:void(0);" class="btn btn-sm back loading" title="Cancel"
                       data-bs-loading-text="cancelling...">Cancel</a>
                    <button type="button" class="btn btn-sm btn-success DoNotPrint"
                            onclick="javascript:window.print();"><i class="fa-solid fa-print"></i> Print
                    </button>
                    <%} else {%>

                    view:
                    <div class="btn-group">
                        <a href="<%= request.getContextPath() %>/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&template=<carlos:encode value='<%= temp %>' context="uriComponent"/>"
                           id="all-btn" class="btn btn-sm loading" data-bs-loading-text="Loading...">All</a>
                        <a href="<%= request.getContextPath() %>/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&template=<carlos:encode value='<%= temp %>' context="uriComponent"/>&show=lastOnly"
                           id="lastOnly-btn" class="btn btn-sm loading" data-bs-loading-text="Loading...">Last Only</a>
                        <a href="<%= request.getContextPath() %>/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&template=<carlos:encode value='<%= temp %>' context="uriComponent"/>&show=outOfRange"
                           id="outOfRange-btn" class="btn btn-sm loading" data-bs-loading-text="Loading...">Out of
                            Range</a>
                    </div>

                    <button type="submit" class="btn btn-sm DoNotPrint loading-print preview"
                            data-bs-loading-text="Loading..."><i class="fa-solid fa-print"></i> Preview
                    </button>

                    <%}%>
                </div><!-- controls -->
            </div><!-- VIEW CONTROL -->
        </div><!-- wrapper-header-->

        <div id="wrapper-content">
            <!--MEASUREMENTS SELECTION LIST  overflow: hidden;-->
            <div class="card card-body bg-body-tertiary" id="mtype-list">

                <%
                    EctMeasurementTypeBeanHandler mType = new EctMeasurementTypeBeanHandler();
                    long startTimeToLoopAndPrint = System.currentTimeMillis();
                    boolean setToPrint;
                    for (String measure : measurements) {
                        Map h2 = mFlowsheet.getMeasurementFlowSheetInfo(measure);
                        FlowSheetItem item = mFlowsheet.getFlowSheetItem(measure);
                        setToPrint = phandout.contains(measure);
                        String hidden = "";

                        if (item.isHide() || (forPrint.get(measure) == null && printView)) {
                            hidden = "display:none;";
                        }

                        if (h2.get("measurement_type") != null) {
                            Hashtable h = new Hashtable();
                            EctMeasurementTypesBean mtypeBean = mType.getMeasurementType(measure);//mFlowsheet.getMeasurementInfo(measure);

                            if (mtypeBean != null) {
                                h.put("name", mtypeBean.getTypeDisplayName());
                                h.put("desc", mtypeBean.getTypeDesc());
                            }
                            String prevName = (String) h.get("name");
                            ArrayList<EctMeasurementsDataBean> alist = mi.getMeasurementData(measure);
                            String extraColour = "";
                            if (mi.hasRecommendation(measure)) {
                                String safeRecColour = cssColour(mFlowsheet.getRecommendationColour());
                                if (!safeRecColour.isEmpty()) {
                                    extraColour = "style=\"background-color: " + SafeEncode.forHtmlAttribute(safeRecColour) + "\" ";
                                }
                            } else if (mi.hasWarning(measure)) {
                                String safeWarnColour = cssColour(mFlowsheet.getWarningColour());
                                if (!safeWarnColour.isEmpty()) {
                                    extraColour = "style=\"background-color: " + SafeEncode.forHtmlAttribute(safeWarnColour) + "\" ";
                                }
                            }
                %>

                <!--MEASUREMENTS ROW-->
                <div class="preventionSection" style="<%=hidden%>">

                    <%if (!printView) {%>
                    <div style="position: relative; float: left; padding-right: 10px;" class="DoNotPrint">

                        <input type="checkbox" name="printHP" id="printHP<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" class="css-checkbox"
                               value="<carlos:encode value='<%= measure %>' context="htmlAttribute"/>"  <%=setToPrint ? "checked" : ""%>/>
                        <label for="printHP<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" class="css-label"></label><!--needed for chkbox effect-->

                    </div>
                    <%}%>


                    <!--MEASUREMENT TITLE-->
                    <div class="headPrevention">

                        <p>
                            <span style=""><carlos:encode value='<%= item.getDisplayName() %>' context="html"/></span>
                            <br/>

                        </p>

                        <div id="refine-results-<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" style="display:none;position:relative;">

                            <select name="printStyle<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" id="refineSelect-<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" style="width:110px"
                                    rel="<carlos:encode value='<%= measure %>' context="htmlAttribute"/>">
                                <option value="all" selected>all <carlos:encode value='<%= measure %>' context="html"/>
                                </option>
                                <option value="num"># Elements</option>
                                <option value="range">date range</option>
                            </select>


                            <input type="text" name="numEle<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" class="num-<carlos:encode value='<%= measure %>' context="htmlAttribute"/>"
                                   style="display:none;width:20px" placeholder=""/>


                            <div class="range-<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" style="display:none">
                                <div class="input-group date" id="dp-startDate-<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" data-date="<%=date%>"
                                     title="Start Date">
                                    <input style="width:90px" name="sDate<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" id="sDate-<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" size="16"
                                           type="text" value="" placeholder="start" data-input
                                           pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$">
                                    <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                                </div>

                                <div class="input-group date" id="dp-endDate-<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" data-date="<%=date%>"
                                     title="End Date">
                                    <input style="width:90px" name="eDate<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" id="eDate-<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" size="16"
                                           type="text" value="" placeholder="end" data-input
                                           pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$">
                                    <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                                </div>
                            </div><!--range container-->


                        </div><!--refine-results-->


                    </div><!--headPrevention-->


                    <div class="inner">
                        <% int k = 0;
                            for (EctMeasurementsDataBean mdb : alist) {
                                mFlowsheet.runRulesForMeasurement(LoggedInInfo.getLoggedInInfoFromSession(request), mdb);
                                Hashtable hdata = new Hashtable();//(Hashtable) alist.get(k);
                                hdata.put("age", mdb.getDataField());
                                hdata.put("prevention_date", mdb.getDateObserved());
                                hdata.put("id", "" + mdb.getId());
                                String com = mdb.getComments();
                                boolean comb = false;
                                if (com != null && !com.trim().equals("")) {
                                    comments.add(com);
                                    comb = true;
                                } else {
                                    com = "";
                                }
                                String hider = "";

                                int num = 1000;

                                if (request.getParameter("num") != null) {
                                    num = Integer.parseInt(request.getParameter("num"));
                                }


                                if (lastOnly) {
                                    num = 1;
                                }

                                if (forPrint.get(measure) != null) {
                                    Object oj = forPrint.get(measure);
                                    if (oj instanceof Integer) {
                                        num = (Integer) oj;
                                    } else if (oj instanceof Hashtable) {
                                        num = alist.size(); // The period chosen for the item replaces Last Only.
                                        Hashtable dates = (Hashtable) oj;
                                        Date sdate = (Date) dates.get("sdate");
                                        Date edate = (Date) dates.get("edate");
                                        Date itDate = mdb.getDateObservedAsDate();
                                        if (itDate.before(sdate) || itDate.after(edate)) {
                                            hider = "style=\"display:none\"";
                                        }
                                    }
                                }

                                String indColour = "";
                                String clinicalFlag = mdb.getIndicationColour();
                                boolean flagged = clinicalFlag != null && !clinicalFlag.isBlank();
                                if (flagged) {
                                    String safeIndColour = cssColour(mFlowsheet.getIndicatorColour(clinicalFlag));
                                    if (!safeIndColour.isEmpty()) {
                                        indColour = "style=\"background-color:" + SafeEncode.forHtmlAttribute(safeIndColour) + "\"";
                                    }
                                }

                                if (outOfRange && !flagged) {
                                    hider = "style=\"display:none;\"";
                                }
                                // Only a value that is still shown uses up the number to show.
                                if (hider.isEmpty() && ++k > num) {
                                    hider = "style=\"display:none;\"";
                                }

                        %>
                        <div class="preventionProcedure" <%=hider%>
                             onclick="javascript:openMeasurementPopup(465,635,'<%= request.getContextPath() %>/encounter/oscarMeasurements/ViewAddMeasurementData?measurement=<%=SafeEncode.forJavaScriptAttribute(SafeEncode.forUriComponent(measure))%>&amp;id=<%=SafeEncode.forJavaScriptAttribute(SafeEncode.forUriComponent(String.valueOf(hdata.get("id"))))%>&amp;demographic_no=<%=SafeEncode.forJavaScriptAttribute(SafeEncode.forUriComponent(demographic_no))%>&amp;template=<%= SafeEncode.forJavaScriptAttribute(URLEncoder.encode(temp,"UTF-8")) %>','addMeasurementData')">

                            <p <%=indColour%>
                                    title="Entered By: <carlos:encode value='<%= mdb.getProviderFirstName() %>' context="htmlAttribute"/> <carlos:encode value='<%= mdb.getProviderLastName() %>' context="htmlAttribute"/>">
                                <carlos:encode value='<%= String.valueOf(h2.get("value_name")) %>' context="html"/>: <carlos:encode value='<%= String.valueOf(hdata.get("age")) %>' context="html"/> <br/>
                                <carlos:encode value='<%= String.valueOf(hdata.get("prevention_date")) %>' context="html"/>&nbsp;<carlos:encode value='<%= String.valueOf(mdb.getNumMonthSinceObserved()) %>' context="html"/>M
                                <%if (comb) {%>
                                <span class="footnote"><%=comments.size()%></span>
                                <%}%>

                            </p>
                        </div>
                        <%}%>
                    </div>
                </div>

                <!--PREVENTIONS -->
                <%
                } else {


                    String prevType = (String) h2.get("prevention_type");
                    long startPrevType = System.currentTimeMillis();
                    // A failed read is stated in this section, on the selection page and on the
                    // printout. A section printed with no rows would go on paper as "never had it".
                    ArrayList<Map<String, Object>> alist;
                    boolean preventionUnreadable = false;
                    try {
                        alist = PreventionData.getPreventionData(LoggedInInfo.getLoggedInInfoFromSession(request), prevType, Integer.valueOf(demographic_no));
                        // Reverse to display newest first (matching measurements/drugs display order)
                        // The query returns ASC order for Prevention page compatibility
                        Collections.reverse(alist);
                    } catch (io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException unavailable) {
                        alist = new ArrayList<Map<String, Object>>();
                        preventionUnreadable = true;
                        PreventionData.logUnreadable("flowsheet print", Integer.valueOf(demographic_no));
                    }
                %>

                <div class="preventionSection" style="<%=hidden%>">
                    <%if (!printView) {%>
                    <div style="position: relative; float: left; padding-right: 10px;" class="DoNotPrint">
                        <input type="checkbox" name="printHP" id="printHP<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" class="css-checkbox"
                               value="<carlos:encode value='<%= measure %>' context="htmlAttribute"/>"  <%=setToPrint ? "checked" : ""%>/>
                        <label for="printHP<carlos:encode value='<%= measure %>' context="htmlAttribute"/>" class="css-label"></label><!--needed for chkbox effect-->
                    </div>
                    <%}%>

                    <div class="headPrevention">
                        <p title="<carlos:encode value='<%= String.valueOf(h2.get("display_name")) %>' context="htmlAttribute"/>">
                            <span title="<carlos:encode value='<%= String.valueOf(h2.get("guideline")) %>' context="htmlAttribute"/>"><carlos:encode value='<%= String.valueOf(h2.get("display_name")) %>' context="html"/></span>
                        </p>
                    </div><!--headPrevention-->
                    <% if (preventionUnreadable) { %>
                    <div class="prevention-unreadable" role="alert" style="color:#842029; font-weight:bold; padding:2px 4px;">
                        <p><fmt:setBundle basename="oscarResources"/><fmt:message key="prevention.unreadable.message"/></p>
                    </div>
                    <% } %>
                    <%
                        out.flush();
                        for (int k = 0; k < alist.size(); k++) {
                            Map<String, Object> hdata = alist.get(k);
                            String com = PreventionData.getPreventionComment("" + hdata.get("id"));
                            boolean comb = false;
                            if (com != null) {
                                comments.add(com);
                                comb = true;
                            } else {
                                com = "";
                            }

                            ///////PREV
                            String hider = "";

                            int num = 1000;

                            if (request.getParameter("num") != null) {
                                num = Integer.parseInt(request.getParameter("num"));
                            }


                            if (lastOnly) {
                                num = 1;
                            }

                            if (forPrint.get(measure) != null) {
                                Object oj = forPrint.get(measure);
                                if (oj instanceof Integer) {
                                    num = (Integer) oj;
                                } else if (oj instanceof Hashtable) {
                                    Hashtable dates = (Hashtable) oj;
                                    Date sdate = (Date) dates.get("sdate");
                                    Date edate = (Date) dates.get("edate");
                                    Date itDate = (Date) hdata.get("prevention_date_asDate");
                                    if (itDate != null && (itDate.before(sdate) || itDate.after(edate))) {
                                        hider = "style=\"display:none\"";
                                    }
                                }
                            }

                            if (k >= num) {
                                hider = "style=\"display:none;\"";
                            }
                            Object preventionDateInfo = hdata.get("prevention_date_info");
                            if (preventionDateInfo instanceof io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO
                                    && !((io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO) preventionDateInfo).isExact()) hider = "";

                            //////PREV END
                    %>
                    <div class="preventionProcedure" <%=hider%>
                         onclick="javascript:popup(465,635,'<%= request.getContextPath() %>/prevention/ViewAddPreventionData?id=<%=SafeEncode.forJavaScriptAttribute(SafeEncode.forUriComponent(String.valueOf(hdata.get("id"))))%>&amp;demographic_no=<%= SafeEncode.forJavaScriptAttribute(SafeEncode.forUriComponent(demographic_no)) %>','addPreventionData')">
                        <p <%=r(hdata.get("refused"))%>
                                data-boxover="fade=[on] header=[<%= SafeEncode.forTooltipText(String.valueOf(hdata.get("age"))) %> -- Date:<%= SafeEncode.forTooltipText(String.valueOf(hdata.get("prevention_date"))) %>] body=[<%= SafeEncode.forTooltipText(com) %>]">
                            Age: <carlos:encode value='<%= String.valueOf(hdata.get("age")) %>' context="html"/> <br/>
                            <!--<%=refused(hdata.get("refused"))%>-->Date: <carlos:encode value='<%= String.valueOf(hdata.get("prevention_date")) %>' context="html"/>
                            <%if (comb) {%>
                            <span class="footnote"><%=comments.size()%></span>
                            <%}%>
                        </p>
                    </div><!--preventionProcedure-->
                    <%}%>

                </div> <!--preventionSection-->

                <%
                        }
                    }

                    RxPrescriptionData prescriptData = new RxPrescriptionData();
                    RxPrescriptionData.Prescription[] arr = {};

                    List<FlowSheetDrug> atcCodes = flowSheetDrugDAO.getFlowSheetDrugs(temp, Integer.parseInt(demographic_no));
                    for (FlowSheetDrug fsd : atcCodes) {
                        arr = prescriptData.getPrescriptionScriptsByPatientATC(Integer.parseInt(demographic_no), fsd.getAtcCode());
                        if (arr == null || arr.length == 0) continue;
                        if (lastOnly) {
                            // They come in the order of the medication page, where an older one can stand first.
                            Arrays.sort(arr, Comparator.comparing(RxPrescriptionData.Prescription::getRxDate,
                                    Comparator.nullsLast(Comparator.reverseOrder())));
                        }
                        String measure = fsd.getAtcCode();
                        String hidden = "";
                        if (forPrint.get(measure) == null && printView) {
                            hidden = "display:none;";
                        }
                %>

                <div class="preventionSection" style="<%=hidden%>">
                    <%if (!printView) {%>
                    <div style="position: relative; float: left; padding-right: 10px;" class="DoNotPrint">

                        <input type="checkbox" name="printHP" id="printHP<carlos:encode value='<%= fsd.getAtcCode() %>' context="htmlAttribute"/>" class="css-checkbox"
                               value="<carlos:encode value='<%= fsd.getAtcCode() %>' context="htmlAttribute"/>"/>
                        <label for="printHP<carlos:encode value='<%= fsd.getAtcCode() %>' context="htmlAttribute"/>" name="printHP<carlos:encode value='<%= fsd.getAtcCode() %>' context="htmlAttribute"/>" class="css-label"></label>
                        <!--needed for chkbox effect-->


                    </div>
                    <%}%>

                    <div class="headPrevention">
                        <p title="">
                            <span title=""><carlos:encode value='<%= arr[0].getGenericName() %>' context="html"/></span>
                            <br/>
                        </p>
                    </div> <!--headPrevention-->

                    <%
                        out.flush();
                        int k = 0;
                        for (RxPrescriptionData.Prescription pres : arr) {

                            String hider = "";

                            int num = 1000;

                            if (request.getParameter("num") != null) {
                                num = Integer.parseInt(request.getParameter("num"));
                            }


                            if (lastOnly) {
                                num = 1;
                            }

                            if (forPrint.get(measure) != null) {
                                Object oj = forPrint.get(measure);
                                if (oj instanceof Integer) {
                                    num = (Integer) oj;
                                } else if (oj instanceof Hashtable) {
                                    Hashtable dates = (Hashtable) oj;
                                    Date sdate = (Date) dates.get("sdate");
                                    Date edate = (Date) dates.get("edate");
                                    Date itDate = pres.getRxDate();
                                    if (itDate.before(sdate) || itDate.after(edate)) {
                                        hider = "style=\"display:none\"";
                                    }
                                }
                            }

                            if (k >= num) {
                                hider = "style=\"display:none;\"";
                            }


                    %>
                    <div class="preventionProcedure" <%=hider%>
                         onclick="javascript:popup(465,635,'','addPreventionData')">
                        <p <%=""/*r(hdata.get("refused"))*/%>
                                data-boxover="fade=[on] header=[<%=""/*hdata.get("age")*/%> -- Date:<%=""/*hdata.get("prevention_date")*/%>] body=[<%=""/*com*/%>]"><carlos:encode value='<%= pres.getBrandName() %>' context="html"/>
                            <br/>
                            Date: <carlos:encode value='<%= String.valueOf(pres.getRxDate()) %>' context="html"/>
                                <%-- if (comb) {%>
                                <span class="footnote"><%=comments.size()%></span>
                                <%} --%>
                        </p>
                    </div> <!--preventionProcedure-->
                    <%
                            k++;
                        }
                    %>

                </div> <!--preventionSection drugs-->

                <%}%>


            </div><!--MEASUREMENTS SELECTION LIST END-->


            <%
                String noPrintStyle = "style='display:none;'";
                String noPrint1 = "";
                String noPrint2 = "";

                if (printView) {

                    if (request.getParameter("print-comments-chk") != null && request.getParameter("print-comments-chk").equals("print")) {

                        noPrint1 = "";

                    } else {
                        noPrint1 = noPrintStyle;
                    }


                    if (request.getParameter("print-recommendation-chk") != null && request.getParameter("print-recommendation-chk").equals("print")) {
                        noPrint2 = "";
                    } else {
                        noPrint2 = noPrintStyle;
                    }

                }//if printView
            %>


            <!--COMMENTS-->

            <div class="card card-body bg-body-tertiary" id="comments-list"  <%=noPrint1%>  >
                <h4>Comments</h4>
                <ol>
                    <% for (int i = 0; i < comments.size(); i++) {
                        String str = (String) comments.get(i);
                    %>
                    <li><carlos:encode value='<%= str %>' context="html"/>
                    </li>
                    <% }%>
                </ol>
            </div> <!--COMMENTS END-->


            <!--RECOMMENDATIONS-->
            <% if (warnings.size() > 0 || recomendations.size() > 0 || dsProblems) { %>
            <div class="card card-body bg-body-tertiary" id="recommendations-list" <%=noPrint2%> >

                <h4><carlos:encode value='<%= flowSheet %>' context="html"/> Recommendations</h4>

                <ul id="recomList">
                    <% for (String warn : warnings) { %>
                    <li><carlos:encode value='<%= warn %>' context="html"/>
                    </li>
                    <%}%>
                    <% for (String warn : recomendations) {%>
                    <li><carlos:encode value='<%= warn %>' context="html"/>
                    </li>
                    <%}%>
                    <!--li style="color: red;">6 month TD overdue</li>
              <li>12 month MMR due in 2 months</li-->
                    <% if (dsProblems) { %>
                    <li>Decision Support Had Errors Running.</li>
                    <% } %>
                </ul><!--RECOMMENDATIONS END-->

            </div>
            <% } %>

        </div> <!-- wrapper-content -->
    </form>
    <div id="scrollToTop" class="DoNotPrint"><a href="#printFlowsheetBody" class="DoNotPrint"><i
            class="fa-solid fa-arrow-up"></i>Top</a></div>

    <div class="alert">
        <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
        <strong>Oops!</strong> You need to make a selection before you can generate a print preview.
    </div>

    <script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
    <script src="<%=request.getContextPath() %>/share/javascript/Oscar.js"></script>
    <script src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

    <script src="<%=request.getContextPath() %>/library/flatpickr/flatpickr.min.js"></script>

    <script type="text/javascript">

        function openMeasurementPopup(height, width, url, windowName) {
            var measurementPopup = popup(height, width, url, windowName);
            if (measurementPopup != null && window.opener != null && !window.opener.closed
                    && typeof window.opener.registerNestedMeasurementWindow === "function") {
                window.opener.registerNestedMeasurementWindow(window, measurementPopup);
            }
            return measurementPopup;
        }

        $(".preview").on("click", function () {

            if ($('#flowsheetPrintForm :checkbox:checked').length > 0) {
                $(".alert").fadeOut('slow');
                return true;
            } else {
                $(".alert").fadeIn('slow');
                return false;
            }

        });

        document.addEventListener('DOMContentLoaded', function () {
            flatpickr('[id^=dp-]', {dateFormat: "Y-m-d", allowInput: true, wrap: true});
        });

        $(document).ready(function () {

            $(document).on("scroll", function () {
                var y = $(this).scrollTop();
                if (y > 60) {
                    $('#scrollToTop').fadeIn();
                } else {
                    $('#scrollToTop').fadeOut();
                }
            });

            $('.loading').on("click", function () {
                var btn = this;
                var loadingText = btn.getAttribute('data-bs-loading-text') || 'Loading...';
                if (!btn.getAttribute('data-original-text')) { btn.setAttribute('data-original-text', btn.textContent); }
                btn.disabled = true;
                btn.textContent = loadingText;
            });

            $('a.back').on("click", function () {
                parent.history.back();
                return false;
            });


            $("[id$=-btn]").removeClass("btn-primary active");
            <%if (request.getParameter("show") !=null ){%>
            $('#<carlos:encode value='<%= StringUtils.noNull(request.getParameter("show")) %>' context="javaScript"/>-btn').addClass("btn-primary active");
            <%}else{%>
            $('#all-btn').addClass("btn-primary active");
            <%}%>

            $('#select-all-chk').on("click", function () {

                if ($('#select-all-chk').is(':checked')) {
                    $("[id^=printHP]").prop("checked", true);
                    $("[id^=refine-results-]").show();
                } else {
                    $("[id^=printHP]").prop("checked", false);
                    $("[id^=refine-results-]").hide();
                }

            });


            $("[id^=refineSelect]").on("change", function () {
                var v = $(this).val();
                var m = $(this).attr("rel");

                if (v == "num") {
                    $("." + v + "-" + m).toggle();

                    $(".range-" + m).hide();

                } else if (v == "range") {
                    $("." + v + "-" + m).toggle();
                    $(".num-" + m).hide();
                } else {
                    $(".range-" + m).hide();
                    $(".num-" + m).hide();
                }
            });


            $("[id^=printHP]").on("click", function () {

                var v = $(this).val();

                if ($(this).is(':checked')) {
                    $("#refine-results-" + v).show();
                } else {
                    $("#refine-results-" + v).hide();
                }

            });


            $("#flowsheetPrintForm").on("submit", function () {

                var error = false;

                $("[id^=printHP]").each(function () {


                    if ($(this).is(':checked')) {

                        var v = $(this).val();

                        var x = $("#refineSelect-" + v).val();


                        if (x == "num" && $(".num-" + v).val() == "") {

                            $(".num-" + v).addClass("input-error");
                            error = true;

                        } else {

                            $(".num-" + v).removeClass("input-error");

                        }


                        if (x == "range" && $("#sDate-" + v).val() == "") {
                            $("#sDate-" + v).addClass("input-error");
                            error = true;

                        } else {
                            $("#sDate-" + v).removeClass("input-error");

                        }


                        if (x == "range" && $("#eDate-" + v).val() == "") {
                            $("#eDate-" + v).addClass("input-error");
                            error = true;

                        } else {
                            $("#eDate-" + v).removeClass("input-error");
                        }

                    }
                });


                if (error == true) {
                    return false;
                } else {
                    document.querySelectorAll('.loading-print').forEach(function(btn) {
                        var loadingText = btn.getAttribute('data-bs-loading-text') || 'Loading...';
                        if (!btn.getAttribute('data-original-text')) { btn.setAttribute('data-original-text', btn.textContent); }
                        btn.disabled = true;
                        btn.textContent = '';
                        var spinner = document.createElement('span');
                        spinner.className = 'spinner-border spinner-border-sm';
                        btn.appendChild(spinner);
                        btn.appendChild(document.createTextNode(' ' + loadingText));
                    });
                    return true;
                }


            });

        });
    </script>


    <script src="<%=request.getContextPath()%>/share/javascript/boxover.js"></script>
</body>
</html>
<%!
    String refused(Object re) {
        String ret = "Given";
        if (re instanceof java.lang.String) {

            if (re != null && re.equals("1")) {
                ret = "Refused";
            }
        }
        return ret;
    }

    String r(Object re) {
        String ret = "";
        if (re instanceof java.lang.String) {
            if (re != null && re.equals("1")) {
                ret = "style=\"background: #FFDDDD;\"";
            } else if (re != null && re.equals("2")) {
                ret = "style=\"background: #FFCC24;\"";
            }
        }
        return ret;
    }

    String cssColour(String colour) {
        if (colour == null) {
            return "";
        }
        String trimmed = colour.trim();
        return trimmed.matches("#[0-9A-Fa-f]{3,8}|[A-Za-z]{1,32}") ? trimmed : "";
    }
%>
