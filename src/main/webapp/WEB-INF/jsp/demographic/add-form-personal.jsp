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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%-- Modifications by CARLOS Contributors, 2026. --%>
<%-- add-form-personal.jsp: Name, address, phone, demographics, HIN (from demographicaddarecordhtm.jsp lines 767-1877) --%>
<%--
  Purpose: Personal-details section of the demographic registration form included by add.jsp.
  Features: Identity, contact information, birth date, health-card details and
  optional effective and renewal dates. Hidden date parts use the registration
  action's parameter names and are synchronized by add.jsp before submission.
  Inputs: DemographicAdd2Action request attributes supply patient-search defaults,
  provincial configuration and country/lookup data. The authenticated session
  supplies user and role context; search_mode and keyword preserve the search.
  This fragment relies on the parent form and JavaScript in add.jsp and opens
  the care-team row completed by add-form-clinical.jsp.
  @since 2026-10-04 (date-field submission correction, issue #4155)
--%>
<%@ page import="java.util.*" %>


<%@ page import="org.apache.commons.lang3.StringUtils" %>
<%@ page import="io.github.carlos_emr.AppointmentMainBean" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>

<%@ page import="io.github.carlos_emr.carlos.commn.Gender" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.*" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.*" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.ProvinceNames" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.pageUtil.DemographicEditHelper" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.pageUtil.Util" %>


<%@ page import="io.github.carlos_emr.carlos.managers.ProgramManager2" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>

<%@ page import="io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.service.ProgramManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>



<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${ pageContext.request.contextPath }"/>
<%-- Retrieve variables from request attributes (set by DemographicAdd2Action) --%>
<%
    String curUser_no = (String) request.getAttribute("curUser_no");
    CarlosProperties oscarProps = (CarlosProperties) request.getAttribute("oscarProps");
    String prov = (String) request.getAttribute("prov");
    String curYear = (String) request.getAttribute("curYear");
    String curMonth = (String) request.getAttribute("curMonth");
    String curDay = (String) request.getAttribute("curDay");
    String billingCentre = (String) request.getAttribute("billingCentre");
    String defaultCity = (String) request.getAttribute("defaultCity");
    UserPropertyDAO userPropertyDAO = (UserPropertyDAO) request.getAttribute("userPropertyDAO");
    String HCType = (String) request.getAttribute("HCType");
    String defaultProvince = (String) request.getAttribute("defaultProvince");
    ProvinceNames pNames = (ProvinceNames) request.getAttribute("pNames");
    boolean privateConsentEnabled = Boolean.TRUE.equals(request.getAttribute("privateConsentEnabled"));
    List<Provider> doctors = (List<Provider>) request.getAttribute("doctors");
    List<Provider> nurses = (List<Provider>) request.getAttribute("nurses");
    List<Provider> midwifes = (List<Provider>) request.getAttribute("midwifes");
    ProviderDao providerDao = (ProviderDao) request.getAttribute("providerDao");
    DemographicDao demographicDao = (DemographicDao) request.getAttribute("demographicDao");
    WaitingListNameDao waitingListNameDao = (WaitingListNameDao) request.getAttribute("waitingListNameDao");
    EFormDao eformDao = (EFormDao) request.getAttribute("eformDao");
    ProgramDao programDao = (ProgramDao) request.getAttribute("programDao");
    ProgramManager pm = (ProgramManager) request.getAttribute("programManager");
    ProgramManager2 programManager2 = (ProgramManager2) request.getAttribute("programManager2");
    ProfessionalSpecialistDao professionalSpecialistDao = (ProfessionalSpecialistDao) request.getAttribute("professionalSpecialistDao");

    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    int nStrShowLen = 20;
    CarlosProperties props = oscarProps;
    java.util.Properties oscarVariables = oscarProps;
    java.util.Locale vLocale = request.getLocale();
    String searchMode = request.getParameter("search_mode");
    String keyWord = request.getParameter("keyword");

    // Pre-fill values passed from the HL7 lab result (e.g. via PatientSearch.jsp)
    String prefillLastName      = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_last_name"));
    String prefillFirstName     = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_first_name"));
    String prefillAddress       = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_address"));
    String prefillCity          = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_city"));
    String prefillProvince      = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_province"));
    String prefillPostal        = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_postal"));
    String prefillSex           = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_sex")).toUpperCase();
    String prefillYearOfBirth   = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_year_of_birth"));
    String prefillMonthOfBirth  = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_month_of_birth"));
    String prefillDateOfBirth   = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_date_of_birth"));
    String prefillDOB           = (!prefillYearOfBirth.equals("") && !prefillMonthOfBirth.equals("") && !prefillDateOfBirth.equals(""))
            ? prefillYearOfBirth + "-" + org.apache.commons.lang3.StringUtils.leftPad(prefillMonthOfBirth, 2, '0')
            + "-" + org.apache.commons.lang3.StringUtils.leftPad(prefillDateOfBirth, 2, '0')
            : "";
    String prefillHin           = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_hin"));
    String prefillVer           = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_ver"));
    String prefillHcType        = io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("prefill_hc_type"));
%>
<jsp:useBean id="providerBean" class="java.util.Properties" scope="session"/>
<jsp:useBean id="apptMainBean" class="io.github.carlos_emr.AppointmentMainBean" scope="session"/>

<%-- === Original content === --%>

                    <input type="hidden" name="fromAppt" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("fromAppt")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="originalPage" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("originalPage")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="bFirstDisp" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("bFirstDisp")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="provider_no" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("provider_no")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="start_time" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("start_time")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="end_time" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("end_time")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="duration" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("duration")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="year" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("year")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="month" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("month")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="day" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("day")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="appointment_date" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("appointment_date")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="notes" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("notes")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="reason" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("reason")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="location" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("location")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="resources" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("resources")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="type" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("type")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="style" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("style")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="billing" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("billing")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="status" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("status")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="createdatetime" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("createdatetime")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="creator" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("creator")) %>' context="htmlAttribute"/>">
                    <input type="hidden" name="remarks" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("remarks")) %>' context="htmlAttribute"/>">


                    <div id="addDemographicTbl">

                        <%if (CarlosProperties.getInstance().getProperty("workflow_enhance") != null && CarlosProperties.getInstance().getProperty("workflow_enhance").equals("true")) { %>
                        <div class="row mb-2">
                            <div class="col-12">
                                <input type="hidden" name="dboperation" value="add_record">
                                <input type="hidden" name="displaymode" value="Add Record">
                                <input type="submit" name="submit"
                                       class="btn btn-primary"
                                       value="<fmt:message key="demographic.demographicaddrecordhtm.btnAddRecord"/>">
                                <input type="button" name="Button"
                                       class="btn btn-secondary"
                                       value="<fmt:message key="demographic.demographicaddrecordhtm.btnSwipeCard"/>"
                                       data-record-click="swipe" data-url="${pageContext.request.contextPath}/demographic/ViewZdemographicSwipe">
                                <input type="button" name="Button"
                                       class="btn btn-secondary"
                                       value="<fmt:message key="demographic.demographicaddrecordhtm.btnCancel"/>"
                                       data-record-click="close">
                            </div>
                        </div>
                        <%
                            }

                            String lastNameVal = "";
                            String firstNameVal = "";
                            String chartNoVal = "";

                            // The search's terms arrive with "Create new patient" (#6918); a post can name a
                            // search mode without a keyword (an appointment picker's selection), so both are needed.
                            if (searchMode != null && keyWord != null) {
                                if ("search_name".equals(searchMode)) {
                                    int commaIdx = keyWord.indexOf(",");
                                    if (commaIdx == -1)
                                        lastNameVal = keyWord.trim();
                                    else if (commaIdx == (keyWord.length() - 1))
                                        lastNameVal = keyWord.substring(0, keyWord.length() - 1).trim();
                                    else {
                                        lastNameVal = keyWord.substring(0, commaIdx).trim();
                                        firstNameVal = keyWord.substring(commaIdx + 1).trim();
                                    }
                                } else if ("search_chart_no".equals(searchMode)) {
                                    chartNoVal = keyWord;
                                }
                            }
                            // Prefill values from HL7 lab take precedence over search keyword
                            if (!prefillLastName.isEmpty())  lastNameVal  = prefillLastName;
                            if (!prefillFirstName.isEmpty()) firstNameVal = prefillFirstName;
                            // Province for address select (separate from hc_type)
                            String selectedProvince = prefillProvince.isEmpty() ? defaultProvince : prefillProvince;
                            // HC type for health card select
                            String selectedHcType = prefillHcType.isEmpty() ? HCType : prefillHcType;
                        %>

                        <h2 class="record-heading"><i class="fa-solid fa-id-card" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgDemographic"/></h2>
                        <div class="row mb-2 align-items-center" id="rowWithLastName">
                            <div class="col-sm-2 text-end">
                                <label for="last_name" class="fw-bold col-form-label py-0"><span style="color:red;">*</span><fmt:message key="demographic.demographicaddrecordhtm.formLastName"/>:</label>
                            </div>
                            <div class="col-sm-4" id="lastName">
                                <input type="text" name="last_name" id="last_name" data-record-blur="up-case-ctrl"
                                       class="form-control" required
                                       value="<carlos:encode value='<%= lastNameVal %>' context="htmlAttribute"/>">
                                <div class="invalid-feedback">
                                  <fmt:message key='demographic.demographiceditdemographic.msgNameRequired'/>
                                </div>
                            </div>
                            <div class="col-sm-2 text-end" id="firstNameLbl">
                                <label for="first_name" class="fw-bold col-form-label py-0"><span style="color:red;">*</span><fmt:message key="demographic.demographicaddrecordhtm.formFirstName"/>:</label>
                            </div>
                            <div class="col-sm-4" id="firstName">
                                <input type="text" name="first_name" id="first_name" data-record-blur="up-case-ctrl"
                                       class="form-control" required
                                       value="<carlos:encode value='<%= firstNameVal %>' context="htmlAttribute"/>">
                                <div class="invalid-feedback">
                                  <fmt:message key='demographic.demographiceditdemographic.msgNameRequired'/>
                                </div>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end">
                                <label for="middleNames" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formMiddleNames"/>:</label>
                            </div>
                            <div class="col-sm-4" id="middleName">
                                <input type="text" name="middleNames" id="middleNames" data-record-blur="up-case-ctrl"
                                       class="form-control" value="">
                            </div>
                            <div class="col-sm-2 text-end">
                                <label for="nameUsed" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formNameUsed"/>:</label>
                            </div>
                            <div class="col-sm-4">
                                <input type="text" name="nameUsed" id="nameUsed" class="form-control" value="" data-record-blur="up-case-ctrl"/>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="languageLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.msgDemoLanguage"/>:</label>
                            </div>
                            <div class="col-sm-4" id="languageCell">
                                <select id="official_lang" name="official_lang" class="form-select">
                                    <option value="English" <%= vLocale.getLanguage().equals("en") ? " selected" : "" %>>
                                        <fmt:message key="demographic.demographiceaddrecordhtm.msgEnglish"/></option>
                                    <option value="French"  <%= vLocale.getLanguage().equals("fr") ? " selected" : "" %>>
                                        <fmt:message key="demographic.demographiceaddrecordhtm.msgFrench"/></option>
                                </select>
                            </div>
                            <div class="col-sm-2 text-end" id="titleLbl">
                                <label for="title" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.msgDemoTitle"/>:</label>
                            </div>
                            <div class="col-sm-4" id="titleCell">
                                <select id="title" name="title" data-record-change="check-title-sex" class="form-select">
                                    <option value=""><fmt:message key="demographic.demographicaddrecordhtm.msgNotSet"/></option>
                                    <option value="DR"><fmt:message key="demographic.demographicaddrecordhtm.msgDr"/></option>
                                    <option value="MS"><fmt:message key="demographic.demographicaddrecordhtm.msgMs"/></option>
                                    <option value="MISS"><fmt:message key="demographic.demographicaddrecordhtm.msgMiss"/></option>
                                    <option value="MRS"><fmt:message key="demographic.demographicaddrecordhtm.msgMrs"/></option>
                                    <option value="MR"><fmt:message key="demographic.demographicaddrecordhtm.msgMr"/></option>
                                    <option value="MSSR"><fmt:message key="demographic.demographicaddrecordhtm.msgMssr"/></option>
                                    <option value="PROF"><fmt:message key="demographic.demographicaddrecordhtm.msgProf"/></option>
                                    <option value="REEVE"><fmt:message key="demographic.demographicaddrecordhtm.msgReeve"/></option>
                                    <option value="REV"><fmt:message key="demographic.demographicaddrecordhtm.msgRev"/></option>
                                    <option value="RT_HON"><fmt:message key="demographic.demographicaddrecordhtm.msgRtHon"/></option>
                                    <option value="SEN"><fmt:message key="demographic.demographicaddrecordhtm.msgSen"/></option>
                                    <option value="SGT"><fmt:message key="demographic.demographicaddrecordhtm.msgSgt"/></option>
                                    <option value="SR"><fmt:message key="demographic.demographicaddrecordhtm.msgSr"/></option>
                                    <option value="MADAM"><fmt:message key="demographic.demographicaddrecordhtm.msgMadam"/></option>
                                    <option value="MME"><fmt:message key="demographic.demographicaddrecordhtm.msgMme"/></option>
                                    <option value="MLLE"><fmt:message key="demographic.demographicaddrecordhtm.msgMlle"/></option>
                                    <option value="MAJOR"><fmt:message key="demographic.demographicaddrecordhtm.msgMajor"/></option>
                                    <option value="MAYOR"><fmt:message key="demographic.demographicaddrecordhtm.msgMayor"/></option>
                                    <option value="BRO"><fmt:message key="demographic.demographicaddrecordhtm.msgBro"/></option>
                                    <option value="CAPT"><fmt:message key="demographic.demographicaddrecordhtm.msgCapt"/></option>
                                    <option value="Chief"><fmt:message key="demographic.demographicaddrecordhtm.msgChief"/></option>
                                    <option value="Cst"><fmt:message key="demographic.demographicaddrecordhtm.msgCst"/></option>
                                    <option value="Corp"><fmt:message key="demographic.demographicaddrecordhtm.msgCorp"/></option>
                                    <option value="FR"><fmt:message key="demographic.demographicaddrecordhtm.msgFr"/></option>
                                    <option value="HON"><fmt:message key="demographic.demographicaddrecordhtm.msgHon"/></option>
                                    <option value="LT"><fmt:message key="demographic.demographicaddrecordhtm.msgLt"/></option>
                                </select>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="spokenLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.msgSpoken"/>:</label>
                            </div>
                            <div class="col-sm-4" id="spokenCell">
                                <select name="spoken_lang" class="form-select">
                                    <%-- Keep indentation outside the loop so the correction form fits the error response. --%>
                                    <% pageContext.setAttribute("spokenLanguages", Util.spokenLangProperties.getLangSorted()); %>
                                    <c:forEach items="${spokenLanguages}" var="language"><option value="${carlos:forHtmlAttribute(language)}">${carlos:forHtml(language)}</option></c:forEach>
                                </select>
                            </div>
                        </div>

                        <h2 class="record-heading"><i class="fa-solid fa-phone" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgContactInfo"/></h2>
                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="addrLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formAddress"/>:</label>
                            </div>
                            <div class="col-sm-4" id="addressCell">
                                <input id="address" type="text" name="address" class="form-control" value="<carlos:encode value='<%= prefillAddress %>' context="htmlAttribute"/>"/>
                            </div>
                            <div class="col-sm-2 text-end" id="cityLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formCity"/>:</label>
                            </div>
                            <div class="col-sm-4" id="cityCell">
                                <input type="text" id="city" name="city" class="form-control" value="<carlos:encode value='<%= prefillCity.isEmpty() ? defaultCity : prefillCity %>' context="htmlAttribute"/>"/>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="provLbl">
                                <label class="fw-bold col-form-label py-0">
                                    <% if (oscarProps.getProperty("demographicLabelProvince") == null) { %>
                                    <fmt:message key="demographic.demographicaddrecordhtm.formprovince"/>
                                    <% } else {
                                        out.print(oscarProps.getProperty("demographicLabelProvince"));
                                    } %>:
                                </label>
                            </div>
                            <div class="col-sm-4" id="provCell">
                                <%
                                    if ("true".equals(CarlosProperties.getInstance().getProperty("iso3166.2.enabled", "false"))) {
                                %>
                                <select name="province" id="province" class="form-select"></select>
                                <div class="mt-1">
                                    <label class="me-1"><fmt:message key="demographic.addFormPersonal.labelFilterByCountry"/></label>
                                    <select name="country" id="country" class="form-select d-inline-block w-auto"></select>
                                </div>
                                <% } else { %>
                                <select id="province" name="province" class="form-select">
                                    <option value="OT"
                                            <%=selectedProvince.equals("") || selectedProvince.equals("OT") ? " selected" : ""%>>
                                        Other
                                    </option>
                                        <%-- <option value="">None Selected</option> --%>
                                    <% if (pNames.isDefined()) {
                                        for (ListIterator li = pNames.listIterator(); li.hasNext(); ) {
                                            String province = (String) li.next(); %>
                                    <option value="<%=province%>"
                                            <%=province.equals(selectedProvince) ? " selected" : ""%>><%=li.next()%>
                                    </option>
                                    <% } %>
                                    <% } else { %>
                                    <option value="AB" <%=selectedProvince.equals("AB") ? " selected" : ""%>>AB-Alberta
                                    </option>
                                    <option value="BC" <%=selectedProvince.equals("BC") ? " selected" : ""%>>BC-British
                                        Columbia
                                    </option>
                                    <option value="MB" <%=selectedProvince.equals("MB") ? " selected" : ""%>>
                                        MB-Manitoba
                                    </option>
                                    <option value="NB" <%=selectedProvince.equals("NB") ? " selected" : ""%>>NB-New
                                        Brunswick
                                    </option>
                                    <option value="NL" <%=selectedProvince.equals("NL") ? " selected" : ""%>>
                                        NL-Newfoundland & Labrador
                                    </option>
                                    <option value="NT" <%=selectedProvince.equals("NT") ? " selected" : ""%>>NT-Northwest
                                        Territory
                                    </option>
                                    <option value="NS" <%=selectedProvince.equals("NS") ? " selected" : ""%>>NS-Nova
                                        Scotia
                                    </option>
                                    <option value="NU" <%=selectedProvince.equals("NU") ? " selected" : ""%>>NU-Nunavut
                                    </option>
                                    <option value="ON" <%=selectedProvince.equals("ON") ? " selected" : ""%>>ON-Ontario
                                    </option>
                                    <option value="PE" <%=selectedProvince.equals("PE") ? " selected" : ""%>>PE-Prince
                                        Edward Island
                                    </option>
                                    <option value="QC" <%=selectedProvince.equals("QC") ? " selected" : ""%>>QC-Quebec
                                    </option>
                                    <option value="SK" <%=selectedProvince.equals("SK") ? " selected" : ""%>>
                                        SK-Saskatchewan
                                    </option>
                                    <option value="YT" <%=selectedProvince.equals("YT") ? " selected" : ""%>>YT-Yukon
                                    </option>
                                    <option value="US" <%=selectedProvince.equals("US") ? " selected" : ""%>>US
                                        resident
                                    </option>
                                    <option value="US-AK" <%=selectedProvince.equals("US-AK") ? " selected" : ""%>>
                                        US-AK-Alaska
                                    </option>
                                    <option value="US-AL" <%=selectedProvince.equals("US-AL") ? " selected" : ""%>>
                                        US-AL-Alabama
                                    </option>
                                    <option value="US-AR" <%=selectedProvince.equals("US-AR") ? " selected" : ""%>>
                                        US-AR-Arkansas
                                    </option>
                                    <option value="US-AZ" <%=selectedProvince.equals("US-AZ") ? " selected" : ""%>>
                                        US-AZ-Arizona
                                    </option>
                                    <option value="US-CA" <%=selectedProvince.equals("US-CA") ? " selected" : ""%>>
                                        US-CA-California
                                    </option>
                                    <option value="US-CO" <%=selectedProvince.equals("US-CO") ? " selected" : ""%>>
                                        US-CO-Colorado
                                    </option>
                                    <option value="US-CT" <%=selectedProvince.equals("US-CT") ? " selected" : ""%>>
                                        US-CT-Connecticut
                                    </option>
                                    <option value="US-CZ" <%=selectedProvince.equals("US-CZ") ? " selected" : ""%>>
                                        US-CZ-Canal Zone
                                    </option>
                                    <option value="US-DC" <%=selectedProvince.equals("US-DC") ? " selected" : ""%>>
                                        US-DC-District Of Columbia
                                    </option>
                                    <option value="US-DE" <%=selectedProvince.equals("US-DE") ? " selected" : ""%>>
                                        US-DE-Delaware
                                    </option>
                                    <option value="US-FL" <%=selectedProvince.equals("US-FL") ? " selected" : ""%>>
                                        US-FL-Florida
                                    </option>
                                    <option value="US-GA" <%=selectedProvince.equals("US-GA") ? " selected" : ""%>>
                                        US-GA-Georgia
                                    </option>
                                    <option value="US-GU" <%=selectedProvince.equals("US-GU") ? " selected" : ""%>>
                                        US-GU-Guam
                                    </option>
                                    <option value="US-HI" <%=selectedProvince.equals("US-HI") ? " selected" : ""%>>
                                        US-HI-Hawaii
                                    </option>
                                    <option value="US-IA" <%=selectedProvince.equals("US-IA") ? " selected" : ""%>>
                                        US-IA-Iowa
                                    </option>
                                    <option value="US-ID" <%=selectedProvince.equals("US-ID") ? " selected" : ""%>>
                                        US-ID-Idaho
                                    </option>
                                    <option value="US-IL" <%=selectedProvince.equals("US-IL") ? " selected" : ""%>>
                                        US-IL-Illinois
                                    </option>
                                    <option value="US-IN" <%=selectedProvince.equals("US-IN") ? " selected" : ""%>>
                                        US-IN-Indiana
                                    </option>
                                    <option value="US-KS" <%=selectedProvince.equals("US-KS") ? " selected" : ""%>>
                                        US-KS-Kansas
                                    </option>
                                    <option value="US-KY" <%=selectedProvince.equals("US-KY") ? " selected" : ""%>>
                                        US-KY-Kentucky
                                    </option>
                                    <option value="US-LA" <%=selectedProvince.equals("US-LA") ? " selected" : ""%>>
                                        US-LA-Louisiana
                                    </option>
                                    <option value="US-MA" <%=selectedProvince.equals("US-MA") ? " selected" : ""%>>
                                        US-MA-Massachusetts
                                    </option>
                                    <option value="US-MD" <%=selectedProvince.equals("US-MD") ? " selected" : ""%>>
                                        US-MD-Maryland
                                    </option>
                                    <option value="US-ME" <%=selectedProvince.equals("US-ME") ? " selected" : ""%>>
                                        US-ME-Maine
                                    </option>
                                    <option value="US-MI" <%=selectedProvince.equals("US-MI") ? " selected" : ""%>>
                                        US-MI-Michigan
                                    </option>
                                    <option value="US-MN" <%=selectedProvince.equals("US-MN") ? " selected" : ""%>>
                                        US-MN-Minnesota
                                    </option>
                                    <option value="US-MO" <%=selectedProvince.equals("US-MO") ? " selected" : ""%>>
                                        US-MO-Missouri
                                    </option>
                                    <option value="US-MS" <%=selectedProvince.equals("US-MS") ? " selected" : ""%>>
                                        US-MS-Mississippi
                                    </option>
                                    <option value="US-MT" <%=selectedProvince.equals("US-MT") ? " selected" : ""%>>
                                        US-MT-Montana
                                    </option>
                                    <option value="US-NC" <%=selectedProvince.equals("US-NC") ? " selected" : ""%>>
                                        US-NC-North Carolina
                                    </option>
                                    <option value="US-ND" <%=selectedProvince.equals("US-ND") ? " selected" : ""%>>
                                        US-ND-North Dakota
                                    </option>
                                    <option value="US-NE" <%=selectedProvince.equals("US-NE") ? " selected" : ""%>>
                                        US-NE-Nebraska
                                    </option>
                                    <option value="US-NH" <%=selectedProvince.equals("US-NH") ? " selected" : ""%>>
                                        US-NH-New Hampshire
                                    </option>
                                    <option value="US-NJ" <%=selectedProvince.equals("US-NJ") ? " selected" : ""%>>
                                        US-NJ-New Jersey
                                    </option>
                                    <option value="US-NM" <%=selectedProvince.equals("US-NM") ? " selected" : ""%>>
                                        US-NM-New Mexico
                                    </option>
                                    <option value="US-NU" <%=selectedProvince.equals("US-NU") ? " selected" : ""%>>
                                        US-NU-Nunavut
                                    </option>
                                    <option value="US-NV" <%=selectedProvince.equals("US-NV") ? " selected" : ""%>>
                                        US-NV-Nevada
                                    </option>
                                    <option value="US-NY" <%=selectedProvince.equals("US-NY") ? " selected" : ""%>>
                                        US-NY-New York
                                    </option>
                                    <option value="US-OH" <%=selectedProvince.equals("US-OH") ? " selected" : ""%>>
                                        US-OH-Ohio
                                    </option>
                                    <option value="US-OK" <%=selectedProvince.equals("US-OK") ? " selected" : ""%>>
                                        US-OK-Oklahoma
                                    </option>
                                    <option value="US-OR" <%=selectedProvince.equals("US-OR") ? " selected" : ""%>>
                                        US-OR-Oregon
                                    </option>
                                    <option value="US-PA" <%=selectedProvince.equals("US-PA") ? " selected" : ""%>>
                                        US-PA-Pennsylvania
                                    </option>
                                    <option value="US-PR" <%=selectedProvince.equals("US-PR") ? " selected" : ""%>>
                                        US-PR-Puerto Rico
                                    </option>
                                    <option value="US-RI" <%=selectedProvince.equals("US-RI") ? " selected" : ""%>>
                                        US-RI-Rhode Island
                                    </option>
                                    <option value="US-SC" <%=selectedProvince.equals("US-SC") ? " selected" : ""%>>
                                        US-SC-South Carolina
                                    </option>
                                    <option value="US-SD" <%=selectedProvince.equals("US-SD") ? " selected" : ""%>>
                                        US-SD-South Dakota
                                    </option>
                                    <option value="US-TN" <%=selectedProvince.equals("US-TN") ? " selected" : ""%>>
                                        US-TN-Tennessee
                                    </option>
                                    <option value="US-TX" <%=selectedProvince.equals("US-TX") ? " selected" : ""%>>
                                        US-TX-Texas
                                    </option>
                                    <option value="US-UT" <%=selectedProvince.equals("US-UT") ? " selected" : ""%>>
                                        US-UT-Utah
                                    </option>
                                    <option value="US-VA" <%=selectedProvince.equals("US-VA") ? " selected" : ""%>>
                                        US-VA-Virginia
                                    </option>
                                    <option value="US-VI" <%=selectedProvince.equals("US-VI") ? " selected" : ""%>>
                                        US-VI-Virgin Islands
                                    </option>
                                    <option value="US-VT" <%=selectedProvince.equals("US-VT") ? " selected" : ""%>>
                                        US-VT-Vermont
                                    </option>
                                    <option value="US-WA" <%=selectedProvince.equals("US-WA") ? " selected" : ""%>>
                                        US-WA-Washington
                                    </option>
                                    <option value="US-WI" <%=selectedProvince.equals("US-WI") ? " selected" : ""%>>
                                        US-WI-Wisconsin
                                    </option>
                                    <option value="US-WV" <%=selectedProvince.equals("US-WV") ? " selected" : ""%>>
                                        US-WV-West Virginia
                                    </option>
                                    <option value="US-WY" <%=selectedProvince.equals("US-WY") ? " selected" : ""%>>
                                        US-WY-Wyoming
                                    </option>
                                    <% } %>
                                </select>
                                <% } %>
                            </div>
                            <div class="col-sm-2 text-end">
                                <label class="fw-bold col-form-label py-0">
                                    <% if (oscarProps.getProperty("demographicLabelPostal") == null) { %>
                                    <% if ("false".equals(CarlosProperties.getInstance().getProperty("skip_postal_code_validation", "false"))) { %>
                                    <span style="color:red">*</span>
                                    <% } %>
                                    <fmt:message key="demographic.demographicaddrecordhtm.formPostal"/>
                                    <% } else {
                                        out.print(oscarProps.getProperty("demographicLabelPostal"));
                                    } %>:
                                </label>
                            </div>
                            <div class="col-sm-4">
                                <input type="text" id="postal" name="postal" class="form-control" 
                                    <% if ("false".equals(CarlosProperties.getInstance().getProperty("skip_postal_code_validation", "false"))) { %>
                                    required
                                    <% } %>
                                    data-record-blur="up-case-ctrl" value="<carlos:encode value='<%= prefillPostal %>' context="htmlAttribute"/>">
                                <div class="invalid-feedback">
                                   <fmt:message key="global.msgInvalidPrefix"/>&nbsp;<fmt:message key="demographic.demographicaddrecordhtm.formPostal"/>
                                </div>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formResidentialAddress"/>:</label>
                            </div>
                            <div class="col-sm-4">
                                <input id="residentialAddress" type="text" name="residentialAddress" class="form-control"/>
                            </div>
                            <div class="col-sm-2 text-end">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formResidentialCity"/>:</label>
                            </div>
                            <div class="col-sm-4">
                                <input type="text" id="residentialCity" name="residentialCity" class="form-control" value=""/>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end">
                                <label class="fw-bold col-form-label py-0">
                                    <fmt:message key="demographic.demographicaddrecordhtm.formResidentialProvince"/>:
                                </label>
                            </div>
                            <div class="col-sm-4">
                                <%
                                    if ("true".equals(CarlosProperties.getInstance().getProperty("iso3166.2.enabled", "false"))) {
                                %>
                                <select name="residentialProvince" id="residentialProvince" class="form-select"></select>
                                <div class="mt-1">
                                    <label class="me-1"><fmt:message key="demographic.addFormPersonal.labelFilterByCountry"/></label>
                                    <select name="residentialCountry" id="residentialCountry" class="form-select d-inline-block w-auto"></select>
                                </div>
                                <% } else { %>
                                <select id="residentialProvince" name="residentialProvince" class="form-select">
                                    <option value="OT" <%=defaultProvince.equals("") || defaultProvince.equals("OT") ? " selected" : ""%>><fmt:message key="demographic.demographiceditdemographic.optOther"/></option>
                                    <% if (pNames.isDefined()) {
                                        for (ListIterator li = pNames.listIterator(); li.hasNext(); ) {
                                            String province = (String) li.next(); %>
                                    <option value="<%=province%>" <%=province.equals(defaultProvince) ? " selected" : ""%>><%=li.next()%></option>
                                    <% } %>
                                    <% } else { %>
                                    <option value="AB" <%=selectedProvince.equals("AB") ? " selected" : ""%>>AB-Alberta</option>
                                    <option value="BC" <%=selectedProvince.equals("BC") ? " selected" : ""%>>BC-British Columbia</option>
                                    <option value="MB" <%=selectedProvince.equals("MB") ? " selected" : ""%>>MB-Manitoba</option>
                                    <option value="NB" <%=selectedProvince.equals("NB") ? " selected" : ""%>>NB-New Brunswick</option>
                                    <option value="NL" <%=selectedProvince.equals("NL") ? " selected" : ""%>>NL-Newfoundland &amp; Labrador</option>
                                    <option value="NT" <%=selectedProvince.equals("NT") ? " selected" : ""%>>NT-Northwest Territory</option>
                                    <option value="NS" <%=selectedProvince.equals("NS") ? " selected" : ""%>>NS-Nova Scotia</option>
                                    <option value="NU" <%=selectedProvince.equals("NU") ? " selected" : ""%>>NU-Nunavut</option>
                                    <option value="ON" <%=selectedProvince.equals("ON") ? " selected" : ""%>>ON-Ontario</option>
                                    <option value="PE" <%=selectedProvince.equals("PE") ? " selected" : ""%>>PE-Prince Edward Island</option>
                                    <option value="QC" <%=selectedProvince.equals("QC") ? " selected" : ""%>>QC-Quebec</option>
                                    <option value="SK" <%=selectedProvince.equals("SK") ? " selected" : ""%>>SK-Saskatchewan</option>
                                    <option value="YT" <%=selectedProvince.equals("YT") ? " selected" : ""%>>YT-Yukon</option>
                                    <option value="US" <%=selectedProvince.equals("US") ? " selected" : ""%>>US resident</option>
                                    <option value="US-AK" <%=selectedProvince.equals("US-AK") ? " selected" : ""%>>US-AK-Alaska</option>
                                    <option value="US-AL" <%=selectedProvince.equals("US-AL") ? " selected" : ""%>>US-AL-Alabama</option>
                                    <option value="US-AR" <%=selectedProvince.equals("US-AR") ? " selected" : ""%>>US-AR-Arkansas</option>
                                    <option value="US-AZ" <%=selectedProvince.equals("US-AZ") ? " selected" : ""%>>US-AZ-Arizona</option>
                                    <option value="US-CA" <%=selectedProvince.equals("US-CA") ? " selected" : ""%>>US-CA-California</option>
                                    <option value="US-CO" <%=selectedProvince.equals("US-CO") ? " selected" : ""%>>US-CO-Colorado</option>
                                    <option value="US-CT" <%=selectedProvince.equals("US-CT") ? " selected" : ""%>>US-CT-Connecticut</option>
                                    <option value="US-CZ" <%=selectedProvince.equals("US-CZ") ? " selected" : ""%>>US-CZ-Canal Zone</option>
                                    <option value="US-DC" <%=selectedProvince.equals("US-DC") ? " selected" : ""%>>US-DC-District Of Columbia</option>
                                    <option value="US-DE" <%=selectedProvince.equals("US-DE") ? " selected" : ""%>>US-DE-Delaware</option>
                                    <option value="US-FL" <%=selectedProvince.equals("US-FL") ? " selected" : ""%>>US-FL-Florida</option>
                                    <option value="US-GA" <%=selectedProvince.equals("US-GA") ? " selected" : ""%>>US-GA-Georgia</option>
                                    <option value="US-GU" <%=selectedProvince.equals("US-GU") ? " selected" : ""%>>US-GU-Guam</option>
                                    <option value="US-HI" <%=selectedProvince.equals("US-HI") ? " selected" : ""%>>US-HI-Hawaii</option>
                                    <option value="US-IA" <%=selectedProvince.equals("US-IA") ? " selected" : ""%>>US-IA-Iowa</option>
                                    <option value="US-ID" <%=selectedProvince.equals("US-ID") ? " selected" : ""%>>US-ID-Idaho</option>
                                    <option value="US-IL" <%=selectedProvince.equals("US-IL") ? " selected" : ""%>>US-IL-Illinois</option>
                                    <option value="US-IN" <%=selectedProvince.equals("US-IN") ? " selected" : ""%>>US-IN-Indiana</option>
                                    <option value="US-KS" <%=selectedProvince.equals("US-KS") ? " selected" : ""%>>US-KS-Kansas</option>
                                    <option value="US-KY" <%=selectedProvince.equals("US-KY") ? " selected" : ""%>>US-KY-Kentucky</option>
                                    <option value="US-LA" <%=selectedProvince.equals("US-LA") ? " selected" : ""%>>US-LA-Louisiana</option>
                                    <option value="US-MA" <%=selectedProvince.equals("US-MA") ? " selected" : ""%>>US-MA-Massachusetts</option>
                                    <option value="US-MD" <%=selectedProvince.equals("US-MD") ? " selected" : ""%>>US-MD-Maryland</option>
                                    <option value="US-ME" <%=selectedProvince.equals("US-ME") ? " selected" : ""%>>US-ME-Maine</option>
                                    <option value="US-MI" <%=selectedProvince.equals("US-MI") ? " selected" : ""%>>US-MI-Michigan</option>
                                    <option value="US-MN" <%=selectedProvince.equals("US-MN") ? " selected" : ""%>>US-MN-Minnesota</option>
                                    <option value="US-MO" <%=selectedProvince.equals("US-MO") ? " selected" : ""%>>US-MO-Missouri</option>
                                    <option value="US-MS" <%=selectedProvince.equals("US-MS") ? " selected" : ""%>>US-MS-Mississippi</option>
                                    <option value="US-MT" <%=selectedProvince.equals("US-MT") ? " selected" : ""%>>US-MT-Montana</option>
                                    <option value="US-NC" <%=selectedProvince.equals("US-NC") ? " selected" : ""%>>US-NC-North Carolina</option>
                                    <option value="US-ND" <%=selectedProvince.equals("US-ND") ? " selected" : ""%>>US-ND-North Dakota</option>
                                    <option value="US-NE" <%=selectedProvince.equals("US-NE") ? " selected" : ""%>>US-NE-Nebraska</option>
                                    <option value="US-NH" <%=selectedProvince.equals("US-NH") ? " selected" : ""%>>US-NH-New Hampshire</option>
                                    <option value="US-NJ" <%=selectedProvince.equals("US-NJ") ? " selected" : ""%>>US-NJ-New Jersey</option>
                                    <option value="US-NM" <%=selectedProvince.equals("US-NM") ? " selected" : ""%>>US-NM-New Mexico</option>
                                    <option value="US-NU" <%=selectedProvince.equals("US-NU") ? " selected" : ""%>>US-NU-Nunavut</option>
                                    <option value="US-NV" <%=selectedProvince.equals("US-NV") ? " selected" : ""%>>US-NV-Nevada</option>
                                    <option value="US-NY" <%=selectedProvince.equals("US-NY") ? " selected" : ""%>>US-NY-New York</option>
                                    <option value="US-OH" <%=selectedProvince.equals("US-OH") ? " selected" : ""%>>US-OH-Ohio</option>
                                    <option value="US-OK" <%=selectedProvince.equals("US-OK") ? " selected" : ""%>>US-OK-Oklahoma</option>
                                    <option value="US-OR" <%=selectedProvince.equals("US-OR") ? " selected" : ""%>>US-OR-Oregon</option>
                                    <option value="US-PA" <%=selectedProvince.equals("US-PA") ? " selected" : ""%>>US-PA-Pennsylvania</option>
                                    <option value="US-PR" <%=selectedProvince.equals("US-PR") ? " selected" : ""%>>US-PR-Puerto Rico</option>
                                    <option value="US-RI" <%=selectedProvince.equals("US-RI") ? " selected" : ""%>>US-RI-Rhode Island</option>
                                    <option value="US-SC" <%=selectedProvince.equals("US-SC") ? " selected" : ""%>>US-SC-South Carolina</option>
                                    <option value="US-SD" <%=selectedProvince.equals("US-SD") ? " selected" : ""%>>US-SD-South Dakota</option>
                                    <option value="US-TN" <%=selectedProvince.equals("US-TN") ? " selected" : ""%>>US-TN-Tennessee</option>
                                    <option value="US-TX" <%=selectedProvince.equals("US-TX") ? " selected" : ""%>>US-TX-Texas</option>
                                    <option value="US-UT" <%=selectedProvince.equals("US-UT") ? " selected" : ""%>>US-UT-Utah</option>
                                    <option value="US-VA" <%=selectedProvince.equals("US-VA") ? " selected" : ""%>>US-VA-Virginia</option>
                                    <option value="US-VI" <%=selectedProvince.equals("US-VI") ? " selected" : ""%>>US-VI-Virgin Islands</option>
                                    <option value="US-VT" <%=selectedProvince.equals("US-VT") ? " selected" : ""%>>US-VT-Vermont</option>
                                    <option value="US-WA" <%=selectedProvince.equals("US-WA") ? " selected" : ""%>>US-WA-Washington</option>
                                    <option value="US-WI" <%=selectedProvince.equals("US-WI") ? " selected" : ""%>>US-WI-Wisconsin</option>
                                    <option value="US-WV" <%=selectedProvince.equals("US-WV") ? " selected" : ""%>>US-WV-West Virginia</option>
                                    <option value="US-WY" <%=selectedProvince.equals("US-WY") ? " selected" : ""%>>US-WY-Wyoming</option>
                                    <% } %>
                                </select>
                                <% } %>
                            </div>
                            <div class="col-sm-2 text-end">
                                <label for="residentialPostal" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formResidentialPostal"/>:</label>
                            </div>
                            <div class="col-sm-4">
                                <input type="text" id="residentialPostal" name="residentialPostal" class="form-control" data-record-blur="up-case-ctrl" value="<carlos:encode value='<%= prefillPostal %>' context="htmlAttribute"/>">
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <input type="hidden" name="phonePreferenceControls" value="true"/>
                            <div class="col-sm-2 text-end" id="phoneLbl">
                                <label for="phone" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPhoneHome"/>:</label>
                            </div>
                            <div class="col-sm-4" id="phoneCell">
                                <div class="d-flex gap-1 align-items-center">
                                    <input data-carlos-phone="patient" data-carlos-phone-ext="hPhoneExt" data-carlos-phone-preferred="homePreferred" data-carlos-phone-notes="patientNotes" type="text" id="phone" name="phone" class="form-control"
                                           value="<carlos:encode value='<%= (String) request.getAttribute("shownHomePhone") %>' context="htmlAttribute"/>">
                                    <label for="hPhoneExt" class="text-nowrap"><fmt:message key="demographic.demographicaddrecordhtm.Ext"/>:</label>
                                    <input data-carlos-phone="ext" data-carlos-phone-notes="patientNotes" type="text" id="hPhoneExt" name="hPhoneExt" value="" class="form-control" style="width:4em"/>
                                    <label class="text-nowrap"><input type="checkbox" name="homePreferred"/> <fmt:message key="phone.preferred"/></label>
                                </div>
                            </div>
                            <div class="col-sm-2 text-end" id="phoneWorkLbl">
                                <label for="phone2" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPhoneWork"/>:</label>
                            </div>
                            <div class="col-sm-4" id="phoneWorkCell">
                                <div class="d-flex gap-1 align-items-center">
                                    <input data-carlos-phone="patient" data-carlos-phone-ext="wPhoneExt" data-carlos-phone-preferred="workPreferred" data-carlos-phone-notes="patientNotes" type="text" name="phone2" id="phone2" class="form-control" value="">
                                    <label for="wPhoneExt" class="text-nowrap"><fmt:message key="demographic.demographicaddrecordhtm.Ext"/>:</label>
                                    <input data-carlos-phone="ext" data-carlos-phone-notes="patientNotes" type="text" name="wPhoneExt" id="wPhoneExt" value="" class="form-control" style="width:4em"/>
                                    <label class="text-nowrap"><input type="checkbox" name="workPreferred"/> <fmt:message key="phone.preferred"/></label>
                                </div>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="phoneCellLbl">
                                <label for="demo_cell" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPhoneCell"/>:</label>
                            </div>
                            <div class="col-sm-4" id="phoneCellCell">
                                <input data-carlos-phone="patient" data-carlos-phone-preferred="cellPreferred" data-carlos-phone-notes="patientNotes" type="text" name="demo_cell" id="demo_cell" class="form-control">
                                    <label class="text-nowrap"><input type="checkbox" name="cellPreferred"/> <fmt:message key="phone.preferred"/></label>
                            </div>
                            <div class="col-sm-2 text-end">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPhoneComment"/>:</label>
                            </div>
                            <div class="col-sm-4">
                                <textarea rows="2" class="form-control" name="phoneComment"></textarea>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="newsletterLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter"/>:</label>
                            </div>
                            <div class="col-sm-4" id="newsletterCell">
                                <select name="newsletter" class="form-select">
                                    <option value="Unknown" selected><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optUnknown"/></option>
                                    <option value="No"><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optNo"/></option>
                                    <option value="Paper"><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optPaper"/></option>
                                    <option value="Electronic"><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optElectronic"/></option>
                                </select>
                            </div>
                            <div class="col-sm-2 text-end">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographiceditdemographic.aboriginal"/>:</label>
                            </div>
                            <div class="col-sm-4">
                                <select name="aboriginal" class="form-select">
                                    <option value=""><fmt:message key="demographic.addFormPersonal.optAboriginalUnknown"/></option>
                                    <option value="No"><fmt:message key="demographic.addFormPersonal.optAboriginalNo"/></option>
                                    <option value="Yes"><fmt:message key="demographic.addFormPersonal.optAboriginalYes"/></option>
                                </select>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="emailLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formEMail"/>:</label>
                            </div>
                            <div class="col-sm-4" id="emailCell">
                                <input type="text" id="email" name="email" class="form-control" value="">
                            </div>
                        </div>

                        <h2 class="record-heading"><i class="fa-solid fa-user" aria-hidden="true"></i> <fmt:message key="demographic.enrollementhistory.patientinformation"/></h2>
                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="dobLbl">
                                <label class="fw-bold col-form-label py-0"><span style="color:red">*</span><fmt:message key="demographic.demographicaddrecordhtm.formDOB"/>:</label>
                            </div>
                            <div class="col-sm-4" id="dobTbl">
                                <div class="d-flex gap-1 align-items-center">
                                    <input type="text" placeholder="<fmt:message key="yyyy-mm-dd"/>"
                                           name="inputDOB" id="inputDOB"
                                           class="form-control"
                                           size="12" required
                                           data-record-change="sync-input-dob-parts" value="<carlos:encode value='<%= prefillDOB %>' context="htmlAttribute"/>">
                                    <img src="<%= request.getContextPath() %>/images/cal.gif" id="inputDOB_cal">
                                    <div class="invalid-feedback">
                                           <fmt:message key="demographic.add.msgInvalidDOB"/>
                                    </div>
                                    <input type="hidden" name="year_of_birth" id="year_of_birth" value="<carlos:encode value='<%= prefillYearOfBirth %>' context="htmlAttribute"/>">
                                    <input type="hidden" name="month_of_birth" id="month_of_birth" value="<carlos:encode value='<%= prefillMonthOfBirth %>' context="htmlAttribute"/>">
                                    <input type="hidden" name="date_of_birth" id="date_of_birth" value="<carlos:encode value='<%= prefillDateOfBirth %>' context="htmlAttribute"/>">
                                </div>
                            </div>
                            <div class="col-sm-2 text-end">
                                <label for="patientPronouns" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPronouns"/></label>
                            </div>
                            <div class="col-sm-4">
                                <input type="text" id="patientPronouns" name="pronouns" class="form-control"/>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="genderLbl">
                                <label class="fw-bold col-form-label py-0"><span style="color:red;">*</span><fmt:message key="demographic.demographicaddrecordhtm.formSex"/>:</label>
                            </div>
                            <% // Determine if curUser has selected a default sex in preferences
                                UserProperty sexProp = userPropertyDAO.getProp(curUser_no, UserProperty.DEFAULT_SEX);
                                String sex = "";
                                if (sexProp != null) {
                                    sex = sexProp.getValue();
                                } else {
                                    // Access defaultsex system property
                                    sex = props.getProperty("defaultsex", "");
                                }
                                // Prefill sex overrides the user/system default
                                if (!prefillSex.isEmpty()) sex = prefillSex;
                            %>
                            <div class="col-sm-4" id="gender">
                                <select name="sex" id="sex" class="form-select" required>
                                    <option value=""></option>
                                    <% for (Gender gn : Gender.values()) {
                                        String genderDisplayText = DemographicEditHelper.getGenderDisplayText(request.getLocale(), gn.name());
                                    %>
                                    <option value="<%=gn.name()%>" <%=((sex.toUpperCase().equals(gn.name())) ? "selected=\"selected\"" : "") %>><%=genderDisplayText%></option>
                                    <% } %>
                                </select>
                                <div class="invalid-feedback">
                                  <fmt:message key='demographic.add.msgSexRequired'/>
                                </div>
                            </div>
                            <div class="col-sm-2 text-end">
                                <label for="patientGender" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formGender"/></label>
                            </div>
                            <div class="col-sm-4">
                                <input type="text" id="patientGender" name="gender" class="form-control"/>
                            </div>
                        </div>

                        <h2 class="record-heading"><i class="fa-solid fa-shield-halved" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgHealthIns"/></h2>
                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="hinLbl">
                                <label for="hin" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formHIN"/>:</label>
                            </div>
                            <div class="col-sm-4" id="hinVer">
                                <div class="d-flex gap-1 align-items-center">
                                    <input type="text" name="hin" id="hin" class="form-control" data-record-focus="auto-fill-hin" data-record-blur="parse-h-i-nfor-v-c" value="<carlos:encode value='<%= prefillHin %>' context="htmlAttribute"/>">
                                    <label for="ver" class="text-nowrap"><fmt:message key="demographic.demographicaddrecordhtm.formVer"/>:</label>
                                    <input type="text" id="ver" name="ver" class="form-control" style="width:4em" data-record-blur="up-case-ctrl" value="<carlos:encode value='<%= prefillVer %>' context="htmlAttribute"/>">
                                </div>
                            </div>
                            <div class="col-sm-2 text-end" id="effDateLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formEFFDate"/>:</label>
                            </div>
                            <div class="col-sm-4" id="effDate">
                                <div class="d-flex gap-1">
                                    <input type="text" placeholder="<fmt:message key="yyyy-mm-dd"/>"
                                           name="eff_date" id="eff_date"
                                           class="form-control"
                                           value="" size="12"
                                           data-record-change="date" data-field="eff_date">
                                    <img src="<%= request.getContextPath() %>/images/cal.gif" id="eff_date_cal">
                                    <input type="hidden" name="eff_date_year">
                                    <input type="hidden" name="eff_date_month">
                                    <input type="hidden" name="eff_date_date">
                                </div>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="hcTypeLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formHCType"/>:</label>
                            </div>
                            <div class="col-sm-4" id="hcType">
                                <select name="hc_type" id="hc_type" class="form-select">
                                    <option value="OT" <%=HCType.equals("") || HCType.equals("OT") ? " selected" : ""%>><fmt:message key="demographic.demographiceditdemographic.optOther"/></option>
                                    <% if (pNames.isDefined()) {
                                        for (ListIterator li = pNames.listIterator(); li.hasNext(); ) {
                                            String province = (String) li.next(); %>
                                    <option value="<%=province%>"<%=province.equals(HCType) ? " selected" : ""%>><%=li.next()%></option>
                                    <% } %>
                                    <% } else { %>
                                    <option value="AB"<%=selectedHcType.equals("AB") ? " selected" : ""%>>AB-Alberta</option>
                                    <option value="BC"<%=selectedHcType.equals("BC") ? " selected" : ""%>>BC-British Columbia</option>
                                    <option value="MB"<%=selectedHcType.equals("MB") ? " selected" : ""%>>MB-Manitoba</option>
                                    <option value="NB"<%=selectedHcType.equals("NB") ? " selected" : ""%>>NB-New Brunswick</option>
                                    <option value="NL"<%=selectedHcType.equals("NL") ? " selected" : ""%>>NL-Newfoundland &amp; Labrador</option>
                                    <option value="NT"<%=selectedHcType.equals("NT") ? " selected" : ""%>>NT-Northwest Territory</option>
                                    <option value="NS"<%=selectedHcType.equals("NS") ? " selected" : ""%>>NS-Nova Scotia</option>
                                    <option value="NU"<%=selectedHcType.equals("NU") ? " selected" : ""%>>NU-Nunavut</option>
                                    <option value="ON"<%=selectedHcType.equals("ON") ? " selected" : ""%>>ON-Ontario</option>
                                    <option value="PE"<%=selectedHcType.equals("PE") ? " selected" : ""%>>PE-Prince Edward Island</option>
                                    <option value="QC"<%=selectedHcType.equals("QC") ? " selected" : ""%>>QC-Quebec</option>
                                    <option value="SK"<%=selectedHcType.equals("SK") ? " selected" : ""%>>SK-Saskatchewan</option>
                                    <option value="YT"<%=selectedHcType.equals("YT") ? " selected" : ""%>>YT-Yukon</option>
                                    <option value="US"<%=selectedHcType.equals("US") ? " selected" : ""%>>US resident</option>
                                    <option value="US-AK" <%=selectedHcType.equals("US-AK") ? " selected" : ""%>>US-AK-Alaska</option>
                                    <option value="US-AL" <%=selectedHcType.equals("US-AL") ? " selected" : ""%>>US-AL-Alabama</option>
                                    <option value="US-AR" <%=selectedHcType.equals("US-AR") ? " selected" : ""%>>US-AR-Arkansas</option>
                                    <option value="US-AZ" <%=selectedHcType.equals("US-AZ") ? " selected" : ""%>>US-AZ-Arizona</option>
                                    <option value="US-CA" <%=selectedHcType.equals("US-CA") ? " selected" : ""%>>US-CA-California</option>
                                    <option value="US-CO" <%=selectedHcType.equals("US-CO") ? " selected" : ""%>>US-CO-Colorado</option>
                                    <option value="US-CT" <%=selectedHcType.equals("US-CT") ? " selected" : ""%>>US-CT-Connecticut</option>
                                    <option value="US-CZ" <%=selectedHcType.equals("US-CZ") ? " selected" : ""%>>US-CZ-Canal Zone</option>
                                    <option value="US-DC" <%=selectedHcType.equals("US-DC") ? " selected" : ""%>>US-DC-District Of Columbia</option>
                                    <option value="US-DE" <%=selectedHcType.equals("US-DE") ? " selected" : ""%>>US-DE-Delaware</option>
                                    <option value="US-FL" <%=selectedHcType.equals("US-FL") ? " selected" : ""%>>US-FL-Florida</option>
                                    <option value="US-GA" <%=selectedHcType.equals("US-GA") ? " selected" : ""%>>US-GA-Georgia</option>
                                    <option value="US-GU" <%=selectedHcType.equals("US-GU") ? " selected" : ""%>>US-GU-Guam</option>
                                    <option value="US-HI" <%=selectedHcType.equals("US-HI") ? " selected" : ""%>>US-HI-Hawaii</option>
                                    <option value="US-IA" <%=selectedHcType.equals("US-IA") ? " selected" : ""%>>US-IA-Iowa</option>
                                    <option value="US-ID" <%=selectedHcType.equals("US-ID") ? " selected" : ""%>>US-ID-Idaho</option>
                                    <option value="US-IL" <%=selectedHcType.equals("US-IL") ? " selected" : ""%>>US-IL-Illinois</option>
                                    <option value="US-IN" <%=selectedHcType.equals("US-IN") ? " selected" : ""%>>US-IN-Indiana</option>
                                    <option value="US-KS" <%=selectedHcType.equals("US-KS") ? " selected" : ""%>>US-KS-Kansas</option>
                                    <option value="US-KY" <%=selectedHcType.equals("US-KY") ? " selected" : ""%>>US-KY-Kentucky</option>
                                    <option value="US-LA" <%=selectedHcType.equals("US-LA") ? " selected" : ""%>>US-LA-Louisiana</option>
                                    <option value="US-MA" <%=selectedHcType.equals("US-MA") ? " selected" : ""%>>US-MA-Massachusetts</option>
                                    <option value="US-MD" <%=selectedHcType.equals("US-MD") ? " selected" : ""%>>US-MD-Maryland</option>
                                    <option value="US-ME" <%=selectedHcType.equals("US-ME") ? " selected" : ""%>>US-ME-Maine</option>
                                    <option value="US-MI" <%=selectedHcType.equals("US-MI") ? " selected" : ""%>>US-MI-Michigan</option>
                                    <option value="US-MN" <%=selectedHcType.equals("US-MN") ? " selected" : ""%>>US-MN-Minnesota</option>
                                    <option value="US-MO" <%=selectedHcType.equals("US-MO") ? " selected" : ""%>>US-MO-Missouri</option>
                                    <option value="US-MS" <%=selectedHcType.equals("US-MS") ? " selected" : ""%>>US-MS-Mississippi</option>
                                    <option value="US-MT" <%=selectedHcType.equals("US-MT") ? " selected" : ""%>>US-MT-Montana</option>
                                    <option value="US-NC" <%=selectedHcType.equals("US-NC") ? " selected" : ""%>>US-NC-North Carolina</option>
                                    <option value="US-ND" <%=selectedHcType.equals("US-ND") ? " selected" : ""%>>US-ND-North Dakota</option>
                                    <option value="US-NE" <%=selectedHcType.equals("US-NE") ? " selected" : ""%>>US-NE-Nebraska</option>
                                    <option value="US-NH" <%=selectedHcType.equals("US-NH") ? " selected" : ""%>>US-NH-New Hampshire</option>
                                    <option value="US-NJ" <%=selectedHcType.equals("US-NJ") ? " selected" : ""%>>US-NJ-New Jersey</option>
                                    <option value="US-NM" <%=selectedHcType.equals("US-NM") ? " selected" : ""%>>US-NM-New Mexico</option>
                                    <option value="US-NU" <%=selectedHcType.equals("US-NU") ? " selected" : ""%>>US-NU-Nunavut</option>
                                    <option value="US-NV" <%=selectedHcType.equals("US-NV") ? " selected" : ""%>>US-NV-Nevada</option>
                                    <option value="US-NY" <%=selectedHcType.equals("US-NY") ? " selected" : ""%>>US-NY-New York</option>
                                    <option value="US-OH" <%=selectedHcType.equals("US-OH") ? " selected" : ""%>>US-OH-Ohio</option>
                                    <option value="US-OK" <%=selectedHcType.equals("US-OK") ? " selected" : ""%>>US-OK-Oklahoma</option>
                                    <option value="US-OR" <%=selectedHcType.equals("US-OR") ? " selected" : ""%>>US-OR-Oregon</option>
                                    <option value="US-PA" <%=selectedHcType.equals("US-PA") ? " selected" : ""%>>US-PA-Pennsylvania</option>
                                    <option value="US-PR" <%=selectedHcType.equals("US-PR") ? " selected" : ""%>>US-PR-Puerto Rico</option>
                                    <option value="US-RI" <%=selectedHcType.equals("US-RI") ? " selected" : ""%>>US-RI-Rhode Island</option>
                                    <option value="US-SC" <%=selectedHcType.equals("US-SC") ? " selected" : ""%>>US-SC-South Carolina</option>
                                    <option value="US-SD" <%=selectedHcType.equals("US-SD") ? " selected" : ""%>>US-SD-South Dakota</option>
                                    <option value="US-TN" <%=selectedHcType.equals("US-TN") ? " selected" : ""%>>US-TN-Tennessee</option>
                                    <option value="US-TX" <%=selectedHcType.equals("US-TX") ? " selected" : ""%>>US-TX-Texas</option>
                                    <option value="US-UT" <%=selectedHcType.equals("US-UT") ? " selected" : ""%>>US-UT-Utah</option>
                                    <option value="US-VA" <%=selectedHcType.equals("US-VA") ? " selected" : ""%>>US-VA-Virginia</option>
                                    <option value="US-VI" <%=selectedHcType.equals("US-VI") ? " selected" : ""%>>US-VI-Virgin Islands</option>
                                    <option value="US-VT" <%=selectedHcType.equals("US-VT") ? " selected" : ""%>>US-VT-Vermont</option>
                                    <option value="US-WA" <%=selectedHcType.equals("US-WA") ? " selected" : ""%>>US-WA-Washington</option>
                                    <option value="US-WI" <%=selectedHcType.equals("US-WI") ? " selected" : ""%>>US-WI-Wisconsin</option>
                                    <option value="US-WV" <%=selectedHcType.equals("US-WV") ? " selected" : ""%>>US-WV-West Virginia</option>
                                    <option value="US-WY" <%=selectedHcType.equals("US-WY") ? " selected" : ""%>>US-WY-Wyoming</option>
                                    <% } %>
                                </select>
                            </div>
                            <div class="col-sm-2 text-end" id="renewDateLbl">
                                <label class="fw-bold col-form-label py-0">*<fmt:message key="demographic.demographiceditdemographic.formHCRenewDate"/>:</label>
                            </div>
                            <div class="col-sm-4" id="renewDate">
                                <div class="d-flex gap-1">
                                    <input type="text" placeholder="<fmt:message key="yyyy-mm-dd"/>"
                                           name="hc_renew_date" id="hc_renew_date"
                                           class="form-control"
                                           value="" size="12"
                                           data-record-change="date" data-field="hc_renew_date">
                                    <img src="<%= request.getContextPath() %>/images/cal.gif" id="hc_renew_date_cal">
                                    <input type="hidden" name="hc_renew_date_year">
                                    <input type="hidden" name="hc_renew_date_month">
                                    <input type="hidden" name="hc_renew_date_date">
                                </div>
                            </div>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <div class="col-sm-2 text-end" id="countryLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.msgCountryOfOrigin"/>:</label>
                            </div>
                            <div class="col-sm-4" id="countryCell">
                                <select id="countryOfOrigin" name="countryOfOrigin" class="form-select">
                                    <option value="-1"><fmt:message key="demographic.demographicaddrecordhtm.msgNotSet"/></option>
                                    <%-- Keep indentation outside the loop so the correction form fits the error response. --%>
                                    <c:forEach items="${requestScope.countryList}" var="origin"><option value="${carlos:forHtmlAttribute(origin.countryId)}">${carlos:forHtml(origin.countryName)}</option></c:forEach>
                                </select>
                            </div>
                            <oscar:oscarPropertiesCheck property="privateConsentEnabled" value="true">
                                <%
                                    String[] privateConsentPrograms = CarlosProperties.getInstance().getProperty("privateConsentPrograms", "").split(",");
                                    ProgramProvider pp2 = programManager2.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
                                    boolean showConsentsThisTime = false;
                                    if (pp2 != null) {
                                        for (int x = 0; x < privateConsentPrograms.length; x++) {
                                            if (privateConsentPrograms[x].equals(pp2.getProgramId().toString())) {
                                                showConsentsThisTime = true;
                                            }
                                        }
                                    }

                                    if (showConsentsThisTime) {
                                %>
                                <div class="col-sm-4">
                                    <div class="form-check">
                                        <input type="radio" name="usSigned" value="signed" class="form-check-input" id="usConsentSigned">
                                        <label class="form-check-label" for="usConsentSigned"><fmt:message key="demographic.addFormPersonal.optUsConsentSigned"/></label>
                                    </div>
                                    <div class="form-check">
                                        <input type="radio" name="usSigned" value="unsigned" class="form-check-input" id="usConsentUnsigned">
                                        <label class="form-check-label" for="usConsentUnsigned"><fmt:message key="demographic.addFormPersonal.optUsConsentNotSigned"/></label>
                                    </div>
                                </div>
                                <% } %>
                            </oscar:oscarPropertiesCheck>
                            <oscar:oscarPropertiesCheck property="privateConsentEnabled" value="false">
                                <%-- placeholder --%>
                            </oscar:oscarPropertiesCheck>
                        </div>

                        <div class="row mb-2 align-items-center">
                            <%-- TOGGLE FIRST NATIONS MODULE --%>
                            <oscar:oscarPropertiesCheck value="true" defaultVal="false" property="FIRST_NATIONS_MODULE">
                                <jsp:include page="/WEB-INF/jsp/demographic/manageFirstNationsModule.jsp" flush="true">
                                    <jsp:param name="demo" value="0"/>
                                </jsp:include>
                            </oscar:oscarPropertiesCheck>
                            <%-- END TOGGLE FIRST NATIONS MODULE --%>
                            <div class="col-sm-2 text-end" id="sinNoLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.msgSIN"/>:</label>
                            </div>
                            <div class="col-sm-4" id="sinNoCell">
                                <input type="text" name="sin" class="form-control">
                            </div>
                            <div class="col-sm-2 text-end" id="cytologyLbl">
                                <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.cytolNum"/>:</label>
                            </div>
                            <div class="col-sm-4" id="cytologyCell">
                                <input type="text" name="cytolNum" class="form-control">
                            </div>
                        </div>

                        <h2 class="record-heading"><i class="fa-solid fa-user-doctor" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgInternalProviders"/></h2>
                        <%-- Cross-file row: label cells are in add-form-clinical.jsp --%>
                        <div class="row mb-2 align-items-center">
