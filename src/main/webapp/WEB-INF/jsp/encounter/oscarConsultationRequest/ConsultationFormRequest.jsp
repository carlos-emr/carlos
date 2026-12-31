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
    ConsultationFormRequest.jsp — Consultation Request create/edit form.

    Renders the full consultation request UI including patient demographics,
    referring practitioner, specialist selection, clinical data (allergies,
    medications, reason), attachment management, and action buttons
    (submit/update/print/fax). Handles both new requests (no requestId) and
    editing existing requests (requestId present).

    Parameters:
        de          - String demographic number (patient ID)
        requestId   - String consultation request ID (null for new requests)
        segmentId   - String HL7 segment ID (for remote consultation requests)
        providerNo  - String provider number (from session)
        appNo       - String appointment number (optional, for multisite)

    Actions:
        ConsultationController      - opens the form
        ConsultationFormValuesLoader - prepares form data (fillFormValues)
        ConsultationRequestController - saves the request, then confirms, prints or faxes it
        ConsultationPrintPreviewController - prints the form without saving it

    Security: Requires "_con" read privilege for viewing. Write-only controls are gated separately.

    @since 2005-01-11
--%>

<%@page import="io.github.carlos_emr.carlos.utility.WebUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="coverPage.ph.faxNumber" var="phFaxNumber"/>
<fmt:message key="consultation.hrm.removeFailed" var="hrmDetachFailureText"/>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>

<!-- end -->
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="carlos" prefix="carlos" %>


<%@page import="java.util.List, java.util.*, io.github.carlos_emr.CarlosProperties, io.github.carlos_emr.carlos.lab.ca.on.*" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager, io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO, org.springframework.web.context.support.*" %>

<%@page import="io.github.carlos_emr.carlos.commn.dao.SiteDao" %>
<%@page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.WebUtils" %>
<%@page import="io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormRequest2Form" %>
<%@page import="io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormRequestUtil" %>
<%@page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@page import="io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationFormValuesLoader" %>
<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils,io.github.carlos_emr.carlos.clinic.ClinicData" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.DigitalSignatureUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@ page import="io.github.carlos_emr.carlos.ui.servlet.ImageRenderingServlet" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao, io.github.carlos_emr.carlos.PMmodule.model.Program" %>
<%@page import="io.github.carlos_emr.carlos.demographic.data.DemographicData, io.github.carlos_emr.carlos.prescript.data.RxProviderData, io.github.carlos_emr.carlos.prescript.data.RxProviderData.Provider, io.github.carlos_emr.carlos.clinic.ClinicData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.FaxConfigDao" %>
<%@ page import="io.github.carlos_emr.carlos.fax.provider.FaxDestination" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao" %>
<%@ page import="io.github.carlos_emr.carlos.managers.DemographicManager" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DemographicContactDao" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.data.EctFormData" %>

<%@ page import="io.github.carlos_emr.carlos.utility.PathValidationUtils" %>
<%@ page import="java.io.File" %>

<%@ page import="io.github.carlos_emr.carlos.documentManager.EDoc" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType" %>
<%@ page import="io.github.carlos_emr.carlos.casemgmt.service.CppTextLoader" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.RxInformation" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.on.LabResultData" %>
<%@ page import="io.github.carlos_emr.carlos.managers.LookupListManager" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SignatureReference" %>
<%@ page import="io.github.carlos_emr.carlos.managers.ConsultationSignatureService" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.*" %>
<%@ page import="io.github.carlos_emr.carlos.commn.IsPropertiesOn" %>
<%@ page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationHealthCareTeamViewModel" %>


<%@ page import="io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationFormPatientResolver" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationEditSnapshotLoader" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao" %>
<%
    Integer verifiedConsultPatient;
    ConsultationEditSnapshotLoader.Snapshot editSnapshot = null;
    String suppliedPatient = request.getParameter("de");
    if (suppliedPatient == null || suppliedPatient.isBlank()) suppliedPatient = (String) request.getAttribute("demographicId");
    String suppliedRequest = request.getParameter("requestId");
    if (suppliedRequest == null || suppliedRequest.isBlank()) suppliedRequest = (String) request.getAttribute("reqId");
    try {
        if (suppliedRequest != null && !suppliedRequest.isBlank() && !"null".equals(suppliedRequest)) {
            editSnapshot = SpringUtils.getBean(ConsultationEditSnapshotLoader.class).load(
                    LoggedInInfo.getLoggedInInfoFromSession(request), suppliedRequest, suppliedPatient,
                    (EctConsultationFormRequest2Form) request.getAttribute("EctConsultationFormRequest2Form"), request.getSession());
            verifiedConsultPatient = editSnapshot.patient();
        } else {
            verifiedConsultPatient = new ConsultationFormPatientResolver(SpringUtils.getBean(ConsultationRequestDao.class),
                    SpringUtils.getBean(SecurityInfoManager.class)).resolve(
                    LoggedInInfo.getLoggedInInfoFromSession(request), null, suppliedPatient);
        }
    } catch (SecurityException deniedConsultPatient) {
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
        return;
    } catch (java.util.NoSuchElementException missingConsultation) {
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND);
        return;
    } catch (IllegalArgumentException invalidConsultation) {
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST);
        return;
    }
%>
<jsp:useBean id="displayServiceUtil" scope="request"
             class="io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConDisplayServiceUtil"/>
<!DOCTYPE html>
<html>

    <%! boolean bMultisites = IsPropertiesOn.isMultisitesEnable(); %>

    <%
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
        displayServiceUtil.estSpecialist();

        //multi-site support
        String appNo = request.getParameter("appNo");
        appNo = (appNo == null ? "" : appNo);

        String defaultSiteName = "";
        Integer defaultSiteId = 0;
        Vector<String> vecAddressName = new Vector<String>();
        Vector<String> bgColor = new Vector<String>();
        Vector<Integer> siteIds = new Vector<Integer>();
        if (bMultisites) {
            SiteDao siteDao = (SiteDao) WebApplicationContextUtils.getWebApplicationContext(application).getBean(SiteDao.class);

            List<Site> sites = siteDao.getActiveSitesByProviderNo((String) session.getAttribute("user"));
            if (sites != null) {
                for (Site s : sites) {
                    siteIds.add(s.getSiteId());
                    vecAddressName.add(s.getName());
                    bgColor.add(s.getBgColor());
                }
            }

            if (!appNo.isEmpty()) {
                defaultSiteName = siteDao.getSiteNameByAppointmentNo(appNo);
            }
        }
        String demo_mrp = null;
        String demo = verifiedConsultPatient == null ? null : verifiedConsultPatient.toString();
        String requestId = StringUtils.isNullOrEmpty(request.getParameter("requestId")) ? ((String) request.getAttribute("reqId")) : request.getParameter("requestId");
        if (requestId != null && (requestId.isBlank() || "null".equals(requestId))) requestId = null;
        // segmentId is != null when viewing a remote consultation request from an hl7 source
        String segmentId = request.getParameter("segmentId");
        String team = request.getParameter("teamVar");
        String providerNo = (String) session.getAttribute("user");
        String providerNoFromChart = null;
        DemographicData demoData = null;
        Demographic demographic = null;

        RxProviderData rx = new RxProviderData();
        List<Provider> prList = rx.getAllProviders();
        Provider thisProvider = rx.getProvider(providerNo);
        ClinicData clinic = new ClinicData();

        EctConsultationFormRequestUtil consultUtil = editSnapshot == null
                ? new EctConsultationFormRequestUtil() : editSnapshot.details();

        String consultSecurityTarget = StringUtils.isNullOrEmpty(demo) ? null : demo;
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, consultSecurityTarget)) {
            response.sendRedirect(request.getContextPath() + "/securityError?type=_con");
            return;
        }
        if (editSnapshot != null && !StringUtils.isNullOrEmpty(consultUtil.appointmentNo)) appNo = consultUtil.appointmentNo;
        boolean canWriteConsult = securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, consultSecurityTarget);
        Integer consultPatientId = null;
        if (consultSecurityTarget != null) {
            try {
                consultPatientId = Integer.valueOf(consultSecurityTarget);
                if (consultPatientId <= 0) consultPatientId = null;
            } catch (NumberFormatException invalidPatientId) {
                // Reject malformed/overflowing IDs before patient loading or any fax controls.
            }
            if (consultPatientId == null) {
                response.sendError(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
        }
        boolean canFaxConsult = canWriteConsult && CarlosProperties.getInstance().isConsultationFaxEnabled()
                && consultPatientId != null
                && securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, consultPatientId)
                && securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)
                && securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null);

        // Check if the selected providers is currently active. If it is not active, add it to the prList, as the list only contains active providers.
        Boolean isProviderActive = false;
        for (Provider activeProvider : prList) {
            if (consultUtil.providerNo != null && consultUtil.providerNo.equalsIgnoreCase(activeProvider.getProviderNo())) {
                isProviderActive = true;
                break;
            }
        }

        if (!isProviderActive && consultUtil.providerNo != null) {
            Provider inactiveProvider = rx.getProvider(consultUtil.providerNo);
            if (inactiveProvider != null && inactiveProvider.getProviderNo() != null) {
                prList.add(inactiveProvider);
            } else {
                // A blank or unknown number: shown and saved as for a request that names no practitioner.
                consultUtil.providerNo = null;
            }
        }

        UserPropertyDAO userPropertyDAO = SpringUtils.getBean(UserPropertyDAO.class);

        // The provider of the saved letterhead likewise: without that option, the next Update would put
        // the clinic on the letter. The name can also be the clinic's or a program's, which is no provider.
        if (!StringUtils.isNullOrEmpty(consultUtil.letterheadName) && prList.stream()
                .noneMatch(listed -> consultUtil.letterheadName.equalsIgnoreCase(listed.getProviderNo()))) {
            Provider letterheadProvider = rx.getProvider(consultUtil.letterheadName);
            if (letterheadProvider != null && letterheadProvider.getProviderNo() != null) {
                prList.add(letterheadProvider);
            }
        }

        if (demo != null) {
            demoData = new DemographicData();
            demographic = demoData.getDemographic(loggedInInfo, demo);
            providerNoFromChart = demographic.getProviderNo();
            demo_mrp = demographic.getProviderNo();

            if (demo_mrp == null || demo_mrp.isEmpty()) {
                DemographicContact demographicContact = demographicManager.getMostResponsibleProviderFromHealthCareTeam(loggedInInfo, Integer.parseInt(demo));

                if (demographicContact != null) {
                    demo_mrp = demographicContact.getContactId();
                }
            }

            consultUtil.estPatient(loggedInInfo, demo);
            consultUtil.estActiveTeams();
        } else if (requestId == null && segmentId == null) {
            MiscUtils.getLogger().debug("Missing both requestId and segmentId.");
        }

        if (request.getParameter("error") != null && request.getAttribute("phoneFaxError") == null) {
            String errorMessage = (String) request.getAttribute("errorMessage");
            if (StringUtils.isNullOrEmpty(errorMessage)) {
                // Save, print and fax all come back here after a failure, so this text must not name
                // printing alone: a clinician whose request was not saved would read that it "could
                // not be printed".
                errorMessage = "The consultation request could not be saved or printed due to an error. Please refer to the server logs for more details.";
            }
            // After an exception the request holds the number of the incident, under which the log
            // has the failure. The clinician can quote it.
            Object incidentId = request.getAttribute("carlosIncidentId");
            if (incidentId != null) {
                errorMessage = errorMessage + " Reference: " + incidentId + ".";
            }
    %>
    <SCRIPT LANGUAGE="JavaScript">
        alert('<carlos:encode value='<%= errorMessage %>' context="javaScriptBlock"/>');
    </SCRIPT>
    <%
        }

        java.util.Calendar calender = java.util.Calendar.getInstance();
        String day = Integer.toString(calender.get(java.util.Calendar.DAY_OF_MONTH));
        String mon = Integer.toString(calender.get(java.util.Calendar.MONTH) + 1);
        String year = Integer.toString(calender.get(java.util.Calendar.YEAR));
        String formattedDate = year + "/" + mon + "/" + day;

        CarlosProperties props = CarlosProperties.getInstance();
        ConsultationServiceDao consultationServiceDao = SpringUtils.getBean(ConsultationServiceDao.class);
    %>
    <%--
			// Get attached documents and labs
		 --%>
    <%
        if (editSnapshot != null) {
            List<EDoc> attachedDocuments = editSnapshot.documents();
            List<LabResultData> attachedLabs = editSnapshot.labs();
            List<ConsultDocs> storedHRMDocuments = editSnapshot.storedHrms();
            List<EctFormData.PatientForm> attachedForms = editSnapshot.forms();
            List<EFormData> attachedEForms = editSnapshot.eForms();
            List<HashMap<String, ?>> attachedHRMDocuments = editSnapshot.hrms();
            if (canWriteConsult && CarlosProperties.getInstance().isOntarioBillingRegion()
                    && securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, (String) null)) {
                java.util.Set<String> availableHrmIds = attachedHRMDocuments.stream()
                        .map(row -> String.valueOf(row.get("id"))).collect(java.util.stream.Collectors.toSet());
                java.util.Map<Integer, ConsultDocs> unavailable = new java.util.LinkedHashMap<>();
                for (ConsultDocs stored : storedHRMDocuments) {
                    if (!availableHrmIds.contains(Integer.toString(stored.getDocumentNo())))
                        unavailable.putIfAbsent(stored.getDocumentNo(), stored);
                }
                request.setAttribute("unavailableConsultHrms", unavailable.values());
            }


            pageContext.setAttribute("unavailableHrmSelection", editSnapshot.unavailableHrmSelection());

            pageContext.setAttribute("attachedDocuments", attachedDocuments);
            pageContext.setAttribute("unavailableDocuments", editSnapshot.unavailableDocuments());
            pageContext.setAttribute("unavailableEForms", editSnapshot.unavailableEForms());
            pageContext.setAttribute("attachedLabs", attachedLabs);
            pageContext.setAttribute("attachedForms", attachedForms);
            pageContext.setAttribute("attachedEForms", attachedEForms);
            pageContext.setAttribute("attachedHRMDocuments", attachedHRMDocuments);
            List<EDoc> printableDocuments = attachedDocuments == null ? java.util.List.of()
                    : attachedDocuments.stream().filter(EDoc::isPrintable).toList();
            request.setAttribute(io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationAttachmentsNotIncluded.REQUEST_ATTRIBUTE,
                io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationAttachmentsNotIncluded.describe(
                    editSnapshot.stored(), printableDocuments, attachedEForms, attachedForms, attachedHRMDocuments,
                    io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request)));

        }
    %>
    <%--
			// Look up list for appointment instructions.
		 --%>
    <%

        LookupListManager lookupListManager = SpringUtils.getBean(LookupListManager.class);
        pageContext.setAttribute("appointmentInstructionList", lookupListManager.findLookupListByName(loggedInInfo, "consultApptInst"));

    %>
    <%--
	// enable option to populate the patients Health Care Team into the Specialist/Service fields.
	// The Health Care Team module will be available to add additional contacts to the patient demographic
 --%>
    <%

        // A null demo varialbe means that this iteration is a postback. This script need not be run on postback.
        if (demo != null && "true".equals(props.getProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS"))) {

            List<DemographicContact> demographicContacts = demographicManager.getHealthCareTeam(loggedInInfo, Integer.parseInt(demo));
            DemographicContactDao demographicContactDao = SpringUtils.getBean(DemographicContactDao.class);

            // incoming professionalSpecialists can be added to the patient health care team.
            // The id for these stray professionalSpecialists are identified as less than 0
            // - only if the Health Care Team module is enabled.
            String currentSpecialistId = consultUtil.getSpecialist();
            Integer currentSpecialistIdInt = 0;
            String currentDemographicContact = null;

            if (currentSpecialistId != null) {
                currentSpecialistIdInt = Integer.parseInt(currentSpecialistId);
            }

            if (currentSpecialistIdInt < 0) {

                // Set the DemographicContact list into an array for further processing.
                // This list contains a guranteed id from the ProfessionalSpecialist model
                for (DemographicContact demographicContact : demographicContacts) {
                    // separate method to check the current list for existing professionalSpecialist
                    // This will determine if a new DemographicContact should be created.
                    if (currentDemographicContact == null && ((currentSpecialistIdInt * -1) + "").equals(demographicContact.getContactId())) {
                        currentDemographicContact = demographicContact.getId() + "";
                    }
                }
            }

            if (currentDemographicContact != null) {

                // this ProfessionalSpecialist is already in the DemographicContacts.
                consultUtil.setSpecialist(currentDemographicContact);

            } else if (currentSpecialistIdInt < 0) {

                // this ProfessionalSpecialist needs to have a DemographicContact created.
                DemographicContact demographicContact = addDemographicContact(loggedInInfo, demo,
                        (currentSpecialistIdInt * -1), consultUtil.getHealthCareTeamRole());

                demographicContactDao.persist(demographicContact);
                demographicContacts = demographicManager.getHealthCareTeam(loggedInInfo, Integer.parseInt(demo));
                consultUtil.setSpecialist(demographicContact.getId() + "");
            }

            // Which team members can be chosen, and why others cannot, is decided by
            // ConsultationHealthCareTeamViewModel so it stays aligned with what the save accepts
            // (ConsultationConsultantSelection). A missing CPSO/MSP/college number no longer hides
            // a member (issue #6202); the form marks it instead.
            ConsultationHealthCareTeamViewModel healthCareTeamChoices =
                    ConsultationHealthCareTeamViewModel.from(demographicContacts, consultationServiceDao::findByDescription);

            pageContext.setAttribute("consultationServices", healthCareTeamChoices.getServices());
            pageContext.setAttribute("healthCareTeam", healthCareTeamChoices.getConsultants());
            pageContext.setAttribute("healthCareTeamChoices", healthCareTeamChoices);
        }

        pageContext.setAttribute("consultUtil", consultUtil);
    %>
    <%!
        private static DemographicContact addDemographicContact(LoggedInInfo loggedInInfo,
                                                                String demographicNo, int contactId, String role) {

            if (role == null) {
                role = "0";
            }

            DemographicContact demographicContact = new DemographicContact();
            demographicContact.setFacilityId(io.github.carlos_emr.carlos.utility.ClinicFacilityFallback.getDefaultFacilityId());
            demographicContact.setCreator(loggedInInfo.getLoggedInProviderNo());
            demographicContact.setCreated(new Date(System.currentTimeMillis()));
            demographicContact.setUpdateDate(new Date(System.currentTimeMillis()));
            demographicContact.setDeleted(Boolean.FALSE);
            demographicContact.setDemographicNo(Integer.parseInt(demographicNo));
            demographicContact.setContactId(contactId + "");
            demographicContact.setRole(role);
            demographicContact.setType(3);
            demographicContact.setCategory("professional");

            return demographicContact;
        }
    %>

    <%--
	// Read the Health Care Team from the pageScope into a Javascript globalScope;
 --%>
    <script type="text/javascript">
        var consultationServices = [];
    </script>
    <c:if test="${ not empty consultationServices }">
        <c:forEach items="${ consultationServices }" var="consultationService" varStatus="loop">
            <script type="text/javascript">
                //<!--
                var service = {};
                service.id = "${ carlos:forJavaScript(consultationService.serviceId) }";
                service.description = "${ carlos:forJavaScript(consultationService.serviceDesc) }";
                if (service) {
                    consultationServices.push(service);
                }
                //-->
            </script>
        </c:forEach>
    </c:if>
    <%--
	// Read the associated services and specialties from the pageScope into a Javascript globalScope;
 --%>
    <c:if test="${ not empty healthCareTeam }">
        <script type="text/javascript">
            var healthCareTeam = [];
        </script>
        <%-- Every value is JavaScript-string encoded: these are free-text contact fields, and
             before #6202 they were spliced raw into template literals, so a backtick or
             "${" in a note ran as script. A blank number stays "" (never "null"). --%>
        <c:forEach items="${ healthCareTeam }" var="demographicContact" varStatus="loop">
            <script type="text/javascript">
                //<!--
                var contact = {};
                contact.contactId = "${ carlos:forJavaScript(demographicContact.details.id) }";
                contact.specNbr = "${ carlos:forJavaScript(demographicContact.details.cpso) }";
                contact.phoneNum = "${ carlos:forJavaScript(demographicContact.details.workPhoneForDisplay()) }";
                contact.specName = "${ carlos:forJavaScript(demographicContact.details.formattedName) }";
                contact.service = "${ carlos:forJavaScript(demographicContact.role) }";
                contact.specFax = "${ carlos:forJavaScript(demographicContact.details.fax) }";
                contact.specAddress = "${ carlos:forJavaScript(demographicContact.details.address) }";
                contact.specAddress2 = "${ carlos:forJavaScript(demographicContact.details.address2) }";
                contact.city = "${ carlos:forJavaScript(demographicContact.details.city) }";
                contact.province = "${ carlos:forJavaScript(demographicContact.details.province) }";
                contact.postal = "${ carlos:forJavaScript(demographicContact.details.postal) }";
                contact.note = "${ carlos:forJavaScript(demographicContact.details.note) }";
                healthCareTeam["${ carlos:forJavaScript(demographicContact.id) }"] = contact;
                //-->
            </script>
        </c:forEach>
    </c:if>

    <%-- Add function for specialist selection events. --%>
    <script type="text/javascript">
        //<!--
        function getSpecialist(selected) {
            var specialistIndex = selected.value;
            var form = document.EctConsultationFormRequest2Form;

            if (specialistIndex < 0) {
                form.phone.value = ("");
                form.fax.value = ("");
                form.address.value = ("");

                specialistFaxNumber = ""; // global variable
            }

            if (specialistIndex > -1) {
                form.annotation.value = healthCareTeam[specialistIndex].note;
                form.phone.value = healthCareTeam[specialistIndex].phoneNum;
                form.fax.value = healthCareTeam[specialistIndex].specFax;
                form.address.value = healthCareTeam[specialistIndex].specAddress;

                specialistFaxNumber = healthCareTeam[specialistIndex].specFax; // global variable
                updateFaxButton();

                var service = healthCareTeam[specialistIndex].service;

                // This variant has no service picker and posts 0 until a role maps
                // to a service, matching the rendered hctService field's default.
                form.service.value = "0";
                if (service) {
                    for (var i = 0; i < consultationServices.length; i++) {
                        var specialistService = consultationServices[i];
                        if (specialistService.description === service) {
                            form.service.value = specialistService.id;
                        }
                    }
                }
            }
        }

        //-->
    </script>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title>
            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.title"/>
        </title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
        <script>
            var ctx = '<%=request.getContextPath()%>';
            var requestId = '<carlos:encode value='<%= requestId %>' context="javaScriptBlock"/>';
            var demographicNo = '<carlos:encode value='<%= demo %>' context="javaScriptBlock"/>';
            var demoNo = '<carlos:encode value='<%= demo %>' context="javaScriptBlock"/>';
            var appointmentNo = '<carlos:encode value='<%= appNo %>' context="javaScriptBlock"/>';
        </script>

        <script type="text/javascript"
                src="<%=request.getContextPath()%>/library/jquery/jquery-ui-1.14.2.min.js"></script>
        <link href="<%=request.getContextPath() %>/library/jquery/jquery-ui-1.14.2.min.css" rel="stylesheet"
              media="screen"/>
        <script type="text/javascript" src="<%=request.getContextPath()%>/js/jquery_oscar_defaults.js"></script>

        <!-- Instead of importing conreq.js using the CME tag (as done in Oscar19/OscarPro), we are opting to directly import conreq.js without utilizing the CME tag. -->
        <% if ("ocean".equals(props.get("cme_js"))) {
            int randomNo = new Random().nextInt();%>
        <script src="${ pageContext.request.contextPath }/js/custom/ocean/global.js"></script>
        <script id="mainScript"
                src="${ pageContext.request.contextPath }/js/custom/ocean/conreq.js?no-cache=<%=randomNo%>&autoRefresh=true"
                ocean-host="<carlos:encode value='<%= props.getProperty("ocean_host") %>' context="htmlAttribute"/>"></script>
        <% } %>
        <link rel="stylesheet" type="text/css" href="${ pageContext.request.contextPath }/css/healthCareTeam.css"/>

        <style type="text/css">
            /* Ocean refer style */
            span.oceanRefer {
                display: flex;
                align-items: center;
                padding-top: 10px;
            }
            span.oceanRefer a {
                margin-right: 5px;
            }

            /* Attachment tables */
            .consult-attachments {
                border: 1px solid var(--carlos-border);
                border-radius: 4px;
                background-color: var(--carlos-bg-light);
                padding: 0.5rem;
            }
            .consult-attachments h3 {
                margin: 0 !important;
                padding: 0.25rem 0 !important;
                border-bottom: 1px solid var(--carlos-border);
                font-size: 0.85rem;
                font-weight: 600;
            }
            #attachedDocumentsTable, #attachedLabsTable, #attachedFormsTable,
            #attachedEFormsTable, #attachedHRMDocumentsTable {
                border-collapse: collapse;
                width: 100%;
            }
            #attachedDocumentTable {
                border: 1px solid var(--carlos-border);
                border-collapse: collapse;
                width: 100%;
                background-color: var(--carlos-bg-light);
            }
            #attachedDocumentTable tr td {
                padding: 5px;
            }

            /* jQuery UI overrides */
            .ui-dialog { font-size: small !important; }
            .ui-autocomplete {
                font-size: 0.82rem !important;
                max-height: 320px;
                overflow-y: auto;
                overflow-x: hidden;
                z-index: 9999 !important;
            }
            .ui-autocomplete .ui-menu-item { border-bottom: 1px solid #eee; }
            .ui-autocomplete .ui-menu-item:nth-child(even) { background-color: rgba(0,0,0,0.04); }
            .ui-autocomplete .ui-menu-item-wrapper { padding: 0.3rem 0.5rem; }
            .specialist-ac-name { font-weight: 600; }
            .specialist-ac-details { font-size: 0.72rem; color: #6c757d; margin-top: 0.1rem; }
            .save-and-close-button {
                width: auto !important;
                height: auto !important;
                background-color: var(--carlos-primary) !important;
                color: #fff !important;
                border: none !important;
                border-radius: 4px !important;
                padding: 0.35rem 0.75rem !important;
                font-size: 0.8rem !important;
                font-weight: 500 !important;
                line-height: 1.2 !important;
                display: inline-flex !important;
                align-items: center !important;
                justify-content: center !important;
                cursor: pointer !important;
            }
            .save-and-close-button:hover {
                opacity: 0.85 !important;
            }

            /* Consultation form layout */
            .consult-form-label {
                background-color: var(--carlos-bg-light);
                color: var(--bs-body-color);
                font-size: 0.85rem;
                font-weight: 500;
                padding: 0.4rem 0.75rem;
                white-space: nowrap;
                vertical-align: top;
            }
            .consult-form-value {
                padding: 0.4rem 0.75rem;
                font-size: 0.85rem;
                vertical-align: top;
            }
            .consult-form-value input[type="text"],
            .consult-form-value input[type="date"],
            .consult-form-value select,
            .consult-form-value textarea {
                width: 100% !important;
                box-sizing: border-box;
            }
            .consult-section-heading {
                font-weight: 600;
                font-size: 0.9rem;
                padding: 0.5rem 0.75rem;
                background-color: var(--carlos-bg-light);
                border-top: 1px solid var(--carlos-border);
            }

            /* Control panel (action buttons) */
            .consult-control-panel {
                padding: 0.5rem 0.75rem;
                border: 1px solid var(--carlos-primary);
                border-radius: 4px;
                background-color: var(--carlos-bg-light);
                display: flex;
                flex-wrap: wrap;
                gap: 0.35rem;
            }
            .consult-control-panel-sticky {
                position: sticky;
                top: 0;
                z-index: 10;
                box-shadow: 0 2px 4px rgba(0,0,0,0.1);
            }

            /* Patient info card */
            .consult-patient-card td {
                vertical-align: top;
            }

            /* Status sidebar */
            .consult-sidebar .form-check {
                margin-bottom: 0.15rem;
            }

            /* Textarea sizing */
            textarea {
                width: 100%;
                box-sizing: border-box;
            }

            /* Clinical data import buttons - dropdown style */
            .consult-import-btn-bar {
                display: inline-flex;
                flex-wrap: wrap;
                gap: 0.25rem;
                padding: 0.25rem 0;
            }
            .consult-import-btn-bar .btn {
                font-size: 0.75rem;
                padding: 0.15rem 0.5rem;
            }
            .consult-import-dropdown .dropdown-item {
                font-size: 0.8rem;
                padding: 0.25rem 0.75rem;
                cursor: pointer;
            }

            /* Collapsible sections */
            .consult-collapse-heading {
                cursor: pointer;
                user-select: none;
                display: flex;
                align-items: center;
                justify-content: space-between;
            }
            .consult-collapse-heading .collapse-icon {
                transition: transform 0.2s;
                font-size: 0.75rem;
            }
            .consult-collapse-heading[aria-expanded="false"] .collapse-icon {
                transform: rotate(-90deg);
            }

            /* Annotation textarea */
            #annotation {
                color: var(--carlos-primary);
            }

            /* Radio/checkbox CARLOS blue */
            .form-check-input:checked {
                background-color: var(--carlos-primary);
                border-color: var(--carlos-primary);
            }

            /* Specialist disclaimer indicator — shown when saved consultant is no longer in the directory */
            .consult-disclaimer-indicator {
                display: none;
                font-size: 24px;
            }
        </style>
    </head>


    <script type="text/javascript">

        var servicesName = new Object();   		// used as a cross reference table for name and number
        var services = new Array();				// the following are used as a 2D table for makes and models
        var specialists = new Array();
        var specialistFaxNumber = "";
        var servicesLoaded = false;  // Flag to track if services have been loaded

        /////////////////////////////////////////////////////////////////////
        // Load services via AJAX - accepts callback for proper sequencing
        function loadServicesFromServer(callback) {
            var xhr = new XMLHttpRequest();
            xhr.open('GET', '<%= request.getContextPath() %>/encounter/ConsultationLookupServices', true);
            xhr.onreadystatechange = function() {
                if (xhr.readyState === 4) {
                    if (xhr.status === 200) {
                        try {
                            var serviceList = JSON.parse(xhr.responseText);
                            processServices(serviceList);
                            servicesLoaded = true;
                            if (callback) callback();
                        } catch(e) {
                            console.error('Error parsing services JSON:', e);
                            if (callback) {
                                try {
                                    callback(e);
                                } catch (callbackError) {
                                    console.error('Error in loadServicesFromServer callback:', callbackError);
                                }
                            }
                        }
                    } else {
                        console.error('Failed to load services. HTTP status: ' + xhr.status);
                        if (callback) {
                            try {
                                callback(new Error('Failed to load services (HTTP ' + xhr.status + ')'));
                            } catch (callbackError) {
                                console.error('Error in loadServicesFromServer callback:', callbackError);
                            }
                        }
                    }
                }
            };
            xhr.send();
        }

        function processServices(serviceList) {
            allServicesData = serviceList; // Store for autocomplete
            for (var i = 0; i < serviceList.length; i++) {
                var service = serviceList[i];
                K(service.serviceId, service.serviceDesc);
            }
        }

        /////////////////////////////////////////////////////////////////////
        // Load specialists for a service via AJAX
        function loadSpecialistsForService(serviceId, callback) {
            // Check if already loaded
            if (services[serviceId] && services[serviceId].specialists.length > 0) {
                if (callback) callback();
                return;
            }

            var xhr = new XMLHttpRequest();
            xhr.open('GET', '<%= request.getContextPath() %>/encounter/ConsultationLookupSpecialists?serviceId=' + serviceId, true);
            xhr.onreadystatechange = function() {
                if (xhr.readyState === 4) {
                    if (xhr.status === 200) {
                        try {
                            var specialistList = JSON.parse(xhr.responseText);
                            // Ensure service exists in array before adding specialists
                            if (!services[serviceId]) {
                                services[serviceId] = new Service();
                            }
                            // Clear existing specialists to prevent duplicates on reload
                            services[serviceId].specialists = [];
                            for (var i = 0; i < specialistList.length; i++) {
                                var spec = specialistList[i];
                                addSpecialist(serviceId, spec.specId, spec.phone, spec.name, spec.fax, spec.address, spec.annotation);
                            }
                            if (callback) callback();
                        } catch(e) {
                            console.error('Error parsing specialists JSON:', e);
                            if (callback) {
                                try {
                                    callback(e);
                                } catch (callbackError) {
                                    console.error('Error in loadSpecialistsForService callback:', callbackError);
                                }
                            }
                        }
                    } else {
                        console.error('Failed to load specialists for service ' + serviceId + '. HTTP status: ' + xhr.status);
                        if (callback) {
                            try {
                                callback(new Error('Failed to load specialists for service ' + serviceId + ' (HTTP ' + xhr.status + ')'));
                            } catch (callbackError) {
                                console.error('Error in loadSpecialistsForService callback:', callbackError);
                            }
                        }
                    }
                }
            };
            xhr.send();
        }

        /////////////////////////////////////////////////////////////////////
        // Add specialist to array (with duplicate check)
        function addSpecialist(serviceId, specId, phone, name, fax, address, annotation) {
            var specs = services[serviceId].specialists;
            for (var i = 0; i < specs.length; i++) {
                if (specs[i].specNbr == specId) return; // Already exists
            }
            specs.push(new Specialist(serviceId, specId, phone, name, fax, address, annotation));
        }

        /////////////////////////////////////////////////////////////////////
        // Single function to populate specialist dropdown - handles all cases
        function populateSpecialistDropdown(serviceId, savedSpecialistId) {
            var dropdown = document.EctConsultationFormRequest2Form.specialist;

            // Defensive: services[-1] and its specialists array may not be initialized
            var defaultSpec = null;
            if (services && services[-1] && services[-1].specialists && services[-1].specialists.length > 0) {
                defaultSpec = services[-1].specialists[0];
            }

            var isExistingConsultation = (requestId && requestId != "null" && requestId != "");

            // Clear dropdown
            dropdown.options.length = 0;

            // For existing consultations, use blank first option; for new, use "All Specialists"
            if (isExistingConsultation) {
                dropdown.options[0] = new Option("", "");
            } else {
                dropdown.options[0] = new Option(
                    defaultSpec ? defaultSpec.specName : "Select a specialist",
                    defaultSpec ? defaultSpec.specNbr : ""
                );
            }

            if (!serviceId || serviceId == "-1" || serviceId == "null") {
                return; // No service selected
            }

            var specs = services[serviceId] ? services[serviceId].specialists : [];
            var foundSaved = false;

            for (var i = 0; i < specs.length; i++) {
                var spec = specs[i];
                var isSelected = (savedSpecialistId && spec.specNbr == savedSpecialistId);
                if (isSelected) foundSaved = true;
                dropdown.options[dropdown.options.length] = new Option(spec.specName, spec.specNbr, false, isSelected);
            }

            return foundSaved;
        }

        //-------------------------------------------------------------------

        /////////////////////////////////////////////////////////////////////
        // create car make objects and fill arrays
        //==========
        function K(serviceNumber, service) {

            //servicesName[service] = new ServicesName(serviceNumber);
            servicesName[service] = serviceNumber;
            services[serviceNumber] = new Service();
        }

        //-------------------------------------------------------------------

        //-----------------disableDateFields() disables date fields if "Patient Will Book" selected
        let hrmDetachPending = false;
        // Individual and bulk removals update the same hidden version after the server commits.
        async function withHrmDetachControls(operation) {
            if (hrmDetachPending) return;
            hrmDetachPending = true;
            const controls = Array.from(document.querySelectorAll('.remove-unavailable-hrm, #removeUnavailableHrm'))
                .filter(control => !control.disabled);
            controls.forEach(control => { control.disabled = true; });
            try {
                await operation();
            } finally {
                controls.forEach(control => { control.disabled = false; });
                hrmDetachPending = false;
            }
        }

        document.addEventListener('click', function (event) {
            const button = event.target.closest('.remove-unavailable-hrm');
            if (!button || button.disabled) return;
            event.preventDefault();
            return withHrmDetachControls(async function () {
                const result = button.parentElement.querySelector('.hrm-detach-result');
                const token = document.querySelector('#EctConsultationFormRequest2Form input[name="CSRF-TOKEN"]');
                const version = document.querySelector('#EctConsultationFormRequest2Form input[name="consultationVersion"]');
                try {
                    if (!token || !token.value) throw new Error('Missing CSRF token');
                    const response = await fetch('<carlos:encode value='<%= request.getContextPath() + "/encounter/DetachConsultationHrm" %>' context="javaScript"/>', {
                        method: 'POST', credentials: 'same-origin',
                        headers: {'Content-Type': 'application/x-www-form-urlencoded',
                            'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': token.value},
                        body: new URLSearchParams({requestId: button.dataset.request, associationId: button.dataset.association,
                            consultationVersion: version.value})
                    });
                    if (response.status !== 204) throw new Error('Detach refused');
                    await response.text();
                    const updated = response.headers.get('X-Consultation-Version');
                    if (updated) version.value = updated;
                    button.closest('tr').remove();
                    if (!document.querySelector('.remove-unavailable-hrm')) {
                        document.querySelectorAll('#consultAttachmentsNotIncluded li[data-hrm-omission="true"]').forEach(row => row.remove());
                        const notice = document.getElementById('consultAttachmentsNotIncluded');
                        if (notice && !notice.querySelector('li')) notice.remove();
                    }
                } catch (error) {
                    result.textContent = '<carlos:encode value="${hrmDetachFailureText}" context="javaScript"/>';
                }
            });
        });

        var readOnlyConsult = <%= canWriteConsult ? "false" : "true" %>;
        var disableFields = readOnlyConsult;

        ////////////////////////////////////////////////////////////////////
        // All-specialists data for autocomplete (loaded once on page ready)
        var allSpecialistsData = [];
        var allServicesData = [];
        var lastResolvedServiceId = '';

        function loadAllSpecialistsData(callback) {
            jQuery.ajax({
                <%-- A saved request can be for a service that is no longer in use. Its consultants stay in the list. --%>
                url: ctx + '/encounter/ConsultationLookupAllSpecialists<% if (requestId != null && consultUtil.getService() != null && !consultUtil.getService().isBlank()) { %>?savedServiceId=<carlos:encode value='<%= consultUtil.getService() %>' context="uriComponent"/><% } %>',
                method: 'GET',
                dataType: 'json',
                success: function(data) {
                    allSpecialistsData = data;
                    if (callback) callback();
                },
                error: function(xhr, status, err) {
                    console.error('Failed to load all specialists:', err);
                    if (callback) callback();
                }
            });
        }

        // Ocean's toolbar puts a jQuery of its own in place of the page's once it has loaded. That copy
        // knows nothing about the two lists below, so their code keeps the copy the page came with.
        const pageJQuery = jQuery;

        function initServiceAutocomplete() {
            const jQuery = pageJQuery;
            jQuery('#serviceInput').autocomplete({
                minLength: 0,
                source: function(request, response) {
                    var term = request.term.toLowerCase();
                    var results = allServicesData.filter(function(s) {
                        return !term || s.serviceDesc.toLowerCase().indexOf(term) >= 0;
                    });
                    response(jQuery.map(results, function(s) {
                        return { label: s.serviceDesc, value: s.serviceDesc, id: s.serviceId };
                    }));
                },
                select: function(event, ui) {
                    jQuery('#serviceInput').val(ui.item.label);
                    jQuery('#service').val(ui.item.id);
                    onServiceSelected(ui.item.id);
                    return false;
                },
                focus: function() { return false; }
            });
            jQuery('#serviceInput').on('click', function() {
                jQuery(this).autocomplete('search', '');
            });
            // #service is the field actually posted, and the select handler above is the only
            // thing that ever wrote it. The id therefore survived the clinician clearing the
            // visible text, so a service that looked deselected was still submitted and the
            // submit guard (see issue #2241) approved a value nobody could see. Re-resolve the
            // hidden id from the visible text on every edit: an exact service name keeps its
            // id, anything else clears it.
            //
            // Keep the last valid id while the text is only a partial/unknown value. That lets us
            // avoid wiping dependent fields on every keystroke while still detecting when the
            // clinician has manually entered a different exact service name.
            jQuery('#serviceInput').on('input', function() {
                var previousServiceId = lastResolvedServiceId;
                var typed = jQuery(this).val().trim().toLowerCase();
                var matchedId = '';
                for (var i = 0; i < allServicesData.length; i++) {
                    var description = (allServicesData[i].serviceDesc || '').trim().toLowerCase();
                    if (description === typed) {
                        matchedId = allServicesData[i].serviceId;
                        break;
                    }
                }
                jQuery('#service').val(matchedId);
                if (matchedId !== '') {
                    if (String(matchedId) !== String(previousServiceId || '')) {
                        onServiceSelected(matchedId);
                    }
                }
            });
        }

        function initSpecialistAutocomplete() {
            const jQuery = pageJQuery;
            var acWidget = jQuery('#specialistInput').autocomplete({
                minLength: 0,
                source: function(request, response) {
                    var term = request.term.toLowerCase();
                    var digits = term.replace(/\D/g, '').replace(/^1(?=\d{10}$|310\d{4}$)/, '');
                    function numberMatches(value) {
                        return digits !== '' && value && value.replace(/\D/g, '').indexOf(digits) >= 0;
                    }
                    var selectedServiceId = jQuery('#service').val();
                    var filtered = allSpecialistsData.filter(function(s) {
                        if (selectedServiceId && selectedServiceId !== '' && selectedServiceId !== '-1') {
                            if (s.serviceIds.indexOf(parseInt(selectedServiceId)) === -1) return false;
                        }
                        if (!term) return true;
                        return (s.name && s.name.toLowerCase().indexOf(term) >= 0) ||
                               (s.address && s.address.toLowerCase().indexOf(term) >= 0) ||
                               numberMatches(s.phone) || numberMatches(s.fax) ||
                               (s.serviceNames && s.serviceNames.join(' ').toLowerCase().indexOf(term) >= 0);
                    });
                    response(filtered.slice(0, 25));
                },
                select: function(event, ui) {
                    jQuery('#specialistInput').val(ui.item.name);
                    jQuery('#specialist').val(ui.item.specId);
                    onSpecialistSelected(ui.item);
                    return false;
                },
                focus: function() { return false; }
            }).data('ui-autocomplete');

            if (acWidget) {
                // HTML encoding helper — pure-string implementation avoids DOM text/innerHTML round-trip.
                // IMPORTANT: & must be replaced first to prevent double-encoding of other entity references.
                function escapeHtml(text) {
                    return String(text == null ? '' : text)
                        .replace(/&/g, '&amp;')
                        .replace(/</g, '&lt;')
                        .replace(/>/g, '&gt;')
                        .replace(/"/g, '&quot;')
                        .replace(/'/g, '&#x27;')
                        .replace(/\//g, '&#x2F;');
                }
                acWidget._renderItem = function(ul, item) {
                    var serviceBadges = (item.serviceNames || []).map(function(sn) {
                        return '<span class="badge rounded-pill border border-primary text-primary ms-1" style="font-size:0.65rem;">' + escapeHtml(sn) + '</span>';
                    }).join('');
                    var namePart = '<strong class="specialist-ac-name">' + escapeHtml(item.name) + '</strong>';
                    var details = [];
                    if (item.address) details.push(escapeHtml(item.address));
                    if (item.phone) details.push('Tel: ' + escapeHtml(item.phone));
                    if (item.fax) details.push('Fax: ' + escapeHtml(item.fax));
                    var detailLine = details.length ? '<div class="specialist-ac-details">' + details.join(' &bull; ') + '</div>' : '';
                    return jQuery('<li>')
                        .append('<div class="d-flex justify-content-between align-items-center">' + namePart + '<span>' + serviceBadges + '</span></div>' + detailLine)
                        .appendTo(ul);
                };
            }

            // Editing the visible name invalidates the previous hidden directory id.
            jQuery('#specialistInput').on('input', function() {
                jQuery('#specialist').val('');
            });
            jQuery('#specialistInput').on('click', function() {
                jQuery(this).autocomplete('search', '');
            });
        }

        function onServiceSelected(serviceId) {
            lastResolvedServiceId = String(serviceId || '');
            // Clear specialist selection when service changes
            jQuery('#specialistInput').val('');
            jQuery('#specialist').val('');
            var form = document.EctConsultationFormRequest2Form;
            form.phone.value = '';
            form.fax.value = '';
            form.address.value = '';
            document.getElementById('annotation').value = '';
            document.getElementById('eFormButton').style.display = 'none';
            <%if (canFaxConsult) {%>
            specialistFaxNumber = '';
            updateFaxButton();
            <%}%>
        }

        function onSpecialistSelected(specData) {
            var form = document.EctConsultationFormRequest2Form;
            form.phone.value = specData.phone || '';
            form.fax.value = specData.fax || '';
            form.address.value = specData.address || '';

            // Set service to the first service of this specialist if no service currently selected
            var currentService = jQuery('#service').val();
            if ((!currentService || currentService === '' || currentService === '-1') && specData.serviceIds && specData.serviceIds.length > 0) {
                jQuery('#service').val(specData.serviceIds[0]);
                jQuery('#serviceInput').val(specData.serviceNames ? specData.serviceNames[0] : '');
                lastResolvedServiceId = String(specData.serviceIds[0]);
            }

            document.getElementById('consult-disclaimer').style.display = 'none';

            <%if (canFaxConsult) {%>
            specialistFaxNumber = specData.fax ? specData.fax.trim() : '';
            updateFaxButton();
            <%}%>

            jQuery.post(ctx + '/getProfessionalSpecialist', { id: specData.specId }, function(xml) {
                applySpecialistDetails(specData.specId, xml);
            });
        }

        /**
         * Applies a getProfessionalSpecialist answer for requestedSpecId, unless another specialist
         * (or none) has been chosen since it was asked for. The answers can arrive out of order, and
         * a launch link's preselection asks as the page loads: a slower answer for the earlier
         * choice must not replace the chosen specialist's referral instructions and eForm link.
         */
        function applySpecialistDetails(requestedSpecId, xml) {
            if (String(jQuery('#specialist').val()) !== String(requestedSpecId)) return;
            document.getElementById('annotation').value = xml.annotation || '';
            updateEFormLink(xml.eformId);
        }
    </script>

    <oscar:oscarPropertiesCheck defaultVal="false" value="true" property="CONSULTATION_PATIENT_WILL_BOOK">
        <script type="text/javascript">


            function disableDateFields() {
                if (document.forms[0].patientWillBook.checked) {
                    setDisabledDateFields(document.forms[0], true);
                } else {
                    setDisabledDateFields(document.forms[0], false);
                }
            }
        </script>
    </oscar:oscarPropertiesCheck>

    <oscar:oscarPropertiesCheck defaultVal="false" value="false" property="CONSULTATION_PATIENT_WILL_BOOK">
        <script type="text/javascript">

            function disableDateFields() {

                setDisabledDateFields(document.forms[0], false);

            }
        </script>
    </oscar:oscarPropertiesCheck>


    <script type="text/javascript">

        const clinicalDataAddresses = {
            Medications: "${ pageContext.request.contextPath }/oscarConsultationRequest/consultationClinicalDataMedications",
            LongTermMedications: "${ pageContext.request.contextPath }/oscarConsultationRequest/consultationClinicalDataLongTermMedications",
            Allergies: "${ pageContext.request.contextPath }/oscarConsultationRequest/consultationClinicalDataAllergies",
            IssueNote: "${ pageContext.request.contextPath }/oscarConsultationRequest/consultationClinicalDataIssueNote"
        };

        function getClinicalData(kind, data, target) {
            jQuery.ajax({
                method: "POST",
                url: clinicalDataAddresses[kind],
                data: data,
                dataType: 'JSON',
                success: function (data) {
                    var current = jQuery(target).val();
                    if (current && current.trim().length > 0) {
                        jQuery(target).val(current + "\n" + data.note);
                    } else {
                        jQuery(target).val(data.note);
                    }
                }
            });
        }

        function appendAutoImportedClinicalSection(target, label, note) {
            if (!note || note.trim().length === 0) return;
            var section = "**" + label + ":** " + note.trim();
            var current = jQuery(target).val();
            if (current && current.trim().length > 0) {
                jQuery(target).val(current + "\n" + section);
            } else {
                jQuery(target).val(section);
            }
        }

        /**
         * Auto-pulls configured CPP history sections into the clinical
         * information textarea for new consultations.
         */
        function autoImportClinicalHistory(demographicNo) {
            if (readOnlyConsult) {
                return;
            }
            var target = "#clinicalInformation";
            var issueTypes = [];
            <% if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_PAST_MEDICAL_HISTORY", "false"))) { %>
            issueTypes.push({issueType: "MedHistory", label: "Past Medical History"});
            <% } %>
            <% if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_SOCIAL_HISTORY", "false"))) { %>
            issueTypes.push({issueType: "SocHistory", label: "Social History"});
            <% } %>
            <% if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_FAMILY_HISTORY", "false"))) { %>
            issueTypes.push({issueType: "FamHistory", label: "Family History"});
            <% } %>
            <% if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_ONGOING_CONCERNS", "false"))) { %>
            issueTypes.push({issueType: "Concerns", label: "Ongoing Concerns"});
            <% } %>
            <% if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_REMINDERS", "false"))) { %>
            issueTypes.push({issueType: "Reminders", label: "Reminders"});
            <% } %>
            var idx = 0;

            function fetchNext() {
                if (idx >= issueTypes.length) return;
                var section = issueTypes[idx];
                idx++;
                jQuery.ajax({
                    method: "POST",
                    url: "${ pageContext.request.contextPath }/oscarConsultationRequest/consultationClinicalDataIssueNote",
                    data: { issueType: section.issueType, demographicNo: demographicNo },
                    dataType: 'JSON',
                    success: function (data) {
                        appendAutoImportedClinicalSection(target, section.label, data.note);
                        fetchNext();
                    },
                    error: function () { console.warn('Failed to auto-import ' + section.issueType + ' for consultation'); fetchNext(); }
                });
            }

            fetchNext();
        }

        /**
         * Populates the shared import dropdown menus dynamically to avoid duplicating
         * the same menu markup for each clinical textarea section.
         */
        function buildImportMenus() {
            if (readOnlyConsult) {
                return;
            }
            var fullImportItems = [
                {cls: 'clinicalData', prefix: 'SocHistory', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportSocHistory"/>'},
                {cls: 'clinicalData', prefix: 'FamHistory', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportFamHistory"/>'},
                {cls: 'clinicalData', prefix: 'MedHistory', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportMedHistory"/>'},
                {cls: 'clinicalData', prefix: 'Concerns', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportConcerns"/>'},
                {cls: 'clinicalData', prefix: 'OMeds', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportOtherMeds"/>'},
                {cls: 'clinicalData', prefix: 'Reminders', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportReminders"/>'},
                {cls: 'clinicalData', prefix: 'RiskFactors', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportRiskFactors"/>'},
                {divider: true},
                {cls: 'medicationData', prefix: 'fetchMedications', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportActiveMedications"/>'},
                {cls: 'medicationData', prefix: 'fetchLongTermMedications', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportLongTermMedications"/>'}
            ];
            var medsOnlyItems = [
                {cls: 'clinicalData', prefix: 'OMeds', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportOtherMeds"/>'},
                {cls: 'medicationData', prefix: 'fetchMedications', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportActiveMedications"/>'},
                {cls: 'medicationData', prefix: 'fetchLongTermMedications', label: '<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnImportLongTermMedications"/>'}
            ];

            jQuery('.consult-import-menu').each(function() {
                var target = String(jQuery(this).data('target')).replace(/[^a-zA-Z0-9_-]/g, '');
                var $menu = jQuery(this).empty();
                for (var i = 0; i < fullImportItems.length; i++) {
                    var item = fullImportItems[i];
                    if (item.divider) { $menu.append('<li><hr class="dropdown-divider"></li>'); continue; }
                    var $a = jQuery('<a>').addClass('dropdown-item').addClass(item.cls)
                        .attr('id', item.prefix + '_' + target)
                        .attr('href', 'javascript:void(0);')
                        .text(item.label);
                    $menu.append(jQuery('<li>').append($a));
                }
            });
            jQuery('.consult-import-menu-meds').each(function() {
                var target = String(jQuery(this).data('target')).replace(/[^a-zA-Z0-9_-]/g, '');
                var $menu = jQuery(this).empty();
                for (var i = 0; i < medsOnlyItems.length; i++) {
                    var item = medsOnlyItems[i];
                    var $a = jQuery('<a>').addClass('dropdown-item').addClass(item.cls)
                        .attr('id', item.prefix + '_' + target)
                        .attr('href', 'javascript:void(0);')
                        .text(item.label);
                    $menu.append(jQuery('<li>').append($a));
                }
            });
        }

        jQuery(document).ready(function () {
            buildImportMenus();
            initAppointmentTimeDisplay();

            // Attach event listeners for selects that previously used inline onchange
            var providerNoSelect = document.getElementById('providerNoSelect');
            if (providerNoSelect) {
                providerNoSelect.addEventListener('change', function() {
                    switchProvider(this.value);
                    updateSignatureProvider(this.value);
                });
            }
            var specialistHctSelect = document.getElementById('specialist');
            if (specialistHctSelect && specialistHctSelect.tagName === 'SELECT') {
                specialistHctSelect.addEventListener('change', function() { getSpecialist(this); });
            }
            var siteNameSelect = document.getElementById('siteName');
            if (siteNameSelect) {
                siteNameSelect.addEventListener('change', function() {
                    this.style.backgroundColor = this.options[this.selectedIndex].style.backgroundColor;
                });
                // Apply initial background color on load
                if (siteNameSelect.options.length > 0) {
                    siteNameSelect.style.backgroundColor = siteNameSelect.options[siteNameSelect.selectedIndex].style.backgroundColor;
                }
            }


            jQuery(document).on('click', '.medicationData', function () {
                if (readOnlyConsult) {
                    return;
                }
                var data = new Object();
                var target = "#" + this.id.split("_")[1];
                data.demographicNo = <carlos:encode value='<%= demo %>' context="javaScript"/>;
                // The id is "fetch", the kind of data and the field: fetchAllergies_allergies
                getClinicalData(this.id.split("_")[0].slice("fetch".length), data, target)
            });

            jQuery(document).on('click', '.clinicalData', function () {
                if (readOnlyConsult) {
                    return;
                }
                var data = new Object();
                var target = "#" + this.id.split("_")[1];
                data.issueType = this.id.split("_")[0];
                data.demographicNo = <carlos:encode value='<%= demo %>' context="javaScript"/>;
                getClinicalData("IssueNote", data, target)
            });

            // Auto-import configured CPP history sections for new consultations
            <% if (canWriteConsult && requestId == null && demo != null && request.getAttribute("validateError") == null) { %>
            var clinical = jQuery("#clinicalInformation").val();
            if (!clinical || clinical.trim().length === 0) {
                autoImportClinicalHistory(<carlos:encode value='<%= demo %>' context="javaScript"/>);
            }
            <% } %>
        })

        function setDisabledDateFields(form, disabled) {
            var timeDisplay = document.getElementById('appointmentTimeDisplay');
            if (timeDisplay) timeDisplay.disabled = disabled;
            var clearTimeBtn = document.getElementById('clearTimeBtn');
            if (clearTimeBtn) clearTimeBtn.disabled = disabled;
            var appointmentDate = document.getElementById('appointmentDate');
            if (appointmentDate) appointmentDate.disabled = disabled;
            var shouldClear = disabled && form.patientWillBook && form.patientWillBook.checked;
            if (shouldClear) {
                // Clear date and hidden time fields so they are not submitted when patient will book
                if (appointmentDate) appointmentDate.value = '';
                document.getElementById('appointmentHour').value = '';
                document.getElementById('appointmentMinute').value = '';
                document.getElementById('appointmentPm').value = 'AM';
                if (timeDisplay) timeDisplay.value = '';
            }
        }

        function disableEditing() {
            if (disableFields) {
                var form = document.forms[0];

                setDisabledDateFields(form, disableFields);

                form.status[0].disabled = disableFields;
                form.status[1].disabled = disableFields;
                form.status[2].disabled = disableFields;
                form.status[3].disabled = disableFields;

                form.referalDate.disabled = disableFields;
                if (!readOnlyConsult && form.providerNo) {
                    form.providerNo.selectedIndex = -1;
                }
                disableIfExists(form.providerNo, disableFields);
                disableIfExists(document.getElementById('providerNoSelect'), disableFields);
                disableIfExists(form.specialist, disableFields);
                disableIfExists(form.service, disableFields);
                disableIfExists(document.getElementById('specialistInput'), disableFields);
                disableIfExists(document.getElementById('serviceInput'), disableFields);
                form.urgency.disabled = disableFields;
                form.phone.disabled = disableFields;
                form.fax.disabled = disableFields;
                form.address.disabled = disableFields;
                disableIfExists(form.patientWillBook, disableFields);
                form.sendTo.disabled = disableFields;

                form.appointmentNotes.disabled = disableFields;
                form.reasonForConsultation.disabled = disableFields;
                form.clinicalInformation.disabled = disableFields;
                form.concurrentProblems.disabled = disableFields;

                form.currentMedications.disabled = disableFields;
                form.allergies.disabled = disableFields;
                form.annotation.disabled = disableFields;
                form.appointmentDate.disabled = disableFields;
                form.followUpDate.disabled = disableFields;
                disableIfExists(form.letterheadFax, disableFields);

                disableIfExists(form.update, disableFields);
                disableIfExists(form.updateAndPrint, disableFields);
                disableIfExists(form.updateAndFax, disableFields);

                disableIfExists(form.submitSaveOnly, disableFields);
                disableIfExists(form.submitAndPrint, disableFields);
                disableIfExists(form.submitAndFax, disableFields);

                // Calendar elements removed - using native HTML5 date inputs
            }
        }

        function disableIfExists(item, disabled) {
            if (item == null) return;
            if (typeof item.disabled === 'undefined' && typeof item.length === 'number') {
                Array.prototype.forEach.call(item, function (node) {
                    if (node != null) {
                        node.disabled = disabled;
                    }
                });
                return;
            }
            item.disabled = disabled;
        }

        function hideElement(elementId) {
            let element = document.getElementById(elementId)
            if (element != null) {
                element.style.display = 'none';
            }
        }

        //------------------------------------------------------------------------------------------
        /////////////////////////////////////////////////////////////////////
        // Specialist constructor
        function Specialist(makeNumber, specNum, phoneNum, SpecName, SpecFax, SpecAddress, SpecAnnotation) {
            this.specId = makeNumber;
            this.specNbr = specNum;
            this.phoneNum = phoneNum;
            this.specName = SpecName;
            this.specFax = SpecFax;
            this.specAddress = SpecAddress;
            this.specAnnotation = SpecAnnotation || undefined;
        }

        // Service constructor
        function Service() {
            this.specialists = new Array();
        }

        // Service name constructor (legacy)
        function ServicesName(makeNumber) {
            this.serviceNumber = makeNumber;
        }

        // Legacy D() function - now uses addSpecialist
        function D(servNumber, specNum, phoneNum, SpecName, SpecFax, SpecAddress, SpecAnnotation) {
            if (!services[servNumber]) {
                services[servNumber] = new Service();
            }
            addSpecialist(servNumber, specNum, phoneNum, SpecName, SpecFax, SpecAddress, SpecAnnotation);
        }

        //-------------------------------------------------------------------

        /////////////////////////////////////////////////////////////////////
        // Called when user changes service dropdown
        function fillSpecialistSelect(aSelectedService) {
            document.getElementById("eFormButton").style.display = "none";

            var selectedIdx = aSelectedService.selectedIndex;
            var serviceId = (aSelectedService.options[selectedIdx]).value;

            // Clear form fields
            document.EctConsultationFormRequest2Form.phone.value = "";
            document.EctConsultationFormRequest2Form.fax.value = "";
            document.EctConsultationFormRequest2Form.address.value = "";
            document.getElementById("annotation").value = "";

            if (selectedIdx == 0 || serviceId == "-1") {
                populateSpecialistDropdown(null, null);
                return;
            }

            // Load specialists and populate dropdown
            loadSpecialistsForService(serviceId, function() {
                populateSpecialistDropdown(serviceId, null);
            });
        }

        //-------------------------------------------------------------------

        /////////////////////////////////////////////////////////////////////
        // Initialize consultation - called AFTER services are loaded
        /**
         * Which service and specialist a new consultation should open with, given what the
         * opening link asked for. OSCAR's consultation page took serviceId, or service (the
         * service's description) together with specialist, and installed eForms still send them:
         * the Rourke Baby Record's "Community Resources" links are the known caller.
         *
         * Returns {service, specialist}; either may be null. A specialist is offered only when
         * it is in the directory and, where a service was named too, offers that service: the
         * link is a suggestion, and one that does not fit the directory is dropped, not guessed at.
         */
        function resolveLaunchReferral(launch, servicesData, specialistsData) {
            var wantedId = String(launch.serviceId || '').trim();
            var wantedName = String(launch.serviceName || '').trim().toLowerCase();
            var wantedSpecialist = String(launch.specialistId || '').trim();
            var service = null;
            var specialist = null;
            var i;
            for (i = 0; i < servicesData.length && !service; i++) {
                var candidate = servicesData[i];
                if (wantedId !== '') {
                    if (String(candidate.serviceId) === wantedId) service = candidate;
                } else if (wantedName !== ''
                        && String(candidate.serviceDesc || '').trim().toLowerCase() === wantedName) {
                    service = candidate;
                }
            }
            // A service was asked for and is not offered here: the specialist came with it.
            var serviceMissing = !service && (wantedId !== '' || wantedName !== '');
            for (i = 0; i < specialistsData.length && !specialist && wantedSpecialist !== '' && !serviceMissing; i++) {
                var person = specialistsData[i];
                if (String(person.specId) !== wantedSpecialist) continue;
                if (service && (person.serviceIds || []).map(String).indexOf(String(service.serviceId)) === -1) break;
                specialist = person;
            }
            return {service: service, specialist: specialist};
        }

        /** Applies resolveLaunchReferral to the form, unless the clinician has already chosen. */
        function preselectLaunchReferral(launch) {
            if (jQuery('#serviceInput').val() || jQuery('#specialistInput').val()) return;
            var chosen = resolveLaunchReferral(launch, allServicesData, allSpecialistsData);
            if (chosen.service) {
                jQuery('#serviceInput').val(chosen.service.serviceDesc);
                jQuery('#service').val(chosen.service.serviceId);
                onServiceSelected(chosen.service.serviceId);
            }
            if (chosen.specialist) {
                jQuery('#specialistInput').val(chosen.specialist.name);
                jQuery('#specialist').val(chosen.specialist.specId);
                onSpecialistSelected(chosen.specialist);
            }
        }

        function restoreDraftConsultant(id, unavailableLabel) {
            // Clear the stored recipient's contact fields and fax destination before resolving the draft.
            onServiceSelected(jQuery('#service').val());
            if (!id || id === 'null' || id === '-1') return;
            jQuery('#specialist').val(id);
            const chosen = allSpecialistsData.find(s => String(s.specId) === String(id));
            if (chosen) {
                jQuery('#specialistInput').val(chosen.name);
                onSpecialistSelected(chosen);
            } else {
                jQuery('#specialistInput').val(unavailableLabel + ' (' + id + ')');
            }
        }

        function initializeConsultation(savedService, savedServiceName, savedSpecialist, savedSpecName, savedPhone, savedFax, savedAddress) {
            // Set service autocomplete input and hidden value
            if (savedService && savedService !== 'null' && savedService !== '-1') {
                jQuery('#service').val(savedService);
                jQuery('#serviceInput').val(savedServiceName || '');
                lastResolvedServiceId = String(savedService);
                // Maintain legacy data structure for backward compatibility
                if (!services[savedService]) {
                    K(savedService, savedServiceName);
                }
            }

            // Set specialist autocomplete input and hidden value
            if (savedSpecialist && savedSpecialist !== 'null') {
                jQuery('#specialist').val(savedSpecialist);
                jQuery('#specialistInput').val(savedSpecName || '');

                // Fill phone/fax/address from saved values
                var form = document.EctConsultationFormRequest2Form;
                if (savedPhone) form.phone.value = savedPhone;
                if (savedFax) form.fax.value = savedFax;
                if (savedAddress) form.address.value = savedAddress;

                <%if (canFaxConsult) {%>
                if (savedFax) { specialistFaxNumber = savedFax.trim(); updateFaxButton(); }
                <%}%>

                // Check if specialist is still in the directory; show disclaimer if not
                var foundInData = allSpecialistsData.some(function(s) { return String(s.specId) === String(savedSpecialist); });
                if (!foundInData) {
                    document.getElementById('consult-disclaimer').style.display = 'inline';
                }

                // Load additional specialist data (annotation, eform). Through the selection check:
                // the clinician may choose another specialist before this answer arrives.
                jQuery.post(ctx + '/getProfessionalSpecialist', {id: savedSpecialist}, function(xml) {
                    applySpecialistDetails(savedSpecialist, xml);
                });
            }
        }

        //-------------------------------------------------------------------
        /////////////////////////////////////////////////////////////////////
        function onSelectSpecialist(SelectedSpec) {
            var selectedIdx = SelectedSpec.selectedIndex;
            var form = document.EctConsultationFormRequest2Form;

            if (selectedIdx == null || selectedIdx === -1 || (SelectedSpec.options[selectedIdx]).value === "-1") {   		//if its the first item set everything to blank
                form.phone.value = ("");
                form.fax.value = ("");
                form.address.value = ("");
                document.getElementById("annotation").value = "";

                <%
		if (canFaxConsult) {//
		%>
                specialistFaxNumber = "";
                updateFaxButton();
                <% } %>

                return;
            }
            var selectedService = document.EctConsultationFormRequest2Form.service.value;  				// get the service that is selected now
            var specs = (services[selectedService].specialists); 			// get all the specs the offer this service

            // load the text fields with phone fax and address for past consult review even if spec has been removed from service list
            <%if(requestId!=null && ! "null".equals( consultUtil.specialist ) ){ %>
            form.phone.value = '<carlos:encode value='<%= consultUtil.specPhone %>' context="javaScriptBlock"/>';
            form.fax.value = '<carlos:encode value='<%= consultUtil.specFax %>' context="javaScriptBlock"/>';
            form.address.value = '<carlos:encode value='<%= consultUtil.specAddr %>' context="javaScriptBlock"/>';

            //make sure this dislaimer is displayed
            document.getElementById("consult-disclaimer").style.display = 'inline';
            <%}%>


            for (var idx = 0; idx < specs.length; ++idx) {
                aSpeci = specs[idx];									// get the specialist Object for the currently selected spec
                if (aSpeci.specNbr == SelectedSpec.value) {
                    form.phone.value = (aSpeci.phoneNum.replace(null, ""));
                    form.fax.value = (aSpeci.specFax.replace(null, ""));					// load the text fields with phone fax and address
                    form.address.value = (aSpeci.specAddress.replace(null, ""));

                    //since there is a match make sure the dislaimer is hidden
                    document.getElementById("consult-disclaimer").style.display = 'none';

                    <%
                if (canFaxConsult) {//
				%>
                    specialistFaxNumber = aSpeci.specFax.trim();
                    updateFaxButton();
                    <% } %>

                    jQuery.post(ctx + "/getProfessionalSpecialist", {id: aSpeci.specNbr},
                        function (xml) {
                            console.log(xml);
                            let annotation = document.getElementById("annotation");
                            annotation.value = xml.annotation;
                            updateEFormLink(xml.eformId)
                        }
                    );

                    break;
                  <c:set var="__enc_1"><carlos:encode value='<%= demo %>' context="uriComponent"/></c:set>
              }
            }//spec loop

        }

        function updateEFormLink(eformID) {
            if (eformID > 0) {
                let eFormURL = '<%=request.getContextPath()%>/eform/efmformadd_data?fid=' + eformID + '&demographic_no=<carlos:encode value='${__enc_1}' context="javaScript"/>&appointment=null';
                document.getElementById("eFormButton").style.display = "inline";
                document.getElementById("eFormButton").onclick = function () {
                    popup(eFormURL);
                };  //opening as a popup deliberately because the consult is already a popup so best to just have another popup
            } else {
                document.getElementById("eFormButton").style.display = "none";
            }
        }

        //-----------------------------------------------------------------

        /////////////////////////////////////////////////////////////////////
        function FillThreeBoxes(serNbr) {

            var selectedService = document.EctConsultationFormRequest2Form.service.value;  				// get the service that is selected now
            var specs = (services[selectedService].specialists);					// get all the specs the offer this service

            for (var idx = 0; idx < specs.length; ++idx) {
                aSpeci = specs[idx];									// get the specialist Object for the currently selected spec
                if (aSpeci.specNbr == serNbr) {
                    document.EctConsultationFormRequest2Form.phone.value = (aSpeci.phoneNum);
                    document.EctConsultationFormRequest2Form.fax.value = (aSpeci.specFax);					// load the text fields with phone fax and address
                    document.EctConsultationFormRequest2Form.address.value = (aSpeci.specAddress);
                    <%
                if (canFaxConsult) {//
				%>
                    specialistFaxNumber = aSpeci.specFax.trim();
                    updateFaxButton();
                    <% } %>
                    break;
                }
            }
        }

        //-----------------------------------------------------------------

        //-->

        function BackToOscar() {
            window.close();
        }

        function rs(n, u, w, h, x) {
            args = "width=" + w + ",height=" + h + ",resizalbe=yes,scrollbars=yes,status=0,top=60,left=30";
            remote = window.open(u, n, args);
            if (remote != null) {
                if (remote.opener == null)
                    remote.opener = self;
            }
            if (x == 1) {
                return remote;
            }
        }

        var DocPopup = null;

        function popup(location) {
            DocPopup = window.open(location, "_blank", "height=380,width=580");

            if (DocPopup != null) {
                if (DocPopup.opener == null) {
                    DocPopup.opener = self;
                }
            }
        }

        function popupAttach(height, width, url, windowName) {
            var page = url;
            windowprops = "height=" + height + ",width=" + width + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
            var popup = window.open(url, windowName, windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
            }
            popup.focus();
            return false;
        }

        function popupOscarCal(vheight, vwidth, varpage) { //open a new popup window
            var page = varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=no,menubars=no,toolbars=no,resizable=no,screenX=0,screenY=0,top=20,left=20";
            var popup = window.open(varpage, "<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgCal"/>", windowprops);

            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
            }
        }

    </script>

    <oscar:oscarPropertiesCheck value="true" property="ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS"
                                defaultVal="false">
        <script type="text/javascript">
            //<!--
            function checkFormHCT() {

                var msg = "Please select a Consultant. Or add a Consultant using edit Health Care Team.";
                var specialistElement = document.EctConsultationFormRequest2Form.specialist.options;
                // The empty-team placeholder (#6202) is a disabled, pre-selected option with no
                // value: selectedIndex is 0, yet nothing would be posted. Treat it as no choice.
                var selectedSpecialist = specialistElement && specialistElement.selectedIndex >= 0
                    ? specialistElement[specialistElement.selectedIndex] : null;
                if (!selectedSpecialist || selectedSpecialist.disabled || !/^[1-9][0-9]*$/.test(selectedSpecialist.value)) {
                    document.EctConsultationFormRequest2Form.specialist.focus();
                    alert(msg);
                    return false;
                }

                msg = "The selected consultant contains an invalid specialty type. Please add or correct the current specialty using edit Health Care Team";
                var serviceElement = document.EctConsultationFormRequest2Form.service;
                if (!serviceElement || serviceElement.value == "") {
                    document.EctConsultationFormRequest2Form.service.focus();
                    alert(msg);
                    return false;
                }

                return true;
            }

            //-->
        </script>
    </oscar:oscarPropertiesCheck>

    <fmt:message var="consultRefDateLabel" key="encounter.oscarConsultationRequest.ConsultationFormRequest.formRefDate"/>
    <fmt:message var="consultApptDateLabel" key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnAppointmentDate"/>
    <fmt:message var="consultFollowUpLabel" key="encounter.oscarConsultationRequest.ConsultationFormRequest.formLastFollowup"/>
    <fmt:message var="consultInvalidDateMessage" key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgInvalidDate">
        <fmt:param value="__FIELD__"/>
    </fmt:message>
    <script type="text/javascript">
        var consultDateLabels = {
            referalDate: '${carlos:forJavaScript(consultRefDateLabel)}',
            appointmentDate: '${carlos:forJavaScript(consultApptDateLabel)}',
            followUpDate: '${carlos:forJavaScript(consultFollowUpLabel)}'
        };
        var consultDateMessage = '${carlos:forJavaScript(consultInvalidDateMessage)}';

        /**
         * Sends the form to the address of the pressed button, unless something has to be corrected first.
         *
         * options.faxNumber: the consultant needs a fax number
         * options.unsaved: prints what is in the form without saving it, and the page stays
         */
        function checkForm(address, options) {
            const form = document.EctConsultationFormRequest2Form;
            // A typed name is not a directory selection. The team picker has its own validation.
            var consultant = document.getElementById('specialist');
            var consultantInput = document.getElementById('specialistInput');
            if (!options?.unsaved && consultantInput && consultant
                    && !/^[1-9][0-9]*$/.test(consultant.value)) {
                alert('Please select an active consultant from the consultant directory before saving.');
                consultantInput.focus();
                return false;
            }
            // A date the browser cannot read (an impossible day such as 30 February) posts as an
            // empty value, which would save the referral without that date or, on Update, clear the
            // stored one, and an unsaved Print Preview would print without it. Refuse it and name the
            // field instead (issue #5272).
            var unreadableDate = ['referalDate', 'appointmentDate', 'followUpDate'].map(function (id) {
                return document.getElementById(id);
            }).filter(function (input) {
                return input && !input.disabled && input.validity && input.validity.badInput;
            })[0];
            if (unreadableDate) {
                alert(consultDateMessage.replace('__FIELD__', consultDateLabels[unreadableDate.id]));
                unreadableDate.focus();
                return false;
            }
            ShowSpin(true);
            var success = true;
            var isEReferral = document.getElementById('isOceanEReferral') !== null;

            if (!isEReferral && typeof checkFormHCT === "function") {
                if (!checkFormHCT()) {
                    HideSpin();
                    return false;
                }
            }

            var msg = "<fmt:message key="Errors.service.noServiceSelected"/>";
            // `service` is rendered three different ways: a hidden input paired with the
            // #serviceInput autocomplete (Health Care Team off), a hidden input fixed at "0"
            // (Health Care Team on), and no field at all on an eReferral, where the service is
            // read-only text. Reading `.options` only worked for a <select> that this form no
            // longer renders, so this guard silently passed for every real submission and let a
            // blank service reach the server. The normal interactive form intentionally requires
            // a service; the server still accepts none, for eReferrals, other clients and direct
            // requests, so that a missing value can never discard the referral.
            // See issue #2241.
            var serviceElement = document.EctConsultationFormRequest2Form.service;
            if (serviceElement && !isEReferral) {
                var serviceValue = serviceElement.options
                        ? (serviceElement.selectedIndex > 0 ? serviceElement.value : '')
                        : (serviceElement.value || '').trim();
                if (serviceValue === '') {
                    alert(msg);
                    // Focus the visible autocomplete when present; a hidden input cannot take focus.
                    var serviceInput = document.getElementById('serviceInput');
                    (serviceInput || serviceElement).focus();
                    HideSpin();
                    return false;
                }
            }
            var faxNumber = document.EctConsultationFormRequest2Form.fax.value;
            faxNumber = faxNumber.trim();
            var apptDate = document.EctConsultationFormRequest2Form.appointmentDate.value;
            var hasApptTime = document.EctConsultationFormRequest2Form.appointmentHour.value !== '' &&
                document.EctConsultationFormRequest2Form.appointmentMinute.value !== '';

            if (apptDate.length > 0 && !hasApptTime && apptDate !== dateStoredWithoutTime) {
                alert('Please enter appointment time. You cannot choose appointment date only.');
                HideSpin();
                return false;
            }

            if (options?.faxNumber && !faxNumber) {
                alert('Please enter a valid 10 digit consultant fax number');
                HideSpin();
                return false;
            }

            // If the user clicks the 'Print Preview' button, ensure that their unsaved changes are preserved, allowing them to stay on the same page. Achieve this by making an AJAX call.
            if (options?.unsaved) {
                getConsultFormPrintPreview(form, address);
                return false;
            }

            document.getElementById("saved").value = "true";
            form.action = address;
            form.submit();
            return true;
        }
    </script>


    <%
        /*
        * set and select the default provider to be used in the Letterhead.
        * It is possible for this value to be different than the letterhead provider.
        * 1). logged in provider
        * 2). MRP on patient file
        * 3). Clinic Address.
        * See calls to javascript switchProvider for methods and order of change.
        */
        String lhndType = "providers"; //set default as providers
        String providerDefault = providerNo;

        if (consultUtil.letterheadName == null || consultUtil.letterheadName.isEmpty()) {
            //nothing saved so find default
            UserProperty lhndProperty = userPropertyDAO.getProp(providerNo, UserProperty.CONSULTATION_LETTERHEADNAME_DEFAULT);
            String lhnd = null;

            if (lhndProperty != null) {
                lhnd = lhndProperty.getValue();
            }

            //1 or null = providers, 2 = MRP and 3 = clinic

            if (lhnd != null) {
                if ("2".equals(lhnd)) {
                    //mrp
                    providerDefault = providerNoFromChart;
                } else if ("3".equals(lhnd)) {
                    //clinic
                    lhndType = "clinic";
                }
            }

        }

        //TODO set up user settings for selecting default referring provider
        /*
        * set and select the default referring provider.
        * It is possible for this value to be different than the letterhead provider.
        * 1). or NULL:   use logged in provider
        * 2). use MRP on patient file, or logged in provider when the file names no active one.
        */
        // providerNo is the logged in provider
        String referringProviderDefault = providerNo;
        if(consultUtil.providerNo == null || consultUtil.providerNo.isEmpty()) {
            UserProperty defaultReferringPractitioner = userPropertyDAO.getProp(providerNo, UserProperty.DEFAULT_REF_PRACTITIONER);
            String defaultValue = null;
            if(defaultReferringPractitioner != null) {
                defaultValue = defaultReferringPractitioner.getValue();
            }
            if("2".equals(defaultValue)) {
                // Only a provider the list offers: with no option selected, the browser would pick
                // and save whoever comes first.
                for (Provider listed : prList) {
                    if (!"-1".equals(listed.getProviderNo()) && listed.getProviderNo().equalsIgnoreCase(providerNoFromChart)) {
                        referringProviderDefault = providerNoFromChart;
                        break;
                    }
                }
            }

        }
        pageContext.setAttribute("referringProviderDefault", referringProviderDefault);
        pageContext.setAttribute("lhndType", lhndType);
        pageContext.setAttribute("providerDefault", providerDefault);
        List<FaxConfig> faxConfigs = canFaxConsult
                ? io.github.carlos_emr.carlos.fax.provider.FaxRouting.supportedAccounts(
                        SpringUtils.getBean(FaxConfigDao.class).findAll(null, null)).stream()
                    .filter(account -> account.isActive() && account.getFaxNumber() != null).toList()
                : List.of();
        java.util.Set<String> faxAccountNumbers = faxConfigs.stream().map(FaxConfig::getFaxNumber)
                .collect(java.util.stream.Collectors.toSet());
        String clinicFaxAccount = FaxDestination.selectContactSender(faxConfigs, faxAccountNumbers, clinic.getClinicFax());
        String letterheadFaxAccount = FaxDestination.selectContactSender(faxConfigs, faxAccountNumbers,
                consultUtil.letterheadFax == null ? clinic.getClinicFax() : consultUtil.letterheadFax);
    %>

    <script>

        const providerData = {};

        providerData['<carlos:encode value='<%= clinic.getClinicName() %>' context="javaScriptBlock"/>'] = {};

        let addr, ph, fx;

        <%
            // The saved address, phone and fax belong to the letterhead they were saved with. For any
            // other letterhead, choosing the clinic must bring the clinic's own.
            boolean clinicLetterheadSaved = consultUtil.letterheadName != null
                    && consultUtil.letterheadName.equalsIgnoreCase(clinic.getClinicName());
        %>
        <% if (clinicLetterheadSaved && consultUtil.letterheadAddress != null) { %>
        addr = '<carlos:encode value='<%= consultUtil.letterheadAddress.replaceAll("\\n", " ") %>' context="javaScriptBlock"/>';
        <%} else {%>
        addr = '<%=SafeEncode.forJavaScript(clinic.getClinicAddress()) + " " + SafeEncode.forJavaScript(clinic.getClinicCity()) + " " + SafeEncode.forJavaScript(clinic.getClinicProvince()) + " " + SafeEncode.forJavaScript(clinic.getClinicPostal()) %>';
        <%}%>

        <% if (clinicLetterheadSaved && consultUtil.letterheadPhone != null) { %>
        ph = '<carlos:encode value='<%= consultUtil.letterheadPhone.replaceAll("\\n", " ") %>' context="javaScriptBlock"/>';
        <%} else { %>
        ph = '<carlos:encode value='<%= clinic.getClinicPhone() %>' context="javaScriptBlock"/>';
        <% }%>

        <% if (clinicLetterheadSaved && consultUtil.letterheadFax != null) { %>
        fx = '<carlos:encode value='<%= consultUtil.letterheadFax %>' context="javaScriptBlock"/>';
        <% } else {%>
        fx = '<carlos:encode value='<%= clinic.getClinicFax() %>' context="javaScriptBlock"/>';
        <% } %>

        providerData['<carlos:encode value='<%= clinic.getClinicName() %>' context="javaScriptBlock"/>'].address = addr;
        providerData['<carlos:encode value='<%= clinic.getClinicName() %>' context="javaScriptBlock"/>'].phone = ph;
        providerData['<carlos:encode value='<%= clinic.getClinicName() %>' context="javaScriptBlock"/>'].fax = fx;
        providerData['<carlos:encode value='<%= clinic.getClinicName() %>' context="javaScriptBlock"/>'].faxAccount =
            '<carlos:encode value='<%= clinicLetterheadSaved ? letterheadFaxAccount : clinicFaxAccount %>' context="javaScriptBlock"/>';


        <%
for (Provider providerItem: prList) {
	if (!providerItem.getProviderNo().equalsIgnoreCase("-1")) {
		String prov_no = "prov_"+providerItem.getProviderNo();

		%>
        providerData['<%=prov_no%>'] = {};

        providerData['<%=prov_no%>'].address = "<carlos:encode value='<%= providerItem.getFullAddress() %>' context="javaScriptBlock"/>";
        providerData['<%=prov_no%>'].phone = "<carlos:encode value='<%= providerItem.getClinicPhone() %>' context="javaScriptBlock"/>";
        providerData['<%=prov_no%>'].fax = "<carlos:encode value='<%= providerItem.getClinicFax() %>' context="javaScriptBlock"/>";
        providerData['<carlos:encode value='<%= prov_no %>' context="javaScriptBlock"/>'].faxAccount =
            '<carlos:encode value='<%= FaxDestination.selectContactSender(faxConfigs, faxAccountNumbers, providerItem.getClinicFax()) %>' context="javaScriptBlock"/>';

        <%	}
}

ProgramDao programDao = (ProgramDao) SpringUtils.getBean(ProgramDao.class);
List<Program> programList = new ArrayList<>();
if (CarlosProperties.getInstance().getBooleanProperty("consultation_program_letterhead_enabled", "true")) {
	programList.addAll(programDao.getAllActivePrograms());
}
// A saved request keeps the letterhead of a program that is closed or no longer offered.
if (consultUtil.letterheadName != null && consultUtil.letterheadName.matches("prog_[1-9][0-9]{0,8}")) {
	Integer savedProgramId = Integer.valueOf(consultUtil.letterheadName.substring("prog_".length()));
	Program savedProgram = programDao.getProgram(savedProgramId);
	if (savedProgram != null && programList.stream().noneMatch(program -> savedProgramId.equals(program.getId()))) {
		programList.add(savedProgram);
	}
}

		for (Program program : programList) {
			String progNo = "prog_" + program.getId();
            String programFax = program.getFax() == null || program.getFax().isBlank() ? clinic.getClinicFax() : program.getFax();
%>
        providerData['<%=progNo %>'] = {};
        providerData['<%=progNo %>'].address = '<%=(program.getAddress() != null && !program.getAddress().trim().isEmpty()) ? SafeEncode.forJavaScript(program.getAddress()) : (SafeEncode.forJavaScript(clinic.getClinicAddress()) + " " + SafeEncode.forJavaScript(clinic.getClinicCity()) + " " + SafeEncode.forJavaScript(clinic.getClinicProvince()) + " " + SafeEncode.forJavaScript(clinic.getClinicPostal())) %>';
        providerData['<%=progNo %>'].phone = '<%=(program.getPhone() != null && !program.getPhone().trim().isEmpty()) ? SafeEncode.forJavaScript(program.getPhone()) : SafeEncode.forJavaScript(clinic.getClinicPhone()) %>';
        providerData['<%=progNo %>'].fax = '<carlos:encode value='<%= programFax %>' context="javaScriptBlock"/>';
        providerData['<carlos:encode value='<%= progNo %>' context="javaScriptBlock"/>'].faxAccount =
            '<carlos:encode value='<%= FaxDestination.selectContactSender(faxConfigs, faxAccountNumbers, programFax) %>' context="javaScriptBlock"/>';
        <%
		}
        %>

        /**
         * Switches the displayed consultation letterhead for provider numbers, stored letterhead keys, and clinic fallback values.
         */
        function switchProvider(value) {
            if (value === null || value === undefined) {
                console.warn("Unable to resolve consultation letterhead selection because no value was provided.");
                return;
            }
            value = value.toString();
            if (value === "-1") {
                document.getElementById("letterheadName").value = value;
                document.getElementById("letterheadAddress").value = '<%=SafeEncode.forJavaScript(clinic.getClinicAddress()) + " " + SafeEncode.forJavaScript(clinic.getClinicCity()) + " " + SafeEncode.forJavaScript(clinic.getClinicProvince()) + " " + SafeEncode.forJavaScript(clinic.getClinicPostal()) %>';
                document.getElementById("letterheadAddressSpan").textContent = '<%=SafeEncode.forJavaScript(clinic.getClinicAddress()) + " " + SafeEncode.forJavaScript(clinic.getClinicCity()) + " " + SafeEncode.forJavaScript(clinic.getClinicProvince()) + " " + SafeEncode.forJavaScript(clinic.getClinicPostal()) %>';
                document.getElementById("letterheadPhone").value = "<carlos:encode value='<%= clinic.getClinicPhone() %>' context="javaScriptBlock"/>";
                document.getElementById("letterheadPhoneSpan").textContent = "<carlos:encode value='<%= clinic.getClinicPhone() %>' context="javaScriptBlock"/>";
                document.getElementById("letterheadFax").value = "<carlos:encode value='<%= clinic.getClinicFax() %>' context="javaScriptBlock"/>";

                document.getElementById("letterheadFaxSpan").textContent = "<carlos:encode value='<%= clinic.getClinicFax() %>' context="javaScriptBlock"/>";

                let faxAccountOptions = document.getElementById("faxAccount");
                if (faxAccountOptions) {
                    faxAccountOptions.value = '<carlos:encode value='<%= clinicFaxAccount %>' context="javaScriptBlock"/>';
                }
            } else {
                let origValue = value;
                let resolvedValue = value;
                if (!Object.prototype.hasOwnProperty.call(providerData, resolvedValue)) {
                    // Program letterhead keys use the stored prog_<id> format, so preserve underscores when normalizing.
                    let sanitizedValue = resolvedValue.replace(/[^A-Za-z0-9_]+/g, '');
                    if (Object.prototype.hasOwnProperty.call(providerData, "prov_" + sanitizedValue)) {
                        resolvedValue = "prov_" + sanitizedValue;
                    } else {
                        resolvedValue = sanitizedValue;
                    }
                }
                if (!Object.prototype.hasOwnProperty.call(providerData, resolvedValue)) {
                    console.warn("Unable to resolve consultation letterhead selection because no matching key was found.");
                    return;
                }
                document.getElementById("letterheadName").value = origValue;
                document.getElementById("letterheadAddress").value = providerData[resolvedValue]['address'];
                document.getElementById("letterheadAddressSpan").textContent = providerData[resolvedValue]['address'];
                document.getElementById("letterheadPhone").value = providerData[resolvedValue]['phone'];
                document.getElementById("letterheadPhoneSpan").textContent = providerData[resolvedValue]['phone'];
                document.getElementById("letterheadFax").value = providerData[resolvedValue]['fax'];
                document.getElementById("letterheadFaxSpan").textContent = providerData[resolvedValue]['fax'];

                let faxAccountOptions = document.getElementById("faxAccount");
                if (faxAccountOptions) {
                    faxAccountOptions.value = providerData[resolvedValue].faxAccount;
                }
            }
        }

        <%
// Signature controls are rendered separately from the form bean. Keep the rejected
// POST's capture key so correcting the consultant cannot silently discard a drawing.
boolean signatureRetry = request.getAttribute("consultationSubmittedValues") != null;
boolean retryManualSignature = signatureRetry && "true".equalsIgnoreCase(request.getParameter("newSignature"));
String signatureImgValue = signatureRetry ? StringUtils.noNull(request.getParameter("signatureImg")).trim()
        : StringUtils.noNull(consultUtil.signatureImg).trim();
String signatureRequestId = signatureRetry
        ? SignatureReference.parse(true, signatureImgValue, request.getParameter("newSignatureImg")).value() : "";
DigitalSignatureUtils.Capture pendingSignature = DigitalSignatureUtils.find(session, loggedInInfo.getLoggedInProviderNo(), signatureRequestId);
if (!canWriteConsult || verifiedConsultPatient == null) {
    signatureRequestId = "";
} else if (pendingSignature == null || pendingSignature.module() != ModuleType.CONSULTATION
        || pendingSignature.patient() != verifiedConsultPatient) {
    signatureRequestId = DigitalSignatureUtils.issue(session, loggedInInfo.getLoggedInProviderNo(),
            ModuleType.CONSULTATION, verifiedConsultPatient);
}
ConsultationSignatureService consultationSignatureService = SpringUtils.getBean(ConsultationSignatureService.class);
if (retryManualSignature) {
    signatureImgValue = consultationSignatureService.wasManualSignatureCaptured(loggedInInfo, signatureRequestId)
            ? signatureRequestId : "";
}
String imageUrl=request.getContextPath()+"/imageRenderingServlet?source="+ImageRenderingServlet.Source.signature_preview.name()+"&"+DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY+"="+SafeEncode.forUriComponent(signatureRequestId);
String storedImgUrl=request.getContextPath()+"/imageRenderingServlet?source="+ImageRenderingServlet.Source.signature_stored.name()+"&digitalSignatureId=";
%>

        var POLL_TIME = 1500;
        var counter = 0;

        function refreshImage() {
            counter = counter + 1;
            var signatureImgTag = document.getElementById('signatureImgTag');
            if (signatureImgTag) {
                signatureImgTag.onload = null;
                signatureImgTag.onerror = null;
                signatureImgTag.src = '<%=SafeEncode.forJavaScript(imageUrl)%>&rand=' + counter;
            }
            var signatureImg = document.getElementById('signatureImg');
            if (signatureImg) {
                signatureImg.value = '<%=SafeEncode.forJavaScript(signatureRequestId)%>';
            }
        }

        function isStoredSignatureId(value) {
            return /^[0-9]{1,9}$/.test((value || '').trim());
        }

        function hasPendingManualSignature() {
            var signatureImg = document.getElementById('signatureImg');
            var newSignature = document.getElementById('newSignature');
            return signatureImg && newSignature && newSignature.value === 'true'
                    && signatureImg.value.length > 0 && !isStoredSignatureId(signatureImg.value);
        }

        function updateSignatureProvider(providerNo) {
            var signatureProviderNo = document.getElementById('signatureProviderNo');
            if (signatureProviderNo) {
                signatureProviderNo.value = providerNo || '';
            }

            var signatureImg = document.getElementById('signatureImg');
            if ((signatureImg && isStoredSignatureId(signatureImg.value)) || hasPendingManualSignature()) {
                return true;
            }

            var signatureImgTag = document.getElementById('signatureImgTag');
            var newSignature = document.getElementById('newSignature');
            var signatureShow = document.getElementById('signatureShow');
            var signatureFrame = document.getElementById('signatureFrame');
            if (!signatureImgTag || !newSignature || !signatureShow || !signatureFrame || !providerNo) {
                return true;
            }

            signatureImgTag.onload = function() {
                newSignature.value = 'false';
                signatureFrame.style.display = 'none';
                signatureShow.style.display = 'block';
            };
            signatureImgTag.onerror = function() {
                newSignature.value = 'true';
                signatureShow.style.display = 'none';
                signatureFrame.style.display = 'block';
            };
            counter = counter + 1;
            signatureImgTag.src = '<%=request.getContextPath()%>' + '/provider/providerSignatureImage?providerNo=' + encodeURIComponent(providerNo) + '&rand=' + counter;
            return true;
        }

        function showSignatureImage() {
            var signatureImg = document.getElementById('signatureImg');
            if (hasPendingManualSignature()) {
                var signatureImgTag = document.getElementById('signatureImgTag');
                var signatureFrame = document.getElementById('signatureFrame');
                var signatureShow = document.getElementById('signatureShow');
                signatureImgTag.onload = function() {
                    // The preview servlet returns a 1x1 placeholder when no drawing exists.
                    if (signatureImgTag.naturalWidth === 1 && signatureImgTag.naturalHeight === 1) {
                        signatureImgTag.onerror();
                        return;
                    }
                    isSignatureSaved = true;
                    signatureFrame.style.display = 'none';
                    signatureShow.style.display = 'block';
                };
                signatureImgTag.onerror = function() {
                    isSignatureSaved = false;
                    signatureShow.style.display = 'none';
                    signatureFrame.style.display = 'block';
                };
                signatureImgTag.src = '<%=SafeEncode.forJavaScript(imageUrl)%>';
            } else if (<%=retryManualSignature%>) {
                // No capture yet: retain manual intent without requesting a nonexistent preview.
                document.getElementById('signatureShow').style.display = 'none';
                document.getElementById('signatureFrame').style.display = 'block';
            } else if (signatureImg != null && isStoredSignatureId(signatureImg.value)) {
                var signatureImgTag = document.getElementById('signatureImgTag');
                var newSignature = document.getElementById('newSignature');
                var signatureFrame = document.getElementById('signatureFrame');
                var signatureShow = document.getElementById('signatureShow');
                if (!signatureImgTag || !newSignature || !signatureFrame || !signatureShow) {
                    return true;
                }
                signatureImgTag.onload = function() {
                    newSignature.value = "false";
                    signatureFrame.style.display = "none";
                    signatureShow.style.display = "block";
                };
                signatureImgTag.onerror = function() {
                    // Stored signature is unrenderable — fall back to manual signing rather than
                    // leaving a broken image visible while newSignature=false would silently persist it.
                    newSignature.value = "true";
                    signatureShow.style.display = "none";
                    signatureFrame.style.display = "block";
                };
                signatureImgTag.src = "<%=storedImgUrl %>" + encodeURIComponent(signatureImg.value);
            } else if (!hasPendingManualSignature()) {
                var signatureProviderNo = document.getElementById('signatureProviderNo');
                if (signatureProviderNo) {
                    updateSignatureProvider(signatureProviderNo.value);
                }
            }

            return true;
        }

        <%
String userAgent = request.getHeader("User-Agent");
String browserType = "";
if (userAgent != null) {
	if (userAgent.toLowerCase().indexOf("ipad") > -1) {
		browserType = "IPAD";
	} else {
		browserType = "ALL";
	}
}
%>

        var isSignatureDirty = false;
        var isSignatureSaved = <%= SignatureReference.isStoredId(signatureImgValue) ? "true" : "false" %>;

        function signatureHandler(e) {
            isSignatureDirty = e.isDirty;
            isSignatureSaved = e.isSave;
            <%
	if (canFaxConsult) { //
	%>
            updateFaxButton();
            <% } %>
            if (e.isSave) {
                refreshImage();
                var newSignature = document.getElementById('newSignature');
                if (newSignature) {
                    newSignature.value = "true";
                }
            } else {
                var newSignature = document.getElementById('newSignature');
                if (newSignature) {
                    newSignature.value = "false";
                }
            }
        }

        var requestIdKey = "<%=SafeEncode.forJavaScript(signatureRequestId)%>";

        function AddOtherFaxProvider() {
            var name = jQuery("#searchHealthCareTeamInput").val();
            const input = document.getElementById('copytoSpecialistFax');
            const phone = window.carlosPhoneInput;
            if (phone && !phone.check(input)) return;
            const answer = phone?.read(input.value, 'fax');
            if (answer?.outcome === 'flagged' || answer?.outcome === 'empty') {
                alert(phone.messageText(answer) || phone.messageText({messageKey: 'phone.error.notANumber'}));
                return;
            }
            if (!input.value.trim()) return;
            _AddOtherFax(name, answer?.shown ?? input.value);
            jQuery("#searchHealthCareTeamInput").val("");
            setCopyFax(input, '');
        }

        function setCopyFax(input, value) {
            if (window.carlosPhoneInput) window.carlosPhoneInput.setValue(input, value);
            else input.value = value ?? '';
        }

        function _AddOtherFax(name, number) {
            var rvalue = {};
            rvalue.name = name;
            rvalue.fax = number;
            var removeLink = jQuery('<a>').attr('href', 'javascript:void(0);').text('remove').on('click', function() { removeRecipient(this); });
            var hiddenInput = jQuery('<input>').attr({
                type: 'hidden',
                id: 'faxRecipients',
                name: 'faxRecipients',
                value: JSON.stringify(rvalue)
            });
            var row = jQuery('<tr>');
            row.append(jQuery('<td>').addClass('tite1').text(name));
            row.append(jQuery('<td>').addClass('tite1').text(number));
            row.append(jQuery('<td>').addClass('tite1').append(removeLink).append(' ').append(hiddenInput));
            jQuery("#addFaxRecipient").append(row);
            updateFaxButton();
        }

        function removeRecipient(el) {
            var el = jQuery(el);
            if (el) {
                el.parent().parent().remove();
            } else {
                alert("Unable to remove recipient.");
            }
        }

        function hasFaxNumber() {
            return specialistFaxNumber.length > 0 || (jQuery("#faxRecipients").val() != null && jQuery("#faxRecipients").val() != "undefined");
        }

        function updateFaxButton() {
            var disabled = !hasFaxNumber();
            var btn = document.getElementById("fax_button");
            if (btn) btn.disabled = disabled;
        }

        // If the user clicks the 'Print Preview' button, ensure that their unsaved changes are preserved, allowing them to stay on the same page. Achieve this by making an AJAX call.
        function getConsultFormPrintPreview(form, address) {
            jQuery.ajax({
                type: "POST",
                url: address,
                data: jQuery(form).serialize(),
                dataType: "json",
                success: function (data, status, xhr) {
                    HideSpin();
                    const updated = xhr.getResponseHeader('X-Consultation-Version');
                    if (updated && form.elements.consultationVersion) form.elements.consultationVersion.value = updated;
                    if (data.errorMessage) {
                        alert(data.errorMessage.replace(/\\n/g, '\n'));
                        return;
                    }
                    if (data.signatureImg && isStoredSignatureId(data.signatureImg)) {
                        var signatureImg = document.getElementById('signatureImg');
                        var newSignature = document.getElementById('newSignature');
                        if (signatureImg) {
                            signatureImg.value = data.signatureImg;
                        }
                        if (newSignature) {
                            newSignature.value = 'false';
                        }
                        isSignatureSaved = true;
                    }
                    showPreview(data.consultPDF, data.consultPDFName);
                    if (data.warningMessage) {
                        alert(data.warningMessage.replace(/\\n/g, '\n'));
                    }
                },
                error: function (xhr, status, error) {
                    HideSpin();
                    alert(xhr.responseJSON?.errorMessage || ("Preview request failed: " + status + ", " + error));
                }
            });
        }

        function showPreview(base64PDF, pdfName) {
            const pdfData = new Uint8Array(atob(base64PDF).split('').map(char => char.charCodeAt(0)));
            const pdfBlob = new Blob([pdfData], {type: 'application/pdf'});
            const downloadLink = document.createElement('a');
            downloadLink.href = URL.createObjectURL(pdfBlob);
            downloadLink.download = pdfName;
            downloadLink.click();
            URL.revokeObjectURL(downloadLink.href);
        }

        function clearAppointmentTime() {
            document.getElementById('appointmentTimeDisplay').value = '';
            document.getElementById('appointmentHour').value = '';
            document.getElementById('appointmentMinute').value = '';
            document.getElementById('appointmentPm').value = 'AM';
        }

        function syncTimeToHiddenFields(timeVal) {
            if (!timeVal) {
                document.getElementById('appointmentHour').value = '';
                document.getElementById('appointmentMinute').value = '';
                document.getElementById('appointmentPm').value = 'AM';
                return;
            }
            var parts = timeVal.split(':');
            var hour24 = parseInt(parts[0], 10);
            var minute = parseInt(parts[1], 10);
            var pm = (hour24 >= 12) ? 'PM' : 'AM';
            var hour12 = hour24 % 12;
            if (hour12 === 0) hour12 = 12;
            document.getElementById('appointmentHour').value = String(hour12);
            document.getElementById('appointmentMinute').value = String(minute);
            document.getElementById('appointmentPm').value = pm;
        }

        // An imported request can hold an appointment date and no time. Saving it must keep that date.
        var dateStoredWithoutTime = null;

        function initAppointmentTimeDisplay() {
            var hour = document.getElementById('appointmentHour').value;
            var minute = document.getElementById('appointmentMinute').value;
            var pm = document.getElementById('appointmentPm').value;
            if (hour && hour !== '-1' && hour !== '' && minute !== '' && minute !== '-1') {
                var h = parseInt(hour, 10);
                var m = parseInt(minute, 10);
                if (pm === 'PM' && h !== 12) h += 12;
                else if (pm === 'AM' && h === 12) h = 0;
                var timeStr = String(h).padStart(2, '0') + ':' + String(m).padStart(2, '0');
                document.getElementById('appointmentTimeDisplay').value = timeStr;
            } else {
                dateStoredWithoutTime = document.getElementById('appointmentDate').defaultValue;
            }
        }
    </script>

    <%=WebUtils.popErrorMessagesAsAlert(session)%>

    <body onload="window.focus();disableDateFields();disableEditing();showSignatureImage();">
        <c:if test="${not empty requestScope.phoneFaxError}">
            <p class="alert alert-danger" role="alert"><carlos:encode value="${requestScope.errorMessage}" context="html"/></p>
        </c:if>
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger m-2">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage mb-0"/>
        </div>
    </c:if>
    <c:if test="${consultationEditConflict}">
        <c:url var="currentConsultationUrl" value="/encounter/ViewRequest"><c:param name="requestId" value="${reqId}"/></c:url>
        <p class="mx-2"><a target="_blank" rel="noopener" href="${carlos:forHtmlAttribute(currentConsultationUrl)}"><fmt:message key="consultation.editConflict.reopen"/></a></p>
    </c:if>
    <%-- The pressed button sets the address. This one never adds a request. --%>
    <form id="EctConsultationFormRequest2Form" name="EctConsultationFormRequest2Form" action="${pageContext.request.contextPath}/encounter/RequestConsultationUpdate"
                method="post">
        <%
            EctConsultationFormRequest2Form thisForm = (EctConsultationFormRequest2Form) request.getAttribute("EctConsultationFormRequest2Form");
            if (thisForm == null) {
                thisForm = new EctConsultationFormRequest2Form();
                request.setAttribute("EctConsultationFormRequest2Form", thisForm);
            }

            if (thisForm != null) {
                if (requestId != null && !"null".equals(requestId) && !requestId.isEmpty()) {
                    thisForm = editSnapshot.form();
                    request.setAttribute("EctConsultationFormRequest2Form", thisForm);
                    thisForm.setSiteName(consultUtil.siteName);
                    defaultSiteName = consultUtil.siteName;

                } else {
                    //  new request
                    if (demo != null) {
                        RxInformation RxInfo = new RxInformation();
                        ConsultationFormValuesLoader.fillFormValues(thisForm, consultUtil);

                        if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_ALLERGIES", "true"))) {
                            String allergies = RxInfo.getAllergies(loggedInInfo, demo);
                            thisForm.setAllergies(allergies);
                        }

                        if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_MEDICATIONS", "true"))) {
                            if (props.getProperty("currentMedications", "").equalsIgnoreCase("otherMedications")) {
                                if (securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", demo)
                                        && securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", demo)
                                        && securityInfoManager.hasPrivilege(loggedInInfo, "_casemgmt.notes", "r", demo)) {
                                    String otherMedications = new CppTextLoader(SpringUtils.getBean(CaseManagementManager.class), securityInfoManager)
                                            .load(request, loggedInInfo, demo, CaseManagementManager.IssueType.OMEDS);
                                    thisForm.setCurrentMedications(otherMedications);
                                } else {
                                    request.setAttribute("consultationCppUnavailable", Boolean.TRUE);
                                }
                            } else {
                                thisForm.setCurrentMedications(RxInfo.getCurrentMedication(demo));
                            }
                        }

                        team = consultUtil.getProviderTeam(consultUtil.mrp);
                    }

                    thisForm.setStatus("1");

                    thisForm.setSendTo(team);

                    if (bMultisites) {
                        thisForm.setSiteName(defaultSiteName);
                    }
                }
            }

            if (request.getAttribute("consultationSubmittedValues") != null) {
                // Overlay posted fields after loading patient/legacy metadata and defaults.
                new org.springframework.beans.BeanWrapperImpl(thisForm).setPropertyValues((Map) request.getAttribute("consultationSubmittedValues"));
                if (request.getAttribute("consultationEditConflict") == null) thisForm.setSpecialist(""); // invalid directory selection
                if (bMultisites && thisForm.getSiteName() != null && !thisForm.getSiteName().isEmpty()) {
                    defaultSiteName = thisForm.getSiteName(); // redisplay the site the clinician chose
                }
            }

            if (thisForm.iseReferral()) {
        %>
        <script>
            disableFields = true;
        </script>
        <%
            }
        %>

        <%-- Without the practitioner list only a new request takes the signed-in user. A saved request
             posts no number, and the update then keeps its stored referring practitioner. --%>
        <% if (requestId == null && (!canFaxConsult || !CarlosProperties.getInstance().isPropertyActive("consultation_dynamic_labelling_enabled"))) { %>
        <input type="hidden" name="providerNo" value="<%=providerNo%>">
        <% } %>
        <input type="hidden" name="demographicNo" id="demographicNo" value="<carlos:encode value='<%= demo %>' context="htmlAttribute"/>">
        <% if (requestId != null) { %>
        <input type="hidden" name="consultationVersion" value="<carlos:encode value='<%= request.getAttribute("consultationSubmittedValues") == null ? consultUtil.editVersion : request.getParameter("consultationVersion") %>' context="htmlAttribute"/>">
        <% } else { %>
        <%-- One save per rendering, and a new token for a refused form shown again. --%>
        <input type="hidden" name="carlosFormSubmission" value="<carlos:encode value='<%= FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.CONSULTATION_CREATE, demo) %>' context="htmlAttribute"/>">
        <% } %>
        <input type="hidden" name="requestId" id="requestId" value="<carlos:encode value='<%= requestId %>' context="htmlAttribute"/>">
        <input type="hidden" name="ext_appNo" value="<carlos:encode value='<%= appNo %>' context="htmlAttribute"/>">
        <input type="hidden" name="source"
               value="<carlos:encode value='<%= (requestId!=null)?thisForm.getSource():StringUtils.noNull(request.getParameter("source")) %>' context="htmlAttribute"/>">
        <input type="hidden" id="saved" value="false">
        <input type="hidden" id="contextPath" value="${pageContext.request.contextPath}">

        <%-- Page Header --%>
        <div class="page-header-bar d-flex align-items-center justify-content-between">
            <h4 class="page-header-title mb-0">
                <i class="fa-solid fa-file-medical me-2"></i><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.title"/>
            </h4>
            <div class="d-flex align-items-center gap-2">
                <span class="badge bg-light text-dark border" style="font-size:0.85rem;">
                    <carlos:encode value='<%= thisForm.getPatientName() %>' context="html"/> &mdash; <carlos:encode value='<%= thisForm.getPatientSex() %>' context="html"/> <carlos:encode value='<%= thisForm.getPatientAge() %>' context="html"/>
                </span>
                <% if ("ocean".equals(props.get("cme_js"))) { %>
                    <fmt:message var="oceanAttachmentsFailed" key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgOceanAttachmentsFailed"/>
                    <fmt:message var="oceanAttachmentsWaiting" key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgOceanAttachmentsWaiting"/>
                    <span id="ocean" style="display:none" data-attachments-failed="${carlos:forHtmlAttribute(oceanAttachmentsFailed)}" data-attachments-waiting="${carlos:forHtmlAttribute(oceanAttachmentsWaiting)}"></span>
                    <% if (requestId == null) { %>
                    <span id="oceanReferButton" class="oceanRefer"></span>
                    <% } %>
                <% } %>
                <button type="button" class="btn btn-secondary btn-sm ms-1" onclick="window.close();">
                    <fmt:message key="global.btnBack"/>
                </button>
            </div>
        </div>

        <%-- Main Content: Sidebar + Form --%>
        <div class="container-fluid py-2">
        <div class="row g-3">

        <%-- Left Sidebar: Status & Attachments --%>
        <div class="col-md-3 col-lg-2 consult-sidebar">
                    <div class="card mb-2">
                        <div class="card-body p-2">
                            <small class="text-muted d-block"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgCreated"/></small>
                            <small class="fw-semibold"><carlos:encode value='<%= thisForm.getProviderName() %>' context="html"/></small>
                        </div>
                    </div>

                    <div class="card mb-2">
                        <div class="card-header p-2 fw-semibold" style="font-size:0.85rem;">
                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgStatus"/>
                        </div>
                        <div class="card-body p-2">
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="status" value="1" id="status1" <%="1".equals(thisForm.getStatus()) ? "checked" : ""%>/>
                                <label class="form-check-label" for="status1" style="font-size:0.85rem;"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgNoth"/></label>
                            </div>
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="status" value="2" id="status2" <%="2".equals(thisForm.getStatus()) ? "checked" : ""%>/>
                                <label class="form-check-label" for="status2" style="font-size:0.85rem;"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgSpecCall"/></label>
                            </div>
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="status" value="3" id="status3" <%="3".equals(thisForm.getStatus()) ? "checked" : ""%>/>
                                <label class="form-check-label" for="status3" style="font-size:0.85rem;"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgPatCall"/></label>
                            </div>
                            <% if (thisForm.iseReferral()) { %>
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="status" value="5" id="status5" <%="5".equals(thisForm.getStatus()) ? "checked" : ""%>/>
                                <label class="form-check-label" for="status5" style="font-size:0.85rem;"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgBookCon"/></label>
                            </div>
                            <% } %>
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="status" value="4" id="status4" <%="4".equals(thisForm.getStatus()) ? "checked" : ""%>/>
                                <label class="form-check-label" for="status4" style="font-size:0.85rem;"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgCompleted"/></label>
                            </div>
                        </div>
                    </div>

                    <div class="card mb-2 consult-attachments">
                        <%@ include file="/WEB-INF/jsp/encounter/oscarConsultationRequest/attachmentsNotIncludedNotice.jspf" %>
                        <div class="card-body p-2">
                                <table id="attachedDocumentTable" style="border:none;background:transparent;">
                                    <tr>
                                        <td>

                                                                                        <c:set var="__enc_2"><carlos:encode value='<%= demo %>' context="uriComponent"/></c:set>
                                               <c:set var="__enc_3"><carlos:encode value='<%= requestId %>' context="uriComponent"/></c:set>
                                               
                                               
                                            <fmt:message var="manageAttachmentsTitle" key="encounter.oscarConsultationRequest.ConsultationFormRequest.titleManageAttachments"/>
    <%
                                                if (thisForm.iseReferral()) {
                                            %>
                                                <%-- <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.attachDoc"/> --%>
                                            <a href="javascript:void(0);" id="attachDocumentPanelBtn"
                                               title="${carlos:forHtmlAttribute(manageAttachmentsTitle)}"
                                               data-poload="${ ctx }/previewDocs?method=fetchConsultDocuments&amp;demographicNo=<carlos:encode value='${__enc_2}' context="htmlAttribute"/>&amp;requestId=<carlos:encode value='${__enc_3}' context="htmlAttribute"/>">
                                                <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnManageAttachments"/>
                                            </a>
                                                                                      
                                               
     <input type="hidden" id="isOceanEReferral"
                                                   value="<%=thisForm.iseReferral()%>"/>
                                            <%
                                                } else { %>
                                            <a href="javascript:void(0);" id="attachDocumentPanelBtn"
                                               title="${carlos:forHtmlAttribute(manageAttachmentsTitle)}"
                                               data-poload="${ ctx }/previewDocs?method=fetchConsultDocuments&amp;demographicNo=<carlos:encode value='${__enc_2}' context="htmlAttribute"/>&amp;requestId=<carlos:encode value='${__enc_3}' context="htmlAttribute"/>">
                                                <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnManageAttachments"/>
                                            </a>

                                            <% } %>

                                        </td>
                                    </tr>

                                    <tr>
                                        <td>
                                            <table id="attachedEFormsTable">
                                                <tr>
                                                    <td><h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionEForms"/></h3></td>
                                                </tr>
                                                <c:forEach items="${ attachedEForms }" var="attachedEForm">
                                                    <tr id="entry_eFormNo${ attachedEForm.id }">
                                                        <td>
                                                            ${carlos:forHtml(attachedEForm.formName)}
                                                            <input name="eFormNo" value="${ attachedEForm.id }"
                                                                   id="delegate_eFormNo${ attachedEForm.id }"
                                                                   class="delegateAttachment" type="hidden">
                                                        </td>
                                                    </tr>
                                                </c:forEach>
                                                <c:set var="unavailableField" value="eFormNo"/>
                                                <c:set var="unavailableRecords" value="${unavailableEForms}"/>
                                                <%@ include file="/WEB-INF/jsp/encounter/oscarConsultationRequest/unavailableAttachmentRows.jspf" %>
                                            </table>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td>
                                            <table id="attachedDocumentsTable">
                                                <tr>
                                                    <td><h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionDocuments"/></h3></td>
                                                </tr>
                                                <c:forEach items="${ attachedDocuments }" var="attachedDocument">
                                                    <tr id="entry_docNo${ attachedDocument.docId }">
                                                        <td>
                                                            ${carlos:forHtml(attachedDocument.description)}
                                                            <input name="docNo" value="${ attachedDocument.docId }"
                                                                   id="delegate_docNo${ attachedDocument.docId }"
                                                                   class="delegateAttachment" type="hidden">
                                                        </td>
                                                    </tr>
                                                </c:forEach>
                                                <c:set var="unavailableField" value="docNo"/>
                                                <c:set var="unavailableRecords" value="${unavailableDocuments}"/>
                                                <%@ include file="/WEB-INF/jsp/encounter/oscarConsultationRequest/unavailableAttachmentRows.jspf" %>
                                            </table>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td>
                                            <table id="attachedLabsTable">
                                                <tr>
                                                    <td><h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionLabs"/></h3></td>
                                                </tr>
                                                <fmt:message var="unlabelledLabel" key="encounter.oscarConsultationRequest.ConsultationFormRequest.labelUnlabelled"/>
                                                <c:forEach items="${ attachedLabs }" var="attachedLab">
                                                    <%-- Row and delegate ids follow the picker checkbox id, which for labs
                                                         carries the source (labNoHL7123); the dialog adds and removes rows
                                                         by that key. --%>
                                                    <tr id="entry_labNo${ attachedLab.labType }${ attachedLab.segmentID }">
                                                        <td>
                                                            <c:set var="labName"
                                                                   value="${ fn:trim(attachedLab.label) != '' ? attachedLab.label : attachedLab.discipline}"/>
                                                            <c:if test="${empty labName}"><c:set var="labName"
                                                                                                 value="${unlabelledLabel}"/></c:if>
                                                            ${carlos:forHtml(attachedLab.description)} ${carlos:forHtml(labName)}
                                                            <%-- The picker's lab checkbox id carries the lab source
                                                                 (labNoHL7123), and the pre-check looks the box up by
                                                                 this delegate id minus its delegate_ prefix. --%>
                                                            <input name="labNo" value="${carlos:forHtmlAttribute(attachedLab.attachmentKey)}"
                                                                   id="delegate_labNo${ attachedLab.labType }${ attachedLab.segmentID }"
                                                                   class="delegateAttachment" type="hidden">
                                                            <c:if test="${attachedLab.attachmentUnavailable}">
                                                                <button type="button" class="removeUnavailableLab"
                                                                        onclick="this.closest('tr').remove()"><fmt:message key="admin.eformReportTool.remove"/></button>
                                                            </c:if>
                                                        </td>
                                                    </tr>
                                                </c:forEach>
                                            </table>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td>
                                            <c:if test="${not empty unavailableHrmSelection}">
                                                <button type="button" id="removeUnavailableHrm" data-selection="${carlos:forHtmlAttribute(unavailableHrmSelection)}"
                                                    onclick="removeUnavailableHrmAttachments(this)"><fmt:message key="consult.removeUnavailable"/></button>
                                                <output id="removeUnavailableHrmStatus" aria-live="polite"></output>
                                            </c:if>
                                            <table id="attachedHRMDocumentsTable">
                                                <tr>
                                                    <td><h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionHRM"/></h3></td>
                                                </tr>
                                                <c:forEach items="${unavailableConsultHrms}" var="unavailableHrm">
                                                    <tr class="unavailable-consult-hrm"><td>
                                                        <fmt:message key="consultation.hrm.unavailable"/>
                                                        <button type="button" class="remove-unavailable-hrm btn btn-sm btn-outline-secondary"
                                                            data-request="<carlos:encode value='<%= requestId %>' context="htmlAttribute"/>"
                                                            data-association="${carlos:forHtmlAttribute(unavailableHrm.id)}">
                                                            <fmt:message key="consultation.hrm.remove"/>
                                                        </button>
                                                        <span class="hrm-detach-result" role="status"></span>
                                                    </td></tr>
                                                </c:forEach>
                                                <c:forEach items="${ attachedHRMDocuments }" var="attachedHrm">
                                                    <tr id="entry_hrmNo${ attachedHrm['id'] }">
                                                        <td>
                                                            ${carlos:forHtml(attachedHrm['name'])}
                                                            <input name="hrmNo" value="${ attachedHrm['id'] }"
                                                                   id="delegate_hrmNo${ attachedHrm['id'] }"
                                                                   class="delegateAttachment" type="hidden">
                                                        </td>
                                                    </tr>
                                                </c:forEach>
                                            </table>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td>
                                            <table id="attachedFormsTable">
                                                <tr>
                                                    <td><h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionForms"/></h3></td>
                                                </tr>
                                                <c:forEach items="${ attachedForms }" var="attachedForm">
                                                    <tr id="entry_formNo${ attachedForm.formId }"
                                                        data-formName="${carlos:forHtmlAttribute(attachedForm.formName)}"
                                                        data-formDate="${carlos:forHtmlAttribute(attachedForm.getEdited())}">
                                                        <td>
                                                            ${carlos:forHtml(attachedForm.formName)}
                                                            <input name="formNo" value="${ attachedForm.formId }"
                                                                   id="delegate_formNo${ attachedForm.formId }"
                                                                   class="delegateAttachment" type="hidden">
                                                        </td>
                                                    </tr>
                                                </c:forEach>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                        </div>
                    </div>
        </div><%-- end sidebar --%>

        <%-- Right Main Column --%>
        <div class="col-md-9 col-lg-10">
                        <% if (requestId != null && "ocean".equals(props.get("cme_js"))) {
                            String eReferralRef = thisForm.geteReferralId();
                            if (eReferralRef != null) {
                        %>
                        <input id="ereferral_ref" type="hidden" value="<carlos:encode value='<%= eReferralRef %>' context="htmlAttribute"/>"/>
                        <span id="editOnOcean" class="oceanRefer"></span>
                        <% }
                        } %>
                        <%-- Action Buttons: hidden for Ocean eReferrals (managed externally).
                             When editing an existing request (id != null): show Update/Print/Fax buttons.
                             When creating a new request (id == null): show Submit/Print/Fax buttons. --%>
                        <% if (canWriteConsult && thisForm.geteReferralId() == null) { %>
                                <div class="consult-control-panel consult-control-panel-sticky mb-2">
                                <% if (requestId != null && !requestId.isEmpty()) { %>
                                <input name="update" type="button" class="btn btn-primary btn-sm"
                                       value="<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnUpdate"/>"
                                       onclick="return checkForm('${pageContext.request.contextPath}/encounter/RequestConsultationUpdate');"/>
                                <input name="updateAndPrint" type="button" class="btn btn-primary btn-sm"
                                       value="<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnUpdateAndPrint"/>"
                                       onclick="return checkForm('${pageContext.request.contextPath}/encounter/RequestConsultationUpdateAndPrintPreview');"/>
                                <input name="printPreview" type="button" class="btn btn-primary btn-sm" 
                                       value="<fmt:message key="global.btnPrint"/>"
                                       onclick="return checkForm('${pageContext.request.contextPath}/encounter/RequestConsultationPrintPreview', {unsaved: true});"/>

                                <%-- Boolean check (true/false, also yes/on) via CarlosProperties; the raw tag compared the literal "yes" only. --%>
                                <% if (canFaxConsult) { %>
                                    <input id="fax_button" name="updateAndFax" type="button" class="btn btn-primary btn-sm"
                                           value="<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnUpdateAndFax"/>"
                                           onclick="return checkForm('${pageContext.request.contextPath}/encounter/RequestConsultationUpdateAndFax');"/>
                                <% } %>

                                <% } else { %>
                                <input name="submitSaveOnly" type="button" class="btn btn-primary btn-sm"
                                       value="<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnSubmit"/>"
                                       onclick="return checkForm('${pageContext.request.contextPath}/encounter/RequestConsultationCreate');"/>
                                <input name="submitAndPrint" type="button" class="btn btn-primary btn-sm"
                                       value="<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnSubmitAndPrint"/>"
                                       onclick="return checkForm('${pageContext.request.contextPath}/encounter/RequestConsultationCreateAndPrintPreview');"/>

                                <%-- Boolean check (true/false, also yes/on) via CarlosProperties; the raw tag compared the literal "yes" only. --%>
                                <% if (canFaxConsult) { %>
                                    <input id="fax_button" name="submitAndFax" type="button" class="btn btn-primary btn-sm"
                                           value="<fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnSubmitAndFax"/>"
                                           onclick="return checkForm('${pageContext.request.contextPath}/encounter/RequestConsultationCreateAndFax', {faxNumber: true});"/>
                                <% } %>

                                <% } %>
                                </div>
                                                                 <c:set var="__enc_6"><carlos:encode value='<%= demo %>' context="uriComponent"/></c:set>
  <% } %>
                        <%-- Patient Demographics Card --%>
                                <div class="card mb-2">
                                    <div class="card-header p-2 fw-semibold" style="font-size:0.85rem;">
                                        <i class="fa-solid fa-user me-1"></i>
                                        <a href="javascript:void(0);"
                                           onClick="popupAttach(600,900,'<%=request.getContextPath()%>/demographic/DemographicEdit?demographic_no=<carlos:encode value='${__enc_6}' context="javaScriptAttribute"/>')"><carlos:encode value='<%= thisForm.getPatientName() %>' context="html"/></a>
                                    </div>
                                    <div class="card-body p-2">
                                        <div class="row g-2" style="font-size:0.85rem;">
                                            <div class="col-md-4">
                                                <small class="text-muted"><fmt:setBundle basename="oscarResources"/><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgAddress"/></small><br>
                                                <div>
                                                <%-- The address is plain text with one line per part (#6946): encode all of it, then break
                                                     every line, whatever its line ending. --%>
                                                <%= SafeEncode.forHtml(thisForm.getPatientAddress()).replaceAll("\r\n|\r|\n", "<br>") %>
                                                </div>
                                            </div>
                                            <div class="col-md-4">
                                                <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgPhone"/></small>: <carlos:encode value='<%= thisForm.getPatientPhone() %>' context="html"/><br>
                                                <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgWPhone"/></small>: <carlos:encode value='<%= thisForm.getPatientWPhone() %>' context="html"/><br>
                                                <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgCellPhone"/></small>: <carlos:encode value='<%= thisForm.getPatientCellPhone() %>' context="html"/><br>
                                                <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgEmail"/></small>: <carlos:encode value='<%= thisForm.getPatientEmail() %>' context="html"/>
                                            </div>
                                            <div class="col-md-4">
                                                <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgBirthDate"/></small>: <carlos:encode value='<%= thisForm.getPatientDOB() %>' context="html"/><br>
                                                <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgSex"/></small>: <carlos:encode value='<%= thisForm.getPatientSex() %>' context="html"/><br>
                                                <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgHealthCard"/></small>: <carlos:encode value='<%= thisForm.getFormattedHealthCard() %>' context="html"/>
                                            </div>
                                        </div>
                                    </div>
                                </div>
                        <div class="consultDemographicData">
                            <div class="row g-3">
                            <div class="col-md-7">
                                <% // Determine if curUser has selected a default practitioner in preferences
                                    UserProperty refPracProp = userPropertyDAO.getProp(providerNo,  UserProperty.DEFAULT_REF_PRACTITIONER);
                                    String refPrac = "";
                                    if (refPracProp != null && refPracProp.getValue() != null) {
                                        refPrac = refPracProp.getValue();
                                    }
                                %>

                                <table>
                                    <% if (canFaxConsult && CarlosProperties.getInstance().isPropertyActive("consultation_dynamic_labelling_enabled")) { %>
                                    <tr>
                                        <td class="consult-form-label" style="width:30%"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgAssociated2"/></td>
                                        <td class="consult-form-value" style="width:70%">

                                            <select name="providerNo" id="providerNoSelect" class="form-select form-select-sm">
                                                <%
                                                    for (Provider p : prList) {
                                                        if (p.getProviderNo().compareTo("-1") != 0) {
                                                %>
                                                <option value="<%=p.getProviderNo() %>" <%=((consultUtil.providerNo != null && consultUtil.providerNo.equalsIgnoreCase(p.getProviderNo())) || (consultUtil.providerNo == null && referringProviderDefault.equalsIgnoreCase(p.getProviderNo())) ? "selected" : "") %>>
                                                    <carlos:encode value='<%= p.getFirstName().replace("Dr.", "") %>' context="html"/>&nbsp;<carlos:encode value='<%= p.getSurname() %>' context="html"/>
                                                </option>
                                                <% }

                                                }
                                                %>
                                            </select>
                                        </td>
                                    </tr>
                                    <% } %>
                                    <tr>
                                        <td class="consult-form-label">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formRefDate"/>
                                        </td>

                                        <oscar:oscarPropertiesCheck value="false"
                                                                    property="CONSULTATION_LOCK_REFERRAL_DATE">
                                            <td class="consult-form-value">
                                                <%
                                                    if (request.getAttribute("id") != null) {
                                                %>
                                                <input type="date" class="form-control form-control-sm" id="referalDate" name="referalDate"
                                                           value="<carlos:encode value='<%= thisForm.getReferalDate() != null ? thisForm.getReferalDate().replace("/", "-") : "" %>' context="htmlAttribute"/>"/>
                                                <%
                                                } else {
                                                    // Format as YYYY-MM-DD for HTML5 date input
                                                    String refDateFormatted = year + "-" + (mon.length() == 1 ? "0" + mon : mon) + "-" + (day.length() == 1 ? "0" + day : day);
                                                %>
                                                <input type="date" class="form-control form-control-sm" id="referalDate" name="referalDate"
                                                           value="<%=refDateFormatted%>"/>
                                                <%
                                                    }
                                                %>
                                            </td>
                                        </oscar:oscarPropertiesCheck>

                                        <oscar:oscarPropertiesCheck value="true"
                                                                    property="CONSULTATION_LOCK_REFERRAL_DATE">

                                            <td class="consult-form-value">
                                                <%
                                                    // Locked means the day the referral was made: a saved request keeps its own.
                                                    String refDateFormattedLocked = requestId != null
                                                            ? (thisForm.getReferalDate() != null ? thisForm.getReferalDate().replace("/", "-") : "")
                                                            : year + "-" + (mon.length() == 1 ? "0" + mon : mon) + "-" + (day.length() == 1 ? "0" + day : day);
                                                %>
                                                <input type="date" class="form-control form-control-sm" id="referalDate" name="referalDate" readonly
                                                           value="<carlos:encode value='<%= refDateFormattedLocked %>' context="htmlAttribute"/>"/>
                                            </td>

                                        </oscar:oscarPropertiesCheck>

                                    </tr>
                                    <oscar:oscarPropertiesCheck value="false"
                                                                property="ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS"
                                                                defaultVal="false">
                                        <tr>
                                            <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formService"/>
                                            </td>
                                            <td class="consult-form-value">
                                                <% if (thisForm.iseReferral() && !thisForm.geteReferralService().isEmpty()) { %>
                                                <carlos:encode value='<%= thisForm.geteReferralService() %>' context="html"/>
                                                <% } else { %>
                                                <input type="hidden" id="service" name="service" value=""/>
                                                <%-- Marks the EDITABLE service picker. The health-care-team variant of this
                                                     row posts a hidden name="service" fixed at "0" instead, so "a service was
                                                     posted" does not mean "the clinician could choose one" -- without this
                                                     marker the print preview would overlay that 0 onto a referral that has a
                                                     real saved service and print a blank service. See
                                                     ConsultationPreviewOverlay. --%>
                                                <input type="hidden" name="serviceRendered" value="1"/>
                                                <input type="text" id="serviceInput" class="form-control form-control-sm"
                                                       autocomplete="off"
                                                       placeholder="<fmt:message key='consultationList.header.service'/>"/>
                                                <% } %>
                                            </td>
                                        </tr>
                                    </oscar:oscarPropertiesCheck>
                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formCons"/>
                                        </td>
                                        <td class="consult-form-value">
                                            <% if (thisForm.iseReferral()) { %>

                                            <carlos:encode value='<%= thisForm.getProfessionalSpecialistName() %>' context="html"/>

                                            <% } else if (CarlosProperties.getInstance().getBooleanProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", "true")) { %>

                                            <%-- Issue #6202: a member without a college, MSP or billing number is
                                                 listed and marked, not dropped; members left out for want of
                                                 consent to contact are counted, so an empty or short list is
                                                 never unexplained. ConsultationHealthCareTeamViewModel decides. --%>
                                            <%-- Each consultant control carries its own label: the row heading above
                                                 is shared by three variants (an eReferral has no control). --%>
                                            <label for="specialist" class="visually-hidden"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formCons"/></label>
                                            <select name="specialist" id="specialist" class="form-select form-select-sm"
                                                    aria-describedby="hctConsultantHints">
                                                <c:if test="${ empty healthCareTeam }">
                                                    <option value="" disabled selected><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.hctEmpty"/></option>
                                                </c:if>
                                                <c:forEach items="${ healthCareTeam }" var="contact" varStatus="loop">
                                                    <c:set var="hctNoNumber" value="${ healthCareTeamChoices.withoutReferralNumber.contains(contact.id) }"/>
                                                    <option value="${ carlos:forHtmlAttribute(contact.id) }" ${ specialist eq contact.id ? 'selected' : ''}
                                                            data-referral-number="${ hctNoNumber ? 'missing' : 'present' }">
                                                            <carlos:encode value="${ contact.details.formattedName }"/> ( <carlos:encode value="${ contact.role }"/> )<c:if test="${ hctNoNumber }"> &#8211; <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.hctNoNumberMarker"/></c:if>
                                                    </option>
                                                </c:forEach>
                                            </select>
                                            <div id="hctConsultantHints" class="form-text">
                                                <c:if test="${ not empty healthCareTeamChoices.withoutReferralNumber }">
                                                    <div id="hctNoNumberHint"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.hctNoNumberHint"/></div>
                                                </c:if>
                                                <c:if test="${ healthCareTeamChoices.withoutConsentCount gt 0 }">
                                                    <div id="hctNoConsentHint"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.hctNoConsentHint"><fmt:param value="${ healthCareTeamChoices.withoutConsentCount }"/></fmt:message></div>
                                                </c:if>
                                            </div>

                                            <% } else { %>

                                            <span id="consult-disclaimer"
                                                  class="consult-disclaimer-indicator"
                                                  title="When consult was saved this was the saved consultant but is no longer on this specialist list.">*</span>
                                            <input type="hidden" id="specialist" name="specialist" value=""/>
                                            <label for="specialistInput" class="visually-hidden"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formCons"/></label>
                                            <input type="text" id="specialistInput" class="form-control form-control-sm"
                                                   autocomplete="off"
                                                   placeholder="<fmt:message key='consultationList.header.consultant'/>"/>

                                            <%} // end specialist list condition block %>
                                        </td>
                                    </tr>
                                    <c:set var="__enc_7"><carlos:encode value='<%= demo %>' context="uriComponent"/></c:set>
                                    <oscar:oscarPropertiesCheck value="true"
                                                                property="ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS"
                                                                defaultVal="false">
                                        <tr>
                                            <td class="consult-form-label">
                                                <input type="hidden" id="hctService" name="service" value="0"/>
                                            </td>
                                            <td class="consult-form-label" style="font-size:11px;">
                                                <a href="javascript:void(0);"
                                                   onclick="popupPage(500,700,'${ctx}/demographic/Contact?method=manageContactList&contactList=HCT&view=detached&demographic_no=<carlos:encode value='${__enc_7}' context="javaScriptAttribute"/>' ); return false;">
                                                    edit Health Care Team
                                                </a>
                                            </td>
                                        </tr>
                                    </oscar:oscarPropertiesCheck>

                                    <tr>
                                        <td class="consult-form-label">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formInstructions"/> </br>
                                            <br>
                                            <button type="button" id="eFormButton" style="display: none"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.eFormReferralInstructions"/></button>
                                        </td>
                                        <td class="consult-form-value">
                                            <textarea id="annotation" class="form-control form-control-sm" style="color: var(--carlos-primary);" rows="4" readonly></textarea>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formUrgency"/></td>
                                        <td class="consult-form-value">
                                            <select name="urgency" id="urgency" class="form-select form-select-sm">
                                                <option value="2" <%="2".equals(thisForm.getUrgency()) ? "selected" : ""%>>
                                                    <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgNUrgent"/>
                                                </option>
                                                <option value="1" <%="1".equals(thisForm.getUrgency()) ? "selected" : ""%>>
                                                    <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgUrgent"/>
                                                </option>
                                                <option value="3" <%="3".equals(thisForm.getUrgency()) ? "selected" : ""%>>
                                                    <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgReturn"/>
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formPhone"/>
                                        </td>
                                        <td class="consult-form-value"><input readonly type="text" name="phone" class="form-control form-control-sm"
                                                                 value="<carlos:encode value='<%= thisForm.getProfessionalSpecialistPhone() %>' context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formFax"/>
                                            <c:if test="${ not empty consultUtil.specialistFaxLog.status }">
                                                <span style="font-size:80%;color:red;">Status: ${carlos:forHtml(consultUtil.specialistFaxLog.status)}
                                                    <fmt:formatDate value="${consultUtil.specialistFaxLog.sent}" pattern="yyyy-MM-dd HH:mm"/></span>
                                            </c:if>
                                        </td>
                                        <td class="consult-form-value">
                                            <input readonly type="text" name="fax" class="form-control form-control-sm"/>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td class="consult-form-label">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formAddr"/>
                                        </td>
                                        <td class="consult-form-value">
                                            <textarea readonly name="address" class="form-control form-control-sm"
                                                      rows="5"><carlos:encode value='<%= thisForm.getProfessionalSpecialistAddress() %>' context="html"/></textarea>
                                        </td>
                                    </tr>

                                    <oscar:oscarPropertiesCheck defaultVal="false" value="true"
                                                                property="CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP">
                                        <tr>
                                            <td class="consult-form-label">
                                                <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.appointmentInstr"/>
                                            </td>
                                            <td class="consult-form-value">
                                                <select name="appointmentInstructions" class="form-select form-select-sm"
                                                             id="appointmentInstructions">
                                                    <option value=""></option>
                                                    <c:forEach items="${ appointmentInstructionList.items }"
                                                               var="appointmentInstruction">
                                                        <%-- Only active items are offered, and the one this request already has:
                                                             without it, the next Update would clear the instruction. --%>
                                                        <c:if test="${ EctConsultationFormRequest2Form.appointmentInstructions eq appointmentInstruction.value }">
                                                            <c:set var="appointmentInstructionListed" value="${ true }"/>
                                                        </c:if>
                                                        <c:if test="${ appointmentInstruction.active or EctConsultationFormRequest2Form.appointmentInstructions eq appointmentInstruction.value }">
                                                            <option value="${carlos:forHtmlAttribute(appointmentInstruction.value)}" ${ EctConsultationFormRequest2Form.appointmentInstructions eq appointmentInstruction.value ? 'selected' : '' }>
                                                                ${carlos:forHtml(appointmentInstruction.label)}
                                                            </option>
                                                        </c:if>
                                                    </c:forEach>
                                                    <c:if test="${ not appointmentInstructionListed and not empty EctConsultationFormRequest2Form.appointmentInstructions }">
                                                        <option value="${ carlos:forHtmlAttribute(EctConsultationFormRequest2Form.appointmentInstructions) }" selected>
                                                            ${ carlos:forHtml(EctConsultationFormRequest2Form.appointmentInstructions) }
                                                        </option>
                                                    </c:if>
                                                </select>
                                            </td>
                                        </tr>
                                    </oscar:oscarPropertiesCheck>
                                    <oscar:oscarPropertiesCheck defaultVal="false" value="true"
                                                                property="CONSULTATION_PATIENT_WILL_BOOK">
                                        <tr>
                                            <td class="consult-form-label"><label for="patientWillBook"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formPatientBook"/></label></td>
                                            <td class="consult-form-value"><input type="checkbox" id="patientWillBook" name="patientWillBook" value="1" onclick="disableDateFields()" <%="1".equals(consultUtil.pwb) ? "checked" : ""%> />
                                                <%-- The checked state must come from the stored record: an unchecked box posts
                                                     nothing, so a box that rendered blank for an already-booked referral reads
                                                     back as "unchecked" -- clearing pwb in the preview here, and in the database
                                                     on save.
                                                     The marker below is the other half of that contract: this row is only
                                                     rendered when CONSULTATION_PATIENT_WILL_BOOK is on (it is off by default),
                                                     and the marker is what lets the print preview and the update tell "the clinician
                                                     unchecked it" from "this deployment never showed it". See ConsultationPreviewOverlay
                                                     and ConsultationRequestPersister. --%>
                                                <input type="hidden" name="patientWillBookRendered" value="1" /></td>
                                        </tr>
                                    </oscar:oscarPropertiesCheck>


                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnAppointmentDate"/>
                                        </td>
                                        <td class="consult-form-value">
                                            <div class="input-group input-group-sm" style="max-width:220px;">
                                                <input type="date" class="form-control form-control-sm" id="appointmentDate" name="appointmentDate"
                                                       value="<carlos:encode value='<%= thisForm.getAppointmentDate() != null ? thisForm.getAppointmentDate().replace("/", "-") : "" %>' context="htmlAttribute"/>"/>
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formAppointmentTime"/>
                                        </td>
                                        <td class="consult-form-value">
                                            <%-- Hidden fields keep existing server-side processing unchanged --%>
                                            <input type="hidden" id="appointmentHour" name="appointmentHour"
                                                   value="<carlos:encode value='<%= thisForm.getAppointmentHour() != null ? thisForm.getAppointmentHour() : "" %>' context="htmlAttribute"/>"/>
                                            <input type="hidden" id="appointmentMinute" name="appointmentMinute"
                                                   value="<carlos:encode value='<%= thisForm.getAppointmentMinute() != null ? thisForm.getAppointmentMinute() : "" %>' context="htmlAttribute"/>"/>
                                            <input type="hidden" id="appointmentPm" name="appointmentPm"
                                                   value="<carlos:encode value='<%= thisForm.getAppointmentPm() != null ? thisForm.getAppointmentPm() : "AM" %>' context="htmlAttribute"/>"/>
                                            <div class="input-group input-group-sm" style="max-width:180px;">
                                                <input type="time" class="form-control form-control-sm" id="appointmentTimeDisplay"
                                                       oninput="syncTimeToHiddenFields(this.value)"/>
                                                <button type="button" class="btn btn-outline-secondary" id="clearTimeBtn"
                                                        title="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnClearTime'/>"
                                                        onclick="clearAppointmentTime();">&times;</button>
                                            </div>
                                        </td>
                                    </tr>
                                    <%if (bMultisites) { %>
                                    <tr>
                                        <td class="consult-form-label">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.siteName"/>
                                        </td>
                                        <td>
                                            <%-- The saved site (or, for a new request, the site of the appointment
                                                 the chart was opened from) must be marked "selected". Without it
                                                 every request opens on the first site, and its next Update silently
                                                 moves it there (issue #5274). A saved site this login is not linked
                                                 to, or that is no longer active, is kept as an option rather than
                                                 replaced. --%>
                                            <select name="siteName" id="siteName" class="form-select form-select-sm">
                                                <% boolean savedSiteOffered = defaultSiteName == null || defaultSiteName.isEmpty();
                                                   for (int i = 0; i < vecAddressName.size(); i++) {
                                                    String te = vecAddressName.get(i);
                                                    String bg = bgColor.get(i);
                                                    boolean selectedSite = te.equals(defaultSiteName);
                                                    if (selectedSite) {
                                                        defaultSiteId = siteIds.get(i);
                                                        savedSiteOffered = true;
                                                    }
                                                %>
                                                <option value="<carlos:encode value='<%= te %>' context="htmlAttribute"/>"
                                                             style="background-color:<carlos:encode value='<%= bg %>' context="cssString"/>"<%= selectedSite ? " selected" : "" %>><carlos:encode value='<%= te %>' context="html"/>
                                                </option>
                                                <% }
                                                   if (!savedSiteOffered) { %>
                                                <option value="<carlos:encode value='<%= defaultSiteName %>' context="htmlAttribute"/>" selected><carlos:encode value='<%= defaultSiteName %>' context="html"/>
                                                </option>
                                                <% } %>
                                            </select>
                                        </td>
                                    </tr>
                                    <%} %>
                                </table>
                            </div><%-- end col-md-7 --%>
                            <div class="col-md-5">
                                <table class="table table-sm table-bordered mb-0" style="font-size:0.85rem;">
                                    <tr id="conReqSendTo">
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgSendTo"/>
                                        </td>
                                        <td class="consult-form-value"><select name="sendTo" id="sendTo" class="form-select form-select-sm">
                                            <option value="-1" <%="-1".equals(thisForm.getSendTo()) ? "selected" : ""%>>---- <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgTeams"/> ----</option>
                                            <%
                                                // A saved request keeps a team no active provider is on any more: without its
                                                // option, the next Update would clear the team.
                                                String savedTeam = requestId == null ? "" : thisForm.getSendTo();
                                                if (!savedTeam.isEmpty() && !"-1".equals(savedTeam) && !consultUtil.teamVec.contains(savedTeam)) {
                                                    consultUtil.teamVec.add(savedTeam);
                                                }
                                                for (int i = 0; i < consultUtil.teamVec.size(); i++) {
                                                    String te = (String) consultUtil.teamVec.elementAt(i);
                                                    String selectedTeam = (te.equals(thisForm.getSendTo())) ? "selected" : "";
                                            %>
                                            <option value="<carlos:encode value='<%= te %>' context="htmlAttribute"/>" <%=selectedTeam%>><carlos:encode value='<%= te %>' context="html"/>
                                            </option>
                                            <%
                                                }
                                            %>
                                        </select></td>
                                    </tr>

                                    <tr>
                                        <td colspan="2" class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formAppointmentNotes"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="consult-form-value"><textarea class="form-control form-control-sm"
                                                name="appointmentNotes"><carlos:encode value='<%= thisForm.getAppointmentNotes() %>' context="html"/></textarea></td>
                                    </tr>


                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formLastFollowup"/>
                                        </td>
                                        <td class="consult-form-value">
                                            <input type="date" class="form-control form-control-sm" id="followUpDate" name="followUpDate"
                                                       value="<%=thisForm.getFollowUpDate() != null ? SafeEncode.forHtmlAttribute(thisForm.getFollowUpDate().replace("/", "-")) : ""%>"/>
                                        </td>

                                    </tr>

                                    <%
                                        if (thisForm.getFdid() != null) {
                                    %>
                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.labelEForm"/>
                                        </td>
                                        <td class="consult-form-value">
                                            <a href="<%=request.getContextPath()%>/eform/efmshowform_data?fdid=<%=thisForm.getFdid() %>"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.linkClick"/>
                                                <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.linkToView"/></a>
                                        </td>
                                    </tr>
                                    <%
                                        }
                                    %>
                                </table>
                            </div><%-- end col-md-5 --%>
                            </div><%-- end row --%>
                        </div><%-- end consultDemographicData --%>

                        <%-- Letterhead (collapsible, default collapsed) --%>
                        <div class="consult-section-heading">
                            <a class="consult-collapse-heading text-decoration-none text-dark w-100" data-bs-toggle="collapse" href="#collapseLetterhead" role="button" aria-expanded="false" aria-controls="collapseLetterhead">
                                Letterhead
                                <i class="fa-solid fa-chevron-down collapse-icon"></i>
                            </a>
                        </div>
                        <div class="collapse" id="collapseLetterhead">
                        <table class="w-100">
                                    <tr>

                                        <td class="consult-form-label">
                                            <label for="letterheadName">
                                                <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.letterheadName"/>
                                            </label>
                                        </td>
                                        <td class="consult-form-value">
                                            <select name="letterheadName" id="letterheadName" class="form-select form-select-sm">
                                                <option value="<carlos:encode value='<%= clinic.getClinicName() %>' context="htmlAttribute"/>" <%=(consultUtil.letterheadName != null && consultUtil.letterheadName.equalsIgnoreCase(clinic.getClinicName())) ? "selected" : (lhndType.equals("clinic") ? "selected" : "") %>>
                                                <carlos:encode value='<%= clinic.getClinicName() %>' context="html"/>
                                                </option>
                                                <%
                                                    for (Provider p : prList) {
                                                        if (p.getProviderNo().compareTo("-1") != 0 && (p.getFirstName() != null || p.getSurname() != null)) {
                                                %>
                                                <option value="<%=p.getProviderNo() %>"
                                                        <%=(thisForm.getLetterheadName() != null && !thisForm.getLetterheadName().isEmpty() && thisForm.getLetterheadName().equalsIgnoreCase(p.getProviderNo())) ? "selected" : ((thisForm.getLetterheadName() == null || thisForm.getLetterheadName().isEmpty()) && p.getProviderNo().equalsIgnoreCase(providerDefault) && lhndType.equals("providers") ? "selected" : "") %>>
                                                    <carlos:encode value='<%= p.getSurname() %>' context="html"/>
                                                    ,&nbsp;<carlos:encode value='<%= p.getFirstName().replace("Dr.", "") %>' context="html"/>
                                                        </option>
                                                <% }
                                                }

                                                        for (Program p : programList) {
                                                %>
                                                <option value="prog_<%=p.getId() %>" <%=(thisForm.getLetterheadName() != null && thisForm.getLetterheadName().equalsIgnoreCase("prog_" + p.getId()) ? "selected" : "") %>>
                                                    <carlos:encode value='<%= p.getName() %>' context="html"/>
                                                </option>
                                                <% }%>
                                            </select>
                                            <%if (canFaxConsult) {%>
                                            <div>
                                                <input type="hidden" name="letterheadTitleShown" value="true">
                                                <input type="checkbox" id="ext_letterheadTitle"
                                                       name="ext_letterheadTitle"
                                                       value="Dr" <%=(consultUtil.letterheadTitle != null && consultUtil.letterheadTitle.equals("Dr") ? "checked"  : "") %>>
                                                <label for="ext_letterheadTitle">Include Dr. with name</label>
                                            </div>
                                            <%}%>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.letterheadAddress"/>
                                        </td>
                                        <td class="consult-form-value">
                                            <% if (consultUtil.letterheadAddress != null) { %>
                                            <input type="hidden" name="letterheadAddress" id="letterheadAddress"
                                                   value="<carlos:encode value='<%= consultUtil.letterheadAddress %>' context="htmlAttribute"/>"/>
                                            <span id="letterheadAddressSpan">
										<carlos:encode value='<%= consultUtil.letterheadAddress %>' context="html"/>
									</span>
                                            <% } else { %>
                                            <input type="hidden" name="letterheadAddress" id="letterheadAddress"
                                                   value='<%=SafeEncode.forHtmlAttribute(clinic.getClinicAddress()) + " " + SafeEncode.forHtmlAttribute(clinic.getClinicCity()) + " " + SafeEncode.forHtmlAttribute(clinic.getClinicProvince()) + " " + SafeEncode.forHtmlAttribute(clinic.getClinicPostal()) %>'/>
                                            <span id="letterheadAddressSpan">
										<carlos:encode value='<%= clinic.getClinicAddress() %>' context="html"/>&nbsp;<carlos:encode value='<%= clinic.getClinicCity() %>' context="html"/>&nbsp;<carlos:encode value='<%= clinic.getClinicProvince() %>' context="html"/>&nbsp;<carlos:encode value='<%= clinic.getClinicPostal() %>' context="html"/>
									</span>
                                            <% } %>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.letterheadPhone"/>
                                        </td>
                                        <td class="consult-form-value">
                                            <% if (consultUtil.letterheadPhone != null) {
                                            %>
                                            <input type="hidden" name="letterheadPhone" id="letterheadPhone"
                                                   value="<carlos:encode value='<%= consultUtil.letterheadPhone %>' context="htmlAttribute"/>"/>
                                            <span id="letterheadPhoneSpan">
										<carlos:encode value='<%= consultUtil.letterheadPhone %>' context="html"/>
									</span>
                                            <% } else { %>
                                            <input type="hidden" name="letterheadPhone" id="letterheadPhone"
                                                   value="<carlos:encode value='<%= clinic.getClinicPhone() %>' context="htmlAttribute"/>"/>
                                            <span id="letterheadPhoneSpan">
										<carlos:encode value='<%= clinic.getClinicPhone() %>' context="html"/>
									</span>
                                            <% } %>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label">
                                            <label for="letterheadFax"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.letterheadFax"/></label>
                                        </td>
                                        <td  class="consult-form-value" style="width:70%;">
								<c:choose>
								    <c:when test="${not empty consultUtil.letterheadFax}">
									    <input type="hidden" name="letterheadFax" id="letterheadFax" value="${carlos:forHtmlAttribute(consultUtil.letterheadFax)}" />
									    <span id="letterheadFaxSpan">
										    <carlos:encode value='${consultUtil.letterheadFax}' context="html"/>
									    </span>
								    </c:when>
									<c:otherwise>
										<input type="hidden" name="letterheadFax" id="letterheadFax" value="<carlos:encode value='<%= clinic.getClinicFax() %>' context="htmlAttribute"/>" />
										<span id="letterheadFaxSpan">
										    <carlos:encode value='<%= clinic.getClinicFax() %>' context="html"/>
									    </span>
									</c:otherwise>
								</c:choose>
							</td>
						</tr>
					</table>
				<% if (canFaxConsult) { %>
                        <div class="consult-section-heading">Fax Account</div>
                                <table class="w-100">
								<tr>
									<td class="consult-form-label" style="width:30%;">
										<label for="faxAccount">Select Account</label>
									</td>
									<td class="consult-form-value" style="width:70%;">
										<select name="faxAccount" id="faxAccount" class="form-select form-select-sm">
								<%
                                    for (FaxConfig faxConfig : faxConfigs) {
                                %>
										<option value="<carlos:encode value='<%= faxConfig.getFaxNumber() %>' context="htmlAttribute"/>" <%=faxConfig.getFaxNumber().equals(letterheadFaxAccount) ? "selected" : ""%>><carlos:encode value='<%= faxConfig.getAccountName() %>' context="html"/></option>
								<%
                                    }
                                %>
									</select>
                                        </td>
                                    </tr>
                                </table>
                        <div class="consult-section-heading">Additional Fax Recipients</div>
                                <table style="border-collapse:collapse;" id="addFaxRecipient" class="w-100">
                                    <tr>
                                        <td class="consult-form-label">
                                            Name <input type="text" id="searchHealthCareTeamInput" value=""
                                                        placeholder="last, first"/>
                                        </td>
                                        <td class="consult-form-label">
                                            <label for="copytoSpecialistFax">Fax</label> <input data-carlos-phone="fax" type="text" id="copytoSpecialistFax" placeholder="${carlos:forHtmlAttribute(phFaxNumber)}"
                                                       value=""/>
                                            <small class="form-text"><fmt:message key="phone.faxExtensionNotDialled"/></small>
                                        </td>
                                        <td class="consult-form-label">
                                            <button onclick="AddOtherFaxProvider(); return false;"> Add Recipient
                                            </button>
                                        </td>
                                    </tr>
                                    <c:if test="${ not empty consultUtil.copyToFaxLog }">
                                        <c:forEach items="${ consultUtil.copyToFaxLog }" var="faxLog">
                                            <tr>
                                                <td class="consult-form-label">${carlos:forHtml(faxLog.name)}</td>
                                                <td class="consult-form-label">${carlos:forHtml(faxLog.fax)}</td>
                                                <td class="consult-form-label">
                                                    ${carlos:forHtml(faxLog.status)}
                                                    ${carlos:forHtml(faxLog.sent)}
                                                </td>
                                            </tr>
                                        </c:forEach>
                                    </c:if>
                                </table>
                        <% } %>
                        </div><%-- end collapseLetterhead --%>

                        <%-- Clinical Sections --%>
                        <div class="consult-section-heading">
                                <a class="consult-collapse-heading text-decoration-none text-dark w-100" data-bs-toggle="collapse" href="#collapseReason" role="button" aria-expanded="true" aria-controls="collapseReason">
                                    <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formReason"/>
                                    <i class="fa-solid fa-chevron-down collapse-icon"></i>
                                </a>
                        </div>
                                <div class="collapse show" id="collapseReason">
                                <textarea rows="6" name="reasonForConsultation" class="form-control"><carlos:encode value='<%= thisForm.getReasonForConsultation() %>' context="html"/></textarea>
                                </div>
                        <div class="consult-section-heading">
                                <div class="d-flex align-items-center justify-content-between w-100">
                                    <a class="consult-collapse-heading text-decoration-none text-dark" data-bs-toggle="collapse" href="#collapseClinical" role="button" aria-expanded="true" aria-controls="collapseClinical">
                                        <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formClinInf"/>
                                        <i class="fa-solid fa-chevron-down collapse-icon"></i>
                                    </a>
                                    <% if (canWriteConsult && thisForm.geteReferralId() == null) { %>
                                    <%-- Import dropdown: data-target (not data-bs-target) is required because
                                         buildImportMenus() reads it via jQuery .data('target') to generate
                                         menu item IDs that reference the correct textarea. --%>
                                    <div class="dropdown consult-import-dropdown">
                                        <button class="btn btn-outline-secondary btn-sm dropdown-toggle" type="button" data-bs-toggle="dropdown" aria-expanded="false" style="font-size:0.75rem;">
                                            <i class="fa-solid fa-file-import me-1"></i>Import
                                        </button>
                                        <ul class="dropdown-menu dropdown-menu-end consult-import-menu" data-target="clinicalInformation"></ul>
                                    </div>
                                    <% } %>
                                </div>
                        </div>
                                <div class="collapse show" id="collapseClinical">
                                <textarea rows="6" id="clinicalInformation" class="form-control"
                                               name="clinicalInformation"><carlos:encode value='<%= thisForm.getClinicalInformation() %>' context="html"/></textarea>
                                </div>
                        <div class="consult-section-heading">
                                <div class="d-flex align-items-center justify-content-between w-100">
                                    <a class="consult-collapse-heading text-decoration-none text-dark" data-bs-toggle="collapse" href="#collapseConcurrent" role="button" aria-expanded="true" aria-controls="collapseConcurrent">
                                            <%
                                                if (props.getProperty("significantConcurrentProblemsTitle", "").length() > 1) {
                                                    out.print(props.getProperty("significantConcurrentProblemsTitle", ""));
                                                } else {
                                            %><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formSignificantProblems"/><%
                                                }
                                            %>
                                        <i class="fa-solid fa-chevron-down collapse-icon"></i>
                                    </a>
                                    <% if (canWriteConsult && thisForm.geteReferralId() == null) { %>
                                    <div class="dropdown consult-import-dropdown">
                                        <button class="btn btn-outline-secondary btn-sm dropdown-toggle" type="button" data-bs-toggle="dropdown" aria-expanded="false" style="font-size:0.75rem;">
                                            <i class="fa-solid fa-file-import me-1"></i>Import
                                        </button>
                                        <ul class="dropdown-menu dropdown-menu-end consult-import-menu" data-target="concurrentProblems"></ul>
                                    </div>
                                    <% } %>
                                </div>
                        </div>
                        <div id="trConcurrentProblems">
                                <div class="collapse show" id="collapseConcurrent">
                                <textarea rows="6" id="concurrentProblems" class="form-control"
                                               name="concurrentProblems"><carlos:encode value='<%= thisForm.getConcurrentProblems() %>' context="html"/></textarea>
                                </div>
                        </div>
                        <div class="consult-section-heading">
                                <div class="d-flex align-items-center justify-content-between w-100">
                                    <a class="consult-collapse-heading text-decoration-none text-dark" data-bs-toggle="collapse" href="#collapseMedications" role="button" aria-expanded="true" aria-controls="collapseMedications">
                                            <% if (props.getProperty("currentMedicationsTitle", "").length() > 1) {
                                                out.print(props.getProperty("currentMedicationsTitle", ""));
                                            } else { %><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formCurrMedications"/><% } %>
                                        <i class="fa-solid fa-chevron-down collapse-icon"></i>
                                    </a>
                                    <% if (canWriteConsult && thisForm.geteReferralId() == null) { %>
                                    <div class="dropdown consult-import-dropdown">
                                        <button class="btn btn-outline-secondary btn-sm dropdown-toggle" type="button" data-bs-toggle="dropdown" aria-expanded="false" style="font-size:0.75rem;">
                                            <i class="fa-solid fa-file-import me-1"></i>Import
                                        </button>
                                        <ul class="dropdown-menu dropdown-menu-end consult-import-menu-meds" data-target="currentMedications"></ul>
                                    </div>
                                    <% } %>
                                </div>
                        </div>
                                <div class="collapse show" id="collapseMedications">
                                <c:if test="${requestScope.consultationCppUnavailable}">
                                    <output class="alert alert-warning d-block"><fmt:message key="encounter.oscarConsultationRequest.cppPrefillUnavailable"/></output>
                                </c:if>
                                <textarea rows="6" id="currentMedications" class="form-control"
                                               name="currentMedications"><carlos:encode value='<%= thisForm.getCurrentMedications() %>' context="html"/></textarea>
                                </div>
                        <div class="consult-section-heading">
                                <div class="d-flex align-items-center justify-content-between w-100">
                                    <a class="consult-collapse-heading text-decoration-none text-dark" data-bs-toggle="collapse" href="#collapseAllergies" role="button" aria-expanded="true" aria-controls="collapseAllergies">
                                        <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formAllergies"/>
                                        <i class="fa-solid fa-chevron-down collapse-icon"></i>
                                    </a>
                                    <% if (canWriteConsult && thisForm.geteReferralId() == null) { %>
                                    <a class="btn btn-outline-secondary btn-sm medicationData" id="fetchAllergies_allergies" href="javascript:void(0);" style="font-size:0.75rem;">
                                        <i class="fa-solid fa-file-import me-1"></i>Import Allergies
                                    </a>
                                    <% } %>
                                </div>
                        </div>
                                <div class="collapse show" id="collapseAllergies">
                                <textarea rows="6" id="allergies" name="allergies" class="form-control"><carlos:encode value='<%= thisForm.getAllergies() %>' context="html"/></textarea>
                                </div>

                        <%
                            if (props.isConsultationSignatureEnabled()) {
                                String signatureProviderNo = providerNo;
                                if (canFaxConsult && CarlosProperties.getInstance().isPropertyActive("consultation_dynamic_labelling_enabled")) {
                                    if (consultUtil.providerNo != null && !consultUtil.providerNo.trim().isEmpty()) {
                                        signatureProviderNo = consultUtil.providerNo.trim();
                                    } else if (referringProviderDefault != null && !referringProviderDefault.trim().isEmpty()) {
                                        signatureProviderNo = referringProviderDefault.trim();
                                    }
                                }
                                if (signatureRetry) {
                                    signatureProviderNo = consultationSignatureService
                                            .resolveSignatureProviderNo(request.getParameter("signatureProviderNo"),
                                                    thisForm.getProviderNo(), signatureProviderNo);
                                }
                                boolean hasStampSignature = false;
                                try {
                                    File imageFolder = new File(CarlosProperties.getInstance().getEformImageDirectory());
                                    File consultSigFile = PathValidationUtils.validatePath(UserProperty.CONSULT_SIGNATURE_PREFIX + signatureProviderNo + ".png", imageFolder);
                                    hasStampSignature = consultSigFile.isFile();
                                } catch (SecurityException e) {
                                    MiscUtils.getLogger().warn("Blocked unexpected consultation signature stamp path for provider {}", signatureProviderNo, e);
                                }
                        %>
                        <div class="consult-section-heading"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formSignature"/></div>
                        <div>
                                <% if (canWriteConsult && verifiedConsultPatient != null) { %>
                                <input type="hidden" name="newSignature" id="newSignature" value="<%= signatureRetry ? (retryManualSignature ? "true" : "false") : (hasStampSignature ? "false" : "true") %>"/>
                                <input type="hidden" name="signatureProviderNo" id="signatureProviderNo"
                                       value="<%=SafeEncode.forHtmlAttribute(signatureProviderNo)%>"/>
                                <input type="hidden" name="signatureImg" id="signatureImg"
                                       value="<%=SafeEncode.forHtmlAttribute(signatureImgValue)%>"/>
                                <input type="hidden" name="newSignatureImg" id="newSignatureImg"
                                       value="<%=SafeEncode.forHtmlAttribute(signatureRequestId)%>"/>

                                <% if (hasStampSignature) { %>
                                <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.altProviderSig" var="providerSigAlt"/>
                                <div id="signatureShow" style="display: block;">
                                    <img id="signatureImgTag" src="<%=request.getContextPath()%>/provider/providerSignatureImage?providerNo=<%=SafeEncode.forUriComponent(signatureProviderNo)%>"
                                         alt="${carlos:forHtmlAttribute(providerSigAlt)}" style="max-height:120px;"/>
                                </div>
                                <div id="signatureFrame" style="display: none;">
                                    <iframe style="width:500px; height:132px;"
                                        src="<%= request.getContextPath() %>/signature_pad/tabletSignature?inWindow=true&<%=DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY%>=<%=SafeEncode.forUriComponent(signatureRequestId)%>&<%=ModuleType.class.getSimpleName()%>=<%=ModuleType.CONSULTATION%>" ></iframe>
                                </div>
                                <% } else { %>
                                <div id="signatureShow" style="display: none;">
                                    <img id="signatureImgTag" src=""/>
                                </div>

                                <iframe style="width:500px; height:132px;" id="signatureFrame"
							src="<%= request.getContextPath() %>/signature_pad/tabletSignature?inWindow=true&<%=DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY%>=<%=SafeEncode.forUriComponent(signatureRequestId)%>&<%=ModuleType.class.getSimpleName()%>=<%=ModuleType.CONSULTATION%>" ></iframe>
                                <% } %>
                                <div style="margin-top:5px;">
                                    <a href="javascript:void(0)" onclick="document.getElementById('signatureShow').style.display='none';document.getElementById('signatureFrame').style.display='block';document.getElementById('newSignature').value='true';">
                                        <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.linkResignManually"/>
                                    </a>
                                </div>
                                <% } else if (SignatureReference.isStoredId(consultUtil.signatureImg)) { %>
                                <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.altProviderSig" var="providerSigAlt"/>
                                <div id="signatureReadOnlyShow" style="display: block;">
                                    <img id="signatureReadOnlyImgTag"
                                         src="<%=storedImgUrl %><%=SafeEncode.forUriComponent(consultUtil.signatureImg)%>"
                                         alt="${carlos:forHtmlAttribute(providerSigAlt)}"
                                         style="max-height:120px;"/>
                                </div>
                                <% } else { %>
                                <div id="signatureUnsignedReadOnly" class="text-muted" style="font-style:italic;">
                                    <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.signatureUnsignedReadOnly"/>
                                </div>
                                <% } %>
                        </div>
                        <% }%>

                        <oscar:oscarPropertiesCheck value="false"
                                                    property="ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS"
                                                    defaultVal="false">
                            <script type="text/javascript">
                                //<!--
                                // Initialize appointment time display from saved values
                                initAppointmentTimeDisplay();

                                // Load services and all-specialists data, then wire autocompletes
                                loadServicesFromServer(function() {
                                    loadAllSpecialistsData(function() {
                                        initServiceAutocomplete();
                                        initSpecialistAutocomplete();
                                        // Resolve text entered while either asynchronous lookup was loading.
                                        // Existing consultations are restored from their saved IDs immediately below.
                                        var restoredService = '<carlos:encode value='<%= thisForm.getService() %>' context="javaScriptBlock"/>';
                                        if (!restoredService || restoredService === 'null' || restoredService === '-1') {
                                            pageJQuery('#serviceInput').trigger('input');
                                        }
                                        var restoredServiceName = '<carlos:encode value='<%= consultUtil.getServiceName(thisForm.getService()) %>' context="javaScriptBlock"/>';
                                        <% if (request.getAttribute("consultationEditConflict") != null) { %>
                                        initializeConsultation(restoredService, restoredServiceName);
                                        <fmt:message key="consultation.editConflict.consultantUnavailable" var="draftConsultantUnavailable"/>
                                        restoreDraftConsultant('<carlos:encode value='<%= thisForm.getSpecialist() %>' context="javaScriptBlock"/>',
                                            '<carlos:encode value="${draftConsultantUnavailable}" context="javaScriptBlock"/>');
                                        <% } else { %>
                                        initializeConsultation(
                                            restoredService, restoredServiceName,
                                            '<carlos:encode value='<%= request.getAttribute("consultationSubmittedValues") == null ? consultUtil.specialist : thisForm.getSpecialist() %>' context="javaScriptBlock"/>',
                                            '<%=((consultUtil.specialist==null)?"":SafeEncode.forJavaScript(editSnapshot == null ? consultUtil.getSpecailistsName(consultUtil.specialist.toString()) : consultUtil.directoryConsultantName))%>',
                                            '<carlos:encode value='<%= consultUtil.specPhone %>' context="javaScriptBlock"/>',
                                            '<carlos:encode value='<%= consultUtil.specFax %>' context="javaScriptBlock"/>',
                                            '<carlos:encode value='<%= consultUtil.specAddr %>' context="javaScriptBlock"/>'
                                        );
                                        <% } %>
                                        <%-- A new consultation opened from a link that names its referral (see
                                             resolveLaunchReferral). Never on a saved request or a redisplayed
                                             POST, where "service" and "specialist" are the form's own fields. --%>
                                        <% if (requestId == null && canWriteConsult && "GET".equals(request.getMethod())) { %>
                                        preselectLaunchReferral({
                                            serviceId: '<carlos:encode value='<%= request.getParameter("serviceId") %>' context="javaScriptBlock"/>',<%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                                            serviceName: '<carlos:encode value='<%= request.getParameter("service") %>' context="javaScriptBlock"/>',<%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                                            specialistId: '<carlos:encode value='<%= request.getParameter("specialist") %>' context="javaScriptBlock"/>'<%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                                        });
                                        <% } %>
                                    });
                                });
                                //-->
                            </script>
                        </oscar:oscarPropertiesCheck>

                        <oscar:oscarPropertiesCheck value="true"
                                                    property="ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS"
                                                    defaultVal="false">
                            <script type="text/javascript">
                                const specialist = "${carlos:forJavaScript(empty consultationSubmittedValues ? consultUtil.specialist : EctConsultationFormRequest2Form.specialist)}";
                                const servicevalue = "${carlos:forJavaScript(EctConsultationFormRequest2Form.service)}";

                                // Keep the empty-team placeholder (#6202) when the saved consultant is
                                // no longer offered; otherwise a stale id still clears the selection,
                                // so the user must choose again rather than silently get another member.
                                var hctSelect = document.EctConsultationFormRequest2Form.specialist;
                                var hctOnlyPlaceholder = hctSelect && hctSelect.options && hctSelect.options.length === 1
                                    && hctSelect.options[0].disabled && hctSelect.options[0].value === "";
                                if (hctSelect && !hctOnlyPlaceholder) {
                                    hctSelect.value = specialist;
                                }
                                document.EctConsultationFormRequest2Form.service.value = servicevalue;

                                if (typeof healthCareTeam !== 'undefined' && healthCareTeam !== null && healthCareTeam[specialist]) {
                                    document.EctConsultationFormRequest2Form.annotation.value = healthCareTeam[specialist].note;
                                    document.EctConsultationFormRequest2Form.phone.value = healthCareTeam[specialist].phoneNum;
                                    document.EctConsultationFormRequest2Form.fax.value = healthCareTeam[specialist].specFax;
                                    document.EctConsultationFormRequest2Form.address.value = healthCareTeam[specialist].specAddress;
                                }

                            </script>
                        </oscar:oscarPropertiesCheck>

        </div><%-- end main column --%>
        </div><%-- end row --%>
        </div><%-- end container-fluid --%>
        <div id="attachDocumentDisplay" style="display:none;"></div>
    <% if (request.getAttribute("consultationSubmittedValues") != null) { %>
    <script>
        // Keep attachment additions/removals on the retry form without writing them to the database.
        (function() {
            var form = document.getElementById('EctConsultationFormRequest2Form');
            function retainAttachments(field, values, tableId, label) {
                form.querySelectorAll('input[name="' + field + '"]').forEach(function(input) {
                    if (values.indexOf(input.value) < 0) input.closest('tr').remove();
                });
                values.forEach(function(value) {
                    if (Array.from(form.querySelectorAll('input[name="' + field + '"]')).some(function(input) {
                        return input.value === value;
                    })) return;
                    var key = field + String(value).replace(':', '');
                    var row = document.getElementById(tableId).insertRow();
                    row.id = 'entry_' + key;
                    var cell = row.insertCell();
                    cell.textContent = label + ' ' + value;
                    var input = document.createElement('input');
                    input.type = 'hidden'; input.name = field; input.value = value;
                    input.id = 'delegate_' + key;
                    input.className = 'delegateAttachment';
                    cell.appendChild(input);
                });
            }
            <% for (String[] attachment : new String[][] {
                    {"docNo", "attachedDocumentsTable", "Document"}, {"labNo", "attachedLabsTable", "Lab"},
                    {"formNo", "attachedFormsTable", "Form"}, {"eFormNo", "attachedEFormsTable", "eForm"},
                    {"hrmNo", "attachedHRMDocumentsTable", "HRM report"}}) {
                String[] selected = request.getParameterValues(attachment[0]); %>
                retainAttachments('<carlos:encode value='<%= attachment[0] %>' context="javaScriptBlock"/>', [
                    <% if (selected != null) { for (String value : selected) { %>
                    '<carlos:encode value='<%= value %>' context="javaScriptBlock"/>',
                    <% } } %>
                ], '<carlos:encode value='<%= attachment[1] %>' context="javaScriptBlock"/>',
                   '<carlos:encode value='<%= attachment[2] %>' context="javaScriptBlock"/>');
            <% } %>
            // The extension checkbox is separate from the typed form bean.
            var title = document.getElementById('ext_letterheadTitle');
            if (title) title.checked = <c:choose><c:when test="${not empty param.ext_letterheadTitle}">true</c:when><c:otherwise>false</c:otherwise></c:choose>;
            var willBook = document.getElementById('patientWillBook');
            if (willBook) willBook.checked = '<carlos:encode value='<%= thisForm.getPatientWillBook() %>' context="javaScriptBlock"/>' === '1';
        })();
    </script>
    <% } %>
    </form>
    <fmt:message key="consult.removeUnavailableConfirm" var="removeHrmConfirm"/>
<fmt:message key="consult.removeUnavailableDone" var="removeHrmDone"/>
<fmt:message key="consult.removeUnavailableFailed" var="removeHrmFailed"/>
<script>
function removeUnavailableHrmAttachments(button) {
    if (button.disabled || hrmDetachPending) return;
    const form = document.getElementById('EctConsultationFormRequest2Form');
    const csrf = form.querySelector('input[name="CSRF-TOKEN"]');
    if (!csrf || !csrf.value) { window.alert('<carlos:encode value="${removeHrmFailed}" context="javaScript"/>'); return; }
    if (!window.confirm('<carlos:encode value="${removeHrmConfirm}" context="javaScript"/>')) return;
    return withHrmDetachControls(async function () {
        const status = document.getElementById('removeUnavailableHrmStatus');
        try {
            const version = form.querySelector('input[name="consultationVersion"]');
            const data = new URLSearchParams({selection: button.dataset.selection, 'CSRF-TOKEN': csrf.value,
                consultationVersion: version.value});
            const response = await fetch('${carlos:forJavaScript(pageContext.request.contextPath)}/documentManager/removeUnavailableHrm', {
                method: 'POST', body: data, credentials: 'same-origin', headers: {'CSRF-TOKEN': csrf.value}
            });
            if (!response.ok || !(await response.json()).success) throw new Error('Unconfirmed detach');
            const refreshed = response.headers.get('X-Consultation-Version');
            if (refreshed) version.value = refreshed;
            button.hidden = true;
            status.textContent = '<carlos:encode value="${removeHrmDone}" context="javaScript"/>';
        } catch (error) {
            status.textContent = '<carlos:encode value="${removeHrmFailed}" context="javaScript"/>';
        }
    });
}
</script>
</body>

    <fmt:message var="saveAndCloseText" key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnSaveAndClose"/>
    <script type="text/javascript">
        jQuery(document).ready(function () {
            var ctx = "${pageContext.request.contextPath}";
            //--> Autocomplete searches
            jQuery("#searchHealthCareTeamInput").autocomplete({
                source: function (request, response) {
                    var url = ctx + "/demographic/Contact?method=searchAllContacts&searchMode=search_name&orderBy=c.lastName,c.firstName";
                    jQuery.ajax({
                        url: url,
                        type: "GET",
                        dataType: "json",
                        data: {
                            term: request.term
                        },
                        contentType: "application/json",
                        success: function (data) {
                            response(jQuery.map(data, function (item) {
                                return {
                                    label: item.lastName + ", "
                                        + item.firstName + " :: "
                                        + item.residencePhone
                                        + " :: " + item.address
                                        + " " + item.city,
                                    value: item.id,
                                    contact: item
                                }
                            }));
                        }
                    });
                },
                minLength: 2,
                focus: function (event, ui) {
                    event.preventDefault();
                    return false;
                },
                select: function (event, ui) {
                    event.preventDefault();
                    setCopyFax(document.getElementById('copytoSpecialistFax'), ui.item.contact.fax);
                    jQuery("#searchHealthCareTeamInput").val(ui.item.contact.lastName + ", " + ui.item.contact.firstName);
                }
            });

            // Event listener for letterhead select (replaces inline onchange)
            var letterheadSelect = document.getElementById('letterheadName');
            if (letterheadSelect) {
                letterheadSelect.addEventListener('change', function() { switchProvider(this.value); });
            }

            /*
            * Selecting which letterhead to load for new consult requests.
            * Default is logged in provider on page load
            * Options are:
            *  2 : MRP on patient file
            *  3 : Clinic address.
            * Clinic address is set if no selection is detected.
            */
            <% if (request.getAttribute("consultationSubmittedValues") != null) { %>
            // Defaults must not overwrite the letterhead selected on a rejected submission.
            var retryLetterhead = {
                letterheadName: '<carlos:encode value='<%= thisForm.getLetterheadName() %>' context="javaScriptBlock"/>',
                letterheadAddress: '<carlos:encode value='<%= thisForm.getLetterheadAddress() %>' context="javaScriptBlock"/>',
                letterheadPhone: '<carlos:encode value='<%= thisForm.getLetterheadPhone() %>' context="javaScriptBlock"/>',
                letterheadFax: '<carlos:encode value='<%= thisForm.getLetterheadFax() %>' context="javaScriptBlock"/>',
                faxAccount: '<carlos:encode value='<%= thisForm.getFaxAccount() %>' context="javaScriptBlock"/>'
            };
            Object.keys(retryLetterhead).forEach(function(field) {
                var input = document.getElementById(field);
                if (input) input.value = retryLetterhead[field];
                var span = document.getElementById(field + 'Span');
                if (span) span.textContent = retryLetterhead[field];
            });
            <% } else { %>
            if("${empty pageScope.consultUtil.letterheadName}" === "true") {
                // New consultation - set default letterhead
                if("${pageScope.lhndType eq 'providers'}" === "true"){
                    switchProvider("${carlos:forJavaScriptBlock(pageScope.providerDefault)}");
                } else if("${pageScope.lhndType eq 'clinic'}" === "true"){
                    switchProvider("<carlos:encode value='<%= clinic.getClinicName() %>' context="javaScriptBlock"/>");
                } else {
                    switchProvider("-1");
                }
            } else {
                // Existing consultation - load saved letterhead
                switchProvider("${carlos:forJavaScriptBlock(pageScope.consultUtil.letterheadName)}");
            }
            <% } %>
        })
    </script>


    <script type="text/javascript">
        jQuery(document).ready(function () {

            /**
             * This function adds the old form to the attachment window only if that form is displayed in the consultForm/eForm attachments.
             * The attachment window only displays the latest (updated) forms.
             */
            function addFormIfNotFound(form, demographicNo, delegate) {
                const checkboxName = form.getAttribute('name');
                const formValue = form.getAttribute('value');
                const formId = "formNo" + formValue;
                const formName = document.getElementById("entry_" + formId).getAttribute('data-formName');
                const formDate = document.getElementById("entry_" + formId).getAttribute('data-formDate');

                const checkbox = jQuery('<input>', {
                    class: 'form_check',
                    type: 'checkbox',
                    name: checkboxName,
                    id: formId,
                    value: formValue,
                    title: formName
                });

                const label = jQuery('<label>', {
                    for: formId,
                    text: "(Not Latest Version) " + formName + " " + formDate
                });

                const previewButton = jQuery('<button>', {
                    class: 'preview-button',
                    type: 'button',
                    text: 'Preview',
                    title: 'Preview'
                }).click(function () {
                    const formPreviewParameters = 'method=renderFormPDF'
                            + '&formId=' + encodeURIComponent(formValue)
                            + '&formName=' + encodeURIComponent(formName)
                            + '&demographicNo=' + encodeURIComponent(demographicNo);
                    getPdf('FORM', formValue, formPreviewParameters);
                });

                const newLiFormElement = jQuery('<li>', {
                    class: 'form',
                }).append(checkbox).append(label).append(previewButton);
                jQuery('#formList').find('.selectAllHeading').after(newLiFormElement);

                return jQuery('#attachDocumentsForm').find(delegate);
            }

            /**
             DOCUMENT ATTACHMENT MANAGER JAVASCRIPT
             **/
            jQuery(document).on('click', '*[data-poload]', function () {
                const $mainForm = jQuery('#EctConsultationFormRequest2Form');

                var trigger = jQuery(this);
                trigger.off('click');
                var triggerId = "#" + trigger.attr('id');
                var title = trigger.attr("title");

                jQuery("#attachDocumentDisplay").load(trigger.data('poload'), function (response, status, xhr) {
                    if (status === "success") {
                        $mainForm.find(".delegateAttachment").each(function (index, data) {
                            let delegate = "#" + this.id.split("_")[1];
                            let element = jQuery('#attachDocumentsForm').find(delegate);
                            if (element.length === 0) {
                                // addFormIfNotFound only handles form (formNo) attachments;
                                // skip pre-check for labs, docs, eForms, HRM not found in dialog
                                if (delegate.startsWith("#formNo")) {
                                    element = addFormIfNotFound(data, '<carlos:encode value='<%= demo %>' context="javaScriptBlock"/>', delegate);
                                } else {
                                    return;
                                }
                            }
                            let elementClassType = element.attr("class").split("_")[0];
                            element.attr("checked", true).attr("class", elementClassType + "_pre_check");

                            // Expand list if selected lab is older version
                            if (element.attr('data-version')) {
                                expandLabVersionList(element.parent().parent().parent().find('.collapse-arrow'));
                            }
                        });

                        // Disable all EncounterForm (form) checkboxes in the attachment window if a consultation request is created using OceanMD.
                        if (typeof disableFields !== 'undefined' && disableFields === true) {
                            jQuery("#formList input[type='checkbox']").prop("disabled", true);
                        }
                    }
                }).dialog({
                    title: title,
                    modal: true,
                    closeText: "${carlos:forJavaScript(saveAndCloseText)}",
                    height: 'auto',
                    width: 'auto',
                    resizable: true,
                    open: function (event, ui) {
                        jQuery(this).parent().css({
                            top: 0,
                            left: 0
                        });

                        let closeBtn = jQuery(this).parent().find(".ui-dialog-titlebar-close");
                        closeBtn.removeClass("ui-button-icon-only");
                        closeBtn.addClass("save-and-close-button");
                        closeBtn.text("${carlos:forJavaScript(saveAndCloseText)}");
                    },

                    beforeClose: function (event, ui) {
                        // before the dialog is closed:

                        // pass the checked elements to the consultation request form
                        jQuery('#attachDocumentsForm').find(".document_check:checked:not(input[disabled='disabled']), .lab_check:checked:not(input[disabled='disabled']), .form_check:checked:not(input[disabled='disabled']), .eForm_check:checked:not(input[disabled='disabled']), .hrm_check:checked:not(input[disabled='disabled'])"
                        ).each(function (index, data) {
                            var element = jQuery(this);
                            // Keyed by the checkbox id (not name + value) so a lab row carries
                            // its source like the unchecked-row removal below and the
                            // server-rendered rows do.
                            var rowId = "entry_" + element.attr("id");

                            // skip if this entry was already added (e.g. dialog opened/closed multiple times)
                            if (jQuery('#EctConsultationFormRequest2Form').find("#" + rowId).length > 0) {
                                return;
                            }

                            var input = jQuery("<input />", {
                                type: 'hidden',
                                name: element.attr('name'),
                                value: element.attr('name') === 'labNo'
                                    ? element.attr('data-lab-type') + ':' + element.val() : element.val(),
                                id: "delegate_" + element.attr('id'),
                                class: 'delegateAttachment'
                            });
                            var row = jQuery("<tr>", {id: rowId});
                            var column = jQuery("<td>");
                            var target = "#attachedDocumentsTable";

                            if (element.hasClass("lab_check")) {
                                target = "#attachedLabsTable";
                            } else if (element.hasClass("eForm_check")) {
                                target = "#attachedEFormsTable";
                            } else if (element.hasClass("form_check")) {
                                target = "#attachedFormsTable";
                            } else if (element.hasClass("hrm_check")) {
                                target = "#attachedHRMDocumentsTable";
                            }
                            column.text(element.attr("title"));
                            column.append(input);
                            row.append(column);

                            jQuery('#EctConsultationFormRequest2Form').find(target).append(row);
                        });

                        // remove unchecked elements from the request form.
                        jQuery('#attachDocumentsForm').find(".document_pre_check:not(input[disabled='disabled']), .lab_pre_check:not(input[disabled='disabled']), .form_pre_check:not(input[disabled='disabled']), .eForm_pre_check:not(input[disabled='disabled']), .hrm_pre_check:not(input[disabled='disabled'])").each(function (index, data) {
                            var checkedElement = jQuery(this);

                            if (!checkedElement.is(':checked')) {
                                var checkedElementClass = checkedElement.attr("class");
                                $mainForm.find("#entry_" + checkedElement.attr("id")).remove();
                                checkedElement.attr("class", checkedElementClass.split("_")[0] + "_check");
                            }
                        });

                        const isOceanEReferral = document.getElementById('isOceanEReferral');
                        if (<%= canWriteConsult ? "true" : "false" %> && isOceanEReferral !== null && isOceanEReferral.value.toLowerCase() === "true") {
                            attachOceanAttachments();
                        }
                    }
                });
            })
        })

    </script>

</html>
