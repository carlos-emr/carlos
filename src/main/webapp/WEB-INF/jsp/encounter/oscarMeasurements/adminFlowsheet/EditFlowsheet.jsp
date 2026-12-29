<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Flowsheet customization editor: lists, adds, hides and restores measurements for
  clinic, provider or patient scope. Headings and navigation use the saved template name.
  Parameters: flowsheet identifier, scope, demographic (for patient scope), view preferences.
  @since 2026-07-07
--%>
<% long startTime = System.currentTimeMillis(); %>
<%@ page
        import="java.util.*, io.github.carlos_emr.carlos.prevention.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.*" %>
<%@ page
        import="io.github.carlos_emr.carlos.utility.xml.tree.XmlElement, io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.*, io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat, io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.*" %>
<%@ page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%@ page import="org.springframework.web.context.WebApplicationContext" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.*,io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem" %>

<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>

<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBeanHandler" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>


<%@ taglib uri="carlos" prefix="carlos" %>
<%!
    /**
     * Represents a customization inherited from a higher scope level.
     */
    private static class InheritedCustomization {
        final FlowSheetCustomization customization;
        final String sourceLevel;

        InheritedCustomization(FlowSheetCustomization cust, String level) {
            this.customization = cust;
            this.sourceLevel = level;
        }
    }

    /**
     * Gets any customization for a measurement from a higher level than current scope.
     * @param custList list of all customizations
     * @param measurement the measurement name
     * @param action the action type to check (add, update, delete)
     * @param scope current scope (clinic, provider, or null for patient)
     * @param demographic current demographic number (null for provider/clinic scope)
     * @param currentProvider current provider number
     * @return InheritedCustomization if found, null otherwise
     */
    private InheritedCustomization getInheritedCustomization(
            List<FlowSheetCustomization> custList, String measurement, String action,
            String scope, String demographic, String currentProvider) {

        if (custList == null) return null;

        for (FlowSheetCustomization cust : custList) {
            if (!action.equals(cust.getAction())) continue;
            if (!measurement.equals(cust.getMeasurement())) continue;

            FlowSheetCustomizationService.ScopeLevel customizationScope = SpringUtils.getBean(FlowSheetCustomizationService.class).getScopeLevel(cust);
            boolean isClinicLevel = FlowSheetCustomizationService.ScopeLevel.CLINIC == customizationScope;
            boolean isProviderLevel = currentProvider.equals(cust.getProviderNo())
                    && FlowSheetCustomizationService.ScopeLevel.PROVIDER == customizationScope;

            // Patient scope: inherit from clinic or provider
            if (demographic != null && !demographic.isEmpty()) {
                if (isClinicLevel) return new InheritedCustomization(cust, "clinic");
                if (isProviderLevel) return new InheritedCustomization(cust, "provider");
            }
            // Provider scope: inherit from clinic only
            else if (!"clinic".equals(scope)) {
                if (isClinicLevel) return new InheritedCustomization(cust, "clinic");
            }
        }
        return null;
    }

    /**
     * Check if a measurement is hidden at a higher level than current scope.
     * Legacy method for backward compatibility.
     */
    private boolean isHiddenAtHigherLevel(List<FlowSheetCustomization> custList, String measurement, String scope, String demographic, String currentProvider) {
        return getInheritedCustomization(custList, measurement, "delete", scope, demographic, currentProvider) != null;
    }

    /**
     * Check if the current scope has an UPDATE customization for a measurement.
     */
    private boolean hasUpdateCustomization(List<FlowSheetCustomization> custList, String measurement, String scope, String demographic, String currentProvider) {
        if (custList == null) return false;

        for (FlowSheetCustomization cust : custList) {
            if (!"update".equals(cust.getAction())) continue;
            if (!measurement.equals(cust.getMeasurement())) continue;

            boolean isCurrentScopeMatch = false;
            if (demographic != null && !demographic.isEmpty()) {
                // Patient scope: any customization for this patient (regardless of who created it)
                isCurrentScopeMatch = demographic.equals(cust.getDemographicNo());
            } else if ("clinic".equals(scope)) {
                // Clinic scope: providerNo="" AND demographicNo="0"
                isCurrentScopeMatch = FlowSheetCustomizationService.ScopeLevel.CLINIC
                        == SpringUtils.getBean(FlowSheetCustomizationService.class).getScopeLevel(cust);
            } else {
                // Provider scope: providerNo=currentProvider AND demographicNo="0"
                isCurrentScopeMatch = currentProvider.equals(cust.getProviderNo())
                        && FlowSheetCustomizationService.ScopeLevel.PROVIDER
                        == SpringUtils.getBean(FlowSheetCustomizationService.class).getScopeLevel(cust);
            }

            if (isCurrentScopeMatch) {
                return true;
            }
        }
        return false;
    }

    /**
     * Determines the scope level name for a customization. Delegates to
     * {@link FlowSheetCustomizationService} so the page and the cascade checks share one
     * null-safe definition of clinic/provider/patient scope.
     */
    private String getScopeLevelName(FlowSheetCustomization cust) {
        return SpringUtils.getBean(FlowSheetCustomizationService.class).getScopeLevelName(cust);
    }

    /**
     * Checks if a customization is from a higher scope than current.
     */
    private boolean isFromHigherScope(FlowSheetCustomization cust, String scope, String demographic, String currentProvider) {
        String custScope = getScopeLevelName(cust);
        boolean isCurrentPatientScope = demographic != null && !demographic.isEmpty();
        boolean isCurrentProviderScope = !isCurrentPatientScope && !"clinic".equals(scope);

        if (isCurrentPatientScope) {
            return "clinic".equals(custScope) || "provider".equals(custScope);
        } else if (isCurrentProviderScope) {
            return "clinic".equals(custScope);
        }
        return false;
    }
%>
<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed2 = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_flowsheet" rights="w" reverse="<%=true%>">
    <%authed2 = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_flowsheet");%>
</security:oscarSec>
<%
    if (!authed2) {
        return;
    }
%>

<%
    long startTimeToGetP = System.currentTimeMillis();

    String module = "";
    String htQueryString = "";
    if (request.getParameter("htracker") != null) {
        module = "htracker";
        htQueryString = "&" + module;
    }

    if (request.getParameter("htracker") != null && request.getParameter("htracker").equals("slim")) {
        module = "slim";
        htQueryString = htQueryString + "=slim";
    }

    String temp = "";
    if (request.getParameter("flowsheet") != null) {
        temp = request.getParameter("flowsheet");
    }else if(request.getAttribute("flowsheet") != null)
	{
		temp = (String) request.getAttribute("flowsheet");
    }

    String flowsheet = temp;
    MeasurementTemplateFlowSheetConfig templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
    String demographic = request.getParameter("demographic");
    Object demographicAttribute = request.getAttribute("demographic");
    if ((demographic == null || demographic.trim().isEmpty()) && demographicAttribute != null) {
        demographic = String.valueOf(demographicAttribute);
    }
    if (demographic != null) {
        demographic = demographic.trim();
    }
    boolean hasErrorMessage = request.getAttribute("errorMessage") != null;
    boolean hasDemographic = demographic != null && !demographic.isEmpty();
    boolean demographicIsNumeric = !hasDemographic || demographic.matches("\\d+");
    if (hasDemographic && !demographicIsNumeric && !hasErrorMessage) {
        %> <script> alert("Invalid demographic number. Please enter a valid number."); </script> <%
        return;
    }
    // A flowsheet made for one patient or provider is known only through them.
    String flowsheetProvider = (String) session.getAttribute("user");
    Integer flowsheetPatient = hasDemographic && demographicIsNumeric ? Integer.valueOf(demographic) : null;
    MeasurementFlowSheet savedFlowsheet = templateConfig.getFlowSheet(flowsheet, flowsheetProvider, flowsheetPatient);
    // Reject missing/deleted templates before rendering or applying any saved customizations.
    if (savedFlowsheet == null) {
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND);
        return;
    }
    boolean isForAllPatients = templateConfig.getFlowSheet(flowsheet) != null;
    boolean isForYourPatients = flowsheetPatient == null
            || templateConfig.getFlowSheet(flowsheet, flowsheetProvider, null) != null;
    // Resolve from the saved template: customization POSTs do not carry its display name.
    String displayNameValue = isForAllPatients ? templateConfig.getDisplayName(flowsheet) : savedFlowsheet.getDisplayName();
    if (displayNameValue == null) displayNameValue = "";
    String encodedDisplayNameForUri = SafeEncode.forUriComponent(displayNameValue);
    String encodedDisplayNameForJsUri = SafeEncode.forJavaScript(SafeEncode.forUriComponent(displayNameValue));
    String scope = request.getParameter("scope");
    Hashtable<String, String> flowsheetNames = templateConfig.getFlowsheetDisplayNames();

    WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(getServletContext());
    FlowSheetCustomizationDao flowSheetCustomizationDao = (FlowSheetCustomizationDao) ctx.getBean(FlowSheetCustomizationDao.class);
    List<FlowSheetCustomization> custList = null;
    if ("clinic".equals(scope)) {
        custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet);
    } else {
        if (!hasDemographic || !demographicIsNumeric) {
            custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet, (String) session.getAttribute("user"));
        } else {
            custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet, (String) session.getAttribute("user"), Integer.parseInt(demographic));
        }
    }
    Enumeration en = flowsheetNames.keys();

    EctMeasurementTypesBeanHandler hd = new EctMeasurementTypesBeanHandler();
    Vector<EctMeasurementTypesBean> vec = hd.getMeasurementTypeVector();
    String demographicStr = new String();
    if (hasDemographic && demographicIsNumeric) {
        demographicStr = "&demographic=" + SafeEncode.forUriComponent(demographic);
    }

    DemographicDao demographicDao = SpringUtils.getBean(DemographicDao.class);
    Demographic demo = null;
    if (hasDemographic && demographicIsNumeric) {
        demo = demographicDao.getDemographic(demographic);
    }
    if (hasDemographic && demographicIsNumeric && demo == null && !hasErrorMessage) {
        %> <script> alert("Invalid demographic number. Please enter a valid number."); </script> <%
        return;
    }
%>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">

<head>
    <title>Edit Flowsheet</title><!--I18n-->

    <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">

    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>

    <link rel="stylesheet" type="text/css" href="<%=request.getContextPath() %>/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css">

<style>

        .table tbody tr:hover td, .table tbody tr:hover th {
            background-color: #FFFFAA;
        }

        .action-head {
            width: 60px !important;
        }

        .action-icon {
            padding-right: 10px;
            opacity: 0.6;
            filter: alpha(opacity=60); /* For IE8 and earlier */
        }

        .action-icon:hover {
            opacity: 1;
            filter: alpha(opacity=100); /* For IE8 and earlier */
        }

        .mode-toggle {
            font-size: 14px;
            padding-left: 10px;
            font-weight: normal;
        }

        #scrollToTop {
            Position: fixed;
            display: none;
            bottom: 30px;
            right: 15px;
        }


        .select-measurement {
            font-size: 16px;
            width: 250px;
        }

        .month-range {
            width: 100px !important;
        }

        .rule-text {
            width: 100px !important;
        }

        .list-title {
            padding-top: 10px;
            padding-right: 12px;
        }

        #myTab {
            margin-top: 10px;
        }

        .measurement-select {
            width: 450px;
        }
    </style>

<style media="print">
        .DoNotPrint {
            display: none;
        }
    </style>
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">

    <script>
        function appendCsrfToken(form) {
            var csrfElement = document.querySelector('input[name="CSRF-TOKEN"]');
            if (csrfElement && csrfElement.value) {
                var csrfInput = document.createElement('input');
                csrfInput.type = 'hidden';
                csrfInput.name = 'CSRF-TOKEN';
                csrfInput.value = csrfElement.value;
                form.appendChild(csrfInput);
                return true;
            } else {
                alert('The security token is unavailable. Reload this page and try again.');
                return false;
            }
        }

        function submitFlowsheetCustom(params) {
            var form = document.createElement('form');
            form.method = 'post';
            form.action = 'FlowSheetCustomAction';
            for (var key in params) {
                if (params[key] !== null && params[key] !== '') {
                    var input = document.createElement('input');
                    input.type = 'hidden';
                    input.name = key;
                    input.value = params[key];
                    form.appendChild(input);
                }
            }
            if (!appendCsrfToken(form)) {
                return;
            }
            document.body.appendChild(form);
            form.submit();
        }
    </script>

</head>

<body id="editFlowsheetBody">

<% if(demographic == null || "null".equalsIgnoreCase(demographic)){ %>
	<div class="navbar" id="demoHeader"><div class="container-fluid">
		<a class="navbar-brand" href="javascript:void(0)">Edit Flowsheet</a>
	</div></div>
<% }%>
<% if(demographic != null) { %>
<%@ include file="/WEB-INF/jsp/share/templates/patient.jspf" %>
<div style="height:60px;"></div>
<% }%>

<div class="container-fluid" id="container-main">

    <div class="row">

        <h4 style="display:inline;">

            <%
                if (demographic != null) {

                    String tracker = "";
                    if (request.getParameter("tracker") != null && request.getParameter("tracker").equals("slim")) {
                        tracker = "&tracker=slim";
                    }

                    // When Edit Flowsheet was opened from the Health Tracker (&htracker)
                    // the back button has to return there, not to the plain flowsheet view.
                    String flowsheetPath = request.getParameter("htracker") != null
                            ? "encounter/oscarMeasurements/ViewHealthTracker"
                            : "encounter/oscarMeasurements/ViewTemplateFlowSheet";
            %>

            <a href="<%= request.getContextPath() %>/<%=flowsheetPath%>?demographic_no=<carlos:encode value='<%= demographic %>' context="uriComponent"/>&template=<carlos:encode value='<%= flowsheet %>' context="uriComponent"/><%=tracker%>"
               class="btn btn-sm" title="go back to <carlos:encode value='<%= flowsheet %>' context="htmlAttribute"/> flowsheet"><i class="fa-solid fa-backward"></i></a>

            <%}%>

Flowsheet: <span style="font-weight:normal"><carlos:encode value='<%= displayNameValue %>' context="html"/>(<carlos:encode value='<%= flowsheet %>' context="html"/>)</span>
        </h4>
        <span class="mode-toggle">
		  	<% if (scope == null) {
                if (demographic != null) { %>
							Patient
						<security:oscarSec roleName="<%=roleName2$%>" objectName="_flowsheet" rights="w">
                            <% if (isForYourPatients) { %>
                            | <a href="<%= request.getContextPath() %>/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?flowsheet=<carlos:encode value='<%= flowsheet %>' context="uriComponent"/>">Your Patients</a>
                            <% } %>
							<% if (isForAllPatients) { %>
							| <a href="<%= request.getContextPath() %>/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?flowsheet=<carlos:encode value='<%= flowsheet %>' context="uriComponent"/>&scope=clinic&displayName=<%=encodedDisplayNameForUri%>">All Patients</a>
							<% } %>
                        </security:oscarSec>

		            <%} else {%>
						<security:oscarSec roleName="<%=roleName2$%>" objectName="_flowsheet" rights="w">
							<a href="#" onclick="editFlowsheetByDemographic('<carlos:encode value='<%= flowsheet %>' context="javaScriptAttribute"/>')">Patient</a>
						</security:oscarSec>
							| Your Patients
						<security:oscarSec roleName="<%=roleName2$%>" objectName="_flowsheet" rights="w">
							<% if (isForAllPatients) { %>
							| <a href="<%= request.getContextPath() %>/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?flowsheet=<carlos:encode value='<%= flowsheet %>' context="uriComponent"/>&scope=clinic&displayName=<%=encodedDisplayNameForUri%>">All Patients</a>
							<% } %>
                        </security:oscarSec>
		            <%
                        }
                    } else {
                    %>
						<security:oscarSec roleName="<%=roleName2$%>" objectName="_flowsheet" rights="w">
							<a href="#" onclick="editFlowsheetByDemographic('<carlos:encode value='<%= flowsheet %>' context="javaScriptAttribute"/>')">Patient</a>
							| <a href="<%= request.getContextPath() %>/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?flowsheet=<carlos:encode value='<%= flowsheet %>' context="uriComponent"/>&displayName=<%=encodedDisplayNameForUri%>">Your Patients</a>
						</security:oscarSec>
							| All Patients
			<% } %>
		  </span>
    </div><!-- row -->

    <div class="row">
        <div class="col-md-12">

            <ul class="nav nav-tabs" id="myTab">
                <li class="list-title">Measurements:</li>
                <li class="nav-item"><a class="nav-link active" href="#home" data-bs-toggle="tab">All</a></li>
                <li class="nav-item"><a class="nav-link" href="#custom" data-bs-toggle="tab">Custom</a></li>
                <li class="nav-item"><a class="nav-link" href="#add" data-bs-toggle="tab"><i class="fa-solid fa-circle-plus"></i> Add</a></li>
            </ul>

            <% if (request.getAttribute("errorMessage") != null) { %>
            <div class="alert alert-danger">
                <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                <carlos:encode value='<%= (String)request.getAttribute("errorMessage") %>' context="html"/>
            </div>
            <% } %>

            <%
                if (scope == null) {
                    if (demographic != null) {
            %>
            <div class="alert alert-info">
                Any changes made to this flowsheet will be applied to this patient <strong><carlos:encode value='<%= demo.getLastName() %>' context="html"/>
                , <carlos:encode value='<%= demo.getFirstName() %>' context="html"/>
            </strong> for you only.
            </div>
            <%
                    } else {%>
            <div class="alert">
                Any changes made to this flowsheet will be applied to all <u>your</u> patients.
            </div>
            <%
                }
            } else {
            %>
            <div class="alert alert-success">
                Any changes made to this flowsheet will be applied to <u>all</u> clinic patients.
            </div>
            <%}%>

            <div class="tab-content">
                <div class="tab-pane show active" id="home">

		<!-- Flowsheet Measurement List -->
		<table class="table table-striped table-bordered table-sm" id="measurementTbl">
		<thead>
		<tr>
		<th style="min-width:60px;max-width:80px;"></th>
		<th style="min-width:60px;max-width:80px;">Position</th>
		<th style="min-width:100px;max-width:120px">Measurement</th>
		<th style="min-width:100px;max-width:140px">Display Name</th>
		<th style="min-width:200px;max-width:500px">Guideline</th>
		</tr>
		</thead>

		<tbody>
		            <%
		            MeasurementFlowSheet mFlowsheet = templateConfig.getFlowSheet(temp, flowsheetProvider, flowsheetPatient, custList);
		            XmlElement va = templateConfig.getExportFlowsheet(mFlowsheet);

		            List<String> measurements = mFlowsheet.getMeasurementList();

			    int counter = 1;

		            if (measurements != null) {
		                for (String mstring : measurements) {

		               %>
		                <tr>
		         		<td>
		         		<%
		         		    // Prevention items cannot be edited on this page.
                            // They are managed in the Preventions module.
		         		    if(mFlowsheet.getFlowSheetItem(mstring).getPreventionType()!=null){ %>
		         		<i class="fa-solid fa-lock action-icon" style="opacity:0.6;" title="Prevention item - managed in Prevention module"></i>
		                <%} else {%>
		                <a href="<%= request.getContextPath() %>/encounter/oscarMeasurements/adminFlowsheet/ViewUpdateFlowsheet?flowsheet=<carlos:encode value='<%= temp %>' context="uriComponent"/>&measurement=<carlos:encode value='<%= mstring %>' context="uriComponent"/><%=demographicStr%><%=htQueryString%><%=scope==null?"":"&scope="+SafeEncode.forUriComponent(scope)%>" title="Edit" class="action-icon"><i class="fa-solid fa-pencil"></i></a>
		                <%}%>
		               <%
		                boolean isHidden = mFlowsheet.getFlowSheetItem(mstring).isHide();
		                boolean isInherited = isHiddenAtHigherLevel(custList, mstring, scope, demographic, (String) session.getAttribute("user"));

		                if (isHidden && isInherited) {
		                    // Read-only closed eye for inherited hides (from clinic or provider level)
		               %>
		                   <i class="fa-solid fa-eye-slash action-icon" style="opacity:0.4;" title="Hidden at clinic or provider level"></i>
		               <%
		                } else if (isHidden) {
		                    // Clickable restore for same-level hides
		               %>
		                   <a href="javascript:void(0);" onclick="submitFlowsheetCustom({method:'restore',flowsheet:'<carlos:encode value='<%= temp %>' context="javaScriptAttribute"/>',measurement:'<carlos:encode value='<%= mstring %>' context="javaScriptAttribute"/>'<%=demographic!=null?",demographic:'"+SafeEncode.forJavaScript(demographic)+"'":""%><%=scope!=null?",scope:'"+SafeEncode.forJavaScript(scope)+"'":""%>});" title="Show this measurement" class="action-icon"><i class="fa-solid fa-eye-slash"></i></a>
		               <%
		                } else {
		                    // Clickable hide
		               %>
		                   <a href="javascript:void(0);" onclick="submitFlowsheetCustom({method:'hide',flowsheet:'<carlos:encode value='<%= temp %>' context="javaScriptAttribute"/>',measurement:'<carlos:encode value='<%= mstring %>' context="javaScriptAttribute"/>'<%=demographic!=null?",demographic:'"+SafeEncode.forJavaScript(demographic)+"'":""%><%=scope!=null?",scope:'"+SafeEncode.forJavaScript(scope)+"'":""%>});" title="Hide this measurement" class="action-icon"><i class="fa-solid fa-eye"></i></a>
		               <% } %>
		               <%
		                // Show Revert button if current scope has an UPDATE customization
		                boolean hasUpdate = hasUpdateCustomization(custList, mstring, scope, demographic, (String) session.getAttribute("user"));
		                if (hasUpdate) {
		               %>
		                   <a href="javascript:void(0);"
		                      title="Revert to settings from higher scope" class="action-icon"
		                      onclick="if(confirm('Revert this measurement to settings from higher scope?')){submitFlowsheetCustom({method:'revertUpdate',flowsheet:'<carlos:encode value='<%= temp %>' context="javaScriptAttribute"/>',measurement:'<carlos:encode value='<%= mstring %>' context="javaScriptAttribute"/>'<%=demographic!=null?",demographic:'"+SafeEncode.forJavaScript(demographic)+"'":""%><%=!htQueryString.isEmpty()?",htracker:'"+SafeEncode.forJavaScript(htQueryString.contains("slim")?"slim":"true")+"'":""%><%=scope!=null?",scope:'"+SafeEncode.forJavaScript(scope)+"'":""%>});}"><i class="fa-solid fa-arrows-rotate"></i></a>
		               <% } %>

		                </td>
		                <td><%=counter%></td>
		                <td><carlos:encode value='<%= mstring %>' context="html"/></td>
		                <td title="<carlos:encode value='<%= mstring %>' context="htmlAttribute"/>"><carlos:encode value='<%= mFlowsheet.getFlowSheetItem(mstring).getDisplayName() %>' context="html"/></td>
		                <td title="<carlos:encode value='<%= mstring %>' context="htmlAttribute"/>"><carlos:encode value='<%= mFlowsheet.getFlowSheetItem(mstring).getGuideline() %>' context="html"/></td>
						</tr>

		            <%
				counter++;
		                }

		            }
		            %>
		 </tbody>
		</table><!-- Flowsheet Measurement List END-->


	</div><!-- main tab -->

	<div class="tab-pane" id="custom">

		<div class="col-md-4">
		<!--right sidebar-->

			<!-- Custom List -->
		    <div class="card card-body bg-body-tertiary" style="min-width: 240px">
		    <h4>Custom List:</h4>
		    <%
		    if(custList.size()==0){
	    		%>
	    		<p class="text-muted">No custom measurements</p>
	    		<%
	    	}else{
	    	%>
		    <table class="table table-striped table-sm">

			<tbody>

                                <%
                                    String mtype = "";

                                    for (FlowSheetCustomization cust : custList) {

                                        if ("delete".equals(cust.getAction())) {
                                            continue;
                                        }

                                        MeasurementTemplateFlowSheetConfig mfc = MeasurementTemplateFlowSheetConfig.getInstance();

                                        FlowSheetItem item = mfc.getItemFromString(cust.getPayload());

                                        try {
                                            if (item.getMeasurementType() != null) {
                                                mtype = item.getMeasurementType();
                                                //out.print(mtype);
                                            }
                                        } catch (Exception e) {
                                            //do nothing
                                        }

                                        // Check if this customization is from a higher scope
                                        boolean isHigherScope = isFromHigherScope(cust, scope, demographic, (String) session.getAttribute("user"));
                                        String custLevel = getScopeLevelName(cust);
                                %>
                                <tr>
                                    <td>
                                        <% if (isHigherScope) { %>
                                        <i class="fa-solid fa-lock action-icon" style="opacity:0.4;" title="Cannot remove - created at <carlos:encode value='<%= custLevel %>' context="htmlAttribute"/> level"></i>
                                        <% } else { %>
                                        <a href="javascript:void(0);" onclick="submitFlowsheetCustom({method:'archiveMod',id:'<%=cust.getId()%>',flowsheet:'<carlos:encode value='<%= flowsheet %>' context="javaScriptAttribute"/>'<%=demographic!=null?",demographic:'"+SafeEncode.forJavaScriptAttribute(demographic)+"'":""%><%=!htQueryString.isEmpty()?",htracker:'"+SafeEncode.forJavaScriptAttribute(htQueryString.contains("slim")?"slim":"true")+"'":""%><%=scope!=null?",scope:'"+SafeEncode.forJavaScriptAttribute(scope)+"'":""%>});"
                                           class="action-icon"><i class="fa-solid fa-trash"></i></a>
                                        <% } %>
                                    </td>

                                    <td><carlos:encode value='<%= cust.getAction() %>' context="html"/>
                                        <% if (isHigherScope) { %>
                                        <span class="badge bg-info" title="Inherited from <carlos:encode value='<%= custLevel %>' context="htmlAttribute"/> level">Inherited</span>
                                        <% } %>
                                    </td>

                                    <%if (cust.getAction().equals("add")) { %>
                                    <td><%
                                        if (mtype != null) {
                                            out.print(SafeEncode.forHtml(mtype));
                                        }
                                    %>

                                        <%if (cust.getMeasurement() != null) {%>
                                        after <em><carlos:encode value='<%= cust.getMeasurement() %>' context="html"/>
                                        </em>
                                        <%}%>

                                    </td>

                                    <%} else { %>
                                    <td><carlos:encode value='<%= cust.getMeasurement() %>' context="html"/>
                                    </td>
                                    <%} %>
                                    <td><carlos:encode value='<%= cust.getProviderNo() %>' context="html"/>
                                    </td>
                                    <td>

                                        <%if ("clinic".equals(custLevel)) { %>
                                        All patients
                                        <%} else if ("provider".equals(custLevel)) { %>
                                        Your patients
                                        <%} else { %>
                                        <a href="<%=request.getContextPath() %>/demographic/DemographicEdit?demographic_no=<carlos:encode value='<%= cust.getDemographicNo() %>' context="uriComponent"/>"
                                           target="_blank"><carlos:encode value='<%= cust.getDemographicNo() %>' context="html"/>
                                        </a>
                                        <%} %>
                                    </td>
                                </tr>
                                <%
                                    }
                                %>
                                </tbody>
                            </table><!-- Custom List END-->
                            <%} %>
                        </div><!-- card card-body bg-body-tertiary -->

                    </div><!-- col-md-4 -->

                </div><!-- custom tab -->

                <!-- ADD NEW MEAS -->
                <div class="tab-pane" id="add">

                    <form name="FlowSheetCustomActionForm" id="FlowSheetCustomActionForm" class="card card-body bg-body-tertiary"
                          action="FlowSheetCustomAction" method="post">
                        <%-- Round-trips the Health Tracker origin so FlowSheetCustomController's
                             result lands back on the tracker instead of the flowsheet view. --%>
                        <%if (request.getParameter("htracker") != null) {%>
                        <input type="hidden" name="htracker" value="<carlos:encode value='<%= module %>' context="htmlAttribute"/>"/>
                        <%}%>
                        <input type="hidden" name="flowsheet" value="<carlos:encode value='<%= temp %>' context="htmlAttribute"/>"/>
                        <input type="hidden" name="method" value="save"/>
                        <%if (demographic != null) {%>
                        <input type="hidden" name="demographic" value="<carlos:encode value='<%= demographic %>' context="htmlAttribute"/>"/>
                        <%
                            }
                            if (scope != null) {
                        %>
                        <input type="hidden" name="scope" value="<carlos:encode value='<%= scope %>' context="htmlAttribute"/>"/>
                        <%}%>


                        <h4><label for="measurementToAdd">Select a Measurement</label></h4>
                        <select name="measurement" id="measurementToAdd" class="measurement-select" required>
                            <option value="">choose:</option>
                            <% for (EctMeasurementTypesBean measurementTypes : vec) { %>
                            <option value="<carlos:encode value='<%= measurementTypes.getType() %>' context="htmlAttribute"/>"><carlos:encode value='<%= measurementTypes.getTypeDisplayName() %>' context="html"/>
                                (<carlos:encode value='<%= measurementTypes.getType() %>' context="html"/>)
                            </option>
                            <% } %>
                        </select>

                        <h4>Customize Measurement</h4>
                        <table>
                            <tr>
                                <td>Display Name:</td>
                                <td><input type="text" name="display_name" id="display_name" required/></td>
                            </tr>
                            <tr>
                                <td>Guideline:</td>
                                <td><input type="text" name="guideline"/></td>
                            </tr>
                            <tr>
                                <td>Graphable:</td>
                                <td><select name="graphable">
                                    <option value="yes">YES</option>
                                    <option value="no">NO</option>
                                </select></td>
                            </tr>
                            <tr>
                                <td>Value Name:</td>
                                <td><input type="text" name="value_name" id="value_name"/></td>
                            </tr>
                        </table>


                        <div>

                            <h4>Create Rule</h4>

                            <table class="rule">
                                <tr>
                                    <td>Month Range:</td>
                                    <td>Strength:</td>
                                    <td>Text:</td>
                                </tr>

                                <tr>
                                    <td><input type="text" name="monthrange1" class="month-range"/></td>
                                    <td><select name="strength1">
                                        <option value="recommendation">Recommendation</option>
                                        <option value="warning">Warning</option>
                                    </select></td>
                                    <td><input type="text" name="text1" class="rule-text"/></td>
                                </tr>

                                <tr>
                                    <td><input type="text" name="monthrange2" class="month-range"/></td>
                                    <td><select name="strength2">
                                        <option value="recommendation">Recommendation</option>
                                        <option value="warning">Warning</option>
                                    </select></td>
                                    <td><input type="text" name="text2" class="rule-text"/></td>
                                </tr>

                                <tr>
                                    <td><input type="text" name="monthrange3" class="month-range"/></td>
                                    <td><select name="strength3">
                                        <option value="recommendation">Recommendation</option>
                                        <option value="warning">Warning</option>
                                    </select></td>
                                    <td><input type="text" name="text3" class="rule-text"/></td>
                                </tr>
                            </table>

                        </div>

                        <div>
                            <h4>Display Position</h4>
                            Position: <%int count = measurements.size() - custList.size();%>

                            <select id="count" name="count" required>
                                <%for (int i = 2; i < count; i++) { %>
                                <option value="<%=i%>"><%=i%>
                                </option>
                                <%} %>
                                <option value="0" selected>Last</option>
                            </select>
                        </div>

                        <legend></legend>

                        <input type="submit" class="btn btn-lg btn-primary" value="Save"/>

                    </form>


                </div><!-- add pane -->


            </div><!-- tab-content -->


        </div><!-- row -->

    </div><!-- container -->


    <div id="scrollToTop"><a href="#editFlowsheetBody"><i class="fa-solid fa-arrow-up"></i>Top</a></div>

    <!-- flowsheet xml output -->
    <textarea style="display:none;" cols="200" rows="200">
            <carlos:encode value='<%= va.toXml(XmlFormat.pretty()) %>' context="html"/>
        </textarea><!-- flowsheet xml output END-->
</div>
    <script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
    <script type="text/javascript" src="<%=request.getContextPath() %>/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
    <script type="text/javascript" src="<%=request.getContextPath() %>/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"></script>
    <script src="<%=request.getContextPath() %>/library/jquery/jquery.validate-1.21.0.min.js"></script>

    <script>
        document.addEventListener('DOMContentLoaded', function () {
            document.querySelectorAll('[data-bs-toggle="popover"]').forEach(function(el) { new bootstrap.Popover(el); });
        });


        $(document).ready(function () {

            if (self !== top) {
                var h = $(document).height();
		const trackerSlim = document.getElementById('trackerSlim');
		if(trackerSlim) {
			trackerSlim.style.height = h+"px";
		}
                $("#demoHeader").hide();
            } else {
		// do nothing??
            }

            $('html, body', window.parent.document).animate({scrollTop: 0}, 'slow');

            $(".measurement-select").change(function () {
                $("#display_name").val($(".measurement-select").val());
                $("#value_name").val($(".measurement-select").val());

            });

            <%if(request.getParameter("add")!=null){%>
            bootstrap.Tab.getOrCreateInstance(document.querySelector('#myTab a[href="#add"]')).show();
            <%}%>

            $(document).scroll(function () {
                var y = $(this).scrollTop();
                if (y > 60) {
                    $('#scrollToTop').fadeIn();
                } else {
                    $('#scrollToTop').fadeOut();
                }
            });

            //$('<a href="#" class="btn btn-secondary" id="add-new" title="Add Measurement" style="margin-left:15px"><i class="fa-solid fa-plus"></i> Add</a>').appendTo('div.dataTables_filter label');

            $("#add-new").click(function () {
                bootstrap.Modal.getOrCreateInstance(document.getElementById('addModal')).show();
            });

            $("#measurement-select").click(function () {
                $("#measurement-details").show();
            });


            // validate signup form on keyup and submit
            $("#FlowSheetCustomActionForm").validate();

            $.validator.addMethod("maxlength", function (value, element, len) {
                return value == "" || value.length <= len;
            });

        });

        $('#measurementTbl').DataTable({
            "order": [[1, "asc"]],
            "pageLength": 25,
            "columnDefs": [{
                orderable: false,
                targets: [0]
            }]
        });

function editFlowsheetByDemographic(flowsheet) {
	// Ask the user to enter the demographic number
	const demographicNo = prompt("Enter demographic no:");

	if (demographicNo && !isNaN(demographicNo) && demographicNo.trim() !== "") {
		window.location.href = "<%= request.getContextPath() %>/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?flowsheet=" + encodeURIComponent(flowsheet) + "&demographic=" + encodeURIComponent(demographicNo) + "&displayName=<%=encodedDisplayNameForJsUri%>";
	} else {
		alert("Invalid demographic number. Please enter a valid number.");
	}
}


    </script>

</body>
</html>
