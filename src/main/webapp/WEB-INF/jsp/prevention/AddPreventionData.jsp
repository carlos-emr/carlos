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
    AddPreventionData.jsp - Prevention / Immunization Data Entry Popup

    Popup form for adding or editing a patient's prevention or immunization record.
    Supports both creating a new prevention entry and editing an existing one (when
    an 'id' parameter is supplied). Also supports pre-population via lot number lookup
    through the Canadian Vaccine Catalogue (CVC).

    Features:
      - Add or edit immunization/prevention records linked to a patient demographic
      - Lot-number lookup via CVC to auto-populate vaccine brand, generic type, and SNOMED ID
      - Partial-date support for prevention dates (year or month/year precision)
      - DHIR (Digital Health Immunization Repository) integration for Ontario SSO sessions
      - Consent checking (ISPA and non-ISPA) before allowing DHIR submission
      - Case-management note linking via CaseManagementNoteLink
      - Unsaved-changes guard via beforeunload (cancelCloseWarning / setCloseWarning)
      - Logout signal handling: listens on BroadcastChannel 'carlos_logout' and the
        'carlos_logout_signal' localStorage key so the popup closes cleanly on logout
        without prompting the user about unsaved changes

    Request Parameters:
      - demographic_no  (String) patient demographic identifier
      - prevention      (String) prevention type name (e.g. "COVID19", "Influenza")
      - id              (String, optional) existing prevention record ID; triggers edit mode
      - snomedId        (String, optional) SNOMED concept ID for the vaccine
      - vaccineLabel    (String, optional) selected picklist name for a new dose
      - lotNumber       (String, optional) CVC lot number for auto-population
      - prevResultDesc  (String, optional) result description to pre-fill

    Security:
      - Requires '_prevention' read privilege; redirects to securityError.jsp if absent

    @since 2001 (OSCAR McMaster original), enhanced 2026-03-20 with logout signal handling
--%>

<%@ page import="java.text.ParseException" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.PartialDateDao" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ConsentDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.CVCMappingDao" %>
<%@ page import="org.apache.commons.lang3.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.providers.data.ProviderData" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="java.text.SimpleDateFormat" %>
<%@ page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.prevention.*" %>
<%@ page import="io.github.carlos_emr.carlos.providers.data.*" %>
<%@ page import="io.github.carlos_emr.carlos.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink" %>
<%@ page import="io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DemographicExtDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.PreventionsLotNrsDao" %>
<%@ page import="io.github.carlos_emr.carlos.prevention.PreventionData" %>
<%@ page import="io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig" %>
<%@ page import="io.github.carlos_emr.carlos.prevention.PreventionTypeAliases" %>
<%@ page import="io.github.carlos_emr.carlos.prevention.PreventionFormCodes" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.*" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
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
    DemographicExtDao demographicExtDao = SpringUtils.getBean(DemographicExtDao.class);
    CanadianVaccineCatalogueManager cvcManager = SpringUtils.getBean(CanadianVaccineCatalogueManager.class);
    CVCMappingDao cvcMappingDao = SpringUtils.getBean(CVCMappingDao.class);
    CVCImmunizationDao cvcImmunizationDao = SpringUtils.getBean(CVCImmunizationDao.class);
    PartialDateDao partialDateDao = SpringUtils.getBean(PartialDateDao.class);

    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
    String demographic_no = request.getParameter("demographic_no");
    String snomedId = request.getParameter("snomedId");
    String id = request.getParameter("id");
    Map<String, Object> existingPrevention = null;

    String providerName = "";
    String lot = "";
    String provider = (String) session.getAttribute("user");
    String dateFmt = "yyyy-MM-dd HH:mm";
    String prevDate = UtilDateUtilities.getToday(dateFmt);
    String completed = "0";
    String nextDate = "";
    String summary = "";
    String creatorProviderNo = "";
    String creatorName = "";
    String expiryDate = "";

    boolean never = false;
    Map<String, String> extraData = new HashMap<String, String>();
    boolean hasImportExtra = false;
    boolean dhirEnabled = false;

    if ("true".equals(CarlosProperties.getInstance().getProperty("dhir.enabled", "false"))) {
        dhirEnabled = true;
    }

    if (id != null) {

        // When the record cannot be shown, this window shows only the reason. The entry form with
        // today's date and empty fields would present defaults as the saved record and let them
        // be saved over it.
        String recordUnavailableKey = null;
        try {
            existingPrevention = PreventionData.getPreventionById(id);
            if (existingPrevention != null) {
                try {
                    PreventionData.requirePreventionInChart(Integer.parseInt(id), Integer.parseInt(demographic_no));
                    io.github.carlos_emr.carlos.utility.PatientRecordAccess.require(
                            SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class),
                            loggedInInfo, (String) existingPrevention.get("demographicNo"), "_prevention", "r");
                } catch (IllegalArgumentException | SecurityException unavailable) {
                    response.sendError(403);
                    return;
                }
            }
            if (existingPrevention == null) {
                // No record has this id (or the id is not a number). The page used to fail on a
                // null here; the record may have been removed or replaced by a newer version.
                recordUnavailableKey = "prevention.unreadable.recordNotFound";
            }
        } catch (io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException unavailable) {
            PreventionData.logUnreadable("prevention record popup", demographic_no);
            recordUnavailableKey = "prevention.unreadable.record";
        }
        if (recordUnavailableKey != null) {
%>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <title><fmt:message key="oscarprevention.index.oscarpreventiontitre"/></title>
</head>
<body>
<div class="prevention-unreadable" role="alert"
     style="color:#842029; background:#f8d7da; border:1px solid #f5c2c7; padding:10px 14px; margin:12px; font-family:sans-serif;"><fmt:message key="<%= recordUnavailableKey %>"/></div>
</body>
</html>
<%
            return;
        }

        prevDate = (String) existingPrevention.get("preventionDate");
        prevDate = partialDateDao.getDatePartial(prevDate, PartialDate.PREVENTION, Integer.parseInt(id), PartialDate.PREVENTION_PREVENTIONDATE);

        providerName = (String) existingPrevention.get("providerName");
        provider = (String) existingPrevention.get("provider_no");
        creatorProviderNo = (String) existingPrevention.get("creator");

        if (existingPrevention.get("refused") != null) {
            completed = (String) existingPrevention.get("refused");
        }
        if (existingPrevention.get("never") != null && ((String) existingPrevention.get("never")).equals("1")) {
            never = true;
        }
        nextDate = (String) existingPrevention.get("next_date");
        if (nextDate == null || nextDate.equalsIgnoreCase("null") || nextDate.equals("0000-00-00")) {
            nextDate = "";
        }
        summary = (String) existingPrevention.get("summary");
        extraData = PreventionData.getPreventionKeyValues(id);
        lot = (String) extraData.get("lot");
        expiryDate = (String) extraData.get("expiryDate");
        CaseManagementManager cmm = (CaseManagementManager) SpringUtils.getBean(CaseManagementManager.class);
        List<CaseManagementNoteLink> cml = cmm.getLinkByTableId(CaseManagementNoteLink.PREVENTIONS, Long.valueOf(id));
        hasImportExtra = (cml.size() > 0);
        snomedId = (String) existingPrevention.get("snomedId");

    }

    String prevention = request.getParameter("prevention");
    if (existingPrevention != null) {
        prevention = (String) existingPrevention.get("preventionType");
    }

    String prevResultDesc = request.getParameter("prevResultDesc");

    String addByLotNbr = request.getParameter("lotNumber");
    boolean lotLookup = existingPrevention == null && StringUtils.isNotBlank(addByLotNbr);
    boolean foundByLotNumber = lotLookup
            || (existingPrevention == null && StringUtils.isNotEmpty(request.getParameter("search")));
    PreventionDisplayConfig pdc = PreventionDisplayConfig.getInstance();
    CVCImmunization brandName = null;
    if (foundByLotNumber) {
        String brandCode = request.getParameter("brandSnomedId");
        if (lotLookup) {
            CVCMedicationLotNumber medLot = cvcManager.findByLotNumber(loggedInInfo, addByLotNbr);
            if (medLot != null && medLot.getExpiryDate() != null) {
                expiryDate = medLot.expiryDay().toString();
            }
            brandCode = medLot == null || medLot.getMedication() == null
                    ? null : medLot.getMedication().getSnomedCode();
        }
        if (StringUtils.isNotBlank(brandCode)) {
            brandName = cvcManager.getBrandNameImmunizationBySnomedCode(loggedInInfo, brandCode);
        }
        // An imported lot may have a brand but no parent in the clinic's catalogue.
        CVCImmunization generic = null;
        if (brandName != null) {
            String parentCode = brandName.isGeneric() ? brandName.getSnomedConceptId() : brandName.getParentConceptId();
            if (StringUtils.isNotBlank(parentCode) && (lotLookup || parentCode.equals(snomedId))) {
                generic = brandName.isGeneric() ? brandName
                        : cvcManager.getBrandNameImmunizationBySnomedCode(loggedInInfo, parentCode);
            }
        }
        if (generic == null || StringUtils.isBlank(generic.getSnomedConceptId())) {
%>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head><title><fmt:message key="oscarprevention.index.oscarpreventiontitre"/></title></head>
<body><p role="alert"><fmt:message key="prevention.cvc.selectionUnavailable"/></p></body>
</html>
<%
            return;
        }
        // Without brand choices there is no client-side lot selector to populate the manual field.
        if (lotLookup) {
            lot = addByLotNbr;
        }
        snomedId = generic.getSnomedConceptId();
        prevention = generic.getPicklistName();
        Map<String, String> selected = pdc.getPrevention(prevention);
        // A preferred generic can represent several configured types. Use
        // its resolved add type below instead of taking the first mapping.
        if (selected == null || !selected.containsKey("addType") || !snomedId.equals(selected.get("snomedConceptCode"))) {
            CVCMapping mapping = cvcMappingDao.findBySnomedId(snomedId);
            if (mapping != null) {
                prevention = mapping.getOscarName();
            }
        }
    }

    // Resolve after the lot and catalogue lookups, which can return an
    // imported mapping under its retired OSCAR name.
    prevention = PreventionTypeAliases.current(prevention);
    // For new doses use the preferred vaccine's label and form, but submit
    // the configured type. Direct links may still supply the picklist label.
    HashMap<String, String> prevHash = pdc.getPrevention(prevention);
    String displayName = prevention;
    if (existingPrevention == null && prevHash != null) {
        String preferredName = pdc.preferredName(prevention);
        // A chart link can select one of several names for this code. Only
        // show it when the catalogue confirms both the type and the code.
        String requestedLabel = request.getParameter("vaccineLabel");
        if (!foundByLotNumber && pdc.isOffered(requestedLabel)
                && prevention.equals(pdc.confirmedType(requestedLabel, snomedId))) {
            preferredName = requestedLabel;
        }
        HashMap<String, String> preferred = pdc.getPrevention(preferredName);
        String preferredCode = preferred == null ? null : preferred.get("snomedConceptCode");
        if (StringUtils.isBlank(snomedId)) {
            snomedId = preferredCode;
        }
        if (StringUtils.isNotBlank(preferredCode) && preferredCode.equals(snomedId)) {
            displayName = preferredName;
            prevention = prevHash.getOrDefault("addType", prevention);
            prevHash = preferred;
        }
    }
    PreventionsLotNrsDao PreventionsLotNrsDao = (PreventionsLotNrsDao) SpringUtils.getBean(PreventionsLotNrsDao.class);
    List<String> lotNrList = PreventionsLotNrsDao.findLotNrs(prevention, false);

    boolean isCvc = snomedId != null;

    String layoutType = "default";
    if (prevHash != null) {
        layoutType = prevHash.get("layout");
        if (layoutType == null) {
            layoutType = "default";
        }
    }

    List<Map<String, String>> providers = ProviderData.getProviderList();
    List<Map<String, String>> allProviders = ProviderData.getProviderListOfAllTypes(true);

    //because inactive providers can be the original providers for an entry, the next two blocks checks if that's the case
    //and if so, dynamically adds the inactive original providers into the providers List for later use when constructing the GUI while continuing to exclude other inactive providers
    Boolean providerFoundInActiveList = false;
    for (int i = 0; i < providers.size(); i++) {
        Map<String, String> h = providers.get(i);
        if (h.get("providerNo").equals(provider)) {
            providerFoundInActiveList = true;
        }
    }

    //the below block is skipped if providers == -1 because we do NOT need to add this providers because -1 is used to mean "other", that is, a person outside the scope of this OSCAR
    //the issue that happens if -1 is added is that there usually is a system providers with -1 as the provider_no, resulting in this system account appearing to be the providers for a particular prevention
    //TODO: writer recommends that eventually -1 is not set as the provider_no
    if (!providerFoundInActiveList && !"-1".equals(provider)) {
        for (int i = 0; i < allProviders.size() && !providerFoundInActiveList; i++) {
            Map<String, String> h = allProviders.get(i);
            if (h.get("providerNo").equals(provider)) {
                providers.add(h);
                providerFoundInActiveList = true;
            }
        }
    }

    //Ensuring creator information is found/set. Note, the original creator can be inactive, so should iterate over allProviders list
    //the creatorProvider was deliberately not mixed into the providers List the same was the providers was, because the creatorProvider is only relevant here
    if (creatorProviderNo == "") {
        creatorProviderNo = provider;
    }
    for (int i = 0; i < allProviders.size(); i++) {
        Map<String, String> h = allProviders.get(i);
        if (h.get("providerNo").equals(creatorProviderNo)) {
            creatorName = h.get("lastName") + " " + h.get("firstName");
        }
    }

    //calc age at time of prevention
    Date dob = PreventionData.getDemographicDateOfBirth(LoggedInInfo.getLoggedInInfoFromSession(request), Integer.valueOf(demographic_no));
    Date dateOfPrev = parseDate(prevDate);
    String age = "";
    if (dateOfPrev != null) {
        age = UtilDateUtilities.calcAgeAtDate(dob, dateOfPrev);
    }
    DemographicData demoData = new DemographicData();
    String[] demoInfo = demoData.getNameAgeSexArray(LoggedInInfo.getLoggedInInfoFromSession(request), Integer.valueOf(demographic_no));
    String nameage = demoInfo[0] + ", " + demoInfo[1] + " " + demoInfo[2] + " " + age;
    HashMap<String, String> genders = new HashMap<String, String>();
    genders.put("M", "Male");
    genders.put("F", "Female");
    genders.put("U", "Unknown");

    String pBrand = request.getParameter("brandName");
    if (pBrand == null) pBrand = "";
    String pDIN = request.getParameter("din");
    if (pDIN == null) pDIN = "";
    String pDose = request.getParameter("dose");
    if (pDose == null) pDose = "";
    String pRoute = request.getParameter("route");
    if (pRoute == null) pRoute = "";
    String pUnit = request.getParameter("doseUnit");
    if (pUnit == null) pUnit = "";
    String pMaker = request.getParameter("manufacture");
    if (pMaker == null) pMaker = "";

%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>
            <fmt:message key="oscarprevention.index.oscarpreventiontitre"/>
        </title><!--I18n-->

        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/rx-input-validation.js"></script>
        <fmt:message key="WriteScript.doseNotation" var="preventionDoseNotation"/>

        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>



        <SCRIPT LANGUAGE="JavaScript">

            var isCvc = <%=isCvc%>;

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

            // The "next date" fieldset, its "never warn" checkbox and the legend that
            // toggles them all live inside the prevHash != null branch, so a request whose
            // prevention type does not resolve renders "prevention not found" and none of
            // them.
            //
            // disableifchecked is the one #3732 was reported on: body onload calls it on
            // every load, including that page, where getElementById returns null and the
            // handler threw before the user touched anything.
            //
            // showHideNextDate cannot be reached on that page at all -- its only caller is
            // the legend's onclick, which is not rendered there. Its guards are defensive:
            // they keep a future caller, or a layout that renders the legend without the
            // fieldset, from reintroducing the same class of failure.
            function showHideNextDate(id, nextDate, neverWarn) {
                var container = document.getElementById(id);
                if (!container) {
                    return;
                }
                if (container.style.display == 'none') {
                    showItem(id);
                } else {
                    hideItem(id);
                    var nextDateField = document.getElementById(nextDate);
                    if (nextDateField) {
                        nextDateField.value = "";
                    }
                    var neverWarnBox = document.getElementById(neverWarn);
                    if (neverWarnBox) {
                        neverWarnBox.checked = false;
                    }
                }
            }

            function disableifchecked(ele, nextDate) {
                var nextDateField = document.getElementById(nextDate);
                if (!nextDateField) {
                    return;
                }
                // The unresolved page has no "never warn" checkbox, so ele is null here;
                // that is the same as unchecked, so the next-date field stays enabled.
                nextDateField.disabled = !!(ele && ele.checked);
            }

        </SCRIPT>


        <script type="text/javascript">
            function hideExtraName(ele) {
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

        <script type="text/javascript">
            function updateLotNr(elem) {
                if (elem.options[elem.selectedIndex].value != -1) {
                    hideItem('lot');
                }
                //show "other" in drop-down
                else if (elem.options[elem.selectedIndex].value == -1) {
                    document.getElementById('lot').value = "";
                    showItem('lot');
                    document.getElementById('lot').focus();
                }
            }
        </script>
        <script type="text/javascript">
            function hideLotDrop(elem) {
                if (!elem) return; // The CVC layout uses cvcLot instead of lotDrop.
                var bFound = 0;
                var LotNr = document.getElementById('lot').value;
                var summary = document.getElementById('summary');
                //existing prevention record
                if (typeof (summary) != 'undefined' && summary != null) {
                    if (LotNr.length == 0) {
                        if (elem.options[0].value != -1) //table exists
                        {
                            elem.options[elem.options.length - 1].selected = true;
                            return;
                        } else {
                            hideItem('lotDrop');
                            showItem('lot');
                            return;
                        }
                    }
                }
                if (LotNr.length > 0) {
                    for (var i = 0; i < elem.length; i++) {
                        if (elem.options[i].value == LotNr) {
                            bFound = 1;
                            break;
                        }
                    }
                }
                if (elem.options[0].value == -1)
                    //no preventionslotnrs table
                {
                    hideItem('lotDrop');
                    showItem('lot');
                }
                // not in drop-down
                else if (!bFound && LotNr.length > 0) {
                    elem.options[elem.options.length - 1].selected = true;
                }
                //exists in dd
                else if (elem.options[elem.selectedIndex].value != -1) {
                    hideItem('lot');
                }
            }


            var warnOnWindowClose = true;

            function copyLot() {
                var cvcNameEl = document.getElementById('cvcName');
                var selectedOption = cvcNameEl ? cvcNameEl.options[cvcNameEl.selectedIndex] : null;
                var cvcNameVal = selectedOption ? selectedOption.value : undefined;
                var cvcLot = document.getElementById('cvcLot');
                if (cvcNameVal !== undefined && cvcNameVal !== '-1') {
                    document.getElementById('name').value = selectedOption.text;
                    if (cvcLot && cvcLot.style.display !== 'none') {
                        document.getElementById('lot').value = cvcLot.value;
                    }
                }
            }

            function cancelCloseWarning() {
                warnOnWindowClose = false;
            }

            window.onbeforeunload = displayCloseWarning;

            function displayCloseWarning() {
                if (warnOnWindowClose) {
                    return 'Are you sure you want to close this window?';
                }
            }


            function escapeHtml(unsafe1) {
                var unsafe = String(unsafe1);
                return unsafe
                    .replace(/&/g, "&amp;")
                    .replace(/</g, "&lt;")
                    .replace(/>/g, "&gt;")
                    .replace(/"/g, "&quot;")
                    .replace(/'/g, "&#039;");
            }

            var lookupExpiry = '';
            var cvcLookupSequence = 0;

            function changeCVCName(source) {
                var cvcName = document.getElementById('cvcName');
                // A lot-number lookup can resolve to a generic with no brand picker.
                // Check its known expiry even while waiting for (or without) a lot list.
                const expiryField = document.getElementById('expiryDate');
                lookupExpiry = source === 'lookup' && expiryField ? expiryField.defaultValue : '';
                if (!cvcName) {
                    checkCvcLots();
                    return;
                }
                var lookupSequence = ++cvcLookupSequence;
                document.getElementById('cvcLotWarning').hidden = true;

                var snomedId = cvcName.value;
                var lot = document.getElementById('lot');
                var cvcLot = document.getElementById('cvcLot');
                var unknownName = document.getElementById('unknownName');
                var name = document.getElementById('name');

                if (snomedId == "-1") {
                    if (!source) {
                        lot.value = '';
                        expiryField.value = '';
                    }
                    lot.style.display = '';
                    cvcLot.style.display = 'none';
                    checkCvcLots();
                    if (unknownName) unknownName.style.display = '';
                } else if (snomedId == "0") {
                    if (name) name.style.display = '';
                } else {
                    if (unknownName) unknownName.style.display = 'none';
                    // Capture restoration state for this request. A later vaccine change must
                    // neither reuse the previous vaccine's lot nor consume its pending response.
                    const initialLot = source ? lot.defaultValue : '';
                    lot.value = initialLot;
                    expiryField.value = source ? expiryField.defaultValue : '';
                    cvcLot.style.display = 'none';
                    cvcLot.innerHTML = '';
                    lot.style.display = '';
                    checkCvcLots();
                    var formData = new URLSearchParams();
                    formData.append('method', 'getLotNumberAndExpiryDates');
                    formData.append('snomedConceptId', snomedId);
                    fetch('<%=request.getContextPath()%>/cvc', {
                        method: 'POST',
                        headers: {'Content-Type': 'application/x-www-form-urlencoded',
                            'X-Requested-With': 'XMLHttpRequest',
                            'CSRF-TOKEN': (document.querySelector('input[name="CSRF-TOKEN"]') || {}).value || ''},
                        body: formData.toString()
                    })
                    .then(function(response) {
                        if (!response.ok) throw new Error('Vaccine lot lookup failed: HTTP ' + response.status);
                        return response.json();
                    })
                    .then(function(data) {
                        if (lookupSequence !== cvcLookupSequence) return;
                        if (data != null && Array.isArray(data) && data.length > 0) {
                            lot.style.display = 'none';
                            cvcLot.style.display = '';
                            cvcLot.innerHTML = '';
                            cvcLot.appendChild(new Option('', ''));

                            for (var x = 0; x < data.length; x++) {
                                var item = data[x];
                                // Use the clinic's calendar day, not the browser's local time.
                                const output = item.expiryDate?.date || '';

                                var opt = document.createElement('option');
                                opt.value = item.lotNumber;
                                opt.setAttribute('expiryDate', output);
                                opt.text = item.lotNumber;

                                if (item.lotNumber === initialLot) {
                                    opt.selected = true;
                                    if (source === 'edit') opt.dataset.recorded = 'true';
                                }
                                cvcLot.appendChild(opt);
                            }
                            if (initialLot && cvcLot.value !== initialLot) {
                                // A recorded historical lot can disappear from the refreshed
                                // catalogue. Keep its stored value instead of erasing it on save.
                                cvcLot.style.display = 'none';
                                lot.style.display = '';
                            } else {
                                updateCvcLot();
                            }
                        } else {
                            cvcLot.style.display = 'none';
                            cvcLot.innerHTML = '';
                            lot.style.display = '';
                        }
                    }).catch(function(error) {
                        if (lookupSequence !== cvcLookupSequence) return;
                        cvcLot.style.display = 'none';
                        cvcLot.innerHTML = '';
                        lot.style.display = '';
                        console.error(error.message);
                    });
                }
            }

            function updateManualCvcLot() {
                if (!lookupExpiry) return;
                const lot = document.getElementById('lot');
                document.getElementById('expiryDate').value = lot.value.trim() === lot.defaultValue.trim() ? lookupExpiry : '';
                checkCvcLots();
            }

            function updateCvcLot() {
                var cvcLot = document.getElementById('cvcLot');
                var selected = cvcLot ? cvcLot.options[cvcLot.selectedIndex] : null;
                const field = document.getElementById('expiryDate');
                // Re-selecting the recorded lot must not replace its expiry after a catalogue correction.
                field.value = selected?.dataset.recorded ? field.defaultValue : (selected?.getAttribute('expiryDate') || '');
                checkCvcLots();
            }

            function checkCvcLots() {
                const picker = document.getElementById('cvcLot');
                if (!picker) return true;
                const date = document.getElementById('prevDate');
                const warning = document.getElementById('cvcLotWarning');
                if (picker.style.display === 'none') {
                    const lot = document.getElementById('lot');
                    warning.hidden = !(lookupExpiry && lot.value.trim() === lot.defaultValue.trim() && lookupExpiry < date.value);
                    return warning.hidden;
                }
                for (const option of picker.options) {
                    const expiry = option.getAttribute('expiryDate');
                    const unchanged = option.dataset.recorded && date.value === date.defaultValue;
                    // ISO dates sort chronologically. Blank and undated lots remain available.
                    option.disabled = !!expiry && expiry < date.value && !unchanged;
                    option.text = option.disabled ? option.value + ' (' + expiry + ')' : option.value;
                }
                // A date change or lot-number lookup can leave a disabled option selected.
                // Retain it visibly for correction rather than saving a different (or empty) lot.
                const valid = !picker.options[picker.selectedIndex]?.disabled;
                warning.hidden = valid;
                return valid;
            }

            function handleFormSubmission(event) {
                if (!validatePreventionDate()) return false;
                if (event.submitter?.name !== 'delete' && !checkCvcLots()) {
                    const picker = document.getElementById('cvcLot');
                    (picker.style.display === 'none' ? document.getElementById('lot') : picker).focus();
                    return false;
                }
                copyLot();
                cancelCloseWarning();
                return true;
            }

            function validatePreventionDate() {
                const prevDateInput = document.getElementById('prevDate');
                if (!prevDateInput.value) {
                    prevDateInput.setCustomValidity('Date is required');
                    return false;
                }
                prevDateInput.setCustomValidity('');
                return true;
            }

            <%
                if(foundByLotNumber) {
            %>
            document.addEventListener('DOMContentLoaded', function () {
                changeCVCName('lookup');
            });

            <%
                }
            %>


            <% if(existingPrevention != null && snomedId != null && existingPrevention.get("brandSnomedId") != null) { %>
            document.addEventListener('DOMContentLoaded', function () {
                var cvcName = document.getElementById('cvcName');
                if (cvcName) {
                    cvcName.value = '<carlos:encode value='<%= (String)existingPrevention.get("brandSnomedId") %>' context="javaScriptBlock"/>';
                    changeCVCName('edit');
                }
            });
            <% } %>


            function changeSite(el) {
                var val = el.options[el.selectedIndex].value;
                var locationDiv = document.getElementById('locationDiv');
                var location2 = document.getElementById('location2');
                if (val == 'Other') {
                    locationDiv.style.display = '';
                } else {
                    locationDiv.style.display = 'none';
                    location2.value = '';
                }
            }
        </script>
     </head>

    <body onload="disableifchecked(document.getElementById('neverWarn'),'nextDate');">

    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" style="background-color:silver;">
                <h2><fmt:message key="oscarprevention.index.oscarpreventiontitre"/></h2>
            </td>
            <td class="MainTableTopRowRightColumn" style="width: 100%; background-color:silver;">
                <table class="TopStatusBar" style="width: 100%">
                    <tr>
                        <td style="background-color:silver;">
                            <carlos:encode value='<%= nameage %>' context="html"/>
                        </td>
                        <td style="background-color:silver;">&nbsp;

                        </td>
                        <td style="text-align:right; background-color:silver;">
                            <%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    <div class="container-fluid px-2 py-1">
                <%

                    if (dhirEnabled && session.getAttribute("oneIdEmail") == null) {
                %>
                <div class="alert alert-danger">
                    <fmt:message key="oscarprevention.addpreventiondata.dhirWarning"/>
                </div>
                <% } %>

                <%
                    if (request.getAttribute("errors") != null) {
                        List<String> errorList = (List<String>) request.getAttribute("errors");
                %>
                <ul class="alert alert-danger"><%
                    for (String error : errorList) {
                %>
                    <li><carlos:encode value='<%= error %>' context="html"/>
                    </li>
                    <%
                        }
                    %></ul>
                <%
                    }

                %>

                <% if (prevHash == null) { %>
                <h3 class="alert alert-danger"><fmt:message key="oscarprevention.addpreventiondata.preventionNotFound"/></h3>
                <%} else { %>
                <% if ("-1".equals(completed)) { %>
                <div class="alert alert-warning" role="alert"><fmt:message key="prevention.statusUnknown"/></div>
                <% } %>
                <% if ("true".equals(prevHash.get("catalogueUncertain"))) { %>
                <div class="alert alert-warning"><fmt:message key="prevention.cvc.catalogueUncertain"/></div>
                <% } %>
                <form action="${pageContext.request.contextPath}/prevention/AddPrevention" method="post" onsubmit="return handleFormSubmission(event)">
                    <%-- Startup lot lookup runs before CSRFGuard's asynchronous form injection. --%>
                    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                    <%-- One rendering saves once (issue #4410): a double click or slow-response re-click
                         repeats this token and AddPrevention2Action answers the repeat from the first save. --%>
                    <input type="hidden" name="<%= PreventionSubmissionGuard.PARAMETER %>" value="<carlos:encode value='<%= PreventionSubmissionGuard.issue(session, demographic_no, id) %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="prevention" value="<carlos:encode value='<%= prevention != null ? prevention : "" %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="demographic_no" value="<carlos:encode value='<%= demographic_no != null ? demographic_no : "" %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="providerNo" value="<carlos:encode value='<%= provider != null ? provider : "" %>' context="htmlAttribute"/>"/>
                    <%if (snomedId != null) {%>
                    <input type="hidden" name="snomedId" value="<carlos:encode value='<%= snomedId != null ? snomedId : "" %>' context="htmlAttribute"/>"/>
                    <%} %>
                    <% if (id != null) { %>
                    <input type="hidden" name="id" value="<carlos:encode value='<%= id != null ? id : "" %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="layoutType" value="<carlos:encode value='<%= layoutType != null ? layoutType : "" %>' context="htmlAttribute"/>"/>

                    <div class="prevention">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.summary"/></legend>
                            <%-- Derived display text is not an input to AddPrevention. Reposting its
                                 multiline Location: label also triggers response-splitting WAF rules. --%>
                            <label for="summary" class="visually-hidden"><fmt:message key="oscarprevention.addpreventiondata.summary"/></label>
                            <textarea class="form-control form-control-sm" id="summary" readonly><carlos:encode value='<%= summary != null ? summary : "" %>' context="html"/></textarea>

                        </fieldset>
                    </div>
                    <% } %>
                    <%
                        // A date box cannot hold a date known only to its year or month, and the form needs a
                        // full date. Show the recorded date beside the box, and start the comments with a note
                        // that says so, where the user sees it and can take it out when the day is known. A day
                        // typed only to satisfy the box would otherwise read as the exact date.
                        String comments = extraData.get("comments");
                        boolean partialDate = existingPrevention != null && prevDate != null
                                && prevDate.matches("\\d{4}(-\\d{2})?");
                        if (partialDate) {
                            pageContext.setAttribute("recordedDate", prevDate);
                            pageContext.setAttribute("recordedDateNoteKey", "oscarprevention.addpreventiondata."
                                    + (prevDate.length() == 4 ? "recordedYearNote" : "recordedMonthNote"));
                    %>
                    <fmt:message key="${recordedDateNoteKey}" var="recordedDateNote"><fmt:param value="${recordedDate}"/></fmt:message>
                    <fmt:message key="oscarprevention.addpreventiondata.recordedDate" var="recordedDateHint"><fmt:param value="${recordedDate}"/></fmt:message>
                    <%
                            String note = (String) pageContext.getAttribute("recordedDateNote");
                            comments = StringUtils.isBlank(comments) ? note : comments + "\n" + note;
                        }
                    %>
                    <fmt:message key="oscarprevention.addpreventiondata.comments" var="commentsLabel"/>
                    <%if (layoutType.equals("injection")) {%>
                    <div class="prevention">
                    <div class="row g-2">
                    <div class="col-md-5">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.prevention"/> <carlos:encode value='<%= displayName %>' context="html"/>
                            </legend>
                            <div>
                                <input name="given" type="radio" class="form-check-input" value="given"      <%=checked(completed,"0")%>
                                       onclick="document.getElementById('providerDrop').value='<%=LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo() %>';hideExtraName(document.getElementById('providerDrop'))"><fmt:message key="oscarprevention.addpreventiondata.completed"/></input>
                                <br/>
                                <input name="given" type="radio" class="form-check-input" value="given_ext"  <%=checked(completed,"3")%>
                                       onclick="document.getElementById('providerDrop').value='-1';hideExtraName(document.getElementById('providerDrop'))"><fmt:message key="oscarprevention.addpreventiondata.completedexternally"/></input><br/>
                                <input name="given" type="radio" class="form-check-input"
                                       value="refused"    <%=checked(completed,"1")%>><fmt:message key="oscarprevention.addpreventiondata.refused"/></input><br/>
                                <input name="given" type="radio" class="form-check-input" value="ineligible" <%=checked(completed,"2")%>><fmt:message key="oscarprevention.addpreventiondata.ineligible"/></input>
                            </div>
                            <div>&nbsp;</div>
                            <div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="prevDate" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.date"/></label></div>
                                    <div class="col-sm-8"><input type="date" class="form-control form-control-sm" name="prevDate"
                                                                                          id="prevDate" oninput="checkCvcLots()" onchange="checkCvcLots()"
                                                                                          value="<carlos:encode value='<%= prevDate != null && prevDate.length() >= 10 ? prevDate.substring(0, 10) : (prevDate != null ? prevDate : "") %>' context="htmlAttribute"/>"
                                                                                          required<% if (partialDate) { %> aria-describedby="recordedDate"<% } %>>
                                    <% if (partialDate) { %><div id="recordedDate" class="form-text">${carlos:forHtmlContent(recordedDateHint)}</div><% } %></div>
                                </div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="provider" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.provider"/></label></div>
                                    <div class="col-sm-8"><input type="text" class="form-control form-control-sm"
                                                                                              name="providerName"
                                                                                              id="providerName"
                                                                                              value="<carlos:encode value='<%= providerName != null ? providerName : "" %>' context="htmlAttribute"/>"/>
                                <select onchange="javascript:hideExtraName(this);" class="form-select form-select-sm" id="providerDrop" name="provider">
                                    <%
                                        for (int i = 0; i < providers.size(); i++) {
                                            Map<String, String> h = providers.get(i);
                                    %>
                                    <option value="<carlos:encode value='<%= h.get("providerNo") %>' context="htmlAttribute"/>" <%= (h.get("providerNo").equals(provider) ? " selected" : "") %>><carlos:encode value='<%= h.get("lastName") + " " + h.get("firstName") %>' context="html"/>
                                    </option>
                                    <%}%>
                                    <option value="-1" <%= ("-1".equals(provider) ? " selected" : "") %> ><fmt:message key="oscarprevention.addpreventiondata.other"/></option>
                                </select></div>
                                </div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="creator" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.creator"/></label></div>
                                    <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="creator"
                                                                                            value="<carlos:encode value='<%= creatorName != null ? creatorName : "" %>' context="htmlAttribute"/>"
                                                                                            readonly/></div>
                                </div>
                            </div>
                        </fieldset>
                    </div><!-- end col-md-5 -->
                    <div class="col-md-7">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.resultat"/></legend>

                            <%
                                if (snomedId != null) {
                                    List<CVCImmunization> tnList = cvcManager.getImmunizationsByParent(snomedId);
                                    if (tnList != null && tnList.size() > 0) {
                            %>

                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="cvcName" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.tradename"/></label></div>
                                <div class="col-sm-8">
                            <select id="cvcName" name="cvcName" class="form-select form-select-sm" onChange="changeCVCName()">
                                <option value="-1"><fmt:message key="oscarprevention.addpreventiondata.selectbelow"/></option>
                                <%
                                    //get the tradenames associated with this generic
                                    for (CVCImmunization tn : tnList) {
                                        String selected = "";
                                        if (existingPrevention != null) {
                                            String brandSnomedId = (String) existingPrevention.get("brandSnomedId");
                                            if (brandSnomedId != null && brandSnomedId.equals(tn.getSnomedConceptId())) {
                                                selected = "selected=\"selected\"";
                                            }
                                        }
                                        if (foundByLotNumber && brandName != null) {
                                            String brandSnomedId = brandName.getSnomedConceptId();
                                            if (brandSnomedId != null && brandSnomedId.equals(tn.getSnomedConceptId())) {
                                                selected = "selected=\"selected\"";
                                            }
                                        }
                                %>
                                <option value="<carlos:encode value='<%= tn.getSnomedConceptId() %>' context="htmlAttribute"/>" <%=selected%>><carlos:encode value='<%= tn.getDisplayName() %>' context="html"/>
                                </option>
                                <%
                                    }
                                %>

                            </select>
                                </div>
                            </div>

                            <span id="unknownName" style="display:block">
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="name" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.name"/></label></div>
                                <div class="col-sm-8"><input
                                    type="text" class="form-control form-control-sm" id="name" name="name"
                                    value="<carlos:encode value='<%= !pBrand.isEmpty() ? pBrand : java.util.Objects.toString(extraData.get("name"), "") %>' context="htmlAttribute"/>"/></div>
                            </div></span>
                            <%

                            } else {
                            %>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="name" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.name"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="name" name="name"
                                                                      value="<carlos:encode value='<%= !pBrand.isEmpty() ? pBrand : java.util.Objects.toString(extraData.get("name"), "") %>' context="htmlAttribute"/>"/></div>
                            </div>
                            <%
                            }

                        } else {
                        %>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="name" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.name"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="name" name="name"
                                                                  value="<carlos:encode value='<%= !pBrand.isEmpty() ? pBrand : java.util.Objects.toString(extraData.get("name"), "") %>' context="htmlAttribute"/>"/></div>
                            </div>

                            <% } %>

                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="location" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.location"/></label></div>
                                <div class="col-sm-8">
                            <select name="location" id="location" class="form-select form-select-sm" onChange="changeSite(this)">
                                <option value=""></option>
                                <%
                                    String locationSelected = " selected=\"selected\" ";
                                %>
                                <option value="Superior Deltoid Lt" <%="Superior Deltoid Lt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Superior Deltoid Lt
                                </option>
                                <option value="Inferior Deltoid Lt" <%="Inferior Deltoid Lt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Inferior Deltoid Lt
                                </option>
                                <option value="Anterolateral Thigh Lt" <%="Anterolateral Thigh Lt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Anterolateral Thigh Lt
                                </option>
                                <option value="Gluteal Lt" <%="Gluteal Lt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Gluteal Lt
                                </option>
                                <option value="Superior Deltoid Rt" <%="Superior Deltoid Rt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Superior Deltoid Rt
                                </option>
                                <option value="Inferior Deltoid Rt" <%="Inferior Deltoid Rt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Inferior Deltoid Rt
                                </option>
                                <option value="Anterolateral Thigh Rt" <%="Anterolateral Thigh Rt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Anterolateral Thigh Rt
                                </option>
                                <option value="Gluteal Rt" <%="Gluteal Rt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Gluteal Rt
                                </option>
                                <option value="Arm Lt" <%="Arm Lt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Arm Lt
                                </option>
                                <option value="Arm Rt" <%="Arm Rt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Arm Rt
                                </option>
                                <option value="Unknown" <%="Unknown".equals(str((extraData.get("location")), "")) || extraData.get("location") == null ? locationSelected : "" %>>
                                    Unknown
                                </option>
                                <option value="Mouth" <%="Mouth".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Mouth
                                </option>
                                <option value="Deltoid Lt" <%="Deltoid Lt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Deltoid Lt
                                </option>
                                <option value="Deltoid Rt" <%="Deltoid Rt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Deltoid Rt
                                </option>
                                <option value="Naris Lt" <%="Naris Lt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Naris Lt
                                </option>
                                <option value="Naris Rt" <%="Naris Rt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Naris Rt
                                </option>
                                <option value="Forearm Lt" <%="Forearm Lt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Forearm Lt
                                </option>
                                <option value="Forearm Rt" <%="Forearm Rt".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Forearm Rt
                                </option>
                                <option value="Other" <%="Other".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Other
                                </option>
                                <option value="Nares (Lt and Rt)" <%="Nares (Lt and Rt)".equals(str((extraData.get("location")), "")) ? locationSelected : "" %>>
                                    Nares (Lt and Rt)
                                </option>

                            </select>
                                </div>
                            </div>

                            <%
                                String locationDisplay = "none";
                                if ("Other".equals(str(extraData.get("location"), ""))) {
                                    locationDisplay = "block";
                                }
                            %>
                            <div id="locationDiv" style="display:<%=locationDisplay%>">
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="location2" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.specifyLocation"/></label></div>
                                    <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="location2" id="location2"
                                       value="<%=str((extraData.get("location2")),"")%>"/></div>
                                </div>
                            </div>

                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="route" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.route"/></label></div>
                                <div class="col-sm-8">
                            <select name="route" id="route" class="form-select form-select-sm">
                                <option value=""></option>
                                <%
                                    String routeSelected = " selected=\"selected\" ";
                                    // The stored route, else the brand picker's, as the form's code in any
                                    // letter case (SQ is SC, Intranasal is IN). A route with no code here is
                                    // listed as given below, so it is never shown blank and lost (#5432).
                                    String storedRoute = extraData.get("route");
                                    String route = PreventionFormCodes.routeCode(storedRoute != null ? storedRoute : pRoute);
                                %>
                                <option value="ID" <%="ID".equals(route) ? routeSelected : "" %>>
                                    Intradermal: ID
                                </option>
                                <option value="IM" <%="IM".equals(route) ? routeSelected : "" %>>
                                    Intramuscular: IM
                                </option>
                                <option value="IN" <%="IN".equals(route) ? routeSelected : "" %>>
                                    Intranasal: IN
                                </option>
                                <option value="IV" <%="IV".equals(route) ? routeSelected : "" %>>
                                    Intravenous: IV
                                </option>
                                <option value="PO" <%="PO".equals(route) ? routeSelected : "" %>>
                                    Oral: PO
                                </option>
                                <option value="SC" <%="SC".equals(route) ? routeSelected : "" %>>
                                    Subcutaneous: SC
                                </option>
                                <% if (!route.isEmpty() && !PreventionFormCodes.isOfferedRoute(route)) { %>
                                <option value="<carlos:encode value='<%= route %>' context='htmlAttribute'/>" selected="selected"><carlos:encode value='<%= route %>'/></option>
                                <% } %>
                            </select>
                                </div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="din" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.din"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="din" id="din" value="<carlos:encode value='<%= java.util.Objects.toString(extraData.get("din"), pDIN) %>' context="htmlAttribute"/>"/></div>
                            </div>
                            <%
                                String dose = Objects.toString(extraData.get("dose"), "");
                                // Initial edits use stored text; a refused submission retains the entered values.
                                boolean hasSubmittedDose = request.getParameter("dose") != null;
                                String d1 = (existingPrevention == null || hasSubmittedDose) ? pDose : dose;
                                // The brand picker's unit as the form's own (VIAL is vial, DOSE is dose).
                                String d2 = (existingPrevention == null || hasSubmittedDose) ? PreventionFormCodes.doseUnitCode(pUnit) : "";
                                String[] doseParts = dose.split(" ", -1);
                                if (!hasSubmittedDose && doseParts.length == 2
                                        && doseParts[0].matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)")) {
                                    String unit = PreventionFormCodes.doseUnitCode(doseParts[1]);
                                    // Splitting must reconstruct the exact stored text on an unchanged save.
                                    if (PreventionFormCodes.isOfferedDoseUnit(unit)
                                            && dose.equals(doseParts[0] + " " + unit)) {
                                        d1 = doseParts[0];
                                        d2 = unit;
                                    }
                                }

                                // mL is only the default for a new record that names no unit. An existing
                                // record's blank dose stays blank: saving the edit must not store "mL" for it.
                                if (existingPrevention == null && "".equals(dose) && "".equals(d2)) {
                                    d2 = "mL";
                                }
                            %>

                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="dose" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.dose"/></label></div>
                                <div class="col-sm-8"><textarea class="form-control form-control-sm" name="dose" id="dose" rows="1"
                                    oninput="RxInputValidation.showDoseNotation(this, 'preventionDoseNotation')">
<carlos:encode value='<%= d1 %>'/></textarea><span id="preventionDoseNotation" role="status" data-message="${carlos:forHtmlAttribute(preventionDoseNotation)}"></span></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="doseUnit" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.doseunit"/></label></div>
                                <div class="col-sm-8">
                            <select name="doseUnit" class="form-select form-select-sm">
                                <option value="" <%="".equals(d2) ? "selected=\"selected\" " : "" %>></option>
                                <option value="mL" <%="mL".equals(d2) ? "selected=\"selected\" " : "" %>>mL</option>
                                <option value="mg" <%="mg".equals(d2) ? "selected=\"selected\" " : "" %>>mg</option>
                                <option value="g" <%="g".equals(d2) ? "selected=\"selected\" " : "" %>>g</option>
                                <option value="capsule" <%="capsule".equals(d2) ? "selected=\"selected\" " : "" %>>
                                    capsule
                                </option>
                                <option value="vial" <%="vial".equals(d2) ? "selected=\"selected\" " : "" %>>vial
                                </option>
                                <option value="dose" <%="dose".equals(d2) ? "selected=\"selected\" " : "" %>>dose</option>
                                <% if (!d2.isEmpty() && !PreventionFormCodes.isOfferedDoseUnit(d2)) { %>
                                <option value="<carlos:encode value='<%= d2 %>' context='htmlAttribute'/>" selected="selected"><carlos:encode value='<%= d2 %>'/></option>
                                <% } %>

                            </select>
                                </div>
                            </div>
                            <%if (!isCvc) { %>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="lot" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.lot"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="lot" id="lot"
                                                                 value="<%=str(lot,"")%>"/>
                            <select onchange="javascript:updateLotNr(this);" class="form-select form-select-sm" id="lotDrop" name="lotItem">
                                <%
                                    for (String lotnr : lotNrList) {
                                %>
                                <option value="<carlos:encode value='<%= lotnr %>' context="htmlAttribute"/>" <%= (lotnr.equals(lot) ? " selected" : "") %>><carlos:encode value='<%= lotnr %>' context="html"/>
                                </option>
                                <%}%>
                                <option value="-1"><fmt:message key="oscarprevention.addpreventiondata.other"/></option>
                            </select></div>
                            </div>
                            <%} else { %>
                            <div id="cvcLotDiv">
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="cvcLot" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.lot"/></label></div>
                                    <div class="col-sm-8">
                                <input type="text" class="form-control form-control-sm" name="lot" id="lot" value="<%=str(lot,"")%>" style="display:block"
                                       aria-describedby="cvcLotWarning" oninput="updateManualCvcLot()"/>

                                <select onchange="javascript:updateCvcLot();" class="form-select form-select-sm" id="cvcLot" name="cvcLot"
                                        aria-describedby="cvcLotWarning" style="display:none;">
                                </select>
                                <div id="cvcLotWarning" role="alert" class="text-danger" hidden><fmt:message key="prevention.cvc.lotExpired"/></div>
                                    </div>
                                </div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="expiryDate" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.expirydate"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="expiryDate"
                                                                                id="expiryDate"
                                                                                value="<%=str(expiryDate,"")%>"/></div>
                            </div>
                            <% } %>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="manufacture" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.manufacture"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="manufacture"
                                                                                 id="manufacture"
                                                                                 value="<carlos:encode value='<%= java.util.Objects.toString(extraData.get("manufacture"), pMaker) %>' context="htmlAttribute"/>"/></div>
                            </div>
                        </fieldset>
                    </div><!-- end col-md-7 -->
                    </div><!-- end row g-2 -->
                    <div class="row g-2 mt-1">
                    <div class="col-12">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.comments"/></legend>
                            <textarea class="form-control form-control-sm" name="comments" aria-label="${carlos:forHtmlAttribute(commentsLabel)}"><%=str(comments, "")%></textarea>
                        </fieldset>
                    </div><!-- end col-12 -->
                    </div><!-- end row g-2 mt-1 -->
                    </div><!-- end prevention div -->
                    <script type="text/javascript">
                        hideExtraName(document.getElementById('providerDrop'));
                    </script>
                    <script type="text/javascript">
                        hideLotDrop(document.getElementById('lotDrop'));
                    </script>
                    <%} else if (layoutType.equals("h1n1")) {%>
                    <div class="prevention">
                    <div class="row g-2">
                    <div class="col-md-5">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.prevention"/> <carlos:encode value='<%= displayName %>' context="html"/>
                            </legend>
                            <div>
                                <input name="given" type="radio" class="form-check-input" value="given"      <%=checked(completed,"0")%>
                                       onclick="document.getElementById('providerDrop').value='<%=LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo() %>';hideExtraName(document.getElementById('providerDrop'))"><fmt:message key="oscarprevention.addpreventiondata.completed"/></input>
                                <br/>
                                <input name="given" type="radio" class="form-check-input" value="given_ext"  <%=checked(completed,"3")%>
                                       onclick="document.getElementById('providerDrop').value='-1';hideExtraName(document.getElementById('providerDrop'))"><fmt:message key="oscarprevention.addpreventiondata.completedexternally"/></input><br/>
                                <input name="given" type="radio" class="form-check-input"
                                       value="refused"    <%=checked(completed,"1")%>><fmt:message key="oscarprevention.addpreventiondata.refused"/></input><br/>
                                <input name="given" type="radio" class="form-check-input" value="ineligible" <%=checked(completed,"2")%>><fmt:message key="oscarprevention.addpreventiondata.ineligible"/></input>
                            </div>
                            <div>&nbsp;</div>
                            <div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="prevDate" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.date"/></label></div>
                                    <div class="col-sm-8"><input type="date" class="form-control form-control-sm" name="prevDate"
                                                                                          id="prevDate"
                                                                                          value="<carlos:encode value='<%= prevDate != null && prevDate.length() >= 10 ? prevDate.substring(0, 10) : (prevDate != null ? prevDate : "") %>' context="htmlAttribute"/>"
                                                                                          required<% if (partialDate) { %> aria-describedby="recordedDateH1n1"<% } %>>
                                    <% if (partialDate) { %><div id="recordedDateH1n1" class="form-text">${carlos:forHtmlContent(recordedDateHint)}</div><% } %></div>
                                </div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="provider" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.provider"/></label></div>
                                    <div class="col-sm-8"><input type="text" class="form-control form-control-sm"
                                                                                              name="providerName"
                                                                                              id="providerName"
                                                                                              value="<carlos:encode value='<%= providerName != null ? providerName : "" %>' context="htmlAttribute"/>"/>
                                <select onchange="javascript:hideExtraName(this);" class="form-select form-select-sm" id="providerDrop" name="provider">
                                    <%
                                        for (int i = 0; i < providers.size(); i++) {
                                            Map<String, String> h = providers.get(i);
                                    %>
                                    <option value="<carlos:encode value='<%= h.get("providerNo") %>' context="htmlAttribute"/>" <%= (h.get("providerNo").equals(provider) ? " selected" : "") %>><carlos:encode value='<%= h.get("lastName") + " " + h.get("firstName") %>' context="html"/>
                                    </option>
                                    <%}%>
                                    <option value="-1" <%= ("-1".equals(provider) ? " selected" : "") %> ><fmt:message key="oscarprevention.addpreventiondata.other"/></option>
                                </select></div>
                                </div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="creator" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.creator"/></label></div>
                                    <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="creator"
                                                                                            value="<carlos:encode value='<%= creatorName != null ? creatorName : "" %>' context="htmlAttribute"/>"
                                                                                            readonly/></div>
                                </div>
                            </div>
                        </fieldset>
                    </div><!-- end col-md-5 -->
                    <div class="col-md-7">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.resultat"/></legend>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="location" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.location"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="location"
                                                                           value="<%=str((extraData.get("location")),"")%>"/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="location2" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.otherlocation"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="location2"
                                                                                 value="<%=str((extraData.get("location2")),"")%>"/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="route" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.route"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="route"
                                                                     value="<%=str((extraData.get("route")),"")%>"/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="h1n1Dose" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.dose"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="dose" id="h1n1Dose" oninput="RxInputValidation.showDoseNotation(this, 'preventionH1n1DoseNotation')"
                                                                   value="<%=str((extraData.get("dose")),"")%>"/><span id="preventionH1n1DoseNotation" role="status" data-message="${carlos:forHtmlAttribute(preventionDoseNotation)}"></span></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="dose1" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.dose1"/></label></div>
                                <div class="col-sm-8"><input type="checkbox" class="form-check-input" name="dose1"
                                                                      value="true" <%=checked(str((extraData.get("dose1")), ""), "true")%>/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="dose2" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.dose2"/></label></div>
                                <div class="col-sm-8"><input type="checkbox" class="form-check-input" name="dose2"
                                                                      value="true" <%=checked(str((extraData.get("dose2")), ""), "true")%>/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="lot" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.lot"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="lot"
                                                                 value="<%=str((extraData.get("lot")),"")%>"/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="manufacture" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.manufacture"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="manufacture"
                                                                                 value="<%=str((extraData.get("manufacture")),"")%>"/></div>
                            </div>
                        </fieldset>
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.info"/></legend>
                            <% String gender = genders.get(demoInfo[2]);
                                if (gender == null) {
                                    gender = genders.get("U");
                                }

                            %>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="gender" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.gender"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="gender" readonly
                                                                       value="<%=gender%>"/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="age" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.age"/></label></div>
                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="age" readonly value="<%=age%>"/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="chronic" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.chronic"/></label></div>
                                <div class="col-sm-8">
                            <select name="chronic" class="form-select form-select-sm">
                                <option value="false">No</option>
                                <option value="true" <%= str((extraData.get("chronic")), "").equalsIgnoreCase("true") ? "selected" : "" %> >
                                    <fmt:message key="oscarprevention.addpreventiondata.yes"/>
                                </option>
                                <option value="cardiac disorder" <%= str((extraData.get("chronic")), "").equalsIgnoreCase("cardiac disorder") ? "selected" : "" %> >
                                    Cardiac Disorder
                                </option>
                                <option value="diabetes" <%= str((extraData.get("chronic")), "").equalsIgnoreCase("diabetes") ? "selected" : "" %> >
                                    Diabetes
                                </option>
                                <option value="cancer" <%= str((extraData.get("chronic")), "").equalsIgnoreCase("cancer") ? "selected" : "" %> >
                                    Cancer
                                </option>
                                <option value="immunodeficiency" <%= str((extraData.get("chronic")), "").equalsIgnoreCase("immunodeficiency") ? "selected" : "" %> >
                                    Immunodeficiency
                                </option>
                                <option value="immunosuppression" <%= str((extraData.get("chronic")), "").equalsIgnoreCase("immunosuppression") ? "selected" : "" %> >
                                    Immunosuppression
                                </option>
                                <option value="renal disease" <%= str((extraData.get("chronic")), "").equalsIgnoreCase("renal disease") ? "selected" : "" %> >
                                    Renal Disease
                                </option>
                                <option value="anemia or hemoglobinopathy" <%= str((extraData.get("chronic")), "").equalsIgnoreCase("anemia or hemoglobinopathy") ? "selected" : "" %> >
                                    Anemia or Hemoglobinopathy
                                </option>
                                <option value="compromised management of respiratory secretions" <%= str((extraData.get("chronic")), "").equalsIgnoreCase("compromised management of respiratory secretions") ? "selected" : "" %> >
                                    Compromised Management of Respiratory Secretions
                                </option>
                                <option value="Children/Adolescent with Longterm Acetylsalicylic Acid" <%= str((extraData.get("chronic")), "").equalsIgnoreCase("Children/Adolescent with Longterm Acetylsalicylic Acid") ? "selected" : "" %> >
                                    Children/Adolescent with Longterm Acetylsalicylic Acid
                                </option>
                            </select>
                                </div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="pregnant" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.pregnant"/></label></div>
                                <div class="col-sm-8"><input type="checkbox" class="form-check-input" name="pregnant"
                                                                           value="true" <%=checked(str((extraData.get("pregnant")), ""), "true")%>/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="remote" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.remotesetting"/></label></div>
                                <div class="col-sm-8"><input type="checkbox" class="form-check-input" name="remote"
                                                                               value="true" <%=checked(str((extraData.get("remote")), ""), "true")%>/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="healthcareworker" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.healthcareworker"/></label></div>
                                <div class="col-sm-8">
                            <select name="healthcareworker" class="form-select form-select-sm">
                                <option value="false">No</option>
                                <option value="true" <%= str((extraData.get("healthcareworker")), "").equalsIgnoreCase("true") ? "selected" : "" %> >
                                    <fmt:message key="oscarprevention.addpreventiondata.yes"/>
                                </option>
                                <option value="acute care" <%= str((extraData.get("healthcareworker")), "").equalsIgnoreCase("acute care") ? "selected" : "" %> >
                                    Acute Care
                                </option>
                                <option value="chronic care" <%= str((extraData.get("healthcareworker")), "").equalsIgnoreCase("chronic care") ? "selected" : "" %> >
                                    Chronic Care
                                </option>
                                <option value="community care" <%= str((extraData.get("healthcareworker")), "").equalsIgnoreCase("community care") ? "selected" : "" %> >
                                    Ambulatory/Community Care
                                </option>
                                <option value="emergency medical services" <%= str((extraData.get("healthcareworker")), "").equalsIgnoreCase("emergency medical services") ? "selected" : "" %> >
                                    Emergency Medical Services
                                </option>
                                <option value="laboratory" <%= str((extraData.get("healthcareworker")), "").equalsIgnoreCase("laboratory") ? "selected" : "" %> >
                                    Laboratory
                                </option>
                                <option value="public health" <%= str((extraData.get("healthcareworker")), "").equalsIgnoreCase("public health") ? "selected" : "" %> >
                                    Public Health
                                </option>
                                <option value="pharmacy" <%= str((extraData.get("healthcareworker")), "").equalsIgnoreCase("pharmacy") ? "selected" : "" %> >
                                    Pharmacy
                                </option>
                                <option value="vaccine manufacturer" <%= str((extraData.get("healthcareworker")), "").equalsIgnoreCase("vaccine manufacturer") ? "selected" : "" %> >
                                    Vaccine Mfr
                                </option>
                            </select>
                                </div>
                            </div>

                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="householdcontact" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.householdcontact"/></label></div>
                                <div class="col-sm-8"><input
                                type="checkbox" class="form-check-input" name="householdcontact"
                                value="true" <%=checked(str((extraData.get("householdcontact")), ""), "true")%>/></div>
                            </div>
                            <%
                                boolean bothfirstresponders = false;
                                if (str((extraData.get("firstresponder")), "").equalsIgnoreCase("true")) {
                                    bothfirstresponders = true;
                                }

                            %>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="firstresponderpolice" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.firstresponderpolice"/></label></div>
                                <div class="col-sm-8"><input type="checkbox" class="form-check-input"
                                                                                                     name="firstresponderpolice"
                                                                                                     value="true" <%=bothfirstresponders == true ? "checked" : checked(str((extraData.get("firstresponderpolice")), ""), "true")%>/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="firstresponderfire" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.firstresponderfire"/></label></div>
                                <div class="col-sm-8"><input type="checkbox" class="form-check-input"
                                                                                                 name="firstresponderfire"
                                                                                                 value="true" <%=bothfirstresponders == true ? "checked" : checked(str((extraData.get("firstresponderfire")), ""), "true")%>/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="swineworker" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.swineworker"/></label></div>
                                <div class="col-sm-8"><input type="checkbox" class="form-check-input" name="swineworker"
                                                                                  value="true" <%=checked(str((extraData.get("swineworker")), ""), "true")%>/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="poultryworker" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.poultryworker"/></label></div>
                                <div class="col-sm-8"><input type="checkbox" class="form-check-input"
                                                                                      name="poultryworker"
                                                                                      value="true" <%=checked(str((extraData.get("poultryworker")), ""), "true")%>/></div>
                            </div>
                            <div class="row g-2 align-items-center mb-1">
                                <div class="col-sm-4"><label for="firstnations" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.firstnations"/></label></div>
                                <div class="col-sm-8"><input type="checkbox" class="form-check-input" name="firstnations"
                                                                                    value="true" <%=checked(str((extraData.get("firstnations")), ""), "true")%>/></div>
                            </div>
                        </fieldset>
                    </div><!-- end col-md-7 -->
                    </div><!-- end row g-2 -->
                    <div class="row g-2 mt-1">
                    <div class="col-12">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.comments"/></legend>
                            <textarea class="form-control form-control-sm" name="comments" aria-label="${carlos:forHtmlAttribute(commentsLabel)}"><%=str(comments, "")%></textarea>
                        </fieldset>
                    </div><!-- end col-12 -->
                    </div><!-- end row g-2 mt-1 -->
                    </div><!-- end prevention div -->
                    <script type="text/javascript">
                        hideExtraName(document.getElementById('providerDrop'));
                    </script>
                    <%} else if (layoutType.equals("PAPMAM")) {/*next layout type*/%>
                    <div class="prevention">
                    <div class="row g-2">
                    <div class="col-md-5">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.prevention"/> <carlos:encode value='<%= displayName %>' context="html"/>
                            </legend>
                            <div>
                                <input name="given" type="radio" class="form-check-input" value="given"      <%=checked(completed,"0")%>
                                       onclick="document.getElementById('providerDrop').value='<%=LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo() %>';hideExtraName(document.getElementById('providerDrop'))"><fmt:message key="oscarprevention.addpreventiondata.completed"/></input>
                                <br/>
                                <input name="given" type="radio" class="form-check-input" value="given_ext"  <%=checked(completed,"3")%>
                                       onclick="document.getElementById('providerDrop').value='-1';hideExtraName(document.getElementById('providerDrop'))"><fmt:message key="oscarprevention.addpreventiondata.completedexternally"/></input><br/>
                                <input name="given" type="radio" class="form-check-input"
                                       value="refused"    <%=checked(completed,"1")%>><fmt:message key="oscarprevention.addpreventiondata.refused"/></input><br/>
                                <input name="given" type="radio" class="form-check-input" value="ineligible" <%=checked(completed,"2")%>><fmt:message key="oscarprevention.addpreventiondata.ineligible"/></input>
                            </div>
                            <div>&nbsp;</div>
                            <div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="prevDate" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.date"/></label></div>
                                    <div class="col-sm-8"><input type="date" class="form-control form-control-sm" name="prevDate"
                                                                                                          id="prevDate"
                                                                                                          value="<carlos:encode value='<%= prevDate != null && prevDate.length() >= 10 ? prevDate.substring(0, 10) : (prevDate != null ? prevDate : "") %>' context="htmlAttribute"/>"
                                                                                                          required<% if (partialDate) { %> aria-describedby="recordedDateExam"<% } %>>
                                    <% if (partialDate) { %><div id="recordedDateExam" class="form-text">${carlos:forHtmlContent(recordedDateHint)}</div><% } %></div>
                                </div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="provider" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.provider"/></label></div>
                                    <div class="col-sm-8"><input type="text" class="form-control form-control-sm"
                                                                                                              name="providerName"
                                                                                                              id="providerName"
                                                                                                              value="<carlos:encode value='<%= providerName != null ? providerName : "" %>' context="htmlAttribute"/>"/>
                                <select onchange="javascript:hideExtraName(this);" class="form-select form-select-sm" id="providerDrop" name="provider">
                                    <%
                                        for (int i = 0; i < providers.size(); i++) {
                                            Map<String, String> h = providers.get(i);
                                    %>
                                    <option value="<carlos:encode value='<%= h.get("providerNo") %>' context="htmlAttribute"/>" <%= (h.get("providerNo").equals(provider) ? " selected" : "") %>><carlos:encode value='<%= h.get("lastName") + " " + h.get("firstName") %>' context="html"/>
                                    </option>
                                    <%}%>
                                    <option value="-1" <%= ("-1".equals(provider) ? " selected" : "") %> ><fmt:message key="oscarprevention.addpreventiondata.other"/></option>
                                </select></div>
                                </div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="creator" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.creator"/></label></div>
                                    <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="creator"
                                                                                            value="<carlos:encode value='<%= creatorName != null ? creatorName : "" %>' context="htmlAttribute"/>"
                                                                                            readonly/></div>
                                </div>
                            </div>
                        </fieldset>
                    </div><!-- end col-md-5 -->
                    <div class="col-md-7">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.resultat"/></legend>
                            <% if (extraData.get("result") == null) {
                                extraData.put("result", "pending");
                            } %>
                            <%=str(prevResultDesc, "")%><br/>
                            <input type="radio" class="form-check-input" name="result"
                                   value="pending" <%=checked( (extraData.get("result")) ,"pending")%> ><fmt:message key="oscarprevention.addpreventiondata.pending"/></input>
                            <br/>
                            <input type="radio" class="form-check-input" name="result"
                                   value="normal"  <%=checked((extraData.get("result")),"normal")%> ><fmt:message key="oscarprevention.addpreventiondata.normal"/></input><br/>
                            <input type="radio" class="form-check-input" name="result"
                                   value="abnormal" <%=checked((extraData.get("result")),"abnormal")%> ><fmt:message key="oscarprevention.addpreventiondata.abnormal"/></input>
                            <br/>
                            <input type="radio" class="form-check-input" name="result"
                                   value="other" <%=checked((extraData.get("result")),"other")%> ><fmt:message key="oscarprevention.addpreventiondata.other"/></input> &nbsp;
                            &nbsp; <fmt:message key="oscarprevention.addpreventiondata.reason"/> <input type="text" class="form-control form-control-sm" name="reason"
                                                  value="<%=str((extraData.get("reason")),"")%>"/>
                        </fieldset>
                    </div><!-- end col-md-7 -->
                    </div><!-- end row g-2 -->
                    <div class="row g-2 mt-1">
                    <div class="col-12">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.comments"/></legend>
                            <textarea class="form-control form-control-sm" name="comments" aria-label="${carlos:forHtmlAttribute(commentsLabel)}"><%=str(comments, "")%></textarea>
                        </fieldset>
                    </div><!-- end col-12 -->
                    </div><!-- end row g-2 mt-1 -->
                    </div><!-- end prevention div -->
                    <script type="text/javascript">
                        hideExtraName(document.getElementById('providerDrop'));
                    </script>
                    <%} else if (layoutType.equals("history")) {%>
                    <div class="prevention">
                    <div class="row g-2">
                    <div class="col-md-5">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.prevention"/> <carlos:encode value='<%= displayName %>' context="html"/>
                            </legend>
                            <div>
                                <input name="given" type="radio" class="form-check-input"
                                       value="yes"      <%=checked(completed,"0")%>><fmt:message key="oscarprevention.addpreventiondata.yes"/></input><br/>
                                <input name="given" type="radio" class="form-check-input"
                                       value="never"    <%=checked(completed,"1")%>><fmt:message key="oscarprevention.addpreventiondata.history.never"/></input><br/>
                                <input name="given" type="radio" class="form-check-input"
                                       value="previous" <%=checked(completed,"2")%>><fmt:message key="oscarprevention.addpreventiondata.previous"/></input>
                            </div>
                            <div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="prevDate" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.date"/></label></div>
                                    <div class="col-sm-8"><input type="date" class="form-control form-control-sm" name="prevDate"
                                                                                          id="prevDate"
                                                                                          value="<carlos:encode value='<%= prevDate != null && prevDate.length() >= 10 ? prevDate.substring(0, 10) : (prevDate != null ? prevDate : "") %>' context="htmlAttribute"/>"
                                                                                          required<% if (partialDate) { %> aria-describedby="recordedDateHistory"<% } %>>
                                    <% if (partialDate) { %><div id="recordedDateHistory" class="form-text">${carlos:forHtmlContent(recordedDateHint)}</div><% } %></div>
                                </div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="provider" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.provider"/></label></div>
                                    <div class="col-sm-8"><input type="hidden"
                                                                                              name="providerName"
                                                                                              id="providerName"
                                                                                              value="<carlos:encode value='<%= providerName != null ? providerName : "" %>' context="htmlAttribute"/>"/>
                                <select onchange="javascript:hideExtraName(this);" class="form-select form-select-sm" id="providerDrop" name="provider">
                                    <%
                                        for (int i = 0; i < providers.size(); i++) {
                                            Map<String, String> h = providers.get(i);
                                    %>
                                    <option value="<carlos:encode value='<%= h.get("providerNo") %>' context="htmlAttribute"/>" <%= (h.get("providerNo").equals(provider) ? " selected" : "") %>><carlos:encode value='<%= h.get("lastName") + " " + h.get("firstName") %>' context="html"/>
                                    </option>
                                    <%}%>
                                    <option value="-1" <%= ("-1".equals(provider) ? " selected" : "") %> ><fmt:message key="oscarprevention.addpreventiondata.other"/></option>
                                </select></div>
                                </div>
                            </div>
                        </fieldset>
                    </div><!-- end col-md-5 -->
                    <div class="col-md-7">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.comments"/></legend>
                            <textarea class="form-control form-control-sm" name="comments" aria-label="${carlos:forHtmlAttribute(commentsLabel)}"><%=str(comments, "")%></textarea>
                        </fieldset>
                    </div><!-- end col-md-7 -->
                    </div><!-- end row g-2 -->
                    </div><!-- end prevention div -->
                    <%} %>


                    <div class="row g-2 mt-1">
                    <div class="col-12">
                    <div class="prevention">
                        <fieldset>
                            <legend><a class="btn-link" onclick="showHideNextDate('nextDateDiv','nextDate','neverWarn')"
                                       href="javascript: function myFunction() {return false; }"><fmt:message key="oscarprevention.addpreventiondata.setnextdate"/></a>
                            </legend>
                            <div id="nextDateDiv" style="display:none;">
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="nextDate" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.nextdate"/></label></div>
                                    <div class="col-sm-8"><input type="date" class="form-control form-control-sm" name="nextDate"
                                                                                   value="<%=nextDate%>" id="nextDate"></div>
                                </div>
                                <div class="row g-2 align-items-center mb-1">
                                    <div class="col-sm-4"><label for="neverWarn" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.neverremind"/></label></div>
                                    <div class="col-sm-8"><input type="checkbox" class="form-check-input"
                                                                                                        name="neverWarn"
                                                                                                        id="neverWarn"
                                                                                                        value="neverRemind"
                                                                                                        onchange="disableifchecked(this,'nextDate');"  <%=completed(never)%>/>
                                    <fmt:message key="oscarprevention.addpreventiondata.reason"/> <input type="text" class="form-control form-control-sm" name="neverReason"
                                                   value="<%=str((extraData.get("neverReason")),"")%>"/></div>
                                </div>
                            </div>
                        </fieldset>
                    </div>
                    </div><!-- end col-12 -->
                    </div><!-- end row g-2 mt-1 -->
                    <div class="row g-2 mt-1">
                    <div class="col-12">
                    <fmt:message key="oscarprevention.addpreventiondata.btnsave" var="msgBtnSave"/>
                    <fmt:message key="oscarprevention.addpreventiondata.saveandsubmit" var="msgBtnSaveSubmit"/>
                    <fmt:message key="oscarprevention.addpreventiondata.delete" var="msgBtnDelete"/>
                    <input type="submit" class="btn btn-primary btn-sm" value="${msgBtnSave}" name="action">
                    <%
                        ConsentDao consentDao = SpringUtils.getBean(ConsentDao.class);
                        Consent ispaConsent = consentDao.findByDemographicAndConsentType(Integer.parseInt(demographic_no), "dhir_ispa_consent");
                        Consent nonIspaConsent = consentDao.findByDemographicAndConsentType(Integer.parseInt(demographic_no), "dhir_non_ispa_consent");

                        // Match AddPrevention2Action's consent check for the selected vaccine.
                        CVCImmunization selectedVaccine = StringUtils.isBlank(snomedId) ? null
                                : cvcImmunizationDao.findBySnomedConceptId(snomedId);
                        boolean ispa = selectedVaccine != null && selectedVaccine.isIspa();

                        boolean isSSOLoggedIn = session.getAttribute("oneIdEmail") != null;
                        boolean hasIspaConsent = ispaConsent != null && !ispaConsent.isOptout();
                        boolean hasNonIspaConsent = nonIspaConsent != null && !nonIspaConsent.isOptout();

                        if (dhirEnabled && isSSOLoggedIn) {
                            if ((ispa && hasIspaConsent) || (!ispa && hasNonIspaConsent)) {
                    %>
                    <input type="submit" class="btn btn-primary btn-sm" value="${msgBtnSaveSubmit}" name="action">
                    <% }
                    } %>
                    <% if (id != null) { %>
                    <input type="submit" class="btn btn-danger btn-sm" name="delete" value="${msgBtnDelete}"/>
                    <% } %>
                    </div><!-- end col-12 -->
                    </div><!-- end row g-2 mt-1 -->
                </form>
                <% } %>
    </div>
<script>
/* Suppress the leave-page confirmation dialog when a logout broadcast signal is received.
 * logout.jsp broadcasts 'logout' on the 'carlos_logout' BroadcastChannel and sets
 * the 'carlos_logout_signal' localStorage key. Either signal releases the dirty flag
 * so the beforeunload handler does not prompt the user, then closes this popup window. */
(function() {
    function handleLogoutSignal() {
        cancelCloseWarning();
        try { window.close(); } catch(e) {}
    }
    try {
        var logoutChannel = new BroadcastChannel('carlos_logout');
        logoutChannel.onmessage = function(e) {
            if (e.data === 'logout') { handleLogoutSignal(); }
        };
    } catch(e) {}
    window.addEventListener('storage', function(e) {
        if (e.key === 'carlos_logout_signal' && e.newValue !== null) { handleLogoutSignal(); }
    });
}());
</script>
    </body>
</html>
<%!

    String completed(boolean b) {
        String ret = "";
        if (b) {
            ret = "checked";
        }
        return ret;
    }

    String str(String first, String second) {
        String ret = "";
        if (first != null) {
            ret = first;
        } else if (second != null) {
            ret = second;
        }
        return SafeEncode.forHtml(ret);
    }

    String checked(String first, String second) {
        String ret = "";
        if (first != null && second != null) {
            if (first.equals(second)) {
                ret = "checked";
            }
        }
        return ret;
    }

    Date parseDate(String dt) {
        SimpleDateFormat fmt = null;

        if (dt.length() == 4) {
            fmt = new SimpleDateFormat("yyyy");
        } else if (dt.length() == 7) {
            fmt = new SimpleDateFormat("yyyy-MM");
        } else if (dt.length() == 10) {
            fmt = new SimpleDateFormat("yyyy-MM-dd");
        } else if (dt.length() == 16) {
            fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        }

        if (fmt != null) {
            try {
                return fmt.parse(dt);
            } catch (ParseException e) {
                return null;
            }
        }
        return null;
    }
%>
