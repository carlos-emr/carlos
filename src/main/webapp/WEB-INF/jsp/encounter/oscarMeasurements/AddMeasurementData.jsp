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
    AddMeasurementData.jsp — flowsheet measurement entry (and single-reading edit/delete) form.

    Purpose:
      Renders one input row per requested measurement type for a patient, opened from the
      encounter flowsheets. Posts to encounter/Measurements2 to save, or to
      encounter/oscarMeasurements/DeleteData2 when an existing reading (id) is being deleted.

    Features:
      - Master observation date/time that applies to every row on the page.
      - Validation-driven dropdowns: when a measurement type's validation rule is an enumerated
        pattern (e.g. Yes/No/NA, Provided/Revised/Reviewed), MeasurementDropdownOptions turns the
        rule into the option list instead of a free-text box.
      - Legacy values: a stored reading that is no longer one of the rule's options (e.g. an AACP
        "Yes" recorded before the Provided/Revised/Reviewed rule) is shown as a selected, disabled
        option, so editing the row neither hides nor silently rewrites the historical value.
      - Saved reading (id set): opens read-only with Delete as its only action. Only the visible
        data controls are disabled; hidden inputs, including the CSRF-TOKEN CSRFGuard adds, stay
        enabled so Delete is submitted with its token (issue #4715).

    Request parameters:
      demographic_no  patient whose flowsheet is being updated
      measurement     one or more measurement type codes to render (repeatable)
      id              existing measurement id when editing/deleting a single reading
      template        flowsheet template name used to look up type definitions and customizations

    @since 2006-02-14
--%>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="java.util.*, io.github.carlos_emr.carlos.providers.data.*, io.github.carlos_emr.carlos.util.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.*" %>


<%@page import="io.github.carlos_emr.carlos.commn.dao.*, io.github.carlos_emr.carlos.commn.model.Validations" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctMeasurementsForm" %>
<%@ page import="io.github.carlos_emr.carlos.providers.data.ProviderData" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ValidationsDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDropdownOptions" %>
<%@ page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message var="unconfirmedMeasurement" key="oscarEncounter.measurements.confirmSubmission"/>

<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
    String demographic_no = request.getParameter("demographic_no");
    String id = request.getParameter("id");
    String[] measurements = request.getParameterValues("measurement");
    String temp = request.getParameter("template");

    FlowSheetCustomizationDao flowSheetCustomizationDao = (FlowSheetCustomizationDao) SpringUtils.getBean(FlowSheetCustomizationDao.class);
    ValidationsDao validationsDao = (ValidationsDao) SpringUtils.getBean(ValidationsDao.class);
    MeasurementTemplateFlowSheetConfig templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();


    MeasurementFlowSheet mFlowsheet = templateConfig.getFlowSheet(temp, LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), Integer.parseInt(demographic_no));
    EctMeasurementTypeBeanHandler mType = new EctMeasurementTypeBeanHandler();

    // Resolve before numbering the form. The calendars, BMI script and save action all
    // index just the rendered rows. A returned form still uses its original row numbers.
    record EntryRow(int sourceIndex, EctMeasurementTypesBean type, Validations validations) {}
    List<EntryRow> rows = new ArrayList<>();
    List<String> unavailable = new ArrayList<>();
    for (int i = 0; measurements != null && i < measurements.length; i++) {
        var entry = mType.getEntryType(measurements[i]);
        if (entry.unavailable()) {
            unavailable.add(measurements[i]);
        } else if (entry.type() != null) {
            String rule = entry.type().getValidation();
            try {
                // The popup also needs the full rule for the dropdown, not just its name.
                Validations validation = rule == null || rule.isEmpty() ? null : validationsDao.find(Integer.parseInt(rule));
                rows.add(new EntryRow(i, entry.type(), validation));
            } catch (org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException
                    | jakarta.persistence.PersistenceException failure) {
                application.log("Unable to load measurement validation (" + failure.getClass().getSimpleName() + ")");
                unavailable.add(measurements[i]);
            }
        }
    }

    Hashtable existingPrevention = null;


    String providerName = "";
    String provider = (String) session.getAttribute("user");
    String prevDate = UtilDateUtilities.getToday("yyyy-MM-dd H:mm");
    String completed = "0";
    String nextDate = "";
    boolean never = false;
    Hashtable extraData = new Hashtable();

    List providers = ProviderData.getProviderList();
%>


<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>
            <fmt:message key="encounter.Index.measurements"/>
        </title><!--I18n-->
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css">
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/calendar/calendar.css"
              title="win2k-cold-1"/>

        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>
        <!-- Prototype.js removed (Phase 4d migration) -->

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

            div.prevention fieldset {
                width: 35em;
                font-weight: bold;
            }

            div.prevention legend {
                font-weight: bold;
            }

        </style>


        <script type="text/javascript" src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
        <script>
            jQuery.noConflict();
        </script>

        <script>
            function doSubmit() {

                const form = document.getElementById('measurementForm');
                const button = document.getElementById('saveMeasurement');
                if (button.disabled) return false;
                const params = new URLSearchParams(new FormData(form));
                let draft;
                function showErrors(errors) {
                    const list = document.getElementById('errorList');
                    list.textContent = '';
                    errors.forEach(function (message) {
                        const li = document.createElement('li');
                        li.textContent = message;
                        list.appendChild(li);
                    });
                    jQuery("#errorDiv").show();
                }
                try {
                    const chart = opener && !opener.closed && (opener.beginMeasurementDraft ? opener : opener.opener);
                    draft = chart && !chart.closed && chart.beginMeasurementDraft
                        ? chart.beginMeasurementDraft(window, params) : null;
                } catch (error) {
                    showErrors([error.message]);
                    return false;
                }
                button.disabled = true;
                const url = form.action + '?ajax=true';
                const options = {method: 'POST', credentials: 'same-origin',
                    headers: {'Content-Type': 'application/x-www-form-urlencoded', 'X-Requested-With': 'XMLHttpRequest',
                        'CSRF-TOKEN': params.get('CSRF-TOKEN') || ''}, body: params.toString()};
                (draft ? draft(url, options) : fetch(url, options)).then(async function (response) {
                    const data = await response.json();
                    if (data.errors && data.errors.length) {
                        showErrors(data.errors);
                        return;
                    }
                    if (!response.ok || data.submission !== params.get('carlosFormSubmission')
                            || String(data.demographicNo) !== params.get('demographicNo')
                            || typeof data.encounterText !== 'string') throw new Error('Unconfirmed measurement save');
                    if (opener != null && opener.opener != null) {
                        opener.opener.postMessage(data, window.location.origin);
                    }
                    if (opener != null && !opener.beginMeasurementDraft) opener.location.reload();
                    window.close();
                }).catch(function () {
                    showErrors(['${carlos:forJavaScript(unconfirmedMeasurement)}']);
                }).finally(function () { button.disabled = false; });

                return false;

            }
        </script>

        <SCRIPT LANGUAGE="JavaScript">

            function showHideItem(id) {
                if (document.getElementById(id).style.display == 'none')
                    document.getElementById(id).style.display = '';
                else
                    document.getElementById(id).style.display = 'none';
            }

            function showItem(id) {
                document.getElementById(id).style.display = '';
            }

            function hideItem(id) {
                document.getElementById(id).style.display = 'none';
            }

            function showHideNextDate(id, nextDate, neverWarn) {
                if (document.getElementById(id).style.display == 'none') {
                    showItem(id);
                } else {
                    hideItem(id);
                    document.getElementById(nextDate).value = "";
                    document.getElementById(neverWarn).checked = false;

                }
            }

            function disableifchecked(ele, nextDate) {
                if (ele.checked == true) {
                    document.getElementById(nextDate).disabled = true;
                } else {
                    document.getElementById(nextDate).disabled = false;
                }
            }

            function masterDateFill(v) {
                var x =<%= rows.size() %>;


                for (i = 0; i <= x; i++) {
                    document.getElementById('prevDate' + i).value = v;
                }

            }
        </SCRIPT>

        <style type="text/css">
            Body {
                background-color: #fff;
            }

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
                width: 125px;
                font-weight: bold;
            }

            span.labelLook {
                font-weight: bold;

            }

            input, textarea, select {

                /* margin-bottom: 5 px; */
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

        <script type="text/javascript">
            function hideExtraName(ele) {
                if (ele == null) {
                    return;
                }
                //alert(ele);
                if (ele.options[ele.selectedIndex].value != -1) {
                    hideItem('providerName');
                    //alert('hidding');
                } else {
                    showItem('providerName');
                    document.getElementById('providerName').focus();
                    //alert('showing');
                }
            }
        </script>
    </head>

    <body class="BodyStyle" vlink="#0000FF" onload="var el=document.getElementById('inputValue-0');if(el)el.focus();">

    <table class="MainTable" id="scrollNumber1">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" width="100">
                measurement
            </td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td>
                            <%-- This is a server-side tag parameter, not HTML output. The tag parses it as
                                 an integer and encodes the rendered patient label with SafeEncode. --%>
                            <oscar:nameage demographicNo="${param.demographic_no}"/>
                        </td>
                        <td>&nbsp;

                        </td>
                        <td style="text-align:right">
                            <a
                                href="<%=request.getContextPath()%>/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a>
                            | <a href="<%=request.getContextPath()%>/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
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
                <% 
    java.util.List<String> actionErrors = (java.util.List<String>) request.getAttribute("actionErrors");
    if (actionErrors != null && !actionErrors.isEmpty()) {
%>
    <div class="action-errors">
        <ul>
            <% for (String error : actionErrors) { %>
                <li><carlos:encode value='<%= error %>' context="html"/></li>
            <% } %>
        </ul>
    </div>
<% } %>
                <% String val = "";
                    String saveAction = "encounter/Measurements2";
                    String comment = "";
                    Map<String, Object> h = Collections.emptyMap();
                    if (id != null) {
                        saveAction = "encounter/oscarMeasurements/DeleteData2";
                        if (!rows.isEmpty()) {
                            h = EctMeasurementsDataBeanHandler.getMeasurementDataById(id);
                        } else if (!unavailable.isEmpty() && measurements.length == 1) {
                            h = EctMeasurementsDataBeanHandler.getMeasurementDataById(
                                    id, Integer.parseInt(demographic_no), measurements[0]);
                        }
                        prevDate = (String) h.get("dateObserved");
                        val = (String) h.get("value");
                        comment = (String) h.get("comments");
                    }
                    boolean showForm = id == null ? !rows.isEmpty() : !h.isEmpty();
                %>

                <% for (String code : unavailable) { %>
                <p role="alert"><strong><carlos:encode value='<%= code %>' context="html"/></strong>
                    <fmt:message key="encounter.healthtracker.entryUnavailable"/></p>
                <% } %>
                <% if (!showForm && unavailable.isEmpty()) { %>
                <p role="alert"><fmt:message key="encounter.healthtracker.entryUnavailable"/></p>
                <% } %>

                <!-- Place Master Calendar Input Here -->
                <%
                    int iDate = rows.size();
                    if (showForm && iDate > 1) {
                %>
                <fieldset>
                    <legend><b>Master Date/Time</b></legend>
                    <div style="float:left;margin-left:30px;">
                        <label for="prevDate<%=iDate%>" class="fields">Obs Date/Time: </label>

                        <input type="text" name="date-<%=iDate%>" id="prevDate<%=iDate%>" value="<carlos:encode value='<%= prevDate %>' context="htmlAttribute"/>"
                               size="17" onchange="javascript:masterDateFill(this.value);">
                        <% if (id == null) { %>
                        <a id="date<%=iDate%>"><img title="Calendar" src="<%= request.getContextPath() %>/images/cal.gif" alt="Calendar"
                                                    border="0"/></a>
                        <%}%>
                        <br/><font size="1">*Use this field to change the observation date/time for all items
                        below.</font>
                    </div>
                </fieldset>
                <br/>
                <%
                        iDate = iDate + 1; //after names are assigned to input above increasing iDate for the Cal script
                    }
                %>
                <!-- END of Master Calendar Input -->

                <% if (showForm) { %>
                <form action="${pageContext.request.contextPath}/<%=saveAction%>" id="measurementForm" method="post">
                    <% if (id == null) { %>
                    <input type="hidden" name="carlosFormSubmission" value="<carlos:encode value='<%= FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, String.valueOf(Integer.parseInt(demographic_no))) %>' context="htmlAttribute"/>">
                    <% } %>
                    <input type="hidden" name="numType" value="<%= rows.size() %>"/>
                    <input type="hidden" name="groupName" value=""/>
                    <input type="hidden" name="css" value=""/>
                    <input type="hidden" name="demographicNo" value="<carlos:encode value='<%= demographic_no %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="inputFrom" value="AddMeasurementData"/>
                    <input type="hidden" name="template" value="<carlos:encode value='<%= temp %>' context="htmlAttribute"/>"/>

                    <% if (id != null) { %>
                    <input type="hidden" name="id" value="<carlos:encode value='<%= id %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="deleteCheckbox" id="deleteCheck" value="<carlos:encode value='<%= id %>' context="htmlAttribute"/>"/>
                    <%-- The saved reading can still be viewed and deleted without its entry rule. --%>
                    <% if (rows.isEmpty()) { %>
                    <fieldset>
                        <legend><carlos:encode value='<%= (String) h.get("typeDisplayName") %>' context="html"/></legend>
                        <carlos:encode value='<%= prevDate %>' context="html"/>
                        <strong><carlos:encode value='<%= val %>' context="html"/></strong>
                        <carlos:encode value='<%= (String) h.get("measuringInstruction") %>' context="html"/>
                        <p><carlos:encode value='<%= comment %>' context="html"/></p>
                    </fieldset>
                    <% }
                    } %>
                    <%
                        EctMeasurementsForm ectMeasurementsForm = (EctMeasurementsForm) request.getAttribute("EctMeasurementsForm");

                        for (int ctr = 0; ctr < rows.size(); ctr++) {
                            EntryRow row = rows.get(ctr);
                            int i = row.sourceIndex();
                            String measurement = measurements[i];
                            Map<String, String> h2 = mFlowsheet.getMeasurementFlowSheetInfo(measurement);
                            EctMeasurementTypesBean mtypeBean = row.type();
                            Validations validations = row.validations();

                            if (ectMeasurementsForm != null && !ectMeasurementsForm.isEmpty()) {
                                prevDate = (String) ectMeasurementsForm.getValue("date-" + i);
                                val = (String) ectMeasurementsForm.getValue("inputValue-" + i);
                                comment = (String) ectMeasurementsForm.getValue("comments-" + i);
                            }
                    %>


                    <input type="hidden" name="measurement" value="<carlos:encode value='<%= measurement %>' context="htmlAttribute"/>"/>

                    <input type="hidden" name="<%= "inputType-" + ctr %>" value="<carlos:encode value='<%= mtypeBean.getType() %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="<%= "inputTypeDisplayName-" + ctr %>"
                           value="<carlos:encode value='<%= mtypeBean.getTypeDisplayName() %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="<%= "validation-" + ctr %>"
                           value="<carlos:encode value='<%= mtypeBean.getValidation() %>' context="htmlAttribute"/>"/>

                    <div class="prevention">
                        <fieldset>
                            <legend>Measurement : <carlos:encode value='<%= mtypeBean.getTypeDisplayName() %>' context="html"/>
                            </legend>
                            <div style="float:left;display:none;">
                                <input type="radio" name="<%= "inputMInstrc-" + ctr %>"
                                       value="<carlos:encode value='<%= mtypeBean.getMeasuringInstrc() %>' context="htmlAttribute"/>" checked/>
                            </div>
                            <div style="float:left;margin-left:30px;">
                                <label for="prevDate<%=ctr%>" class="fields">Obs Date/Time:</label>

                                <input type="text" name="<%= "date-" + ctr %>" id="prevDate<%=ctr%>"
                                       value="<carlos:encode value='<%= prevDate %>' context="htmlAttribute"/>" size="17">

                                <% if (id == null) { %>
                                <a id="date<%=ctr%>"><img title="Calendar" src="<%= request.getContextPath() %>/images/cal.gif" alt="Calendar"
                                                          border="0"/></a>
                                <%}%>
                                <br/>

                                <label for="<%="inputValue-"+ctr%>"
                                       class="fields"><carlos:encode value='<%= h2.get("value_name") %>' context="html"/>:</label>
                                <% if (validations != null && validations.getRegularExp() != null && (validations.getRegularExp().contains("|") || validations.getRegularExp().equals("Yes"))) { %>
                                <select id="<%="inputValue-"+ctr%>"
                                        name="<%= "inputValue-" + ctr %>">
                                    <option value=""></option>
                                    <% List<String> opts = MeasurementDropdownOptions.forValidation(validations);
                                        boolean legacyValue = MeasurementDropdownOptions.isLegacyValue(opts, val);
                                        for (String opt : opts) {%>
                                    <option value="<carlos:encode value='<%= opt %>' context="htmlAttribute"/>"  <%=sel(opt, val)%>><carlos:encode value='<%= opt %>' context="html"/>
                                    </option>
                                    <% }
                                        // A value recorded under an earlier validation rule (e.g. AACP "Yes"/"No"
                                        // before Provided/Revised/Reviewed, issue #3893) matches no option. Show it
                                        // selected so an existing reading still displays; disabled so it cannot be
                                        // chosen for a new reading.
                                        //
                                        // Being disabled, it is deliberately NOT submitted, and nothing depends on it:
                                        //  - viewing a saved reading (id set): every visible data control is disabled
                                        //    and only Delete posts, with the form's hidden inputs (to DeleteData2,
                                        //    which reads deleteCheckbox, not the value);
                                        //  - a value bounced back after validation errors: a legacy value can only
                                        //    arrive by bypassing this dropdown, and the server already rejected it
                                        //    against the current rule, so re-submitting it would fail again.
                                        // Re-saving it would also duplicate an old reading as new data, so no hidden
                                        // inputValue-* carries it. An empty inputValue-* is skipped by
                                        // EctMeasurements2Action, so nothing is saved unless a current option is chosen.
                                        if (legacyValue) { %>
                                    <option value="<carlos:encode value='<%= val %>' context="htmlAttribute"/>" selected disabled><carlos:encode value='<%= val %>' context="html"/>
                                    </option>
                                    <% } %>
                                </select>
                                <% if (legacyValue) { %>
                                <span class="legacyValueNote" id="<%="legacyValueNote-"+ctr%>">Recorded under an earlier option list; shown for reference only and not saved again.</span>
                                <% } %>
                                <%} else if (validations != null && validations.getName().startsWith("Integer")) { %>
                                <select id="<%= "inputValue-" + ctr %>"
                                        name="<%= "inputValue-" + ctr %>">
                                    <option value=""></option>
                                    <%for (int v = validations.getMinValue().intValue(); v <= validations.getMaxValue().intValue(); v++) { %>
                                    <option value="<%=v%>" <%=sel("" + v, val)%>><%=v%>
                                    </option>
                                    <%} %>
                                </select>
                                <%} else {%>
                                <input type="text" id="<%= "inputValue-" + ctr %>"
                                       name="<%= "inputValue-" + ctr %>" size="5" value="<carlos:encode value='<%= val %>' context="htmlAttribute"/>"/> <br/>
                                <%}%>
                            </div>
                            <br/>

                            <fieldset>
                                <legend>Comments</legend>
                                <textarea name="<%= "comments-" + ctr %>"><carlos:encode value='<%= comment %>' context="html"/></textarea>
                            </fieldset>
                        </fieldset>


                    </div>
                    <% } %>
                    <div id="errorDiv" style="display:none">
                        <ul id="errorList" style="color:red"></ul>
                    </div>
                    <script type="text/javascript">
                        hideExtraName(document.getElementById('providerDrop'));
                    </script>

                    <br/>

                    <% if (id != null) { %>
                    <input type="submit" name="delete" value="Delete" id="deleteButton"/>
                    <% } else { %>
                    <input type="button" id="saveMeasurement" value="Save" onClick="doSubmit();">
                    <%}%>
                </form>
                <% } %>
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
    <% if (showForm) { %>
    <script type="text/javascript">
        <%-- A saved reading opens read-only: Delete is its only action. Disable only the visible data
             controls. Never touch a hidden input: a disabled control is left out of the submission,
             and the hidden inputs carry what Delete needs -- CSRFGuard's CSRF-TOKEN (without it
             DeleteData2 answers 403, issue #4715), deleteCheckbox (the reading) and demographicNo
             (which makes EctDeleteData2Action check the reading belongs to this chart's patient).
             CSRFGuard's observer adds CSRF-TOKEN as soon as a script after the form has run, so it
             may or may not exist yet when this block runs; sparing every hidden input does not
             depend on that order. Fieldsets are skipped as well: disabling one disables every
             control nested in it. scripts/add-measurement-readonly-form.test.js runs this block. --%>
        <% if ( id != null ) { %>
        (function () {
            var form = document.getElementById('measurementForm');
            if (!form) { return; }
            Array.from(form.elements).forEach(function (el) {
                var isDataControl = /^(input|select|textarea|button)$/i.test(el.tagName) && el.type !== 'hidden';
                if (isDataControl && el.id !== 'deleteButton') { el.disabled = true; }
            });
        })();
        <% } %>
        <% for (int i =0; i < iDate; i++){ %>
        Calendar.setup({
            inputField: "prevDate<%=i%>",
            ifFormat: "%Y-%m-%d %H:%M",
            showsTime: true,
            button: "date<%=i%>",
            singleClick: true,
            step: 1
        });
        <%}%>
        //Calendar.setup( { inputField : "nextDate", ifFormat : "%Y-%m-%d", showsTime :false, button : "nextDateCal", singleClick : true, step : 1 } );


        var wt_input = '';
        var ht_input = '';
        var bmi_input = '';

        var wt_instrc = '';
        var ht_instrc = '';

        var is_units_metric = true;

        var form = document.forms[0];
        var inputTypes = form.querySelectorAll('[name^="inputType-"]');

        for (var i = 0; i < inputTypes.length; i++) {

            if (inputTypes[i].value == 'WT') {
                wt_input = "input[name='inputValue-" + i + "']";
                wt_instrc = jQuery("input[name='inputMInstrc-" + i + "']").val();

                if (wt_instrc.toLowerCase().indexOf("kg") == 0) {
                    is_units_metric = false;
                }
            }

            if (inputTypes[i].value == 'HT') {
                ht_input = "input[name='inputValue-" + i + "']";
                ht_instrc = jQuery("input[name='inputMInstrc-" + i + "']").val();

                if (ht_instrc.toLowerCase().indexOf("cm") == 0) {
                    is_units_metric = false;
                }

            }

            if (inputTypes[i].value == 'BMI') {
                bmi_input = "input[name='inputValue-" + i + "']";
            }
        }//end loop


        jQuery(document).ready(function () {

            if (wt_input != '' && ht_input != '' && bmi_input != '' && is_units_metric) {

//add auto-calc message
                custom_html = `<div style="width:100%;padding:10px 0 10px 20px; font-size:16px;">
<img src="<%= request.getContextPath() %>/images/Information16x16.gif"> <b>BMI</b> will auto calculate after you enter the weight and height.
</div>`;

                jQuery(custom_html).insertBefore(jQuery('#measurementForm'));

                jQuery(wt_input).on('keyup change', function () {
                    calcBMI();
                });

                jQuery(ht_input).on('keyup change', function () {
                    calcBMI();
                });

            }


            function calcBMI(w, h) {
                w = jQuery(wt_input).val();
                h = jQuery(ht_input).val();
                b = '';

                if (jQuery.isNumeric(w) && jQuery.isNumeric(h) && h !== "" && w !== "") {
                    if (h > 0) {
                        b = (w / Math.pow(h / 100, 2)).toFixed(1);
                        jQuery(bmi_input).val(b);
                        console.log("bmi: " + b);
                    }
                }
            }

        });
    </script>
    <% } %>
    </body>
</html>
<%!

    String sel(String first, String second) {
        String ret = "";
        if (first != null && second != null) {
            if (first.equals(second)) {
                ret = "selected";
            }
        }
        return ret;
    }
%>
