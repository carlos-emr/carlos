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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_billing" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>

<%@taglib uri="/WEB-INF/rewrite-tag.tld" prefix="rewrite" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@page import="java.util.*, io.github.carlos_emr.*, io.github.carlos_emr.carlos.entities.*" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.BillingreferralDao" %>
<%@ page import="io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.PropertyDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Property" %>
<%@ page import="io.github.carlos_emr.carlos.managers.DemographicManager,io.github.carlos_emr.carlos.billings.ca.bc.MSP.ServiceCodeValidationLogic" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="org.apache.commons.lang3.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver" %>
<%@ page import="io.github.carlos_emr.carlos.entities.PaymentType" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ServiceCodeAssociation" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingAssociationPersistence" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingCreateBillingForm" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingCreateBilling2Form" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBCSetup2Action" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.SupServiceCodeAssocDAO" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>

<%!

    public void fillDxcodeList(BillingFormData.BillingService[] servicelist, Map<String, String> dxcodeList) {
        for (int i = 0; i < servicelist.length; i++) {
            BillingAssociationPersistence per = new BillingAssociationPersistence();
            ServiceCodeAssociation assoc = per.getServiceCodeAssocByCode(servicelist[i].getServiceCode());
            List dxcodes = assoc.getDxCodes();
            if (!dxcodes.isEmpty()) {
                dxcodeList.put(servicelist[i].getServiceCode(), (String) dxcodes.get(0));
            }
        }
    }

    public String createAssociationJS(Map<String, String> assocCodeMap, String assocArrayName) {

        Set e = assocCodeMap.keySet();
        StringBuffer out = new StringBuffer();
        out.append("var " + assocArrayName + "  = new Array();");
        out.append("\n");
        int index = 0;
        for (Iterator iter = e.iterator(); iter.hasNext(); ) {
            String key = (String) iter.next();
            String value = (String) assocCodeMap.get(key);
            String rowName = assocArrayName + "row";
            out.append("var " + rowName + index + " = new Array(2);\n");
            // Codes come from the association tables, which an administrator edits: write them as JS strings.
            out.append(rowName + index + "[0]='" + SafeEncode.forJavaScript(key) + "'; ");
            out.append(rowName + index + "[1]='" + SafeEncode.forJavaScript(value) + "';\n");
            out.append(assocArrayName + "[" + index + "]=" + rowName + index + ";\n");
            index++;
        }
        return out.toString();
    }

    PropertyDao propertyDao = SpringUtils.getBean(PropertyDao.class);
    DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
    BillingFormData billform = new BillingFormData();
    ServiceCodeValidationLogic lgc = new ServiceCodeValidationLogic();
    BillingreferralDao billingReferralDao = SpringUtils.getBean(BillingreferralDao.class);
    SupServiceCodeAssocDAO supDao = SpringUtils.getBean(SupServiceCodeAssocDAO.class);
    dxResearchCodingSystem codingSys = new dxResearchCodingSystem();
    BillingPreferencesDAO billingPreferencesDAO = SpringUtils.getBean(BillingPreferencesDAO.class);
%>
<%
    // This window's bill, handed over by the action that opened or resumed it (BcBillStaging). It
    // used to be the login-wide session bill: whichever bill another window opened last (#4673).
    BillingSessionBean bean = (BillingSessionBean) request.getAttribute("billingSessionBean");
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    Demographic demo = demographicManager.getDemographic(loggedInInfo, bean.getPatientNo());

    // billing type setting MSP, Private, ICBC, WCB, etc..
    String frmType = request.getParameter("billType");

    // not sure why this is needed. It's too costly to rewrite.
    String loadFromSession = request.getParameter("loadFromSession");

    // load new WCB type
    String newWCBClaim = (String) request.getAttribute("newWCBClaim");

    /* billing from appointment will fetch the defaults for the providers whom the appointment was with
     * "sign save and bill" will fetch the defaults for the logged in providers who wrote and signed the encounter note
     * If "xml_provider" is null then the logged in providers is used
     */
    String targetProvider = loggedInInfo.getLoggedInProviderNo();
    String alternateProvider = request.getParameter("xml_provider");
    if (alternateProvider != null && !alternateProvider.isEmpty()) {
        targetProvider = alternateProvider;
    }

    /*
     * find and default providers set for the current target providers in the
     * billing preference settings.
     * Target providers now becomes the providers set in the invoice settings.
     */
    List<Property> defaultBillingProviderPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.default_billing_provider, targetProvider);
    if (defaultBillingProviderPropertyList != null && !defaultBillingProviderPropertyList.isEmpty()) {
        Property defaultBillingProvider = defaultBillingProviderPropertyList.get(0);
        if (defaultBillingProvider != null && !"clinicdefault".equalsIgnoreCase(defaultBillingProvider.getValue())) {
            targetProvider = defaultBillingProvider.getValue();
        }
    }

    /* the value set preset in the session overrides the parameter value
     * The target providers becomes "none". The remaining values are overridden by the
     * session bean.
     */
    if (bean.getBillingProvider() == null) {
        bean.setBillingProvider(targetProvider);
    } else {
        targetProvider = "none";
    }

    /* Billing settings:
     * 1. load the selected users preferences (targetProvider)
     * 2. if no selected user load the logged-in users preferences
     * 3. load system default preferences if no selected user and logged in user has no preferences (system default)
     */


    /* sort out which Billing form to use based on global and providers settings.
     * 1. Default value set in the properties file
     */
    String defaultBillingForm = CarlosProperties.getInstance().getProperty("default_view");
    if (defaultBillingForm != null) {
        defaultBillingForm = defaultBillingForm.trim();
    }

    // 2. Default value set in Billing Settings
    List<Property> defaultBillingFormPropertyList = propertyDao.findGlobalByName(Property.PROPERTY_KEY.default_billing_form.name());
    if (defaultBillingFormPropertyList != null && !defaultBillingFormPropertyList.isEmpty()) {
        Property defaultBillingFormProperty = defaultBillingFormPropertyList.get(0);
        String billingForm = null;
        if (defaultBillingFormProperty != null) {
            billingForm = defaultBillingFormProperty.getValue();
        }
        if (billingForm != null && !billingForm.isEmpty()
                && !Property.PROPERTY_VALUE.clinicdefault.name().equalsIgnoreCase(billingForm)) {
            defaultBillingForm = billingForm;
        }
    }

    // 3. individual providers billing preferences.
    List<Property> userSetDefaultBillingFormPropertyList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.default_billing_form, targetProvider);
    if (userSetDefaultBillingFormPropertyList != null && !userSetDefaultBillingFormPropertyList.isEmpty()) {
        Property userSetDefaultBillingFormProperty = userSetDefaultBillingFormPropertyList.get(0);
        String userSetBillingForm = null;
        if (userSetDefaultBillingFormProperty != null) {
            userSetBillingForm = userSetDefaultBillingFormProperty.getValue();
        }
        if (userSetBillingForm != null && !userSetBillingForm.isEmpty()
                && !Property.PROPERTY_VALUE.clinicdefault.name().equalsIgnoreCase(userSetBillingForm.trim())) {
            // override the billingform preset/default in session with the providers preference.
            defaultBillingForm = userSetBillingForm;
        }
    }

    // The configured default, before step 4 can replace it with the bill's own form (read by 3.a below).
    String configuredBillingForm = defaultBillingForm;

    // 4. logged in user is overriding billing form preference during billing process.
    /* horrible hack. Do not repeat.
     * If the targetProvider is set to "none" then this indicates that the
     * Billing sheet selection has been overridden from the billing form.
     * The strange part is that the billing form selection has already been
     * set into the "bean" object before reaching this point.
     * Normally not a big deal - but - in this case the billing sheet is loaded
     * into the billing interface dynamically.
     */
    if ("none".equals(targetProvider)) {
        defaultBillingForm = bean.getBillForm();
    }

    bean.setBillForm(billform.resolveBillingForm(defaultBillingForm));

    // 3.a. in some situations if the default billing form is set as Private it may be possible
    // to set the Billing Type to private as well
    // The commons code for a private billing form is PRI
    // Only once the form is chosen, and only when the chosen form is that PRI form: a PRI default this install does
    // not have is replaced by the fallback above, and must not leave a private billing type on the form that replaced it.
    // A bill type the page carries wins: a WCB bill handed over by a WCB form's "Save and Bill" stays WCB when a
    // physician who bills privately is chosen (#6938). MSP is the bill type list's resting value and does not count as
    // a choice, so choosing such a physician for an MSP bill still makes it Private, as in OSCAR 19.
    boolean billTypeChosen = frmType != null && !frmType.isBlank() && !"MSP".equals(frmType);
    // Private set here comes from the physician, not the user: the page does not carry it to the next physician's
    // reload, so choosing a physician who bills MSP after one who bills privately makes the bill MSP again.
    boolean billTypeFromPhysicianDefault = false;
    if (!billTypeChosen && "PRI".equals(configuredBillingForm) && "PRI".equals(bean.getBillForm())) {
        bean.setBillType("Pri");
        billTypeFromPhysicianDefault = true;
    }

    // 1. global default billing visit location: carlos properties
    String defaultServiceLocation = CarlosProperties.getInstance().getProperty("visittype");

    // 2. global billing settings
    List<Property> userSetDefaultServiceLocationList = propertyDao.findGlobalByName(Property.PROPERTY_KEY.bc_default_service_location.toString());
    if (userSetDefaultServiceLocationList != null && !userSetDefaultServiceLocationList.isEmpty()) {
        Property uerSetDefaultServiceLocationProperty = userSetDefaultServiceLocationList.get(0);
        String userSetDefaultServiceLocation = null;
        if (uerSetDefaultServiceLocationProperty != null) {
            userSetDefaultServiceLocation = uerSetDefaultServiceLocationProperty.getValue();
        }
        if (userSetDefaultServiceLocation != null) {
            defaultServiceLocation = userSetDefaultServiceLocation;
        }
    }

    // 3. override visit location "visittype" code preference by providers
    List<Property> defaultServiceLocationList = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.bc_default_service_location, targetProvider);
    if (defaultServiceLocationList != null && !defaultServiceLocationList.isEmpty()) {
        Property defaultServiceLocationProperty = defaultServiceLocationList.get(0);
        String providerSetDefaultLocation = null;
        if (defaultServiceLocationProperty != null) {
            providerSetDefaultLocation = defaultServiceLocationProperty.getValue();
        }
        if (providerSetDefaultLocation != null && !providerSetDefaultLocation.isEmpty()
                && !Property.PROPERTY_VALUE.clinicdefault.name().equalsIgnoreCase(providerSetDefaultLocation)) {
            // override default from Oscar properties or billing properties with the providers preference
            defaultServiceLocation = providerSetDefaultLocation;
        }
    }

    // this captures and modifies any legacy codes that may be still hanging around
    if (defaultServiceLocation.contains("|")) {
        defaultServiceLocation = defaultServiceLocation.split("\\|")[0].trim();
    }

    /*
     * only override if the session value is not already set.
     */
    if (bean.getVisitType() == null) {
        bean.setVisitType(defaultServiceLocation);
    }

    /*
     * Get the users preference for "Refer to" or "Refer by"
     */
    BillingPreference billingPreference = billingPreferencesDAO.getUserBillingPreference(targetProvider);
    String userReferralPref = "";
    if (billingPreference != null) {
        if (billingPreference.getReferral() == 1) {
            userReferralPref = "T";
        } else if (billingPreference.getReferral() == 2) {
            userReferralPref = "B";
        }
    }

    // A table reload carries the visible type, even when the physician defaults to Private.
    String shownType = "none".equals(alternateProvider) || bean.getBillType() == null ? frmType : bean.getBillType();
    // On Go Back and validation returns, Continue saved the actual choice separately from the default.
    if (bean.getBillingType() != null) {
        shownType = bean.getBillingType();
        billTypeFromPhysicianDefault = false;
    }
    boolean privateBill = "Pri".equals(shownType) && request.getAttribute(BillingBCSetup2Action.WCB_BILL_SEED) == null;
    String serviceDate = StringUtils.defaultIfEmpty(bean.getServiceDate(), bean.getApptDate());
    java.time.LocalDate feeDay = BcFeeResolver.dayOf(serviceDate);

    // set up the selected billing form
    BillingFormData.BillingService[] billlist1 = lgc.filterServiceCodeList(billform.getServiceList("Group1", bean.getBillForm(), bean.getBillRegion(), feeDay, privateBill), demo);
    BillingFormData.BillingService[] billlist2 = lgc.filterServiceCodeList(billform.getServiceList("Group2", bean.getBillForm(), bean.getBillRegion(), feeDay, privateBill), demo);
    BillingFormData.BillingService[] billlist3 = lgc.filterServiceCodeList(billform.getServiceList("Group3", bean.getBillForm(), bean.getBillRegion(), feeDay, privateBill), demo);

    HashMap<String, String> assocCodeMap = new HashMap<>();
    fillDxcodeList(billlist1, assocCodeMap);
    fillDxcodeList(billlist2, assocCodeMap);
    fillDxcodeList(billlist3, assocCodeMap);

    String group1Header = billform.getServiceGroupName("Group1", bean.getBillForm());
    String group2Header = billform.getServiceGroupName("Group2", bean.getBillForm());
    String group3Header = billform.getServiceGroupName("Group3", bean.getBillForm());

    // set up the form data elements
    BillingFormData.BillingPhysician[] billphysician = billform.getProviderList();
    List<BillingFormData.BillingVisit> billvisit = billform.getVisitType(bean.getBillRegion());
    BillingFormData.Location[] billlocation = billform.getLocationList(bean.getBillRegion());
    BillingFormData.Diagnostic[] diaglist = billform.getDiagnosticList(bean.getBillForm(), bean.getBillRegion());
    BillingFormData.BillingForm[] billformlist = billform.getFormList();
    ArrayList<String> recentReferralDoctorList = billform.getRecentReferralDoctorsList(demo.getDemographicNo());


    if (request.getAttribute("loadFromSession") != null) {
        loadFromSession = "y";
    }
    if (loadFromSession == null) {
        request.getSession().removeAttribute("BillingCreateBillingForm");
    }

    // set up the referr-ing doctor
    String mRecRefDoctor = "";
    String mRecRefDoctorNum = "";

    if (!"".equals(demo.getFamilyDoctorNumber())) {
        mRecRefDoctor = demo.getFamilyDoctorName();
        mRecRefDoctorNum = demo.getFamilyDoctorNumber();
    } else {
        mRecRefDoctor = "none";
    }


    // set up useful pagecontext attributes.
    pageContext.setAttribute("dxCodeSystemList", codingSys);

%>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>
        <fmt:message key="billing.bc.title"/>
    </title>
    <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    <link rel="stylesheet" type="text/css" media="all"
          href="${pageContext.servletContext.contextPath}/library/jquery/jquery-ui-1.14.2.min.css"/>
    <link rel="stylesheet" type="text/css" media="all"
          href="${pageContext.servletContext.contextPath}/share/calendar/calendar.css" title="win2k-cold-1"/>

    <link rel="stylesheet" type="text/css" media="all"
          href="${pageContext.servletContext.contextPath}/library/flatpickr/flatpickr.min.css"/>
    <link rel="stylesheet" type="text/css" media="all"
          href="${pageContext.servletContext.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" type="text/css" media="all"
          href="${pageContext.servletContext.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <%-- The search buttons (referral, fee and diagnostic codes) and the time fields show only a Font
         Awesome icon; without this stylesheet the buttons were blank (#6945). --%>
    <link rel="stylesheet" type="text/css" media="all"
          href="${pageContext.servletContext.contextPath}/css/fontawesome-all.min.css"/>

    <script type="text/javascript" src="${pageContext.servletContext.contextPath}/library/flatpickr/flatpickr.min.js"></script>
    <script type="text/javascript"
            src="${pageContext.servletContext.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
            <script src="${pageContext.servletContext.contextPath}/library/jquery/jquery-compat.js"></script>
    <script type="text/javascript"
            src="${pageContext.servletContext.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script type="text/javascript"
            src="${pageContext.servletContext.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

    <script type="text/javascript" src="${pageContext.servletContext.contextPath}/share/calendar/calendar.js"></script>
    <script type="text/javascript"
            src="${pageContext.servletContext.contextPath}/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
    <script type="text/javascript"
            src="${pageContext.servletContext.contextPath}/share/calendar/calendar-setup.js"></script>
    <script type="text/javascript" src="${pageContext.servletContext.contextPath}/share/javascript/carlos-ajax.js"></script>
    <script type="text/javascript" src="${pageContext.servletContext.contextPath}/share/javascript/Oscar.js"></script>
    <script type="text/javascript" src="${pageContext.servletContext.contextPath}/share/javascript/carlos-tooltip.js"></script>
    <script type="text/javascript" src="${pageContext.servletContext.contextPath}/js/dxJSONCodeSearch.js"></script>
    <script type="text/javascript"
            src="${pageContext.servletContext.contextPath}/library/jquery/jquery.validate-1.21.0.min.js"></script>

    <style>

        :root * {
            font-family: "Helvetica Neue", Helvetica, Arial, sans-serif;

            line-height: 1 !important;
        }

        /* The rule above outranks Font Awesome's own (it is as specific and comes later), so without this
           every icon is drawn in Helvetica, where it has no glyph: the search buttons were empty boxes (#6945). */
        :root .fa-solid, :root .fas, :root .fa-regular, :root .far {
            font-family: "Font Awesome 6 Free";
        }

        :root *:not(h1,h2,h3) {
            font-size: 12px;
        }

        table {
            margin-bottom: unset !important;
            width: 100%;
        }

        .btn {
            font-size: 14px !important;
            font-weight: normal;
            line-height: 1.428571429 !important;
        }

        .container-fluid ul {
            margin: 0;
            padding: 0;
        }

        div.tool-table {
            background-color: #fff;
        }

        div.tool-table table tr td {
            padding: unset;
        }

        td > div.tool-table div.input-group, td > div.tool-table .form-control,
        td > div.tool-table div .form-control {
            padding-bottom: 5px;

        }

        div.tool-table table tr td:nth-of-type(2) {
            padding-left: 3px !important;
        }

        table {
            margin-bottom: unset !important;
        }


        div.tool-table:last-of-type {
            margin-right: 3px;
        }

        div.tool-table:first-of-type {
            margin-left: 3px;
        }

        div#wcbForms p {
            padding: 0;
            margin: 0;
        }

        div#wcbForms table {
            margin: 0 0 5px 0;
        }

        div#wcbForms table th {
            font-weight: normal;
        }

        div#wcbForms pre {
            display: none;
        }

        div#wcbForms table tr td, div#wcbForms table tr th, div#wcbForms table {
            border-color: #ddd;
        }

        table.tool-bar tr td {
            vertical-align: bottom;
        }

        strong, label {
            font-weight: normal !important;
            padding: 0 3px 0 0;
        }

        #billingPatientInfo {
            margin-top: 5px;
        }

        .wrapper {
            margin: auto 15px;
        }

        div#page-header {
            position: sticky;
            width: 100%;
            top: 0;
            left: 0;
            right: 0;
            z-index: 100000;
            border-bottom: 1px solid #ccc;
            padding: 1px 5px;
            background-color: #F3F3F3;
            display: flex;
            align-items: first baseline;
            gap: 5px;
        }

        div#page-header h3 {
            margin: 0;
        }

        table#billingFormTable table.tool-table tr td table {
            background-color: whitesmoke;
            margin: 4px 0;
            border: #ccc thin solid;
        }

        table#billingFormTable table.tool-table tr:nth-of-type(2) td table {
            margin: 0 0 4px 0;
        }

        table#billingFormTable table.tool-table {
            background-color: whitesmoke;
            margin-top: 5px;
            border: #ccc thin solid;
        }

        table#billingFormTable table.tool-table tr td table tr:first-of-type td {
            padding-top: 5px !important;
        }

        table#billingFormTable table.tool-table tr td table tr:last-of-type td {
            padding-bottom: 5px !important;
        }

        .serviceCodesTable {
            display: block;
            display: -webkit-inline-box;
            display: -webkit-box;
            margin-bottom: 5px !important;
            border-radius: 4px;
        }

        .serviceCodesTable tr:nth-child(even) {
            background: #f5f5f5
        }

        .serviceCodesTable tr:nth-child(odd) {
            background: #FFF
        }

        #billingFormTable table tr td {
            padding: 1px 5px !important;
        }

        tr#buttonRow td {
            padding-top: 15px !important;
            padding-bottom: 15px !important;
        }

        .ui-autocomplete {
            max-height: 200px;
            overflow-y: auto;
            /* prevent horizontal scrollbar */
            overflow-x: hidden;
            width: 200px;
        }

        /* IE 6 doesn't support max-height
               * we use height instead, but this forces the menu to always be this tall
               */
        * html .ui-autocomplete {
            height: 100px;
        }

        table.table-borderless tr td, table.table-borderless tr th, table.table-borderless {
            border: none;
            border: 0;
        }

        .is-invalid {
            background-color: #f2dede;
        }

        table#billingFormTable tr td {
            vertical-align: top;
        }

        .icon-container {
            align-self: flex-start;
            padding: 3px 10px;
        }


    </style>
    <script type="text/javascript">

        // set the context path for javascript functions
        var ctx = '${pageContext.servletContext.contextPath}';

        //creates a javaspt array of associated dx codes
        <%=createAssociationJS(assocCodeMap,"jsAssocCodes")%>
        <%=createAssociationJS(supDao.getAssociationKeyValues(),"trayAssocCodes")%>


        function codeEntered(svcCode) {
            var myform = document.forms[0];
            // BillingCreateBilling2Action trims these codes before combining their units.
            return myform.xml_other1.value.trim() === svcCode || myform.xml_other2.value.trim() === svcCode
                    || myform.xml_other3.value.trim() === svcCode;
        }

        // Units belong to the previous code. A blank quantity bills one unit for a newly selected service or tray.
        function setFavouriteCode(myform, row, code) {
            var field = myform["xml_other" + row];
            // The search popup can replace a code without firing input. Remember the code as well as its source.
            delete field.dataset.favouriteTray;
            field.dataset.favouriteCode = code;
            field.value = code;
            myform["xml_other" + row + "_unit"].value = "";
        }

        // clicked is the favourite checkbox the user changed. A code can be a favourite in more than
        // one group, so the first box with that value is not necessarily the one that was clicked;
        // without it, that first box stands in, as it always did.
        function addSvcCode(svcCode, clicked) {
            myform = document.forms[0];
            var boxes = favouriteBoxes(myform, svcCode);
            var box = clicked || boxes[0];
            if (box) {
                if (box.checked) {
                    // Already on the bill, typed in or ticked in another group: leave
                    // every field as it is.
                    if (codeEntered(svcCode)) {
                        return;
                    }
                    if (myform.xml_other1.value == "") {
                        setFavouriteCode(myform, 1, svcCode);
                        myform.xml_diagnostic_detail1.value = getAssocCode(svcCode, jsAssocCodes);
                    } else if (myform.xml_other2.value == "") {
                        setFavouriteCode(myform, 2, svcCode);
                        myform.xml_diagnostic_detail2.value = getAssocCode(svcCode, jsAssocCodes);
                    } else if (myform.xml_other3.value == "") {
                        setFavouriteCode(myform, 3, svcCode);
                        myform.xml_diagnostic_detail3.value = getAssocCode(svcCode, jsAssocCodes);
                    } else {
                        alert("There are already three service codes entered");
                        box.checked = false;
                        return;
                    }
                } else {
                    // Still ticked in another group: the code stays on the bill.
                    for (var i = 0; i < boxes.length; i++) {
                        if (boxes[i] !== box && boxes[i].checked) {
                            return;
                        }
                    }
                    var row = favouriteRowToRemove(myform, svcCode);
                    if (!row) {
                        return;
                    }
                    setFavouriteCode(myform, row, "");
                    myform["xml_diagnostic_detail" + row].value = "";
                }
                updateTrayCode(myform, svcCode, box.checked);
            }
        }

        // A separately ticked tray can be in a later row than the same fee added by a service.
        // If the box shared a manual or automatic fee, keep the last one while the service needs it.
        function favouriteRowToRemove(myform, svcCode) {
            var automaticRow = 0;
            var manualRow = 0;
            var matches = 0;
            var neededByService = false;
            for (var row = 1; row <= 3; row++) {
                var field = myform["xml_other" + row];
                var entered = field.value.trim();
                if (entered === svcCode) {
                    matches++;
                    if (field.dataset.favouriteTray === svcCode) automaticRow = row;
                    else if (field.dataset.favouriteCode === svcCode) return row;
                    else if (!manualRow) manualRow = row;
                } else if (getAssocCode(entered, trayAssocCodes) === svcCode) {
                    neededByService = true;
                }
            }
            return neededByService && matches === 1 ? 0 : manualRow || automaticRow;
        }

        // A typed or prefilled fee can cover the service too. Only remove a fee we inserted
        // ourselves, and only if no remaining service or separately ticked tray needs it.
        function updateTrayCode(myform, svcCode, adding) {
            var trayCode = getAssocCode(svcCode, trayAssocCodes);
            if (trayCode == '') {
                return;
            }
            var fields = [myform.xml_other1, myform.xml_other2, myform.xml_other3];
            var automatic = -1;
            var spare = 0;
            for (var i = 0; i < fields.length; i++) {
                var entered = fields[i].value.trim();
                if (entered == trayCode) {
                    if (fields[i].dataset.favouriteTray === trayCode) {
                        automatic = i;
                    }
                    spare++;
                } else if (getAssocCode(entered, trayAssocCodes) == trayCode) {
                    spare--;
                }
            }
            var trayBoxes = favouriteBoxes(myform, trayCode);
            for (var j = 0; j < trayBoxes.length; j++) {
                if (trayBoxes[j].checked) {
                    spare--;
                    break;
                }
            }
            if (adding && spare < 0) {
                for (var row = 0; row < fields.length; row++) {
                    if (fields[row].value == "") {
                        // A tray ticked while it shared a service's fee can outlast that service.
                        // With a free row for the new service's fee, the old one belongs to its box.
                        if (automatic >= 0) {
                            delete fields[automatic].dataset.favouriteTray;
                        }
                        setFavouriteCode(myform, row + 1, trayCode);
                        fields[row].dataset.favouriteTray = trayCode;
                        return;
                    }
                }
                alert("There are already three service codes entered");
            } else if (!adding && spare > 0 && automatic >= 0) {
                setFavouriteCode(myform, automatic + 1, "");
            }
        }

        // Every favourite checkbox of the form that carries this code, in page order.
        function favouriteBoxes(myform, svcCode) {
            var found = [];
            var all = myform.service;
            if (!all) {
                return found;
            }
            if (all.length === undefined) {
                all = [all];
            }
            for (var i = 0; i < all.length; i++) {
                if (all[i].value == svcCode) {
                    found.push(all[i]);
                }
            }
            return found;
        }

        function getAssocCode(svcCode, assocCodes) {
            var retcode = ""
            for (var i = 0; i < assocCodes.length; i++) {
                var row = assocCodes[i];

                if (row[0] == svcCode) {
                    return row[1];
                }
            }
            return retcode;
        }

        function checkSelectedCodes() {
            myform = document.forms[0];
            if (myform.service) {
                for (var i = 0; i < myform.service.length; i++) {
                    if (myform.service[i].checked) {
                        if (!codeEntered(myform.service[i].value)) {
                            myform.service[i].checked = false;
                        }
                    }
                }
            }
        }

        function HideElementById(ele) {
            document.getElementById(ele).style.display = 'none';
        }

        function ShowElementById(ele) {
            document.getElementById(ele).style.display = '';
        }

        function CheckType() {
            if (document.BillingCreateBillingForm.xml_billtype.value === "ICBC") {
                ShowElementById('ICBC');
                document.BillingCreateBillingForm.mva_claim_code.options[1].selected = true;
            } else {
                HideElementById('ICBC');
                document.BillingCreateBillingForm.mva_claim_code.options[0].selected = true;
            }

            toggleWCB();
        }

        function callReplacementWebService(url, id) {
            var ran_number = Math.round(Math.random() * 1000000);
            var params = "demographicNo=<%=bean.getPatientNo()%>&wcb=&rand=" + ran_number;  //hack to get around ie caching the page
            CarlosAjax.updater(id, url, {method: 'get', parameters: params});
        }

        <%
        String wcb = "";
        Integer wcbid = (Integer) request.getAttribute("WCBFormId");
        if (wcbid != null){
            wcb = "?wcbid="+wcbid;
        }
        %>


        function toggleWCB() {
            <%
           if(! "1".equals(newWCBClaim)){
            %>
            if (document.BillingCreateBillingForm.xml_billtype.value == "WCB") {
                document.BillingCreateBillingForm.fromBilling.value = "true";
            } else {
                document.BillingCreateBillingForm.fromBilling.value = "false";
            }
            <%}
            %>

            if (document.BillingCreateBillingForm.xml_billtype.value == "WCB") {
                // The patient's WCB forms, through their gate action: the JSP itself is not public.
                // Loaded once: submitting runs this again, and a reload then cleared the form the
                // prescriber had picked while the diagnosis was still being checked, so Continue
                // was refused with "A WCB Form must be selected."
                if (jQuery("#wcbForms").children().length === 0) {
                    callReplacementWebService("<%= request.getContextPath() %>/billing/CA/BC/ViewWcbForms<%=wcb%>", 'wcbForms');
                }
            } else {
                jQuery("#wcbForms").empty();
            }

        }

        function replaceWCB(id) {
            oscarLog("In replaceWCB");
            var ur = "<%= request.getContextPath() %>/billing/CA/BC/ViewWcbForms?wcbid=" + id;
            callReplacementWebService(ur, 'wcbForms');
            oscarLog("replaceWCB out == " + ur);
        }

        // A report that was saved in its own window. This one can show another patient by now, or a bill without a list of reports.
        window.addEventListener('carlos:form-saved', event => {
            const {form, record, demographicNo} = event.detail ?? {};
            if (form === 'bc-wcb' && /^[1-9]\d*$/.test(record)
                && String(demographicNo) === "<carlos:encode value='<%= bean.getPatientNo() %>' context="javaScript"/>"
                && document.getElementById('wcbForms').childElementCount) replaceWCB(record);
        });

        function gotoPrivate() {

            if (document.BillingCreateBillingForm.xml_billtype.value === "Pri") {
                // change the billing sheet to private billing
                let form = jQuery("#selectBillingForm");
                if (form.find('option[value="PRI"]').length) form.val("PRI");
                form.trigger('change', ['privateType']);
            }

            // otherwise go back to the default billing form
            <%--else {--%>
            <%--   jQuery("#selectBillingForm").val('${ billingSessionBean.billForm }').trigger('change');--%>
            <%--}--%>
        }

        function correspondenceNote() {
            if (document.BillingCreateBillingForm.correspondenceCode.value === "0") {
                HideElementById('CORRESPONDENCENOTE');
            } else if (document.BillingCreateBillingForm.correspondenceCode.value === "C") {
                HideElementById('CORRESPONDENCENOTE');
            } else if (document.BillingCreateBillingForm.correspondenceCode.value === "N") {
                ShowElementById('CORRESPONDENCENOTE');
            } else {
                (document.BillingCreateBillingForm.correspondenceCode.value === "B")
                ShowElementById('CORRESPONDENCENOTE');
            }
        }

        function quickPickDiagnostic(diagnos) {

            if (document.BillingCreateBillingForm.xml_diagnostic_detail1.value === "") {
                document.BillingCreateBillingForm.xml_diagnostic_detail1.value = diagnos;
            } else if (document.BillingCreateBillingForm.xml_diagnostic_detail2.value === "") {
                document.BillingCreateBillingForm.xml_diagnostic_detail2.value = diagnos;
            } else if (document.BillingCreateBillingForm.xml_diagnostic_detail3.value === "") {
                document.BillingCreateBillingForm.xml_diagnostic_detail3.value = diagnos;
            } else {
                alert("All of the Diagnostic Coding Boxes are full");
            }
        }

        function isNumeric(strString) {
            var validNums = "0123456789.";
            var strChar;
            var retval = true;

            for (i = 0; i < strString.length && retval === true; i++) {
                strChar = strString.charAt(i);
                if (validNums.indexOf(strChar) === -1) {
                    retval = false;
                }
            }
            return retval;
        }

        function checkTextLimit(textField, maximumlength) {
            if (textField.value.length > maximumlength + 1) {
                alert("Maximun " + maximumlength + " characters");
            }
            if (textField.value.length > maximumlength) {
                textField.value = textField.value.substring(0, maximumlength);
            }
        }

        function RecordAttachments(Files, File0, File1, File2) {
            window.document.serviceform.elements["File0Data"].value = File0;
            window.document.serviceform.elements["File1Data"].value = File1;
            window.document.serviceform.elements["File2Data"].value = File2;
            document.getElementById('Atts').textContent = Files;
        }

        var remote = null;

        function rs(n, u, w, h, x) {
            args = "width=" + w + ",height=" + h + ",resizable=yes,scrollbars=yes,status=0,top=60,left=30";
            remote = window.open(u, n, args);
            if (remote != null) {
                if (remote.opener == null)
                    remote.opener = self;
            }
            if (x === 1) {
                return remote;
            }
        }


        var awnd = null;

        function OtherScriptAttach() {
            var t0 = encodeURIComponent(document.BillingCreateBillingForm.xml_other1.value);
            var t1 = encodeURIComponent(document.BillingCreateBillingForm.xml_other2.value);
            var t2 = encodeURIComponent(document.BillingCreateBillingForm.xml_other3.value);
            awnd = rs('att', '<rewrite:reWrite jspPage="/billing/CA/BC/ViewBillingCodeNewSearch" context="javaScriptBlock"/>?name=' + t0 + '&name1=' + t1 + '&name2=' + t2 + '&search=', 820, 740, 1);
            awnd.focus();
        }

        function ReferralScriptAttach1() {
            ReferralScriptAttach('xml_refer1');
        }

        function ReferralScriptAttach2() {
            ReferralScriptAttach('xml_refer2');
        }


        function ReferralScriptAttach(elementName) {
            var d = elementName;
            var t0 = encodeURIComponent(document.BillingCreateBillingForm.elements[d].value);
            var t1 = encodeURIComponent("");
            awnd = rs('att', '<rewrite:reWrite jspPage="/billing/CA/BC/ViewBillingReferCodeSearch" context="javaScriptBlock"/>?name=' + t0 + '&name1=' + t1 + '&name2=&search=&formElement=' + encodeURIComponent(d) + '&formName=BillingCreateBillingForm', 600, 600, 1);
            awnd.focus();
        }


        function POP(n, h, v) {
            window.open(n, 'OSCAR', 'toolbar=no,location=no,directories=no,status=yes,menubar=no,resizable=yes,copyhistory=no,scrollbars=yes,width=' + h + ',height=' + v + ',top=100,left=200');
        }

        function reloadPage(init) {  //reloads the window if Nav4 resized
            if (init === true) with (navigator) {
                if ((appName == "Netscape") && (parseInt(appVersion) == 4)) {
                    document.pgW = innerWidth;
                    document.pgH = innerHeight;
                    onresize = reloadPage;
                }
            }
            else if (innerWidth != document.pgW || innerHeight != document.pgH) location.reload();
        }

        reloadPage(true);


        function findObj(n, d) { //v4.0
            var p, i, x;
            if (!d) d = document;
            if ((p = n.indexOf("?")) > 0 && parent.frames.length) {
                d = parent.frames[n.substring(p + 1)].document;
                n = n.substring(0, p);
            }
            if (!(x = d[n]) && d.all) x = d.all[n];
            for (i = 0; !x && i < d.forms.length; i++) x = d.forms[i][n];
            for (i = 0; !x && d.layers && i < d.layers.length; i++) x = findObj(n, d.layers[i].document);
            if (!x && document.getElementById) x = document.getElementById(n);
            return x;
        }

        function getOffsetLeft(el) {
            var ol = el.offsetLeft;
            while ((el = el.offsetParent) != null) {
                ol += el.offsetLeft;
            }
            return ol;
        }

        function getOffsetTop(el) {
            var ot = el.offsetTop;
            while ((el = el.offsetParent) != null) {
                ot += el.offsetTop;
            }
            return ot;
        }

        var objPopup = null;
        var shim = null;

        function formPopup(event, objectId) {
            objPopTrig = document.getElementById(event);
            objPopup = document.getElementById(objectId);
            shim = document.getElementById('DivShim');
            xPos = getOffsetLeft(objPopTrig);
            yPos = getOffsetTop(objPopTrig) + objPopTrig.offsetHeight;

            objPopup.style.zIndex = 9999;

            shim.style.width = objPopup.offsetWidth + 2;
            shim.style.height = objPopup.offsetHeight;
            shim.style.top = objPopup.style.top;
            shim.style.left = objPopup.style.left;
            shim.style.zIndex = objPopup.style.zIndex - 1;
            shim.style.display = "block";
            objPopup.style.display = "block";
            shim.style.visibility = 'visible';
            objPopup.style.visibility = 'visible';
        }

        function formPopupHide() {
            objPopup.style.visibility = 'hidden';
            shim.style.visibility = 'hidden';
            objPopup = null;
            shim = null;
        }

        function addCodeToList(svcCode) {
            // WCB Populate also ticks this favourite, so unticking it must remove its own charge.
            for (var row = 1; row <= 3; row++) {
                if (myform["xml_other" + row].value === "") {
                    setFavouriteCode(myform, row, svcCode);
                    return true;
                }
            }
            return false;
        }

        function setCodeToChecked(svcCode) {
            myform = document.forms[0];
            var codeset = false;
            for (var i = 0; i < myform.service.length; i++) {
                if (myform.service[i].value == svcCode) {
                    var wasAbleToAddCode = addCodeToList(svcCode);
                    if (wasAbleToAddCode) {
                        myform.service[i].checked = true;
                        codeset = true;
                    }
                    return;
                }
            }

            if (codeEntered(svcCode) == false) {
                if (myform.xml_other1.value == "") {
                    myform.xml_other1.value = svcCode;
                    return;
                    //myform.xml_diagnostic_detail1.value = "";
                } else if (myform.xml_other2.value === "") {
                    myform.xml_other2.value = svcCode;
                    //myform.xml_diagnostic_detail2.value = "";
                } else if (myform.xml_other3.value === "") {
                    myform.xml_other3.value = svcCode;
                    //myform.xml_diagnostic_detail3.value = "";
                }
            }
        }

        function checkifSet(icd9, feeitem, extrafeeitem) {
            myform = document.forms[0];
            oscarLog("icd9 " + icd9 + " ,feeitem " + feeitem + " " + codeEntered(feeitem) + " extrafeeitem " + extrafeeitem + " " + codeEntered(extrafeeitem));
            if (myform.xml_diagnostic_detail1.value == "") {
                myform.xml_diagnostic_detail1.value = icd9;
            }
            setCodeToChecked(feeitem);
            oscarLog("feeitem did put " + codeEntered(feeitem));
            setCodeToChecked(extrafeeitem);

            oscarLog("extra feeitem did put" + codeEntered(extrafeeitem));
        }

        jQuery(document).ready(function (jQuery) {

            jQuery("#bcBillingForm").attr('autocomplete', 'off');

            jQuery(document).on('click', ".referral-doctor", function () {

                mRecordRefDocNum = jQuery(this).attr('data-num');
                mRecordRefDoc = jQuery(this).attr('data-doc');

                one = jQuery('[name="xml_refer1"]');
                two = jQuery('[name="xml_refer2"]');

                if (one.val().length > 0) {
                    two.val(mRecordRefDocNum);
                    two.attr("title", mRecordRefDoc);
                } else {
                    one.val(mRecordRefDocNum);
                    one.attr("title", mRecordRefDoc);
                }
            });

            jQuery(document).on('change', '#xml_provider', function () {
                // The reload redraws the bill type too: carry the one chosen (or handed over by a WCB
                // form's "Save and Bill", #6938), or choosing the physician turned a WCB bill into MSP.
                // A type the page set itself (Private from a physician's or the form's default) is not
                // carried: the next physician's own default decides it, as before.
                let billTypeSelect = document.getElementById('xml_billtype');
                let carriedBillType = billTypeSelect && billTypeSelect.dataset.carry === 'true'
                    ? '&billType=' + encodeURIComponent(billTypeSelect.value) : '';
                let url = '${pageContext.servletContext.contextPath}/billing?demographic_no=' + '<carlos:encode value='<%= bean.getPatientNo() %>' context="uriComponent"/>' + '&appointment_no=' + '<carlos:encode value='<%= bean.getApptNo() %>' context="uriComponent"/>' + '&apptProvider_no=' + '<carlos:encode value='<%= bean.getApptProviderNo() %>' context="uriComponent"/>' + '&billRegion=BC&xml_provider=' + encodeURIComponent(this.value) + carriedBillType;

                jQuery("#billingPatientInfoWrapper").load(url + " #billingPatientInfo", function () {
                    // re-bind all the javascript. The reloaded bill type is already the server's answer for this
                    // physician; the form change must not turn it Private again.
                    jQuery("#selectBillingForm").trigger('change', ['physicianReload']);
                    getDxInformation();
                    bindDxJSONEvents();
                })
            });

            /* for setting times */
            jQuery(function () {
                flatpickr('.datetimepicker', {
                    enableTime: true,
                    noCalendar: true,
                    dateFormat: 'H:i',
                    time_24hr: true,
                    allowInput: true,
                    wrap: true,
                    // The picker fires change only 300 ms after the last click, and not when it closes, so a
                    // Continue clicked sooner posted no time or the one before. Copy each time it sets (#6937).
                    onValueUpdate: function (selectedDates, dateStr, instance) {
                        copyShownServiceTime(instance.input);
                    }
                });
            });

            // Only the most recent selection may replace the table. Read the ticks when the response arrives.
            let feeRequest;
            function refreshFees(selectedValue) {
                if (feeRequest) feeRequest.abort();
                let url = ctx + '/billing?demographic_no=' + '<carlos:encode value='<%= bean.getPatientNo() %>' context="uriComponent"/>' + '&appointment_no=' + '<carlos:encode value='<%= bean.getApptNo() %>' context="uriComponent"/>' + '&apptProvider_no=' + '<carlos:encode value='<%= bean.getApptProviderNo() %>' context="uriComponent"/>' + '&xml_provider=none&billRegion=BC&billForm=' + encodeURIComponent(selectedValue)
                    + '&billType=' + encodeURIComponent(document.getElementById('xml_billtype').value)
                    + '&appointment_date=' + encodeURIComponent(document.getElementById('xml_appointment_date').value);
                let wrapper = jQuery('#billingFormTableWrapper');
                wrapper.attr('aria-busy', 'true');
                wrapper.hide();
                jQuery('#feeRetry').hide();
                jQuery('#bcBillingForm :submit').prop('disabled', true);
                feeRequest = jQuery.get(url).done(function (html) {
                    let table = jQuery('<div>').append(jQuery.parseHTML(html)).find('#billingFormTable');
                    if (!table.length) return;
                    // A code may occur in more than one group. Keep each checkbox independent.
                    const ticks = new Map();
                    wrapper.find('input[name="service"]').each((_, box) => {
                        if (!ticks.has(box.value)) ticks.set(box.value, []);
                        ticks.get(box.value).push(box.checked);
                    });
                    table.find('input[name="service"]').each((_, box) => {
                        box.checked = ticks.get(box.value)?.shift() || false;
                    });
                    wrapper.empty().append(table).show().removeAttr('aria-busy');
                    jQuery('#bcBillingForm :submit').prop('disabled', false);
                    getDxInformation();
                    bindDxJSONEvents();
                }).always(function () {
                    if (wrapper.attr('aria-busy')) jQuery('#feeRetry').show();
                });
            }

            jQuery('#feeRetry').on('click', function () {
                refreshFees(document.getElementById('selectBillingForm').value);
            });

            jQuery(document).on('change', "#selectBillingForm", function (event, origin) {
                let selectedValue = this.value;
                if (selectedValue === 'PRI' && origin !== 'physicianReload') {
                    let billTypeSelect = document.getElementById('xml_billtype');
                    if (billTypeSelect && billTypeSelect.value !== 'Pri') {
                        // Private because of the form, not chosen: the next physician's reload drops it.
                        billTypeSelect.value = 'Pri';
                        billTypeSelect.dataset.carry = 'false';
                    }
                }
                refreshFees(selectedValue);
            });

            jQuery(document).on('change', '#xml_billtype, #xml_appointment_date', function () {
                // gotoPrivate already triggered the form change.
                if (this.id === 'xml_billtype' && this.value === 'Pri') return;
                refreshFees(document.getElementById('selectBillingForm').value);
            });

            /*
             * Copies a service time into the hidden hour and minute fields the bill posts. Runs on change as well as
             * blur: a time picked with the mouse is set after the field has lost focus, so on blur alone the bill
             * carried no time, or the one picked before (#6937). A cleared or unreadable time clears both fields,
             * so the bill never carries a time the form no longer shows. Returns "HHMM", or "" when there is none.
             */
            function copyServiceTime(time, hourId, minuteId) {
                var match = /^(\d{1,2}):(\d{2})$/.exec((time || "").trim());
                var hour = match ? (match[1].length === 1 ? "0" + match[1] : match[1]) : "";
                var minute = match ? match[2] : "";
                document.getElementById(hourId).value = hour;
                document.getElementById(minuteId).value = minute;
                return hour + minute;
            }

            /*
             * Copies the time a service time field shows into its own hidden fields, without the start/end warning.
             * The picker calls this each time it sets a value and the form calls it for both fields as it is sent,
             * so the bill carries the times the form shows whichever events fired. Returns "HHMM", or "".
             */
            function copyShownServiceTime(input) {
                if (input && input.id === "serviceStartTime") {
                    return copyServiceTime(input.value, "xml_starttime_hr", "xml_starttime_min");
                }
                if (input && input.id === "serviceEndTime") {
                    return copyServiceTime(input.value, "xml_endtime_hr", "xml_endtime_min");
                }
                return "";
            }

            jQuery(document).on('change', "#serviceStartTime", function () {
                var start = copyServiceTime(this.value, "xml_starttime_hr", "xml_starttime_min");
                var end = jQuery("#xml_endtime_hr").val() + jQuery("#xml_endtime_min").val();
                if (start && end) {
                    timeCompare(start, end);
                }
            });

            jQuery(document).on('change', "#serviceEndTime", function () {
                var end = copyServiceTime(this.value, "xml_endtime_hr", "xml_endtime_min");
                if (end) {
                    timeCompare(jQuery("#xml_starttime_hr").val() + jQuery("#xml_starttime_min").val(), end);
                }
            });

            // A typed time that fires no change event (the same text typed again) is still copied on blur.
            jQuery(document).on('blur', "#serviceStartTime", function () {
                copyServiceTime(this.value, "xml_starttime_hr", "xml_starttime_min");
            });

            jQuery(document).on('blur', "#serviceEndTime", function () {
                copyServiceTime(this.value, "xml_endtime_hr", "xml_endtime_min");
            });

            function timeCompare(start, end) {
                if (!start || start > end) {
                    alert("Warning: the start time is greater than the end time.");
                }
            }

            /*
             * All form validation code following
             *
             */
            jQuery("#bcBillingForm").validate({

                rules: {
                    /*
                     * Service date absolutely required
                     */
                    xml_appointment_date: {
                        required: function (element) {
                            return element.value.length === 0;
                        }
                    },
                    /*
                     * Is providers selected
                     */
                    xml_provider: {
                        required: function (element) {
                            return element.value.length === 0;
                        }
                    },

                    /*
                     * Validate all 3 service codes and
                     * unit values
                     */
                    xml_other1: {
                        required: true
                    },
                    xml_other1_unit: {
                        number: true
                    },
                    xml_other2_unit: {
                        number: true
                    },
                    xml_other3_unit: {
                        number: true
                    },
                    WCBid: {
                        required: function (element) {
                            return document.BillingCreateBillingForm.xml_billtype.value == "WCB";
                        }
                    },
                    /*
                     * Validate all 3 Diagnostic codes.
                     */
                    xml_diagnostic_detail1: {
                        required: function (element) {
                            return document.BillingCreateBillingForm.xml_billtype.value != "Pri";
                        },
                        remote: {
                            url: ctx + "\/dxCodeSearchJSON",
                            type: "post",
                            dataType: "json",
                            data: {
                                keyword: function (element) {
                                    return jQuery("input[name='xml_diagnostic_detail1']").val();
                                },
                                method: "validateCode",
                                codeSystem: function () {
                                    return (jQuery('#codingSystem option:selected, input#codingSystem').val()).toLowerCase();
                                }
                            },
                            dataFilter: function (response) {
                                var data = JSON.parse(response);
                                return data.dxvalid;
                            }
                        }
                    },
                    xml_diagnostic_detail2: {
                        required: false,
                        remote: {
                            url: ctx + "\/dxCodeSearchJSON",
                            type: "post",
                            dataType: "json",
                            data: {
                                keyword: function (element) {
                                    return jQuery("input[name='xml_diagnostic_detail2']").val();
                                },
                                method: "validateCode",
                                codeSystem: function () {
                                    return (jQuery('#codingSystem option:selected, input#codingSystem').val()).toLowerCase();
                                }
                            },
                            dataFilter: function (response) {
                                var data = JSON.parse(response);
                                return data.dxvalid;
                            }
                        }
                    },
                    xml_diagnostic_detail3: {
                        required: false,
                        remote: {
                            url: ctx + "\/dxCodeSearchJSON",
                            type: "post",
                            dataType: "json",
                            data: {
                                keyword: function (element) {
                                    return jQuery("input[name='xml_diagnostic_detail3']").val();
                                },
                                method: "validateCode",
                                codeSystem: function () {
                                    return (jQuery('#codingSystem option:selected, input#codingSystem').val()).toLowerCase();
                                }
                            },
                            dataFilter: function (response) {
                                var data = JSON.parse(response);
                                return data.dxvalid;
                            }
                        }
                    }
                },

                /*
                 * Error messages to return on each validation
                 */
                messages: {
                    xml_appointment_date: {
                        required: "Service date is required"
                    },
                    xml_diagnostic_detail1: {
                        required: "At least 1 diagnostic code is required",
                        remote: "Invalid diagnostic code 1"
                    },
                    xml_diagnostic_detail2: {
                        remote: "Invalid diagnostic code 2"
                    },
                    xml_diagnostic_detail3: {
                        remote: "Invalid diagnostic code 3"
                    },
                    xml_other1_unit: "Service code units must be numeric",
                    xml_other2_unit: "Service code units must be numeric",
                    xml_other3_unit: "Service code units must be numeric",
                    xml_provider: "Select a billing physician",
                    xml_other1: "At least 1 service code is required",
                    WCBid: "A WCB Form must be selected."
                },

                /*
                 * Error highlight and message methods
                 */
                highlight: function (element) {
                    jQuery(element).addClass('is-invalid');
                },
                unhighlight: function (element) {
                    jQuery(element).removeClass('is-invalid');
                },
                submitHandler: function (form) {
                    if (jQuery('#billingFormTableWrapper').attr('aria-busy')) return false;
                    // The times as shown, even if the picker's change event has not fired yet (#6937).
                    copyShownServiceTime(document.getElementById("serviceStartTime"));
                    copyShownServiceTime(document.getElementById("serviceEndTime"));
                    toggleWCB();
                    form.submit();
                },
                onkeyup: false,
                onfocusout: false,
                focusInvalid: true,
                errorElement: 'div',
                errorClass: 'alert alert-danger',
                errorLabelContainer: '#bcBillingError',

            })
            /*
             * End form validation code
             *
             */


            /*
            *  clears out the dx code list everytime
            *  the code system is changed.
            */
            jQuery(document).on('change', "#codingSystem", function () {
                jQuery("#jsonDxSearchInput-1").val("");
                jQuery("#jsonDxSearchInput-2").val("");
                jQuery("#jsonDxSearchInput-3").val("");
            })

        }) //<!-- End Document Ready //-->
    </script>
</head>

<body style="background-color:#FFFFFF;" onLoad="CheckType();correspondenceNote();">
<div id="page-header">
    <div class="icon-container">
        <img alt="CARLOS EMR" src="${pageContext.servletContext.contextPath}/images/oscar_logo_small.png" width="19px">
    </div>
    <h3><fmt:message key="billing.bc.title"/></h3>
    <span class="badge bg-primary"><fmt:message key="billing.patient"/></span>
    <label class="label-text"><carlos:encode value='<%= demo.getLastName() %>' context="html"/>
        , <carlos:encode value='<%= demo.getFirstName() %>' context="html"/>
    </label>

    <span class="badge bg-primary"><fmt:message key="billing.patient.age"/></span>
    <label class="label-text"><%=demo.getAge()%>
    </label>

    <%-- 	Keep until confirmed not needed.

            <span class="badge bg-primary"><fmt:message key="billing.patient.status"/></span>
            <strong class="label-text"><%=demo.getPatientStatus()%></label>

      <span class="badge bg-primary"><fmt:message key="billing.patient.roster"/></span>
            <label><%=demo.getRosterStatus()%></label>
    --%>
    <span class="badge bg-primary" title="Most Responsible Provider"><fmt:message key="billing.provider.assignedProvider"/></span>
    <label class="label-text">
        <c:choose>
            <c:when test="<%= demo.getProviderNo() != null && ! demo.getProviderNo().trim().isEmpty() %>">
                <%=billform.getProviderName(demo.getProviderNo())%>
            </c:when>
            <c:otherwise>
                Unknown
            </c:otherwise>
        </c:choose>
    </label>

    <security:oscarSec roleName="<%=roleName$%>" objectName="_eChart" rights="x">
        <button type="button" class="btn btn-link" title="View this patient's Electronic Chart"
                onclick="popup(710, 1024,'${pageContext.servletContext.contextPath}/encounter/IncomingEncounter?providerNo=<%=loggedInInfo.getLoggedInProviderNo()%>&appointmentNo=&demographicNo=<%=demo.getDemographicNo()%>&curProviderNo=<%=loggedInInfo.getLoggedInProviderNo()%>&reason=&encType=face+to+face+encounter+with+client&userName=&curDate=<%= new Date().toString() %>&appointmentDate=&startTime=&status=&apptProvider_no=&providerview=<%=loggedInInfo.getLoggedInProviderNo()%>','encounter', 12556);return false;">
            <fmt:message key="billing.patient.encounter"/>
        </button>
    </security:oscarSec>

    <button type="button" class            
="btn btn-link" title="View previous invoices for this patient"
            onclick="popup(800, 1000, '<%= request.getContextPath() %>/billing/CA/BC/reprocessBill?filterPatient=true&demographicNo=<carlos:encode value='<%= String.valueOf(demo.getDemographicNo()) %>' context="javaScriptAttribute"/>','InvoiceList');return false;">
        <fmt:message key="demographic.demographiceditdemographic.msgInvoiceList"/>
    </button>

</div>
<div class="wrapper">

    <div class="container-fluid">
        <% 
    java.util.List<String> actionErrors = (java.util.List<String>) request.getAttribute("actionErrors");
    if (actionErrors != null && !actionErrors.isEmpty()) {
%>
    <div class="action-errors">
        <ul>
            <% for (String error : actionErrors) { %>
                <li><%= SafeEncode.forHtmlContent(error) %></li>
            <% } %>
        </ul>
    </div>
<% } %>

        <!-- end error row -->

        <%
            List<String> wcbneeds = (List) request.getAttribute("WCBFormNeeds");
            if (wcbneeds != null) {%>
        <div>
            WCB Form needs:
            <ul>
                <%for (String s : wcbneeds) { %>
                <li><fmt:message key="<%=s%>"/></li>
                <%}%>
            </ul>
        </div>
        <%}%>

        <form name="BillingCreateBillingForm" id="bcBillingForm" class="d-flex flex-wrap align-items-center gap-2" method="post"
              action="${pageContext.request.contextPath}/billing/CA/BC/CreateBilling" onsubmit="toggleWCB();">

            <input autocomplete="false" name="hidden" type="text" style="display:none;">
            <input type="hidden" name="fromBilling" value="">
            <%-- This window's own bill (BcBillStaging); review and save read exactly this bill (issue #4673). --%>
            <input type="hidden" name="billKey" value="<%= SafeEncode.forHtmlAttribute((String) request.getAttribute("billKey")) %>">

            <%
                // set up this form
                BillingCreateBillingForm thisForm = (BillingCreateBillingForm) request.getSession().getAttribute("BillingCreateBillingForm");
                // Since the Struts 1 form bean was removed nothing stores this form in the session, and the
                // page answered HTTP 500 on every open (issue #4716). Build it here, so the defaults below
                // are computed and the fields further down show them, as the bound form used to.
                if (thisForm == null) {
                    thisForm = new BillingCreateBillingForm();
                }
                {

                    thisForm.setXml_provider(bean.getBillingProvider());
                    String visitLocation = CarlosProperties.getInstance().getProperty("visitlocation");

                    // sometimes the visit locations tend to contain punctuation that is offending to struts.
                    if (visitLocation != null && !visitLocation.isEmpty()) {
                        // split the code and description, then reassemble without punctuation
                        String visitLocationCode = visitLocation.split("\\|")[0];
                        String visitLocationDescription = visitLocation.split("\\|")[1];
                        visitLocationDescription = visitLocationDescription.replaceAll("[^A-Za-z]+", "").toUpperCase();
                        visitLocation = visitLocationCode + "|" + visitLocationDescription;

                        thisForm.setXml_location(visitLocation);
                    }

                    thisForm.setXml_visittype(bean.getVisitType());

                    if (CarlosProperties.getInstance().getProperty("BC_DEFAULT_ALT_BILLING") != null && CarlosProperties.getInstance().getProperty("BC_DEFAULT_ALT_BILLING").equalsIgnoreCase("YES")) {
                        thisForm.setXml_encounter("8");
                    }

                    thisForm.setXml_appointment_date(serviceDate);

                    thisForm.setXml_billtype(shownType);

                    if (demo.getVer() != null && demo.getVer().equals("66")) {
                        thisForm.setDependent("66");
                    }

                    thisForm.setCorrespondenceCode(bean.getCorrespondenceCode());

                    thisForm.setRefertype1(userReferralPref);
                    thisForm.setRefertype2(userReferralPref);

                    /*
                     * whether to auto populate referring doctor information into
                     * every billing.
                     */
                    boolean autoPopulateRefer = false;
                    if (StringUtils.isBlank(thisForm.getXml_refer1())) {
                        // Check to see if the global property for auto_populate_refer is enabled, and if so set that here
                        List<Property> globalAutoPopulateProperty = propertyDao.findGlobalByName("auto_populate_refer");
                        if (!globalAutoPopulateProperty.isEmpty()) {
                            for (Property p : globalAutoPopulateProperty) {
                                if (p.getValue().equalsIgnoreCase("true")) {
                                    autoPopulateRefer = true;
                                    break;
                                }
                            }
                        }
                        // If the global setting is not enabled, check the per-providers preference
                        if (!autoPopulateRefer) {
                            autoPopulateRefer = propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.auto_populate_refer, targetProvider);
                        }
                        if (autoPopulateRefer) {
                            thisForm.setXml_refer1(mRecRefDoctorNum);
                        }
                    }
                }
                // "Save and Bill" on a WCB form: bill WCB, with the form's fee codes and diagnosis, as
                // OSCAR 19's bound form showed them (#6938).
                BillingCreateBilling2Form wcbBillSeed = (BillingCreateBilling2Form) request.getAttribute(BillingBCSetup2Action.WCB_BILL_SEED);
                if (wcbBillSeed != null) {
                    thisForm.setXml_billtype(wcbBillSeed.getXml_billtype());
                    thisForm.setXml_other1(wcbBillSeed.getXml_other1());
                    thisForm.setXml_other2(wcbBillSeed.getXml_other2());
                    thisForm.setXml_diagnostic_detail1(wcbBillSeed.getXml_diagnostic_detail1());
                }
            %>
            <table>
                <tr>
                    <td>
                        <div id="billingPatientInfoWrapper">
                            <table class="tool-bar" id="billingPatientInfo">
                                <tr>
                                    <td>
                                        <div class="mb-3">

                                            <label for="selectBillingForm"><fmt:message key="billing.billingform"/></label>

                                            <%-- Posted with Continue (billForm), so a validation return or Go Back
                                                 shows the code table of the form chosen here: choosing reloads the
                                                 table in place without changing the window's staged bill (#4673). --%>
                                            <select class="form-select" id="selectBillingForm" name="billForm">
                                                <% for (int i = 0; i < billformlist.length; i++) { %>
                                                <option <% if (billformlist[i].getFormCode().equalsIgnoreCase(bean.getBillForm())) {%>
                                                        selected
                                                        <% } %>
                                                        value="<carlos:encode value='<%= billformlist[i].getFormCode() %>' context="htmlAttribute"/>">
                                                    <carlos:encode value='<%= billformlist[i].getDescription() %>' context="html"/>
                                                </option>
                                                <%} %>
                                            </select>

                                        </div>

                                    </td>

                                    <td>
                                        <div class="mb-3">

                                            <label for="xml_provider"><fmt:message key="billing.provider.billProvider"/></label>
                                            <select id="xml_provider" class="form-select"
                                                         name="xml_provider">

                                                <option value="">
                                                    Select Provider
                                                </option>
                                                <% for (int j = 0; j < billphysician.length; j++) { %>
                                                <option
                                                        value="<%=billphysician[j].getProviderNo()%>" <%= billphysician[j].getProviderNo().equals(thisForm.getXml_provider()) ? "selected" : "" %>><carlos:encode value='<%= billphysician[j].getProviderName() %>' context="html"/>
                                                </option>
                                                <%} %>
                                            </select>


                                        </div>
                                    </td>

                                    <td>
                                        <div class="mb-3">

                                            <label for="xml_billtype"><fmt:message key="billing.billingtype"/></label>
                                            <%
                                                String formBillType = thisForm.getXml_billtype();
                                                // data-carry: the physician reload sends this type back (see the
                                                // #xml_provider handler). A type handed over, resumed or carried is
                                                // kept; Private from the physician's default is not (a WCB hand-off
                                                // shown over that default is), and MSP, the resting value, needs no
                                                // carrying. Choosing a type sets it.
                                                boolean carryBillType = formBillType != null && !formBillType.isBlank()
                                                        && !"MSP".equals(formBillType)
                                                        && !(billTypeFromPhysicianDefault && "Pri".equals(formBillType));
                                            %>
                                            <select class="form-select" id="xml_billtype"
                                                         name="xml_billtype" data-carry="<%= SafeEncode.forHtmlAttribute(String.valueOf(carryBillType)) %>"
                                                         onchange="this.dataset.carry = 'true';CheckType();gotoPrivate();">
                                                <option value="MSP" <%= "MSP".equals(formBillType) ? "selected" : "" %>>Bill MSP</option>
                                                <option value="WCB" <%= "WCB".equals(formBillType) ? "selected" : "" %>>Bill WCB</option>
                                                <option value="ICBC" <%= "ICBC".equals(formBillType) ? "selected" : "" %>>Bill ICBC</option>
                                                <option value="Pri" <%= "Pri".equals(formBillType) ? "selected" : "" %>>Private</option>
                                                <option value="DONOTBILL" <%= "DONOTBILL".equals(formBillType) ? "selected" : "" %>>Do Not Bill</option>
                                            </select>

                                        </div>

                                    </td>
                                    <td>
                                        <div class="mb-3">

                                            <label for="xml_location">Clarification Code</label>
                                            <select class="form-select" id="xml_location"
                                                         name="xml_location">
                                                <%
                                                    for (int i = 0; i < billlocation.length; i++) {
                                                        String locationDescription = billlocation[i].getBillingLocation() + "|" + billlocation[i].getDescription().replaceAll("[^A-Za-z]+", "").toUpperCase();
                                                        ;
                                                %>
                                                <option
                                                        value="<carlos:encode value='<%= locationDescription %>' context="htmlAttribute"/>" <%= locationDescription.equals(thisForm.getXml_location()) ? "selected" : "" %>><carlos:encode value='<%= billlocation[i].getDescription() %>' context="html"/>
                                                </option>
                                                <%} %>
                                            </select>
                                        </div>

                                    </td>

                                    <td>
                                        <div class="mb-3">

                                            <label for="xml_visittype">Service Location</label>
                                            <select class="form-select" id="xml_visittype"
                                                         name="xml_visittype">
                                                <%
                                                    for (BillingFormData.BillingVisit billingVisit : billvisit) {
                                                %>
                                                <option
                                                        value="<carlos:encode value='<%= billingVisit.getVisitType() %>' context="htmlAttribute"/>" <%= billingVisit.getVisitType() != null && billingVisit.getVisitType().equals(thisForm.getXml_visittype()) ? "selected" : "" %>>
                                                    <carlos:encode value='<%= billingVisit.getDescription() %>' context="html"/>
                                                </option>
                                                <%}%>
                                            </select>

                                        </div>

                                    </td>
                                </tr>
                            </table>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <table class="tool-bar">
                            <tr>
                                <td>
                                    <div class="mb-3">

                                        <a href="javascript:void(0)" id="hlSDate">
                                            <label for="xml_appointment_date"><fmt:message key="billing.servicedate"/></label>
                                        </a>
                                        <input type="text" style="min-width:100px;" class="form-control"
                                                   name="xml_appointment_date" size="10" readonly="true"
                                                   id="xml_appointment_date" value="<carlos:encode value='<%= thisForm.getXml_appointment_date() %>' context="htmlAttribute"/>"/>
                                    </div>

                                </td>
                                <td>
                                    <div class="mb-3">

                                        <a href="javascript:void(0)" id="serviceToDate">
                                            <label for="service_to_date">To Date</label>
                                        </a>

                                        <input type="text" class="form-control" name="service_to_date" size="2"
                                                   maxlength="2" id="service_to_date"/>
                                    </div>

                                </td>
                                <td>
                                    <div class="mb-3">

                                        <label for="afterHours">After Hours</label>
                                        <select class="form-select" name="afterHours"
                                                     id="afterHours">
                                            <option value="0">No</option>
                                            <option value="E">Evening</option>
                                            <option value="N">Night</option>
                                            <option value="W">Weekend</option>
                                        </select>
                                    </div>

                                </td>
                                <td title="(HHMM 24hr):">
                                    <div class="mb-3">

                                        <label for="timeCall">Time Call</label>
                                        <input type="text" class="form-control" name="timeCall" id="timeCall"/>

                                    </div>
                                </td>

                                <td>

                                    <div class="mb-3">
                                        <label for="serviceStartTime">Start</label>
                                        <div class='input-group date datetimepicker'>

                                            <input type='text' id="serviceStartTime" class="form-control" data-input/>
                                            <input type=hidden id="xml_starttime_hr" name="xml_starttime_hr"/>
                                            <input type=hidden id="xml_starttime_min" name="xml_starttime_min"/>
                                            <span class="input-group-text">
		                        <span class="fa-solid fa-clock"></span>
		                    </span>
                                        </div>
                                    </div>
                                <td>

                                    <div class="mb-3">
                                        <label for="serviceEndTime">End</label>
                                        <div class='input-group date datetimepicker'>
                                            <input type='text' id="serviceEndTime" class="form-control" data-input/>
                                            <input type=hidden id="xml_endtime_hr" name="xml_endtime_hr"/>
                                            <input type=hidden id="xml_endtime_min" name="xml_endtime_min"/>
                                            <span class="input-group-text">
		                        <span class="fa-solid fa-clock"></span>
		                    </span>
                                        </div>
                                    </div>

                                </td>

                                <td>
                                    <div class="mb-3">

                                        <label for="dependent">Dependent</label>
                                        <select class="form-select" name="dependent" id="dependent">
                                            <option value="00">No</option>
                                            <option value="66" <%= "66".equals(thisForm.getDependent()) ? "selected" : "" %>>Yes</option>
                                        </select>
                                    </div>

                                </td>
                                <td title="Submission Code">
                                    <div class="mb-3">

                                        <label for="submissionCode">Sub Code</label>
                                        <select class="form-select" name="submissionCode"
                                                     id="submissionCode">
                                            <option value="0">O - Normal</option>
                                            <option value="D">D - Duplicate</option>
                                            <option value="E">E - Debit</option>
                                            <option value="C">C - Subscriber Coverage</option>
                                            <option value="R">R - Resubmitted</option>
                                            <option value="I">I - ICBC Claim > 90 Days</option>
                                            <option value="A">A - Requested Preapproval</option>
                                            <option value="W">W - WCB Rejected Claim</option>
                                            <option
                                                    value="X">X - Resubmitting Refused / Partially Paid Claim</option>
                                        </select>
                                    </div>

                                </td>
                                <td>
                                    <div class="mb-3">

                                        <label for="xml_encounter">Payment Method</label>
                                        <%
                                            ArrayList<PaymentType> types = billform.getPaymentTypes();
                                            if ("Pri".equalsIgnoreCase(thisForm.getXml_billtype())) {
                                                for (int i = 0; i < types.size(); i++) {
                                                    PaymentType item = types.get(i);
                                                    if (item.getId().equals("6") || item.getId().equals("8")) {
                                                        types.remove(i);
                                                        break;
                                                    }
                                                }
                                            } else {
                                                for (int i = 0; i < types.size(); i++) {
                                                    PaymentType item = types.get(i);
                                                    if (!item.getId().equals("6") && !item.getId().equals("8")) {
                                                        types.remove(i);
                                                        i = i - 1;
                                                    }
                                                }
                                            }
                                            request.setAttribute("paymentMethodList", types);
                                            request.setAttribute("defaultPaymentMethod", StringUtils.isNotBlank(thisForm.getXml_encounter())
                                                    ? thisForm.getXml_encounter() : CarlosProperties.getInstance().getProperty("DEFAULT_PAYMENT_METHOD", ""));
                                        %>
                                        <select class="form-select" id="xml_encounter" name="xml_encounter">
                                            <c:forEach items="${paymentMethodList}" var="paymentMethod">
                                                <option value="${paymentMethod.id}" ${ defaultPaymentMethod eq paymentMethod.id ? 'selected' : ''}>${paymentMethod.paymentType}</option>
                                            </c:forEach>
                                        </select>
                                    </div>

                                </td>
                                <td>

                                    <div class="mb-3">
                                        <label for="facilityNum">BCP Facility</label>
                                        <input type="text" class="form-control" name="facilityNum"
                                                   id="facilityNum" size="5" maxlength="5"/>

                                    </div>
                                </td>

                                <!-- sub facility not currently used. But it does work. Unhide to use -->
                                <td style="display: none;">

                                    <div class="mb-3">
                                        <label for="facilitySubNum">Sub Facility</label>
                                        <input type="text" class="form-control" name="facilitySubNum"
                                                   id="facilitySubNum" size="5" maxlength="5"/>

                                    </div>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td>
                        <div style="display: none;">
                            <table class="tool-bar">
                                <tr>
                                    <td>
                                        <fmt:message key="billing.admissiondate"/>
                                        <div class="mb-3">
                                            <div class='input-group text'>

                                                <input type="text" name="xml_vdate" readonly="true" value="" size="10"
                                                           id="xml_vdate"/>
                                                <a id="hlADate">
                                                    <img title="Calendar"
                                                         src="${pageContext.servletContext.contextPath}/images/cal.gif"
                                                         alt="Calendar" border="0"/>
                                                </a>
                                            </div>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                            <script type="text/javascript">
                                Calendar.setup({
                                    inputField: "xml_appointment_date",
                                    ifFormat: "%Y-%m-%d",
                                    showsTime: false,
                                    button: "hlSDate",
                                    singleClick: true,
                                    step: 1
                                });
                                //Calendar.setup({inputField:"xml_appointment_date", ifFormat:""%d/%m/%Y",",button:"hlSDate", align:"Bl", singleClick:true});
                                Calendar.setup({
                                    inputField: "xml_vdate",
                                    ifFormat: "%Y-%m-%d",
                                    showsTime: false,
                                    button: "hlADate",
                                    singleClick: true,
                                    step: 1
                                });
                                Calendar.setup({
                                    inputField: "service_to_date",
                                    ifFormat: "%d",
                                    button: "serviceToDate",
                                    align: "Bl",
                                    singleClick: true
                                });
                            </script>
                        </div>


                        <div id="ICBC">
                            <table class="tool-bar">
                                <tr>
                                    <td>

                                        <div class='mb-3'>
                                            <label for="icbc_claim_no">ICBC Claim No</label>
                                            <input type="text" class="form-control" name="icbc_claim_no"
                                                       id="icbc_claim_no" maxlength="8"/>
                                        </div>
                                        <div class='mb-3'>
                                            <label for="mva_claim_code">MVA?</label>
                                            <select class="form-select" name="mva_claim_code"
                                                         id="mva_claim_code">
                                                <option value="N">No</option>
                                                <option value="Y">Yes</option>
                                            </select>

                                        </div>

                                    </td>

                                </tr>
                            </table>
                        </div>

                    </td>
                </tr>
                <tr>
                    <td style="display:flex;gap:3px;">

                        <div class="tool-table table-responsive" style="width:100%;flex-basis: 25%;">
                            <table class="table table-sm table-borderless">
                                <tr>
                                    <td>
                                        <table class="table table-sm table-borderless">
                                            <tr>
                                                <td>
                                                    <label>
                                                        <fmt:message key="billing.referral.doctor"/>
                                                    </label>
                                                </td>
                                                <td>
                                                    <label>
                                                        <fmt:message key="billing.referral.type"/>
                                                    </label>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <div class="input-group">
                                                        <input type="text" class="form-control" name="xml_refer1"
                                                                   value="<carlos:encode value='<%= thisForm.getXml_refer1() %>' context="htmlAttribute"/>"
                                                                   onkeypress="return grabEnter(event,'ReferralScriptAttach1()')"/>
                                                        <button type="button" class="btn btn-primary"
                                                                onclick="ReferralScriptAttach('xml_refer1')">
                                                            <span class="fa-solid fa-magnifying-glass"></span>
                                                        </button>
                                                    </div>
                                                </td>
                                                <td>
                                                    <select class="form-select" name="refertype1">
                                                        <option value="">Select Type</option>
                                                        <option value="T" <%= "T".equals(thisForm.getRefertype1()) ? "selected" : "" %>>Refer To</option>
                                                        <option value="B" <%= "B".equals(thisForm.getRefertype1()) ? "selected" : "" %>>Refer By</option>
                                                    </select>
                                                </td>
                                            </tr>

                                            <tr>
                                                <td>
                                                    <div class="input-group">
                                                        <input type="text" class="form-control" name="xml_refer2"
                                                                   onkeypress="return grabEnter(event,'ReferralScriptAttach2()')"/>
                                                        <button type="button" class="btn btn-primary"
                                                                onclick="ReferralScriptAttach('xml_refer2')">
                                                            <span class="fa-solid fa-magnifying-glass"></span>
                                                        </button>
                                                    </div>
                                                </td>
                                                <td>
                                                    <select class="form-select" name="refertype2">
                                                        <option value="">Select Type</option>
                                                        <option value="T" <%= "T".equals(thisForm.getRefertype2()) ? "selected" : "" %>>Refer To</option>
                                                        <option value="B" <%= "B".equals(thisForm.getRefertype2()) ? "selected" : "" %>>Refer By</option>
                                                    </select>
                                                </td>
                                            </tr>

                                        </table>
                                    </td>

                                </tr>
                                <tr>
                                    <td>

                                        <table class="table table-sm table-borderless"
                                               style="max-height: 100px;display: block;overflow-y: scroll">
                                            <tr>
                                                <td>

                                                    <table class="table table-sm table-borderless">
                                                        <tr>
                                                            <td colspan="2">Recent Referral Doctors</td>
                                                        </tr>
                                                        <%
                                                            String bgColor = "#fff";
                                                            String rProvider = "";

                                                            if (recentReferralDoctorList.size() > 0) {
                                                                for (String r : recentReferralDoctorList) {
                                                                    rProvider = billingReferralDao.getReferralDocName(r);
                                                        %>
                                                        <tr bgcolor="<%=bgColor%>">
                                                            <td>
                                                                <a href="javascript:void(0)" class="referral-doctor"
                                                                   data-num="<%=r%>" data-doc="<%=rProvider%>"><%=r%>
                                                                </a>
                                                            </td>
                                                            <td><%=rProvider%>
                                                            </td>
                                                        </tr>
                                                        <%
                                                                if (bgColor == "#fff") {
                                                                    bgColor = "#ccc";
                                                                } else {
                                                                    bgColor = "#fff";
                                                                }

                                                            }
                                                        } else {
                                                        %>
                                                        <tr>
                                                            <td></td>
                                                            <td>
                                                                none
                                                            </td>
                                                        </tr>
                                                        <%
                                                            }
                                                        %>
                                                    </table>

                                                </td>
                                                <td>

                                                    <table class="table table-sm table-borderless">
                                                        <tr>
                                                            <td style="border-top:none;" colspan="2">Referral Doctor on
                                                                Master Record
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <a href="javascript:void(0)"
                                                                   title="Populate referral doctor from master record"
                                                                   class="referral-doctor"
                                                                   data-num="<%=mRecRefDoctorNum%>"
                                                                   data-doc="<%=mRecRefDoctor%>"><%=mRecRefDoctorNum%>
                                                                </a>
                                                            </td>
                                                            <td><%=mRecRefDoctor%>
                                                            </td>
                                                        </tr>
                                                    </table>

                                                </td>
                                            </tr>
                                        </table>

                                    </td>
                                </tr>
                            </table>


                        </div>
                        <div class="tool-table table-responsive" style="width:100%;flex-basis: 25%;">

                            <table class="table table-sm table-borderless">
                                <tr>
                                    <td>
                                        <label><fmt:message key="billing.service.otherservice"/></label>
                                    </td>
                                    <td>
                                        <label><fmt:message key="billing.service.unit"/></label>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
 							<span class="input-group-text">
								1
							</span>
                                            <input type="text" class="form-control" name="xml_other1"
                                                       value="<%= SafeEncode.forHtmlAttribute(thisForm.getXml_other1()) %>"
                                                       oninput="delete this.dataset.favouriteTray; delete this.dataset.favouriteCode"
                                                       onblur="checkSelectedCodes()"
                                                       onkeypress="return grabEnter(event,'OtherScriptAttach()')"/>
                                            <button type="button" class="btn btn-primary" title="Search code"
                                                    onclick="OtherScriptAttach('xml_other1')">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                    <td style="width:40%;">
                                        <div class="input-group">
                                            <input type="text" class="form-control" name="xml_other1_unit" size="6"
                                                       maxlength="6" id="xml_other1_unit"/>
                                            <span class="input-group-btn">
                            	<button type="button" class="btn btn-primary" value=".5"
                                        onClick="document.getElementById('xml_other1_unit').value = '0.5'">.5</button>
                            </span>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
 							<span class="input-group-text">
								2
							</span>
                                            <input type="text" class="form-control" name="xml_other2"
                                                       value="<%= SafeEncode.forHtmlAttribute(thisForm.getXml_other2()) %>"
                                                       oninput="delete this.dataset.favouriteTray; delete this.dataset.favouriteCode"
                                                       onblur="checkSelectedCodes()"
                                                       onkeypress="return grabEnter(event,'OtherScriptAttach()')"/>
                                            <button type="button" class="btn btn-primary" title="Search code"
                                                    onclick="OtherScriptAttach('xml_other2')">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                    <td>
                                        <div class="input-group">
                                            <input type="text" class="form-control" name="xml_other2_unit" size="6"
                                                       maxlength="6" id="xml_other2_unit"/>
                                            <span class="input-group-btn">
                             	<button type="button" class="btn btn-primary" value=".5"
                                        onClick="document.getElementById('xml_other2_unit').value = '0.5'">.5</button>
                             </span>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
 							<span class="input-group-text">
								3
							</span>
                                            <input type="text" class="form-control" name="xml_other3"
                                                       oninput="delete this.dataset.favouriteTray; delete this.dataset.favouriteCode"
                                                       onblur="checkSelectedCodes()"
                                                       onkeypress="return grabEnter(event,'OtherScriptAttach()')"/>
                                            <button type="button" class="btn btn-primary" title="Search code"
                                                    onclick="OtherScriptAttach('xml_other3')">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                    <td>
                                        <div class="input-group">
                                            <input type="text" class="form-control" name="xml_other3_unit"
                                                       id="xml_other3_unit"/>
                                            <span class="input-group-btn">
                            	<button type="button" class="btn btn-primary" value=".5"
                                        onClick="document.getElementById('xml_other3_unit').value = '0.5'">.5</button>
                            </span>
                                        </div>
                                    </td>
                                </tr>
                                <!-- <tr>
                                <td></td>
                                  <td>
                                    <button class="btn btn-info float-end btn-sm" onclick="javascript:OtherScriptAttach()">
                                        Code Search
                                    </button>
                                  </td>
                                </tr> -->
                            </table>


                            <!-- ONSCREEN DX CODE DISPLAY -->
                        </div>
                        <div class="tool-table table-responsive" style="width:100%;flex-basis: 15%;">
                            <table class="table table-sm table-borderless">
                                <tr>
                                    <td style="width:60%">
                                        <div class="input-group">

                                                <%--
                                                    If the list of coding systems includes ICD10, then offer a list of options
                                                    including the specific MSP Dx table.
                                                    If the user wants a coding system but does not want the MSP table then
                                                    the DISABLE_MSP_DX_SYSTEM switch can be set in OSCAR properties. When this is
                                                    disabled the user will be presented with the other selected tables.
                                                 --%>
                                            <c:set scope="page" var="icd10" value="false"/>
                                                    <c:forEach var="codeSystem" items="${dxCodeSystemList.codingSystems}">
                                                        <c:if test="${codeSystem == 'icd10'}">
                                                            <c:set var="isIcd10" scope="page" value="true"/>
                                                        </c:if>
                                                    </c:forEach>
                                            <c:choose>
                                                <c:when test="${ isIcd10 }">
										<span class="input-group-text">
											<fmt:message key="billing.diagnostic.code"/>
										</span>
                                                    <select style="min-width: 70px;" class="form-select"
                                                            name="dxCodeSystem" id="codingSystem">
                                                        <oscar:oscarPropertiesCheck value="false"
                                                                                    property="DISABLE_MSP_DX_SYSTEM">
                                                            <option value="msp" selected>MSP Dx</option>
                                                        </oscar:oscarPropertiesCheck>
                                                        <c:forEach var="codeSystem" items="${dxCodeSystemList.codingSystems}">
                                                            <option value="${codeSystem}">
                                                                ${carlos:forHtml(codeSystem)}
                                                            </option>
                                                        </c:forEach>
                                                    </select>
                                                </c:when>
                                                <c:otherwise>
                                                    <input type="hidden" id="codingSystem" value="msp"/>
                                                    <label><fmt:message key="billing.diagnostic.code"/></label>
                                                </c:otherwise>
                                            </c:choose>
                                        </div>
                                    </td>

                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
								<span class="input-group-text">
									1
								</span>
                                            <input type="text" class="form-control jsonDxSearchInput"
                                                       id="jsonDxSearchInput-1" name="xml_diagnostic_detail1"
                                                       value="<%= SafeEncode.forHtmlAttribute(thisForm.getXml_diagnostic_detail1()) %>"/>
                                            <button type="button" title="Search diagnostic code"
                                                    class="btn btn-primary jsonDxSearchButton" value="jsonDxSearchInput-1">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>

                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
  								<span class="input-group-text">
									2
								</span>
                                            <input type="text" class="form-control jsonDxSearchInput"
                                                       id="jsonDxSearchInput-2" name="xml_diagnostic_detail2"/>
                                            <button type="button" title="Search Dx Description"
                                                    class="btn btn-primary jsonDxSearchButton" value="jsonDxSearchInput-2">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
  								<span class="input-group-text">
									3
								</span>
                                            <input type="text" class="form-control jsonDxSearchInput"
                                                       id="jsonDxSearchInput-3" name="xml_diagnostic_detail3"/>
                                            <button type="button" title="Search Dx Description"
                                                    class="btn btn-primary jsonDxSearchButton" value="jsonDxSearchInput-3">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                </tr>


                            </table>

                            <!-- ONSCREEN DX CODE DISPLAY END-->
                        </div>
                        <div class="tool-table table-responsive" style="width:100%;flex-basis: 10%;">

                            <label for="DX_REFERENCE">Recent Dx codes</label>

                            <div id="DX_REFERENCE"></div>
                        </div>
                        <div class="tool-table table-responsive" style="width:100%;flex-basis: 25%;">

                            <table class="table table-sm table-borderless" style="height:100%">
                                <tr>
                                    <td>
                                        <label for="shortClaimNote">Short Claim Note</label>
                                        <input type="text" id="shortClaimNote" class="form-control"
                                                   name="shortClaimNote"/>
                                    </td>

                                </tr>

                                <tr>
                                    <td align="left" colspan="2">
                                        <select class="form-select" name="correspondenceCode"
                                                     onchange="correspondenceNote();">
                                            <% String formCorrespondence = thisForm.getCorrespondenceCode(); %>
                                            <option value="0">No Correspondence</option>
                                            <option value="N" <%= "N".equals(formCorrespondence) ? "selected" : "" %>>Electronic Correspondence</option>
                                            <option value="C" <%= "C".equals(formCorrespondence) ? "selected" : "" %>>Paper Correspondence</option>
                                            <option value="B" <%= "B".equals(formCorrespondence) ? "selected" : "" %>>Both</option>
                                        </select>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div id="CORRESPONDENCENOTE" style="display:none;">
                                            <textarea class="form-control notes-box" name="notes" onkeyup="checkTextLimit(this.form.notes,400);"></textarea>
                                            <small>400 characters max.</small>
                                        </div>
                                        <div>
                                            <div>
                                                <label for="billing-notes-box">Billing Notes
                                                    <small>(Internal use. Not sent to MSP)</small></label>
                                            </div>
                                            <textarea class="form-control notes-box" id="billing-notes-box" name="messageNotes"></textarea>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td style="height:100%;vertical-align: bottom;">
                                        <div class="row float-end ">
                                            <div id="ignoreWarningsButton">
                                                <div class="form-check" title="Check to ignore validation warnings">
                                                    <input type="checkbox" class="form-check-input" name="ignoreWarn" id="ignoreWarn"/>
                                                    <label class="form-check-label" for="ignoreWarn">Ignore Warnings</label>
                                                </div>
                                            </div>
                                            <div id="buttonRow" class="button-bar">
                                                <input class="btn btn-md btn-primary" type="submit" name="Submit"
                                                       value="Continue">
                                                <input class="btn btn-md btn-danger" type="button" name="Button"
                                                       value="Cancel" onClick="window.close();">
                                            </div>
                                        </div>
                                    </td>
                                </tr>

                            </table>
                        </div>

                    </td>
                </tr>
                <tr>
                    <td>
                        <div id="bcBillingError"></div>

                    </td>
                </tr>
                <tr>
                    <td>


                        <button type="button" id="feeRetry" class="btn btn-warning" style="display:none">
                            <fmt:message key="encounter.Index.btnRetryLoadNotes"/>
                        </button>
                        <div id="billingFormTableWrapper">
                            <table id="billingFormTable">
                                <tr>
                                    <td style="width:33%;">
                                        <table class="table table-sm serviceCodesTable">
                                            <tr style="background-color:#CCCCFF;">
                                                <td width="25%">
                                                    <div align="left">
                                                        <label>
                                                            <%=group1Header%>
                                                        </label>
                                                    </div>
                                                </td>
                                                <td width="61%" style="background-color:#CCCCFF;">
                                                    <label>
                                                        <fmt:message key="billing.service.desc"/>
                                                    </label>
                                                </td>
                                                <td width="14%">
                                                    <div align="right">
                                                        <label>&dollar;<fmt:message key="billing.service.fee"/></label>
                                                    </div>
                                                </td>
                                            </tr>
                                            <%for (int i = 0; i < billlist1.length; i++) { %>
                                            <tr>
                                                <%String svcCall = "addSvcCode('" + SafeEncode.forJavaScriptAttribute(billlist1[i].getServiceCode()) + "', this)"; %>
                                                <td width="25%" valign="middle">
                                                    <div class="form-check"><label class="form-check-label">
                                                        <input type="checkbox" class="form-check-input" name="service" value="<carlos:encode value='<%= billlist1[i].getServiceCode() %>' context="htmlAttribute"/>" onclick="<%=svcCall%>" />
                                                        <carlos:encode value='<%= billlist1[i].getServiceCode() %>'/>
                                                    </label></div>
                                                </td>
                                                <td width="61%">
                                                    <carlos:encode value='<%= billlist1[i].getDescription() %>'/>
                                                </td>
                                                <td width="14%">
                                                    <div align="right">
                                                        <carlos:encode value='<%= billlist1[i].getPrice() %>' context="html"/>
                                                    </div>
                                                </td>
                                            </tr>
                                            <%} %>
                                        </table>
                                        <!-- former tool table -->


                                    </td>
                                    <td valign="top" style="width:33%;">
                                        <table class="table table-sm serviceCodesTable">
                                            <tr style="background-color:#CCCCFF;">
                                                <td width="21%">
                                                    <label>
                                                        <%=group2Header%>
                                                    </label>
                                                </td>
                                                <td width="60%" style="background-color:#CCCCFF;">
                                                    <label><fmt:message key="billing.service.desc"/></label>
                                                </td>
                                                <td width="19%" align="right">
                                                    <label>&dollar;<fmt:message key="billing.service.fee"/></label>
                                                </td>
                                            </tr>
                                            <%for (int i = 0; i < billlist2.length; i++) { %>
                                            <tr>
                                                <%String svcCall = "addSvcCode('" + SafeEncode.forJavaScriptAttribute(billlist2[i].getServiceCode()) + "', this)"; %>
                                                <td width="25%">
                                                    <div class="form-check"><label class="form-check-label">
                                                        <input type="checkbox" class="form-check-input" name="service" value="<carlos:encode value='<%= billlist2[i].getServiceCode() %>' context="htmlAttribute"/>" onclick="<%=svcCall%>"/>
                                                        <carlos:encode value='<%= billlist2[i].getServiceCode() %>'/>
                                                    </label></div>
                                                </td>
                                                <td width="61%">
                                                    <carlos:encode value='<%= billlist2[i].getDescription() %>'/>
                                                </td>
                                                <td width="14%">
                                                    <div align="right">
                                                        <carlos:encode value='<%= billlist2[i].getPrice() %>' context="html"/>
                                                    </div>
                                                </td>
                                            </tr>
                                            <%} %>
                                        </table>
                                        <!-- former tool table -->
                                    </td>
                                    <td valign="top" style="width:33%;">
                                        <table class="table table-sm serviceCodesTable">
                                            <tr style="background-color:#CCCCFF;">
                                                <td width="25%" align="left" valign="middle">
                                                    <label><%=group3Header%>
                                                    </label>
                                                </td>
                                                <td width="61%" style="background-color:#CCCCFF;">
                                                    <label><fmt:message key="billing.service.desc"/></label>
                                                </td>
                                                <td width="14%" align="right">
                                                    <label>&dollar;<fmt:message key="billing.service.fee"/></label>
                                                </td>
                                            </tr>
                                            <%for (int i = 0; i < billlist3.length; i++) { %>
                                            <tr>
                                                <td width="25%">
                                                    <div class="form-check"><label class="form-check-label">
                                                        <input type="checkbox" class="form-check-input" name="service" value="<carlos:encode value='<%= billlist3[i].getServiceCode() %>' context="htmlAttribute"/>" onclick="addSvcCode('<carlos:encode value='<%= billlist3[i].getServiceCode() %>' context="javaScriptAttribute"/>', this)"/>
                                                        <carlos:encode value='<%= billlist3[i].getServiceCode() %>'/>
                                                    </label></div>
                                                </td>
                                                <td width="61%">
                                                    <carlos:encode value='<%= billlist3[i].getDescription() %>'/>
                                                </td>
                                                <td width="14%" align="right">
                                                    <carlos:encode value='<%= billlist3[i].getPrice() %>' context="html"/>
                                                </td>
                                            </tr>
                                            <%} %>
                                        </table>


                                    </td>
                                </tr>
                            </table>
                        </div>
                    </td>
                </tr>
            </table>

            <div class="container-fluid">
                <div id="wcbForms"></div>
            </div>
        </form>
    </div>
</div>

<oscar:oscarPropertiesCheck property="BILLING_DX_REFERENCE" value="yes">
    <script type="text/javascript">
        function getDxInformation(origRequest) {
            let url = "<%= request.getContextPath() %>/billing/CA/BC/ViewDxReference";
            let ran_number = Math.round(Math.random() * 1000000);
            let params = "demographicNo=<%=bean.getPatientNo()%>&rand=" + ran_number;  //hack to get around ie caching the page
            CarlosAjax.updater('DX_REFERENCE', url, {method: 'get', parameters: params});
        }

        getDxInformation();
    </script>
</oscar:oscarPropertiesCheck>
</body>
</html>
