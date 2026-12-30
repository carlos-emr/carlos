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
  Edits flowsheet measurement warning rules and target colours for the selected scope.
  Parameters identify the flowsheet, measurement, demographic, provider, and customization scope.
  Requires _flowsheet write privilege. Resizes the containing tracker after the editor loads.
  @since 2026-10-02
--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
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

<% long startTime = System.currentTimeMillis(); %>
<%@ page
        import="java.util.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.*" %>
<%@ page
        import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.*" %>
<%@ page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%@ page import="org.springframework.web.context.WebApplicationContext" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.*,io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RecommendationCondition" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetCondition" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao" %>

<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>


<%@ taglib uri="carlos" prefix="carlos" %>


<%@ include file="../healthTrackerReturn.jspf" %>
<%
    long startTimeToGetP = System.currentTimeMillis();
    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
    //int demographic_no = Integer.parseInt(request.getParameter("demographic_no"));
    if (session.getAttribute("userrole") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
    //TODO: move this to a controller
    WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(getServletContext());
    FlowSheetCustomizationDao flowSheetCustomizationDao = (FlowSheetCustomizationDao) ctx.getBean(FlowSheetCustomizationDao.class);
    MeasurementTemplateFlowSheetConfig templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();

String flowsheet   = request.getParameter("flowsheet");
String measurement = request.getParameter("measurement");
String demographic = request.getParameter("demographic");
String scope = request.getParameter("scope");

    long start = System.currentTimeMillis();

    List<FlowSheetCustomization> custList = null;

if(scope != null && "clinic".equals(scope)) {
    custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet);
} else {
    if(demographic == null || demographic.isEmpty()) {
        custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet, (String) session.getAttribute("user"));
    } else {
        custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet, (String) session.getAttribute("user"), Integer.parseInt(demographic));
    }
}

    Integer flowsheetPatient = demographic == null || demographic.isEmpty() ? null : Integer.valueOf(demographic);
    String flowsheetProvider = (String) session.getAttribute("user");
    MeasurementFlowSheet mFlowsheet = templateConfig.getFlowSheet(flowsheet, flowsheetProvider, flowsheetPatient, custList);
    long end = System.currentTimeMillis();
    long diff = end - start;

    Map h2 = mFlowsheet.getMeasurementFlowSheetInfo(measurement);
    List<Recommendation> dsR = mFlowsheet.getDSElements((String) h2.get("measurement_type"));
    FlowSheetItem fsi = mFlowsheet.getFlowSheetItem(measurement);

//EctMeasurementTypeBeanHandler mType = new EctMeasurementTypeBeanHandler();
%>

<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Strict//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd">
<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Update Flowsheet <carlos:encode value='<%= flowsheet %>' context="html"/> <oscar:nameage demographicNo="<%=demographic%>"/></title><!--I18n-->

        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">


        <style type="text/css">
            #scrollToTop {
                Position: fixed;
                display: none;
                bottom: 30px;
                right: 15px;
            }

.mtype-details{
display:inline-block;
}

.errorRuleValue {
    color: #E11640;
}
</style>

        <style type="text/css" media="print">
            .DoNotPrint {
                display: none;
            }
        </style>
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">

    </head>

    <body id="updateFlowsheetBody">

    <%
        if (request.getParameter("demographic") == null) { %>
<div class="navbar" id="demoHeader"><div class="container-fluid">
    <a class="navbar-brand" href="javascript:void(0)">Update Flowsheet Measurement</a>
    <em>for <strong><carlos:encode value='<%= flowsheet %>' context="html"/></strong> flowsheet </em>
</div></div>
    <%} else { %>
    <%@ include file="/WEB-INF/jsp/share/templates/patient.jspf" %>
    <div style="height:60px;"></div>
    <%
        }
    %>

<div class="container-fluid" id="container-main">

        <div class="col-md-8">
<form action="FlowSheetCustomAction" method="post" onsubmit="return validateRuleValue();">
                <input type="hidden" name="method" value="update"/>
                <% if (fromTracker) { %>
                <input type="hidden" name="htracker" value="<%= SafeEncode.forHtmlAttribute(trackerMode) %>"/>
                <input type="hidden" name="appointmentNo" value="<%= SafeEncode.forHtmlAttribute(trackerAppointmentNo) %>"/>
                <% } %>
                <input type="hidden" name="flowsheet" value="<carlos:encode value='<%= flowsheet %>' context="htmlAttribute"/>"/>
                <input type="hidden" name="measurement" value="<carlos:encode value='<%= measurement %>' context="htmlAttribute"/>"/>

                <%if (request.getParameter("demographic") != null) { %>
                <input type="hidden" name="demographic" value="<carlos:encode value='<%= demographic %>' context="htmlAttribute"/>"/>
                <%} %>
                <%if (request.getParameter("scope") != null) { %>
                <input type="hidden" name="scope" value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("scope")) %>' context="htmlAttribute"/>"/>
                <%} %>
                <fieldset width="300px">
                    <input type="hidden" name="updater" value="yes"/>
                    <input type="hidden" name="prevention_type" value="<carlos:encode value='<%= String.valueOf(h2.get("prevention_type")) %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="measurement_type" value="<carlos:encode value='<%= String.valueOf(h2.get("measurement_type")) %>' context="htmlAttribute"/>"/>

                    <div class="card card-body bg-body-tertiary">
                        <h4>Measurement Details</h4>

                        <div class="mtype-details">
                            <label for="itemDisplayName">Display Name:</label> <br/>
                            <input type="text" name="display_name" id="itemDisplayName" value="<carlos:encode value='<%= s((String) h2.get("display_name")) %>' context="htmlAttribute"/>"/>
                        </div>

                        <div class="mtype-details">
                            <label for="itemGuideline">Guideline:</label> <br/>
                            <input type="text" name="guideline" id="itemGuideline" value="<carlos:encode value='<%= s((String) h2.get("guideline")) %>' context="htmlAttribute"/>"/>
                        </div>

                        <div class="mtype-details">
                            Graphable: <br/>
                            <select name="graphable" style="width:80px">
                                <option value="yes" <%=sel("" + h2.get("graphable"), "yes")%> >YES</option>
                                <option value="no"  <%=sel("" + h2.get("graphable"), "no")%> >NO</option>
                            </select>
                        </div>

                        <div class="mtype-details">
                            <label for="itemValueName">Value Name:</label><br/>
                            <input type="text" name="value_name" id="itemValueName" value="<carlos:encode value='<%= s((String) h2.get("value_name")) %>' context="htmlAttribute"/>"/>
                        </div>
                    </div>

                    <div class="card card-body bg-body-tertiary">
                        <h4>Rule</h4>

                        <table class="table table-striped">
                            <%
                                int count = 0;
                                if (dsR != null) {
                                    for (Recommendation e : dsR) {
                                        count++;
                            %>
                            <tr>
                                <td>
                                    <div class="mtype-details">
                                        Strength: <br/> <select name="strength<%=count%>">
                                        <c:set var="ruleChoices" value="recommendation,warning,hidden"/><c:set var="ruleChoice" value="<%=e.getStrength()%>"/>
                                        <%@ include file="flowsheetRuleChoices.jspf" %>
                                    </select>
                                    </div>

                                    <div class="mtype-details">
                                        Text: <br/><input type="text" name="text<%=count%>" length="100"
                                                          value="<carlos:encode value='<%= e.getText() %>' context="htmlAttribute"/>"/>
                                    </div>

                               <%
                               List<RecommendationCondition> conds = e.getRecommendationCondition() ;
                               int condCount = 0;
                               for(RecommendationCondition cond:conds){condCount++;%>
							<br />
							<div class="mtype-details">
							<br />
                               <select name="type<%=count%>c<%=condCount%>" >
                                        <c:set var="ruleChoices" value="monthrange,lastValueAsInt,patientAge,isMale,isFemale,isDataEqualToYes,-1"/><c:set var="ruleChoice" value="<%=cond.getType()%>"/>
                                        <%@ include file="flowsheetRuleChoices.jspf" %>
                                   </select>
							</div>

							<div class="mtype-details">
                                   Param: <br /><input type="text" name="param<%=count%>c<%=condCount%>" value="<carlos:encode value='<%= s(cond.getParam()) %>' context="htmlAttribute"/>" />
                            </div>

                            <div class="mtype-details">
                                   Value: <br /><input type="text" class="ruleValue" name="value<%=count%>c<%=condCount%>" value="<carlos:encode value='<%= cond.getValue() %>' context="htmlAttribute"/>" placeholder="e.g. 5-10, >5, <10, 7"/>
                                   <br><div class="errorRuleValue"></div>
                             </div>

                                    <%
                                        }
                                        condCount++;
                                    %>
                                    <br/>

                                    <div class="mtype-details">
                                        <br/>
                                        <select name="type<%=count%>c<%=condCount%>">
                                            <c:set var="ruleChoices" value="monthrange,lastValueAsInt,patientAge,isMale,isFemale,isDataEqualToYes,-1"/><c:set var="ruleChoice" value=""/>
                                            <%@ include file="flowsheetRuleChoices.jspf" %>
                                        </select>
                                    </div>

                                    <div class="mtype-details">
                                        Param: <br/> <input type="text" name="param<%=count%>c<%=condCount%>"/>
                                    </div>

                                    <div class="mtype-details">
                                        Value: <br /><input type="text" class="ruleValue" name="value<%=count%>c<%=condCount%>" placeholder="e.g. 5-10, >5, <10, 7" />
                                        <br><div class="errorRuleValue"></div>
                               		</div>

                                    <br/>
                                </td>
                            </tr>
                            <%
                                    }
                                }
                                count++;
                            %>
                            <tr>
                                <td>
                                    <div class="mtype-details">
                                        Strength:<br/> <select name="strength<%=count%>">
                                        <c:set var="ruleChoices" value="recommendation,warning,hidden"/><c:set var="ruleChoice" value=""/>
                                        <%@ include file="flowsheetRuleChoices.jspf" %>
                                    </select>
                                    </div>

                                    <div class="mtype-details">
                                        Text: <br/><input type="text" name="text<%=count%>" length="100"/>
                                    </div>

                                    <br/>

					<div class="mtype-details">
					<br />
                               <select name="type<%=count%>c1" >
                                        <c:set var="ruleChoices" value="monthrange,lastValueAsInt,patientAge,isMale,isFemale,isDataEqualToYes,-1"/><c:set var="ruleChoice" value=""/>
                                        <%@ include file="flowsheetRuleChoices.jspf" %>
                                   </select>
					</div>

					<div class="mtype-details">
                                   Param: <br /><input type="text" name="param<%=count%>c1"  />
                    </div>

                    <div class="mtype-details">
                                   Value: <br /><input type="text" class="ruleValue" name="value<%=count%>c1" placeholder="e.g. 5-10, >5, <10, 7" />
                                   <br><div class="errorRuleValue"></div>
                    </div>
    				</td></tr>
    				</table>
                </div>


                    <div class="card card-body bg-body-tertiary">
                        <%-- The rules file of an item has no rows here, so the page says that it is there. --%>
                        <% if (!s((String) h2.get("ds_rules")).isBlank()) { %>
                        <p id="shipped-marks"><fmt:message key="flowsheet.rule.shippedMarks"/></p>
                        <% } %>
                        <table class="table table-striped">
                            <%
                                Hashtable colourHash = mFlowsheet.getIndicatorHashtable();
                                List<TargetColour> list = fsi.getTargetColour();
                                int targetCount = 0;
                                if (list != null) {
                                    for (TargetColour tc : list) {
                                        targetCount++;%>


                            <tr>
                                <td>
                                    <h4>Target <%=targetCount%>
                                    </h4>


                                    <%
                                        List<TargetCondition> conds = tc.getTargetConditions();
                                        int condCount = 0;
                                        for (TargetCondition cond : conds) {
                                            condCount++;%>

                                    <div class="mtype-details">
                                        <br/>
                                        <select name="targettype<%=targetCount%>c<%=condCount%>">
                                            <option value="getDataAsDouble"     <%=sel("getDataAsDouble", cond.getType())%>  >
                                                Number Value
                                            </option>
                                            <option value="isMale"              <%=sel("isMale", cond.getType())%>> Is
                                                Male
                                            </option>
                                            <option value="isFemale"            <%=sel("isFemale", cond.getType())%>> Is
                                                Female
                                            </option>
                                            <option value="getNumberFromSplit"  <%=sel("getNumberFromSplit", cond.getType())%>>
                                                Number Split
                                            </option>
                                            <option value="isDataEqualTo"       <%=sel("isDataEqualTo", cond.getType())%>>
                                                String
                                            </option>
                                        </select>
                                    </div>

                                    <div class="mtype-details">
                                        Param:<br/> <input type="text" name="targetparam<%=targetCount%>c<%=condCount%>"
                                                           value="<carlos:encode value='<%= s(cond.getParam()) %>' context="htmlAttribute"/>"/>
                                    </div>

                                    <div class="mtype-details">
                                        Value: <br/><input type="text" name="targetvalue<%=targetCount%>c<%=condCount%>"
                                                           value="<carlos:encode value='<%= cond.getValue() %>' context="htmlAttribute"/>"/>
                                    </div>
                                    <br/>

                                    <%
                                        }
                                        condCount++;
                                    %>

                                    <div class="mtype-details">
                                        <br/>
                                        <select name="targettype<%=targetCount%>c<%=condCount%>">
                                            <option value="-1">Not Set</option>
                                            <option value="getDataAsDouble">Number Value</option>
                                            <option value="isMale"> Is Male</option>
                                            <option value="isFemale"> Is Female</option>
                                            <option value="getNumberFromSplit"> Number Split</option>
                                            <option value="isDataEqualTo"> String</option>
                                        </select>
                                    </div>

                                    <div class="mtype-details">
                                        Param: <br/><input type="text" name="targetparam<%=targetCount%>c<%=condCount%>"
                                                           value=""/>
                                    </div>

                                    <div class="mtype-details">
                                        Value: <br/><input type="text" name="targetvalue<%=targetCount%>c<%=condCount%>"
                                                           value=""/>
                                    </div>

                                    <br/>


                                    <!-- div style="width:200px;" -->
                                    <ul style="display: inline;  list-style-type: none; ">
                                        <%
                                            Enumeration en = colourHash.keys();
                                            while (en.hasMoreElements()) {
                                                String colour = (String) en.nextElement();
                                        %>

                                        <%  String colVal = (String) colourHash.get(colour);
                                            String safeCol = (colVal != null && colVal.matches("^(#[0-9a-fA-F]{3,6}|[a-zA-Z]{3,20})$")) ? colVal : "#FFFFFF";
                                        %><li style="display:inline;background-color:<%=safeCol%>;">
                                            <input type="radio" name="col<%=targetCount%>"
                                                   value="<carlos:encode value='<%= colour %>' context="htmlAttribute"/>" <%=s(colour, tc.getIndicationColor())%> ><carlos:encode value='<%= colour %>' context="html"/>
                                            </input>
                                        </li>
                                        <%}%>
                                    </ul>
                                </td>
                            </tr>

                            <%
                                    }
                                }
                                targetCount++;
                            %>

                            <tr>
                                <td>
                                    <h4>Target <%=targetCount%>
                                    </h4>


                                    <div class="mtype-details">
                                        <br/>
                                        <select name="targettype<%=targetCount%>c1">
                                            <option value="-1">Not Set</option>
                                            <option value="getDataAsDouble">Number Value</option>
                                            <option value="isMale"> Is Male</option>
                                            <option value="isFemale"> Is Female</option>
                                            <option value="getNumberFromSplit"> Number Split</option>
                                            <option value="isDataEqualTo"> String</option>
                                        </select>
                                    </div>

                                    <div class="mtype-details">
                                        Param: <br/><input type="text" name="targetparam<%=targetCount%>c1" value=""/>
                                    </div>

                                    <div class="mtype-details">
                                        Value: <br/><input type="text" name="targetvalue<%=targetCount%>c1" value=""/>
                                    </div>
                                    <br/>

                                    <!-- div style="width:200px;" -->
                                    <ul style="display: inline;  list-style-type: none; ">
                                        <%
                                            Enumeration en = colourHash.keys();
                                            while (en.hasMoreElements()) {
                                                String colour = (String) en.nextElement();
                                        %>
                                        <%  String colVal = (String) colourHash.get(colour);
                                            String safeCol = (colVal != null && colVal.matches("^(#[0-9a-fA-F]{3,6}|[a-zA-Z]{3,20})$")) ? colVal : "#FFFFFF";
                                        %><li style="display:inline;background-color:<%=safeCol%>;">
                                            <input type="radio" name="col<%=targetCount%>"
                                                   value="<carlos:encode value='<%= colour %>' context="htmlAttribute"/>"><carlos:encode value='<%= colour %>' context="html"/>
                                            </input>
                                        </li>
                                        <%}%>
                                    </ul>
                                </td>
                            </tr>
                        </table>

                    </div>

                    <div style="width:100%;text-align:right">
                        <%if (request.getParameter("demographic") == null) { %>
                        <a href="<%= request.getContextPath() %>/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?flowsheet=<carlos:encode value='<%= flowsheet %>' context="uriComponent"/><%= SafeEncode.forHtmlAttribute(htQueryString) %><%=scope != null ? "&scope=" + SafeEncode.forUriComponent(scope) : ""%>" class="btn btn-secondary">Cancel</a>
                        <%} else { %>
                        <a href="<%= request.getContextPath() %>/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?flowsheet=<carlos:encode value='<%= flowsheet %>' context="uriComponent"/>&demographic=<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(demographic) %>' context="uriComponent"/><%= SafeEncode.forHtmlAttribute(htQueryString) %><%=scope != null ? "&scope=" + SafeEncode.forUriComponent(scope) : ""%>"
                           class="btn btn-secondary">Cancel</a>
                        <%} %>
                        <input type="submit" class="btn btn-primary" value="Update"/>
                    </div>

                </fieldset>
            </form>
        </div>
    </div>

    <div id="scrollToTop"><a href="#updateFlowsheetBody"><i class="fa-solid fa-arrow-up"></i>Top</a></div>


    <script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
    <script type="text/javascript" src="<%=request.getContextPath() %>/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>

    <script src="<%=request.getContextPath() %>/library/jquery/jquery.validate-1.21.0.min.js"></script>

<script>
$(document).ready(function () {
	let h = $(document).height();
    const trackerSlim = parent?.parent?.document?.getElementById('trackerSlim');
    if (trackerSlim) { trackerSlim.style.height = h + 'px'; }

	$(document).scroll(function () {
	    var y = $(this).scrollTop();
	    if (y > 60) {
	        $('#scrollToTop').fadeIn();
	    } else {
	        $('#scrollToTop').fadeOut();
	    }
	});
});

<fmt:message key="flowsheet.rule.valueRefused" var="valueRefused"/>
<fmt:message key="flowsheet.rule.answerRefused" var="answerRefused"/>
function validateRuleValue() {
    let isValid = true;
    $('.ruleValue').each(function() {
        const row = this.name.substring('value'.length);
        const type = $(this.form.elements['type' + row]).val();
        const param = $(this.form.elements['param' + row]).val();
        const errorMessage = validateCondition(type, $(this).val(), param);

        // Find the closest error container in the same form-group div
        const errorContainer = $(this).parent().find('.errorRuleValue');

        if (errorMessage) {
            errorContainer.text(errorMessage);
            isValid = false; // Mark form as invalid
        } else {
            errorContainer.empty(); // Clear any previous error messages
        }
    });

    return isValid;
}

// The values RecommendationCondition and RuleThreshold accept on the server. A narrower check here
// would keep a stored rule from being saved again; rule-value-cases.json tests both sides.
function validateCondition(type, value, param) {
    if (type === 'isDataEqualToYes') {
        // The server takes every other text for No.
        return value === 'Yes' || value === 'No' ? "" : "${carlos:forJavaScript(answerRefused)}";
    }
    const blank = !value.trim();
    // The server skips a blank row; every rule has one for a new condition.
    const skipped = blank && !param.trim() && (type === 'monthrange' || type === 'lastValueAsInt');
    if (skipped || !['monthrange', 'lastValueAsInt', 'patientAge'].includes(type)) return "";

    const threshold = value.replaceAll('&gt;', '>').replaceAll('&lt;', '<');
    const number = '-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d{1,3})?';
    const range = new RegExp('^[ \\t]*(' + number + ')[ \\t]*-[ \\t]*(' + number + ')[ \\t]*$').exec(threshold);
    const single = new RegExp('^[ \\t]*(?:>=|<=|>|<' + (type === 'monthrange' ? '' : '|!=') + ')?[ \\t]*('
        + (type === 'patientAge' ? '-?\\d+' : number) + ')[ \\t]*$').test(threshold);
    const valid = range ? Number(range[1]) <= Number(range[2]) : single;
    return valid ? "" : "${carlos:forJavaScript(valueRefused)}";
}
</script>

    </body>
</html>
<%!
    String s(String s) {
        if (s == null || s.equalsIgnoreCase("null")) {
            return "";
        }
        return s;
    }

    String s(String s1, String s2) {
        if (s1 != null && s2 != null && s1.equals(s2)) {
            return "checked";
        }
        return "";
    }

    String sel(String s1, String s2) {
        if (s1 != null && s2 != null && s1.equals(s2)) {
            return "selected";
        }
        return "";
    }


%>
