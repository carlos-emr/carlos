/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CppTextLoader;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExt.DemographicProperty;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.AppointmentInstructionOption;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.AttachmentRow;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.AutoImportSection;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.ClientMessages;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.ConsultationServiceItem;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.CopyToFaxLogRow;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.FaxAccountOption;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.HealthCareTeamContact;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.HealthCareTeamOption;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.LaunchReferral;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.LetterheadContact;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.LetterheadInitState;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.LetterheadOption;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.ProviderOption;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.RetryAttachmentGroup;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.RetryAttachments;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.RetryLetterhead;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.Settings;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.SiteOption;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.SpecialistRestoreState;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.TeamOption;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModel.UnavailableHrmRow;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SignatureReference;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;

/**
 * Assembles {@link CarlosConsultationFormRequestViewModel} for both new consultation requests
 * ({@code /encounter/oscarConsultationRequest/ViewConsultationFormRequest}) and existing or
 * retried consultation requests ({@code /encounter/ViewRequest}).
 *
 * @since 2026-12-31
 */
@Component
public class CarlosConsultationFormRequestViewModelAssembler {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final DateTimeFormatter FAX_SENT_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String DEFAULT_ERROR_ALERT =
            "The consultation request could not be saved or printed due to an error. Please refer to the server logs for more details.";
    private static final String KEY_PREFIX = "encounter.oscarConsultationRequest.ConsultationFormRequest.";

    private final ConsultationEditSnapshotLoader editSnapshotLoader;
    private final ConsultationRequestDao consultationRequestDao;
    private final SecurityInfoManager securityInfoManager;
    private final DemographicManager demographicManager;
    private final SiteDao siteDao;
    private final ProviderDao providerDao;
    private final UserPropertyDAO userPropertyDao;
    private final ClinicDAO clinicDao;
    private final ConsultationServiceDao consultationServiceDao;
    private final ContactSpecialtyDao contactSpecialtyDao;
    private final CarlosConsultationHealthCareTeamLinker healthCareTeamLinker;
    private final ProgramDao programDao;
    private final LookupListManager lookupListManager;
    private final FaxConfigDao faxConfigDao;
    private final ConsultationSignatureService consultationSignatureService;
    private final CaseManagementManager caseManagementManager;
    private final AllergyDao allergyDao;
    private final RxManager rxManager;

    public CarlosConsultationFormRequestViewModelAssembler(
            ConsultationEditSnapshotLoader editSnapshotLoader,
            ConsultationRequestDao consultationRequestDao,
            SecurityInfoManager securityInfoManager,
            DemographicManager demographicManager,
            SiteDao siteDao,
            ProviderDao providerDao,
            UserPropertyDAO userPropertyDao,
            ClinicDAO clinicDao,
            ConsultationServiceDao consultationServiceDao,
            ContactSpecialtyDao contactSpecialtyDao,
            CarlosConsultationHealthCareTeamLinker healthCareTeamLinker,
            ProgramDao programDao,
            LookupListManager lookupListManager,
            FaxConfigDao faxConfigDao,
            ConsultationSignatureService consultationSignatureService,
            CaseManagementManager caseManagementManager,
            @Qualifier("allergyDao") AllergyDao allergyDao,
            RxManager rxManager) {
        this.editSnapshotLoader = editSnapshotLoader;
        this.consultationRequestDao = consultationRequestDao;
        this.securityInfoManager = securityInfoManager;
        this.demographicManager = demographicManager;
        this.siteDao = siteDao;
        this.providerDao = providerDao;
        this.userPropertyDao = userPropertyDao;
        this.clinicDao = clinicDao;
        this.consultationServiceDao = consultationServiceDao;
        this.contactSpecialtyDao = contactSpecialtyDao;
        this.healthCareTeamLinker = healthCareTeamLinker;
        this.programDao = programDao;
        this.lookupListManager = lookupListManager;
        this.faxConfigDao = faxConfigDao;
        this.consultationSignatureService = consultationSignatureService;
        this.caseManagementManager = caseManagementManager;
        this.allergyDao = allergyDao;
        this.rxManager = rxManager;
    }

    /**
     * Builds the immutable consultation request page model for the supplied request.
     *
     * @param request   HttpServletRequest current request
     * @param user      LoggedInInfo authenticated user context
     * @param requestId String optional consultation request ID (falls back to request param/attribute)
     * @return CarlosConsultationFormRequestViewModel prepared view model for model attribute {@code "page"}
     * @throws ResponseStatusException with 403, 404, or 400 when authorization or identifier checks fail
     */
    public CarlosConsultationFormRequestViewModel assemble(HttpServletRequest request, LoggedInInfo user,
                                                           String requestId) {
        CarlosProperties props = CarlosProperties.getInstance();
        boolean multisitesEnabled = IsPropertiesOn.isMultisitesEnable();
        HttpSession session = request.getSession();
        String ctx = request.getContextPath();
        Locale locale = LocaleUtils.resolveBundleLocale(request);

        String suppliedPatient = normalizeBlank(request.getParameter("de"));
        if (suppliedPatient == null) {
            suppliedPatient = normalizeBlank(attributeAsString(request, "demographicId"));
        }
        String suppliedRequest = resolveRequestId(request, requestId);

        Integer verifiedConsultPatient;
        ConsultationEditSnapshotLoader.Snapshot editSnapshot = null;
        try {
            if (suppliedRequest != null) {
                editSnapshot = editSnapshotLoader.load(
                        user,
                        suppliedRequest,
                        suppliedPatient,
                        (EctConsultationFormRequest2Form) request.getAttribute("EctConsultationFormRequest2Form"),
                        session);
                verifiedConsultPatient = editSnapshot.patient();
            } else {
                verifiedConsultPatient = new ConsultationFormPatientResolver(consultationRequestDao, securityInfoManager)
                        .resolve(user, null, suppliedPatient);
            }
        } catch (SecurityException denied) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied", denied);
        } catch (NoSuchElementException missing) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Consultation not found", missing);
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid consultation identifier", invalid);
        }

        String demo = verifiedConsultPatient == null ? null : verifiedConsultPatient.toString();
        String effectiveRequestId = suppliedRequest;
        String appNo = StringUtils.noNull(request.getParameter("appNo"));
        String segmentId = request.getParameter("segmentId");
        String team = request.getParameter("teamVar");
        String signedInProviderNo = session != null ? (String) session.getAttribute("user") : null;
        if (signedInProviderNo == null && user != null) {
            signedInProviderNo = user.getLoggedInProviderNo();
        }

        String consultSecurityTarget = StringUtils.isNullOrEmpty(demo) ? null : demo;
        if (!securityInfoManager.hasPrivilege(user, "_con", SecurityInfoManager.READ, consultSecurityTarget)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Missing _con read privilege");
        }

        boolean canWriteConsult = securityInfoManager.hasPrivilege(user, "_con", SecurityInfoManager.WRITE, consultSecurityTarget);
        Integer consultPatientId = parsePositivePatientId(consultSecurityTarget);
        boolean canFaxConsult = canWriteConsult
                && props.isConsultationFaxEnabled()
                && consultPatientId != null
                && securityInfoManager.isAllowedAccessToPatientRecord(user, consultPatientId)
                && securityInfoManager.hasPrivilege(user, "_fax", SecurityInfoManager.WRITE, null)
                && securityInfoManager.hasPrivilege(user, "_fax", SecurityInfoManager.READ, null);

        ClinicInfo clinic = loadClinic(clinicDao.getClinic());
        List<ProviderInfo> prList = loadActiveProviders(clinic);

        SavedRequestState saved = editSnapshot != null
                ? SavedRequestState.fromDetails(editSnapshot.details())
                : SavedRequestState.empty();

        if (editSnapshot != null && !StringUtils.isNullOrEmpty(saved.appointmentNo)) {
            appNo = saved.appointmentNo;
        }

        // Keep inactive referring and letterhead providers selectable so the next Update preserves them.
        if (!isProviderListed(prList, saved.providerNo) && saved.providerNo != null) {
            ProviderInfo inactive = loadProvider(saved.providerNo, clinic);
            if (inactive != null && inactive.providerNo() != null) {
                prList.add(inactive);
            } else {
                saved.providerNo = null;
            }
        }
        if (!StringUtils.isNullOrEmpty(saved.letterheadName) && !isProviderListed(prList, saved.letterheadName)) {
            ProviderInfo letterheadProvider = loadProvider(saved.letterheadName, clinic);
            if (letterheadProvider != null && letterheadProvider.providerNo() != null) {
                prList.add(letterheadProvider);
            }
        }

        String providerNoFromChart = null;
        NewPatientInfo newPatient = null;
        List<String> activeTeams = new ArrayList<>();
        if (demo != null) {
            Demographic demographic = demographicManager.getDemographic(user, verifiedConsultPatient);
            if (demographic != null) {
                providerNoFromChart = demographic.getProviderNo();
            }
            activeTeams = loadActiveTeams();
            if (editSnapshot == null) {
                newPatient = loadNewPatientInfo(user, verifiedConsultPatient, demographic);
            }
        } else if (effectiveRequestId == null && segmentId == null) {
            LOGGER.debug("Missing both requestId and segmentId.");
        }

        // Resolve multisite options.
        String defaultSiteName = "";
        List<Site> activeSites = List.of();
        if (multisitesEnabled) {
            List<Site> foundSites = siteDao.getActiveSitesByProviderNo(signedInProviderNo);
            activeSites = foundSites == null ? List.of() : foundSites;
            if (!appNo.isEmpty()) {
                defaultSiteName = StringUtils.noNull(siteDao.getSiteNameByAppointmentNo(appNo));
            }
        }

        // Build form state (existing snapshot, new request defaults, and submitted-value retry overlay).
        EctConsultationFormRequest2Form thisForm = (EctConsultationFormRequest2Form) request.getAttribute("EctConsultationFormRequest2Form");
        if (thisForm == null) {
            thisForm = new EctConsultationFormRequest2Form();
            request.setAttribute("EctConsultationFormRequest2Form", thisForm);
        }

        boolean cppUnavailable = false;
        if (effectiveRequestId != null && editSnapshot != null) {
            thisForm = editSnapshot.form();
            request.setAttribute("EctConsultationFormRequest2Form", thisForm);
            thisForm.setSiteName(saved.siteName);
            defaultSiteName = StringUtils.noNull(saved.siteName);
        } else {
            if (newPatient != null) {
                fillNewFormPatient(thisForm, newPatient, activeTeams, signedInProviderNo);
                if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_ALLERGIES", "true"))) {
                    thisForm.setAllergies(loadAllergiesText(verifiedConsultPatient));
                }
                if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_MEDICATIONS", "true"))) {
                    if ("otherMedications".equalsIgnoreCase(props.getProperty("currentMedications", ""))) {
                        if (securityInfoManager.hasPrivilege(user, "_demographic", "r", demo)
                                && securityInfoManager.hasPrivilege(user, "_eChart", "r", demo)
                                && securityInfoManager.hasPrivilege(user, "_casemgmt.notes", "r", demo)) {
                            String otherMeds = new CppTextLoader(caseManagementManager, securityInfoManager)
                                    .load(request, user, demo, CaseManagementManager.IssueType.OMEDS);
                            thisForm.setCurrentMedications(otherMeds);
                        } else {
                            cppUnavailable = true;
                            request.setAttribute("consultationCppUnavailable", Boolean.TRUE);
                        }
                    } else {
                        thisForm.setCurrentMedications(loadCurrentMedicationsText(user, verifiedConsultPatient));
                    }
                }
                team = resolveProviderTeam(newPatient.mrp());
            }
            thisForm.setStatus("1");
            thisForm.setSendTo(team);
            if (multisitesEnabled) {
                thisForm.setSiteName(defaultSiteName);
            }
        }

        boolean editConflict = request.getAttribute("consultationEditConflict") != null;
        boolean submittedRetry = request.getAttribute("consultationSubmittedValues") != null;
        if (submittedRetry) {
            Object submitted = request.getAttribute("consultationSubmittedValues");
            if (submitted instanceof Map<?, ?> submittedMap) {
                new BeanWrapperImpl(thisForm).setPropertyValues(submittedMap);
            }
            if (!editConflict) {
                thisForm.setSpecialist("");
            }
            if (multisitesEnabled && !StringUtils.isNullOrEmpty(thisForm.getSiteName())) {
                defaultSiteName = thisForm.getSiteName();
            }
        }

        // Load attachment rows for existing consultation.
        List<AttachmentRow> attachedDocuments = List.of();
        Map<Integer, String> unavailableDocuments = Map.of();
        List<AttachmentRow> attachedEForms = List.of();
        Map<Integer, String> unavailableEForms = Map.of();
        List<AttachmentRow> attachedLabs = List.of();
        List<AttachmentRow> attachedForms = List.of();
        List<AttachmentRow> attachedHrms = List.of();
        List<UnavailableHrmRow> unavailableHrms = List.of();
        String unavailableHrmSelection = "";
        if (editSnapshot != null) {
            List<EDoc> docs = editSnapshot.documents() == null ? List.of() : editSnapshot.documents();
            attachedDocuments = docs.stream()
                    .map(doc -> new AttachmentRow(
                            "entry_docNo" + doc.getDocId(),
                            "delegate_docNo" + doc.getDocId(),
                            "docNo",
                            doc.getDocId(),
                            StringUtils.noNull(doc.getDescription()),
                            false,
                            "",
                            ""))
                    .toList();
            unavailableDocuments = editSnapshot.unavailableDocuments() == null
                    ? Map.of() : editSnapshot.unavailableDocuments();

            List<EFormData> eForms = editSnapshot.eForms() == null ? List.of() : editSnapshot.eForms();
            attachedEForms = eForms.stream()
                    .map(eForm -> new AttachmentRow(
                            "entry_eFormNo" + eForm.getId(),
                            "delegate_eFormNo" + eForm.getId(),
                            "eFormNo",
                            String.valueOf(eForm.getId()),
                            StringUtils.noNull(eForm.getFormName()),
                            false,
                            "",
                            ""))
                    .toList();
            unavailableEForms = editSnapshot.unavailableEForms() == null
                    ? Map.of() : editSnapshot.unavailableEForms();

            String unlabelled = LocaleUtils.getMessage(locale, KEY_PREFIX + "labelUnlabelled");
            List<LabResultData> labs = editSnapshot.labs() == null ? List.of() : editSnapshot.labs();
            attachedLabs = labs.stream()
                    .map(lab -> {
                        String label = StringUtils.noNull(lab.getLabel()).trim();
                        String chosen = !label.isEmpty() ? label : StringUtils.noNull(lab.getDiscipline());
                        if (chosen.isEmpty()) {
                            chosen = unlabelled;
                        }
                        String description = StringUtils.noNull(lab.getDescription());
                        return new AttachmentRow(
                                "entry_labNo" + lab.getLabType() + lab.getSegmentID(),
                                "delegate_labNo" + lab.getLabType() + lab.getSegmentID(),
                                "labNo",
                                lab.getAttachmentKey(),
                                description + " " + chosen,
                                lab.isAttachmentUnavailable(),
                                "",
                                "");
                    })
                    .toList();

            List<EctFormData.PatientForm> forms = editSnapshot.forms() == null ? List.of() : editSnapshot.forms();
            attachedForms = forms.stream()
                    .map(form -> new AttachmentRow(
                            "entry_formNo" + form.getFormId(),
                            "delegate_formNo" + form.getFormId(),
                            "formNo",
                            form.getFormId(),
                            StringUtils.noNull(form.getFormName()),
                            false,
                            StringUtils.noNull(form.getFormName()),
                            StringUtils.noNull(form.getEdited())))
                    .toList();

            List<HashMap<String, ?>> hrms = editSnapshot.hrms() == null ? List.of() : editSnapshot.hrms();
            attachedHrms = hrms.stream()
                    .map(hrm -> {
                        String id = String.valueOf(hrm.get("id"));
                        return new AttachmentRow(
                                "entry_hrmNo" + id,
                                "delegate_hrmNo" + id,
                                "hrmNo",
                                id,
                                hrm.get("name") == null ? "" : String.valueOf(hrm.get("name")),
                                false,
                                "",
                                "");
                    })
                    .toList();

            if (canWriteConsult && props.isOntarioBillingRegion()
                    && securityInfoManager.hasPrivilege(user, "_hrm", SecurityInfoManager.READ, (String) null)) {
                Set<String> availableHrmIds = hrms.stream()
                        .map(row -> String.valueOf(row.get("id")))
                        .collect(Collectors.toSet());
                Map<Integer, ConsultDocs> unavailable = new LinkedHashMap<>();
                for (ConsultDocs stored : editSnapshot.storedHrms() == null ? List.<ConsultDocs>of() : editSnapshot.storedHrms()) {
                    if (!availableHrmIds.contains(Integer.toString(stored.getDocumentNo()))) {
                        unavailable.putIfAbsent(stored.getDocumentNo(), stored);
                    }
                }
                unavailableHrms = unavailable.values().stream()
                        .map(stored -> new UnavailableHrmRow(String.valueOf(stored.getId())))
                        .toList();
            }

            unavailableHrmSelection = StringUtils.noNull(editSnapshot.unavailableHrmSelection());
            List<EDoc> printableDocuments = docs.stream().filter(EDoc::isPrintable).toList();
            request.setAttribute(
                    ConsultationAttachmentsNotIncluded.REQUEST_ATTRIBUTE,
                    ConsultationAttachmentsNotIncluded.describe(
                            editSnapshot.stored(), printableDocuments, eForms, forms, hrms, locale));
        }

        // Health care team integration.
        boolean hctEnabled = props.getBooleanProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", "true");
        boolean hctFlagExact = "true".equals(props.getProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS"));
        List<ConsultationServiceItem> consultationServices = List.of();
        Map<String, HealthCareTeamContact> healthCareTeam = new LinkedHashMap<>();
        List<HealthCareTeamOption> healthCareTeamOptions = List.of();
        int hctWithoutConsentCount = 0;
        boolean hctHasWithoutReferralNumber = false;
        String effectiveSpecialist = submittedRetry ? thisForm.getSpecialist() : saved.specialist;
        if (demo != null && hctFlagExact) {
            List<DemographicContact> demographicContacts = demographicManager.getHealthCareTeam(user, verifiedConsultPatient);
            int currentSpecialistIdInt = parseIntOrZero(saved.specialist);
            String currentDemographicContact = null;
            if (currentSpecialistIdInt < 0) {
                String positiveId = String.valueOf(currentSpecialistIdInt * -1);
                for (DemographicContact dc : demographicContacts) {
                    if (currentDemographicContact == null && positiveId.equals(dc.getContactId())) {
                        currentDemographicContact = String.valueOf(dc.getId());
                    }
                }
                if (currentDemographicContact != null) {
                    saved.specialist = currentDemographicContact;
                } else {
                    DemographicContact created = healthCareTeamLinker.createLinkedContact(
                            user, verifiedConsultPatient, currentSpecialistIdInt * -1, resolveHealthCareTeamRole(saved.service));
                    demographicContacts = demographicManager.getHealthCareTeam(user, verifiedConsultPatient);
                    saved.specialist = String.valueOf(created.getId());
                }
            }

            ConsultationHealthCareTeamViewModel hctVm = ConsultationHealthCareTeamViewModel.from(
                    demographicContacts, consultationServiceDao::findByDescription);
            consultationServices = hctVm.getServices().stream()
                    .map(svc -> new ConsultationServiceItem(String.valueOf(svc.getServiceId()), StringUtils.noNull(svc.getServiceDesc())))
                    .toList();
            Set<Integer> withoutNumber = hctVm.getWithoutReferralNumber();
            hctWithoutConsentCount = hctVm.getWithoutConsentCount();
            hctHasWithoutReferralNumber = !withoutNumber.isEmpty();

            String selectedHctId = request.getAttribute("specialist") instanceof String attrSpec
                    ? attrSpec : (submittedRetry ? thisForm.getSpecialist() : saved.specialist);
            List<HealthCareTeamOption> hctOpts = new ArrayList<>();
            for (DemographicContact dc : hctVm.getConsultants()) {
                if (!(dc.getDetails() instanceof ProfessionalContact details)) {
                    continue;
                }
                String idStr = String.valueOf(dc.getId());
                healthCareTeam.put(idStr, new HealthCareTeamContact(
                        StringUtils.noNull(details.getId() == null ? null : String.valueOf(details.getId())),
                        StringUtils.noNull(details.getCpso()),
                        StringUtils.noNull(details.workPhoneForDisplay()),
                        StringUtils.noNull(details.getFormattedName()),
                        StringUtils.noNull(dc.getRole()),
                        StringUtils.noNull(details.getFax()),
                        StringUtils.noNull(details.getAddress()),
                        StringUtils.noNull(details.getAddress2()),
                        StringUtils.noNull(details.getCity()),
                        StringUtils.noNull(details.getProvince()),
                        StringUtils.noNull(details.getPostal()),
                        StringUtils.noNull(details.getNote())));
                hctOpts.add(new HealthCareTeamOption(
                        idStr,
                        StringUtils.noNull(details.getFormattedName()),
                        StringUtils.noNull(dc.getRole()),
                        idStr.equals(selectedHctId),
                        dc.getId() != null && withoutNumber.contains(dc.getId())));
            }
            healthCareTeamOptions = hctOpts;
            if (!submittedRetry) {
                effectiveSpecialist = saved.specialist;
            }
        }

        // Default letterhead and referring provider.
        String lhndType = "providers";
        String providerDefault = signedInProviderNo;
        if (StringUtils.isNullOrEmpty(saved.letterheadName)) {
            UserProperty lhndProp = userPropertyDao.getProp(signedInProviderNo, UserProperty.CONSULTATION_LETTERHEADNAME_DEFAULT);
            String lhnd = lhndProp != null ? lhndProp.getValue() : null;
            if ("2".equals(lhnd)) {
                providerDefault = providerNoFromChart;
            } else if ("3".equals(lhnd)) {
                lhndType = "clinic";
            }
        }

        String referringProviderDefault = signedInProviderNo;
        if (StringUtils.isNullOrEmpty(saved.providerNo)) {
            UserProperty refProp = userPropertyDao.getProp(signedInProviderNo, UserProperty.DEFAULT_REF_PRACTITIONER);
            if (refProp != null && "2".equals(refProp.getValue())) {
                for (ProviderInfo listed : prList) {
                    if (!"-1".equals(listed.providerNo()) && listed.providerNo().equalsIgnoreCase(StringUtils.noNull(providerNoFromChart))) {
                        referringProviderDefault = providerNoFromChart;
                        break;
                    }
                }
            }
        }

        // Fax accounts and providerData map for letterhead switching.
        List<FaxConfig> faxConfigs = canFaxConsult
                ? FaxRouting.supportedAccounts(faxConfigDao.findAll(null, null)).stream()
                    .filter(account -> account.isActive() && account.getFaxNumber() != null)
                    .toList()
                : List.of();
        Set<String> faxAccountNumbers = faxConfigs.stream()
                .map(FaxConfig::getFaxNumber)
                .collect(Collectors.toSet());
        String clinicFaxAccount = FaxDestination.selectContactSender(faxConfigs, faxAccountNumbers, clinic.fax());
        String letterheadFaxAccount = FaxDestination.selectContactSender(
                faxConfigs, faxAccountNumbers,
                saved.letterheadFax == null ? clinic.fax() : saved.letterheadFax);

        boolean clinicLetterheadSaved = !clinic.name().isEmpty()
                && saved.letterheadName != null
                && saved.letterheadName.equalsIgnoreCase(clinic.name());
        String clinicFullAddress = clinic.fullAddress();
        LetterheadContact clinicFallback = new LetterheadContact(
                clinicFullAddress, clinic.phone(), clinic.fax(), clinicFaxAccount);

        Map<String, LetterheadContact> providerData = new LinkedHashMap<>();
        providerData.put(clinic.name(), new LetterheadContact(
                clinicLetterheadSaved && saved.letterheadAddress != null
                        ? saved.letterheadAddress.replace("\n", " ") : clinicFullAddress,
                clinicLetterheadSaved && saved.letterheadPhone != null
                        ? saved.letterheadPhone.replace("\n", " ") : clinic.phone(),
                clinicLetterheadSaved && saved.letterheadFax != null
                        ? saved.letterheadFax : clinic.fax(),
                clinicLetterheadSaved ? letterheadFaxAccount : clinicFaxAccount));

        for (ProviderInfo p : prList) {
            if (!"-1".equals(p.providerNo())) {
                providerData.put("prov_" + p.providerNo(), new LetterheadContact(
                        p.fullAddress(),
                        p.clinicPhone(),
                        p.clinicFax(),
                        FaxDestination.selectContactSender(faxConfigs, faxAccountNumbers, p.clinicFax())));
            }
        }

        List<Program> programList = new ArrayList<>();
        if (props.getBooleanProperty("consultation_program_letterhead_enabled", "true")) {
            List<Program> activePrograms = programDao.getAllActivePrograms();
            if (activePrograms != null) {
                programList.addAll(activePrograms);
            }
        }
        if (saved.letterheadName != null && saved.letterheadName.matches("prog_[1-9][0-9]{0,8}")) {
            Integer savedProgramId = Integer.valueOf(saved.letterheadName.substring("prog_".length()));
            Program savedProgram = programDao.getProgram(savedProgramId);
            if (savedProgram != null && programList.stream().noneMatch(prog -> savedProgramId.equals(prog.getId()))) {
                programList.add(savedProgram);
            }
        }
        for (Program program : programList) {
            String programFax = StringUtils.isNullOrEmpty(program.getFax()) ? clinic.fax() : program.getFax();
            String programAddr = StringUtils.isNullOrEmpty(program.getAddress()) ? clinicFullAddress : program.getAddress();
            String programPhone = StringUtils.isNullOrEmpty(program.getPhone()) ? clinic.phone() : program.getPhone();
            providerData.put("prog_" + program.getId(), new LetterheadContact(
                    programAddr,
                    programPhone,
                    programFax,
                    FaxDestination.selectContactSender(faxConfigs, faxAccountNumbers, programFax)));
        }

        // Signature state.
        boolean signatureEnabled = props.isConsultationSignatureEnabled();
        boolean dynamicLabellingEnabled = props.isPropertyActive("consultation_dynamic_labelling_enabled");
        boolean showProviderSelect = canFaxConsult && dynamicLabellingEnabled;
        boolean retryManualSignature = submittedRetry && "true".equalsIgnoreCase(request.getParameter("newSignature"));
        String signatureImgValue = submittedRetry
                ? StringUtils.noNull(request.getParameter("signatureImg")).trim()
                : StringUtils.noNull(saved.signatureImg).trim();
        String signatureRequestId = submittedRetry
                ? SignatureReference.parse(true, signatureImgValue, request.getParameter("newSignatureImg")).value()
                : "";
        if (!canWriteConsult || verifiedConsultPatient == null) {
            signatureRequestId = "";
        } else {
            DigitalSignatureUtils.Capture pending = DigitalSignatureUtils.find(
                    session, user.getLoggedInProviderNo(), signatureRequestId);
            if (pending == null || pending.module() != ModuleType.CONSULTATION
                    || pending.patient() != verifiedConsultPatient) {
                signatureRequestId = DigitalSignatureUtils.issue(
                        session, user.getLoggedInProviderNo(), ModuleType.CONSULTATION, verifiedConsultPatient);
            }
        }
        if (retryManualSignature) {
            signatureImgValue = consultationSignatureService.wasManualSignatureCaptured(user, signatureRequestId)
                    ? signatureRequestId : "";
        }

        String signatureProviderNo = signedInProviderNo;
        boolean hasStampSignature = false;
        if (signatureEnabled) {
            if (showProviderSelect) {
                if (!StringUtils.isNullOrEmpty(saved.providerNo)) {
                    signatureProviderNo = saved.providerNo.trim();
                } else if (!StringUtils.isNullOrEmpty(referringProviderDefault)) {
                    signatureProviderNo = referringProviderDefault.trim();
                }
            }
            if (submittedRetry) {
                signatureProviderNo = consultationSignatureService.resolveSignatureProviderNo(
                        request.getParameter("signatureProviderNo"), thisForm.getProviderNo(), signatureProviderNo);
            }
            hasStampSignature = checkStampExists(props.getEformImageDirectory(), signatureProviderNo);
        }

        String signaturePreviewUrl = ctx + LocalAddress.of("/imageRenderingServlet")
                .with("source", "signature_preview")
                .with(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureRequestId);
        String storedSignatureBaseUrl = ctx + "/imageRenderingServlet?source=signature_stored&digitalSignatureId=";
        String providerSignatureBaseUrl = ctx + "/provider/providerSignatureImage?providerNo=";
        String signaturePreviewImgUrl = hasStampSignature
                ? ctx + LocalAddress.of("/provider/providerSignatureImage").with("providerNo", signatureProviderNo)
                : "";
        String signaturePadUrl = ctx + LocalAddress.of("/signature_pad/tabletSignature")
                .with("inWindow", "true")
                .with(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureRequestId)
                .with(ModuleType.class.getSimpleName(), ModuleType.CONSULTATION);
        boolean showSignaturePad = signatureEnabled && canWriteConsult && verifiedConsultPatient != null;
        boolean showReadOnlySignature = signatureEnabled && !showSignaturePad && SignatureReference.isStoredId(saved.signatureImg);
        String storedSignatureImgUrl = showReadOnlySignature
                ? ctx + LocalAddress.of("/imageRenderingServlet")
                    .with("source", "signature_stored")
                    .with("digitalSignatureId", saved.signatureImg)
                : "";

        // Dropdown options.
        List<ProviderOption> providerOptions = buildProviderOptions(prList, saved.providerNo, referringProviderDefault);
        List<LetterheadOption> letterheadOptions = buildLetterheadOptions(
                clinic.name(), prList, programList, saved.letterheadName, thisForm.getLetterheadName(),
                lhndType, providerDefault);
        boolean apptInstructionsEnabled = props.getBooleanProperty("CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP", "true");
        List<AppointmentInstructionOption> appointmentInstructionOptions = apptInstructionsEnabled
                ? buildAppointmentInstructionOptions(user, thisForm.getAppointmentInstructions())
                : List.of();
        List<SiteOption> siteOptions = multisitesEnabled ? buildSiteOptions(activeSites, defaultSiteName) : List.of();
        List<TeamOption> teamOptions = buildTeamOptions(activeTeams, effectiveRequestId, thisForm.getSendTo());
        List<FaxAccountOption> faxAccountOptions = faxConfigs.stream()
                .map(cfg -> new FaxAccountOption(
                        cfg.getFaxNumber(),
                        StringUtils.noNull(cfg.getAccountName()),
                        cfg.getFaxNumber().equals(letterheadFaxAccount)))
                .toList();
        List<CopyToFaxLogRow> copyToFaxLogs = saved.copyToFaxLog.stream()
                .map(log -> new CopyToFaxLogRow(
                        StringUtils.noNull(log.getName()),
                        StringUtils.noNull(log.getFax()),
                        log.getStatus() == null ? "" : log.getStatus().toString(),
                        log.getSent() == null ? "" : log.getSent().toString()))
                .toList();

        // Dates.
        boolean lockReferralDate = props.getBooleanProperty("CONSULTATION_LOCK_REFERRAL_DATE", "true");
        String todayIso = LocalDate.now().toString();
        String formReferralDate = StringUtils.noNull(thisForm.getReferalDate()).replace("/", "-");
        String referralDate;
        if (lockReferralDate) {
            referralDate = effectiveRequestId != null ? formReferralDate : todayIso;
        } else {
            referralDate = (request.getAttribute("id") != null || effectiveRequestId != null)
                    ? formReferralDate : todayIso;
        }

        // Specialist fax status.
        String specialistFaxStatus = null;
        String specialistFaxSent = null;
        if (saved.specialistFaxLog != null && saved.specialistFaxLog.getStatus() != null) {
            specialistFaxStatus = saved.specialistFaxLog.getStatus().toString();
            Date sent = saved.specialistFaxLog.getSent();
            if (sent != null) {
                specialistFaxSent = sent.toInstant().atZone(ZoneId.systemDefault()).format(FAX_SENT_FORMATTER);
            }
        }

        // Alerts.
        String errorAlert = null;
        if (request.getParameter("error") != null && request.getAttribute("phoneFaxError") == null) {
            String msg = attributeAsString(request, "errorMessage");
            if (StringUtils.isNullOrEmpty(msg)) {
                msg = DEFAULT_ERROR_ALERT;
            }
            Object incidentId = request.getAttribute("carlosIncidentId");
            if (incidentId != null) {
                msg = msg + " Reference: " + incidentId + ".";
            }
            errorAlert = msg;
        }
        List<String> sessionAlerts = new ArrayList<>();
        if (session != null) {
            List<String> popped = WebUtils.popErrorMessages(session);
            if (popped != null) {
                sessionAlerts.addAll(popped);
            }
        }

        // Client-side conditional state payloads.
        boolean patientWillBookEnabled = props.getBooleanProperty("CONSULTATION_PATIENT_WILL_BOOK", "true");
        boolean oceanEnabled = "ocean".equals(props.get("cme_js"));
        String oceanHost = oceanEnabled ? StringUtils.noNull(props.getProperty("ocean_host")) : "";
        String concurrentTitle = props.getProperty("significantConcurrentProblemsTitle", "");
        String medsTitle = props.getProperty("currentMedicationsTitle", "");

        String savedService = thisForm.getService();
        String savedServiceName = resolveServiceName(savedService);
        String savedSpecId = submittedRetry ? thisForm.getSpecialist() : saved.specialist;
        String savedSpecName = saved.specialist == null ? "" : StringUtils.noNull(saved.directoryConsultantName);
        String allSpecialistsUrl = effectiveRequestId != null && !StringUtils.isNullOrEmpty(saved.service)
                ? ctx + LocalAddress.of("/encounter/ConsultationLookupAllSpecialists").with("savedServiceId", saved.service)
                : ctx + "/encounter/ConsultationLookupAllSpecialists";

        List<AutoImportSection> autoImportSections = List.of();
        if (canWriteConsult && effectiveRequestId == null && demo != null && request.getAttribute("validateError") == null) {
            autoImportSections = collectAutoImportSections(props);
        }

        LaunchReferral launchReferral = null;
        if (effectiveRequestId == null && canWriteConsult && "GET".equals(request.getMethod())) {
            launchReferral = new LaunchReferral(
                    StringUtils.noNull(request.getParameter("serviceId")),
                    StringUtils.noNull(request.getParameter("service")),
                    StringUtils.noNull(request.getParameter("specialist")));
        }

        RetryLetterhead retryLetterhead = null;
        RetryAttachments retryAttachments = null;
        if (submittedRetry) {
            retryLetterhead = new RetryLetterhead(
                    thisForm.getLetterheadName(),
                    thisForm.getLetterheadAddress(),
                    thisForm.getLetterheadPhone(),
                    thisForm.getLetterheadFax(),
                    thisForm.getFaxAccount());
            retryAttachments = buildRetryAttachments(request, thisForm);
        }

        Map<String, String> clinicalDataUrls = Map.of(
                "Medications", ctx + "/oscarConsultationRequest/consultationClinicalDataMedications",
                "LongTermMedications", ctx + "/oscarConsultationRequest/consultationClinicalDataLongTermMedications",
                "Allergies", ctx + "/oscarConsultationRequest/consultationClinicalDataAllergies",
                "IssueNote", ctx + "/oscarConsultationRequest/consultationClinicalDataIssueNote");

        String formSource = effectiveRequestId != null
                ? StringUtils.noNull(thisForm.getSource())
                : StringUtils.noNull(request.getParameter("source"));
        String editVersion = effectiveRequestId != null
                ? (submittedRetry ? StringUtils.noNull(request.getParameter("consultationVersion")) : StringUtils.noNull(saved.editVersion))
                : "";
        String submissionToken = effectiveRequestId == null
                ? FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.CONSULTATION_CREATE, demo)
                : "";
        boolean readOnlyConsult = !canWriteConsult;
        boolean disableFields = readOnlyConsult || thisForm.iseReferral();

        Settings settings = new Settings(
                ctx,
                StringUtils.noNull(effectiveRequestId),
                StringUtils.noNull(demo),
                appNo,
                effectiveRequestId != null,
                canWriteConsult,
                canFaxConsult,
                readOnlyConsult,
                disableFields,
                patientWillBookEnabled,
                hctEnabled,
                retryManualSignature,
                signatureRequestId,
                signaturePreviewUrl,
                storedSignatureBaseUrl,
                providerSignatureBaseUrl,
                ctx + "/eform/efmformadd_data",
                ctx + "/encounter/ConsultationLookupServices",
                ctx + "/encounter/ConsultationLookupSpecialists",
                allSpecialistsUrl,
                ctx + "/getProfessionalSpecialist",
                ctx + "/demographic/ContactSearchAll",
                ctx + "/encounter/DetachConsultationHrm",
                ctx + "/documentManager/removeUnavailableHrm",
                clinicalDataUrls,
                clinic.name(),
                clinicFallback,
                providerData,
                consultationServices,
                healthCareTeam,
                new SpecialistRestoreState(
                        editConflict,
                        StringUtils.noNull(savedService),
                        savedServiceName,
                        StringUtils.noNull(savedSpecId),
                        savedSpecName,
                        StringUtils.noNull(saved.specPhone),
                        StringUtils.noNull(saved.specFax),
                        StringUtils.noNull(saved.specAddr)),
                new LetterheadInitState(
                        StringUtils.noNull(saved.letterheadName),
                        lhndType,
                        StringUtils.noNull(providerDefault),
                        clinic.name(),
                        retryLetterhead),
                StringUtils.noNull(effectiveSpecialist),
                StringUtils.noNull(thisForm.getService()),
                autoImportSections,
                launchReferral,
                retryAttachments,
                errorAlert,
                sessionAlerts,
                buildClientMessages(locale));

        String reopenUrl = effectiveRequestId != null
                ? ctx + LocalAddress.of("/encounter/ViewRequest").with("requestId", effectiveRequestId)
                : "";
        String demographicEditUrl = ctx + LocalAddress.of("/demographic/DemographicEdit").with("demographic_no", demo);
        String contactEditUrl = ctx + LocalAddress.of("/demographic/Contact").with("demographic_no", demo);
        String manageAttachmentsUrl = ctx + LocalAddress.of("/chooseConsultationAttachments")
                .with("demographicNo", demo)
                .with("requestId", effectiveRequestId);

        String resolvedLetterheadAddress = saved.letterheadAddress != null ? saved.letterheadAddress : clinicFullAddress;
        String resolvedLetterheadPhone = saved.letterheadPhone != null ? saved.letterheadPhone : clinic.phone();
        String resolvedLetterheadFax = !StringUtils.isNullOrEmpty(saved.letterheadFax) ? saved.letterheadFax : clinic.fax();

        return new CarlosConsultationFormRequestViewModel(
                effectiveRequestId,
                demo,
                appNo,
                formSource,
                editVersion,
                FormSubmissionGuard.PARAMETER,
                submissionToken,
                effectiveRequestId != null,
                canWriteConsult,
                canFaxConsult,
                showProviderSelect,
                effectiveRequestId == null && !showProviderSelect,
                StringUtils.noNull(signedInProviderNo),
                thisForm.iseReferral(),
                thisForm.geteReferralId(),
                StringUtils.noNull(thisForm.geteReferralService()),
                thisForm.iseReferral() && !StringUtils.isNullOrEmpty(thisForm.geteReferralService()),
                canWriteConsult && thisForm.geteReferralId() == null,
                canWriteConsult && thisForm.geteReferralId() == null,
                editConflict,
                reopenUrl,
                cppUnavailable,
                multisitesEnabled,
                lockReferralDate,
                patientWillBookEnabled,
                apptInstructionsEnabled,
                hctEnabled,
                signatureEnabled,
                showSignaturePad,
                hasStampSignature,
                showReadOnlySignature,
                oceanEnabled,
                oceanHost,
                concurrentTitle.length() > 1 ? concurrentTitle : null,
                medsTitle.length() > 1 ? medsTitle : null,
                thisForm.getPatientName(),
                thisForm.getPatientSex(),
                thisForm.getPatientAge(),
                thisForm.getPatientAddress(),
                thisForm.getPatientPhone(),
                thisForm.getPatientWPhone(),
                thisForm.getPatientCellPhone(),
                thisForm.getPatientEmail(),
                thisForm.getPatientDOB(),
                thisForm.getFormattedHealthCard(),
                demographicEditUrl,
                contactEditUrl,
                manageAttachmentsUrl,
                thisForm.getProviderName(),
                thisForm.getFdid(),
                thisForm.getStatus(),
                referralDate,
                thisForm.getUrgency(),
                effectiveSpecialist,
                thisForm.getProfessionalSpecialistName(),
                thisForm.getProfessionalSpecialistPhone(),
                thisForm.getProfessionalSpecialistAddress(),
                specialistFaxStatus,
                specialistFaxSent,
                submittedRetry ? "1".equals(thisForm.getPatientWillBook()) : "1".equals(saved.pwb),
                StringUtils.noNull(thisForm.getAppointmentDate()).replace("/", "-"),
                thisForm.getAppointmentHour(),
                thisForm.getAppointmentMinute(),
                StringUtils.isNullOrEmpty(thisForm.getAppointmentPm()) ? "AM" : thisForm.getAppointmentPm(),
                thisForm.getAppointmentNotes(),
                StringUtils.noNull(thisForm.getFollowUpDate()).replace("/", "-"),
                thisForm.getSendTo(),
                thisForm.getReasonForConsultation(),
                thisForm.getClinicalInformation(),
                thisForm.getConcurrentProblems(),
                thisForm.getCurrentMedications(),
                thisForm.getAllergies(),
                resolvedLetterheadAddress,
                resolvedLetterheadPhone,
                resolvedLetterheadFax,
                "Dr".equals(saved.letterheadTitle),
                providerOptions,
                letterheadOptions,
                appointmentInstructionOptions,
                siteOptions,
                teamOptions,
                faxAccountOptions,
                copyToFaxLogs,
                healthCareTeamOptions,
                hctWithoutConsentCount,
                hctHasWithoutReferralNumber,
                attachedEForms,
                unavailableEForms,
                attachedDocuments,
                unavailableDocuments,
                attachedLabs,
                unavailableHrms,
                unavailableHrmSelection,
                attachedHrms,
                attachedForms,
                submittedRetry ? retryManualSignature : !hasStampSignature,
                StringUtils.noNull(signatureProviderNo),
                signatureImgValue,
                signatureRequestId,
                signaturePreviewImgUrl,
                signaturePadUrl,
                storedSignatureImgUrl,
                settings);
    }

    private static String resolveRequestId(HttpServletRequest request, String supplied) {
        String candidate = normalizeBlank(supplied);
        if (candidate == null) {
            candidate = normalizeBlank(request.getParameter("requestId"));
        }
        if (candidate == null) {
            candidate = normalizeBlank(attributeAsString(request, "reqId"));
        }
        return candidate;
    }

    private static String normalizeBlank(String value) {
        if (value == null || value.isBlank() || "null".equals(value)) {
            return null;
        }
        return value;
    }

    private static String attributeAsString(HttpServletRequest request, String name) {
        Object value = request.getAttribute(name);
        return value instanceof String text ? text : null;
    }

    private static Integer parsePositivePatientId(String value) {
        if (value == null) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid patient identifier", invalid);
        }
    }

    private static int parseIntOrZero(String value) {
        if (StringUtils.isNullOrEmpty(value)) {
            return 0;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    private ClinicInfo loadClinic(Clinic entity) {
        if (entity == null) {
            return new ClinicInfo("", "", "", "", "", "", "");
        }
        return new ClinicInfo(
                StringUtils.noNull(entity.getClinicName()),
                StringUtils.noNull(entity.getClinicAddress()),
                StringUtils.noNull(entity.getClinicCity()),
                StringUtils.noNull(entity.getClinicProvince()),
                StringUtils.noNull(entity.getClinicPostal()),
                StringUtils.noNull(entity.getClinicPhone()),
                StringUtils.noNull(entity.getClinicFax()));
    }

    private List<ProviderInfo> loadActiveProviders(ClinicInfo clinic) {
        List<Provider> providers = providerDao.getActiveProviders();
        List<ProviderInfo> result = new ArrayList<>();
        if (providers != null) {
            for (Provider p : providers) {
                if (p != null) {
                    result.add(toProviderInfo(p, clinic));
                }
            }
        }
        return result;
    }

    private ProviderInfo loadProvider(String providerNo, ClinicInfo clinic) {
        Provider p = providerDao.getProvider(providerNo);
        return (p == null || p.getProviderNo() == null) ? null : toProviderInfo(p, clinic);
    }

    private ProviderInfo toProviderInfo(Provider p, ClinicInfo clinic) {
        String clinicAddress = clinic.address();
        String clinicCity = clinic.city();
        String clinicProvince = clinic.province();
        String clinicPostal = clinic.postal();
        String clinicPhone = clinic.phone();
        String clinicFax = clinic.fax();
        boolean useFullAddress = true;

        String surname = p.getLastName();
        String firstName = StringUtils.noNull(p.getFirstName());
        if (!firstName.contains("Dr.")) {
            firstName = "Dr. " + firstName;
        }
        if (!StringUtils.isNullOrEmpty(p.getWorkPhone())) {
            clinicPhone = p.getWorkPhone();
        }
        if (!StringUtils.isNullOrEmpty(p.getComments())) {
            String commentFax = SxmlMisc.getXmlContent(p.getComments(), "xml_p_fax");
            if (!StringUtils.isNullOrEmpty(commentFax)) {
                clinicFax = commentFax;
            }
        }
        if (!StringUtils.isNullOrEmpty(p.getAddress())) {
            clinicAddress = p.getAddress();
            useFullAddress = false;
        }

        String provNo = p.getProviderNo();
        String propFax = readUserProperty(provNo, "faxnumber");
        if (!StringUtils.isNullOrEmpty(propFax)) {
            clinicFax = propFax;
        }
        String propPhone = readUserProperty(provNo, "rxPhone");
        if (!StringUtils.isNullOrEmpty(propPhone)) {
            clinicPhone = propPhone;
        }
        String propAddress = readUserProperty(provNo, "rxAddress");
        if (!StringUtils.isNullOrEmpty(propAddress)) {
            clinicAddress = propAddress;
            clinicCity = StringUtils.noNull(readUserProperty(provNo, "rxCity"));
            clinicProvince = StringUtils.noNull(readUserProperty(provNo, "rxProvince"));
            clinicPostal = StringUtils.noNull(readUserProperty(provNo, "rxPostal"));
            useFullAddress = true;
        }

        String fullAddress = useFullAddress
                ? (StringUtils.noNull(clinicAddress) + "  " + StringUtils.noNull(clinicCity) + "   "
                    + StringUtils.noNull(clinicProvince) + "  " + StringUtils.noNull(clinicPostal)).trim()
                : StringUtils.noNull(clinicAddress).trim();
        return new ProviderInfo(provNo, surname, firstName, fullAddress, StringUtils.noNull(clinicPhone), StringUtils.noNull(clinicFax));
    }

    private String readUserProperty(String providerNo, String key) {
        UserProperty prop = userPropertyDao.getProp(providerNo, key);
        return prop != null ? prop.getValue() : null;
    }

    private static boolean isProviderListed(List<ProviderInfo> prList, String providerNo) {
        if (providerNo == null) {
            return false;
        }
        for (ProviderInfo listed : prList) {
            if (listed.providerNo() != null && providerNo.equalsIgnoreCase(listed.providerNo())) {
                return true;
            }
        }
        return false;
    }

    private NewPatientInfo loadNewPatientInfo(LoggedInInfo user, Integer patientId, Demographic demographic) {
        if (demographic == null) {
            return null;
        }
        DemographicExt cellExt = demographicManager.getDemographicExt(user, patientId, DemographicProperty.demo_cell);
        String cellPhone = cellExt != null ? StringUtils.noNull(cellExt.getValue()) : "";
        String address = StringUtils.noNull(demographic.getAddress()) + "\n"
                + StringUtils.noNull(demographic.getCity()) + ","
                + StringUtils.noNull(ISO36612.forAddress(demographic.getProvince())) + "\n"
                + StringUtils.noNull(demographic.getPostal());
        return new NewPatientInfo(
                StringUtils.noNull(demographic.getFirstName()),
                StringUtils.noNull(demographic.getLastName()),
                address,
                StringUtils.noNull(demographic.getPhone()),
                StringUtils.noNull(demographic.getPhone2()),
                cellPhone,
                StringUtils.noNull(demographic.getEmail()),
                StringUtils.noNull(demographic.getFormattedDob()),
                StringUtils.noNull(demographic.getHin()),
                StringUtils.noNull(demographic.getHcType()),
                StringUtils.noNull(demographic.getVer()),
                StringUtils.noNull(demographic.getSex()),
                StringUtils.noNull(demographic.getAge()),
                StringUtils.noNull(demographic.getFamilyDoctor()));
    }

    private List<String> loadActiveTeams() {
        List<String> teams = new ArrayList<>();
        List<String> raw = providerDao.getActiveTeams();
        if (raw != null) {
            for (String t : raw) {
                if (!StringUtils.isNullOrEmpty(t)) {
                    teams.add(t);
                }
            }
        }
        return teams;
    }

    private void fillNewFormPatient(EctConsultationFormRequest2Form form, NewPatientInfo patient,
                                    List<String> activeTeams, String providerNo) {
        form.setPatientAddress(patient.address());
        form.setPatientDOB(patient.dob());
        form.setPatientHealthNum(patient.hin());
        form.setPatientHealthCardVersionCode(patient.hinVer());
        form.setPatientHealthCardType(patient.hinType());
        form.setPatientFirstName(patient.firstName());
        form.setPatientLastName(patient.lastName());
        form.setPatientPhone(patient.phone());
        form.setPatientSex(patient.sex());
        form.setPatientWPhone(patient.workPhone());
        form.setPatientCellPhone(patient.cellPhone());
        form.setPatientEmail(patient.email());
        form.setPatientAge(patient.age());
        Provider creator = StringUtils.isNullOrEmpty(providerNo) ? null : providerDao.getProvider(providerNo);
        form.setProviderName(creator != null ? creator.getFormattedName() : "");
        form.seteReferral(false);
        if (form.getSendTo() != null && !activeTeams.contains(form.getSendTo())) {
            activeTeams.add(form.getSendTo());
        }
    }

    private String loadAllergiesText(Integer patientId) {
        List<Allergy> allergies = allergyDao.findActiveAllergies(patientId);
        if (allergies == null || allergies.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Allergy allergy : allergies) {
            sb.append(allergy.getDescription()).append("  ").append(Allergy.getTypeDesc(allergy.getTypeCode())).append(" \n");
        }
        return sb.toString();
    }

    private String loadCurrentMedicationsText(LoggedInInfo user, Integer patientId) {
        List<String> meds = rxManager.getCurrentSingleLineMedications(user, patientId);
        if (meds == null || meds.isEmpty()) {
            return "";
        }
        return String.join("\n", meds) + "\n";
    }

    private String resolveProviderTeam(String providerId) {
        if (StringUtils.isNullOrEmpty(providerId)) {
            return "";
        }
        Provider provider = providerDao.getProvider(providerId);
        return provider != null ? StringUtils.noNull(provider.getTeam()) : "";
    }

    private String resolveServiceName(String id) {
        if (id == null || id.isBlank()) {
            return "";
        }
        int serviceId;
        try {
            serviceId = Integer.parseInt(id.trim());
        } catch (NumberFormatException invalid) {
            return "";
        }
        ConsultationServices cs = consultationServiceDao.find(serviceId);
        return cs != null ? StringUtils.noNull(cs.getServiceDesc()) : "";
    }

    private String resolveHealthCareTeamRole(String service) {
        int serviceId = ConversionUtils.fromIntString(service);
        ConsultationServices cs = serviceId > 0 ? consultationServiceDao.find(serviceId) : null;
        ContactSpecialty specialty = cs == null ? null : contactSpecialtyDao.findBySpecialty(cs.getServiceDesc());
        if (specialty == null) {
            specialty = contactSpecialtyDao.findBySpecialty("other");
        }
        return specialty == null ? "0" : specialty.getId().toString();
    }

    private static boolean checkStampExists(String imageDir, String signatureProviderNo) {
        if (StringUtils.isNullOrEmpty(imageDir) || StringUtils.isNullOrEmpty(signatureProviderNo)) {
            return false;
        }
        try {
            File folder = new File(imageDir);
            File stamp = PathValidationUtils.validatePath(
                    UserProperty.CONSULT_SIGNATURE_PREFIX + signatureProviderNo + ".png", folder);
            return stamp.isFile();
        } catch (SecurityException e) {
            LOGGER.warn("Blocked unexpected consultation signature stamp path for provider {}",
                    LogSafe.sanitize(signatureProviderNo), e);
            return false;
        }
    }

    private static List<ProviderOption> buildProviderOptions(List<ProviderInfo> prList, String savedProviderNo,
                                                             String referringProviderDefault) {
        List<ProviderOption> options = new ArrayList<>();
        for (ProviderInfo p : prList) {
            if ("-1".equals(p.providerNo())) {
                continue;
            }
            boolean selected = (savedProviderNo != null && savedProviderNo.equalsIgnoreCase(p.providerNo()))
                    || (savedProviderNo == null && referringProviderDefault != null
                        && referringProviderDefault.equalsIgnoreCase(p.providerNo()));
            String first = StringUtils.noNull(p.firstName()).replace("Dr.", "").trim();
            String label = (first + " " + StringUtils.noNull(p.surname())).trim();
            options.add(new ProviderOption(p.providerNo(), label, selected));
        }
        return options;
    }

    private static List<LetterheadOption> buildLetterheadOptions(String clinicName, List<ProviderInfo> prList,
                                                                 List<Program> programList, String savedLetterheadName,
                                                                 String formLetterheadName, String lhndType,
                                                                 String providerDefault) {
        List<LetterheadOption> options = new ArrayList<>();
        boolean clinicSelected = (savedLetterheadName != null && savedLetterheadName.equalsIgnoreCase(clinicName))
                || "clinic".equals(lhndType);
        options.add(new LetterheadOption(clinicName, clinicName, clinicSelected));

        for (ProviderInfo p : prList) {
            if ("-1".equals(p.providerNo()) || (p.firstName() == null && p.surname() == null)) {
                continue;
            }
            boolean selected = (!StringUtils.isNullOrEmpty(formLetterheadName) && formLetterheadName.equalsIgnoreCase(p.providerNo()))
                    || (StringUtils.isNullOrEmpty(formLetterheadName)
                        && p.providerNo().equalsIgnoreCase(StringUtils.noNull(providerDefault))
                        && "providers".equals(lhndType));
            String first = StringUtils.noNull(p.firstName()).replace("Dr.", "").trim();
            String label = StringUtils.noNull(p.surname()) + ", " + first;
            options.add(new LetterheadOption(p.providerNo(), label, selected));
        }

        for (Program prog : programList) {
            String value = "prog_" + prog.getId();
            boolean selected = formLetterheadName != null && formLetterheadName.equalsIgnoreCase(value);
            options.add(new LetterheadOption(value, StringUtils.noNull(prog.getName()), selected));
        }
        return options;
    }

    private List<AppointmentInstructionOption> buildAppointmentInstructionOptions(LoggedInInfo user,
                                                                                  String currentInstruction) {
        List<AppointmentInstructionOption> options = new ArrayList<>();
        LookupList list = lookupListManager.findLookupListByName(user, "consultApptInst");
        boolean listed = false;
        if (list != null && list.getItems() != null) {
            for (LookupListItem item : list.getItems()) {
                boolean isCurrent = currentInstruction != null && currentInstruction.equals(item.getValue());
                if (isCurrent) {
                    listed = true;
                }
                if (item.isActive() || isCurrent) {
                    options.add(new AppointmentInstructionOption(item.getValue(), item.getLabel(), isCurrent));
                }
            }
        }
        if (!listed && !StringUtils.isNullOrEmpty(currentInstruction)) {
            options.add(new AppointmentInstructionOption(currentInstruction, currentInstruction, true));
        }
        return options;
    }

    private static List<SiteOption> buildSiteOptions(List<Site> activeSites, String defaultSiteName) {
        List<SiteOption> options = new ArrayList<>();
        boolean savedSiteOffered = StringUtils.isNullOrEmpty(defaultSiteName);
        for (Site site : activeSites) {
            String name = StringUtils.noNull(site.getName());
            boolean selected = name.equals(defaultSiteName);
            if (selected) {
                savedSiteOffered = true;
            }
            options.add(new SiteOption(name, StringUtils.noNull(site.getBgColor()), selected));
        }
        if (!savedSiteOffered) {
            options.add(new SiteOption(defaultSiteName, "", true));
        }
        return options;
    }

    private static List<TeamOption> buildTeamOptions(List<String> activeTeams, String requestId, String selectedTeam) {
        List<String> teams = new ArrayList<>(activeTeams);
        String savedTeam = requestId == null ? "" : StringUtils.noNull(selectedTeam);
        if (!savedTeam.isEmpty() && !"-1".equals(savedTeam) && !teams.contains(savedTeam)) {
            teams.add(savedTeam);
        }
        return teams.stream()
                .map(t -> new TeamOption(t, t.equals(selectedTeam)))
                .toList();
    }

    private static List<AutoImportSection> collectAutoImportSections(CarlosProperties props) {
        List<AutoImportSection> sections = new ArrayList<>();
        if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_PAST_MEDICAL_HISTORY", "false"))) {
            sections.add(new AutoImportSection("MedHistory", "Past Medical History"));
        }
        if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_SOCIAL_HISTORY", "false"))) {
            sections.add(new AutoImportSection("SocHistory", "Social History"));
        }
        if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_FAMILY_HISTORY", "false"))) {
            sections.add(new AutoImportSection("FamHistory", "Family History"));
        }
        if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_ONGOING_CONCERNS", "false"))) {
            sections.add(new AutoImportSection("Concerns", "Ongoing Concerns"));
        }
        if ("true".equalsIgnoreCase(props.getProperty("CONSULTATION_AUTO_INCLUDE_REMINDERS", "false"))) {
            sections.add(new AutoImportSection("Reminders", "Reminders"));
        }
        return sections;
    }

    private static RetryAttachments buildRetryAttachments(HttpServletRequest request,
                                                          EctConsultationFormRequest2Form form) {
        String[][] specs = {
                {"docNo", "attachedDocumentsTable", "Document"},
                {"labNo", "attachedLabsTable", "Lab"},
                {"formNo", "attachedFormsTable", "Form"},
                {"eFormNo", "attachedEFormsTable", "eForm"},
                {"hrmNo", "attachedHRMDocumentsTable", "HRM report"}
        };
        List<RetryAttachmentGroup> groups = new ArrayList<>();
        for (String[] spec : specs) {
            String[] values = request.getParameterValues(spec[0]);
            groups.add(new RetryAttachmentGroup(spec[0], spec[1], spec[2], values == null ? List.of() : List.of(values)));
        }
        return new RetryAttachments(
                groups,
                !StringUtils.isNullOrEmpty(request.getParameter("ext_letterheadTitle")),
                "1".equals(form.getPatientWillBook()));
    }

    private static ClientMessages buildClientMessages(Locale locale) {
        String refDateLabel = LocaleUtils.getMessage(locale, KEY_PREFIX + "formRefDate");
        String apptDateLabel = LocaleUtils.getMessage(locale, KEY_PREFIX + "btnAppointmentDate");
        String followUpLabel = LocaleUtils.getMessage(locale, KEY_PREFIX + "formLastFollowup");
        String invalidDate = LocaleUtils.getMessage(locale, KEY_PREFIX + "msgInvalidDate").replace("{0}", "__FIELD__");
        return new ClientMessages(
                refDateLabel,
                apptDateLabel,
                followUpLabel,
                invalidDate,
                LocaleUtils.getMessage(locale, "Errors.service.noServiceSelected"),
                LocaleUtils.getMessage(locale, "consultation.hrm.removeFailed"),
                LocaleUtils.getMessage(locale, "consult.removeUnavailableConfirm"),
                LocaleUtils.getMessage(locale, "consult.removeUnavailableDone"),
                LocaleUtils.getMessage(locale, "consult.removeUnavailableFailed"),
                LocaleUtils.getMessage(locale, KEY_PREFIX + "btnSaveAndClose"),
                LocaleUtils.getMessage(locale, "consultation.editConflict.consultantUnavailable"),
                LocaleUtils.getMessage(locale, KEY_PREFIX + "btnImportSocHistory"),
                LocaleUtils.getMessage(locale, KEY_PREFIX + "btnImportFamHistory"),
                LocaleUtils.getMessage(locale, KEY_PREFIX + "btnImportMedHistory"),
                LocaleUtils.getMessage(locale, KEY_PREFIX + "btnImportConcerns"),
                LocaleUtils.getMessage(locale, KEY_PREFIX + "btnImportOtherMeds"),
                LocaleUtils.getMessage(locale, KEY_PREFIX + "btnImportReminders"),
                LocaleUtils.getMessage(locale, KEY_PREFIX + "btnImportRiskFactors"),
                LocaleUtils.getMessage(locale, KEY_PREFIX + "btnImportActiveMedications"),
                LocaleUtils.getMessage(locale, KEY_PREFIX + "btnImportLongTermMedications"),
                "Select a specialist",
                "Please select a Consultant. Or add a Consultant using edit Health Care Team.",
                "The selected consultant contains an invalid specialty type. Please add or correct the current specialty using edit Health Care Team",
                "Please select an active consultant from the consultant directory before saving.",
                "Please enter appointment time. You cannot choose appointment date only.",
                "Please enter a valid 10 digit consultant fax number",
                "Unable to remove recipient.",
                "Preview request failed: ",
                "(Not Latest Version) ",
                "Preview",
                "remove");
    }

    private record ClinicInfo(String name, String address, String city, String province, String postal,
                              String phone, String fax) {
        String fullAddress() {
            return address + " " + city + " " + province + " " + postal;
        }
    }

    private record ProviderInfo(String providerNo, String surname, String firstName, String fullAddress,
                                String clinicPhone, String clinicFax) { }

    private record NewPatientInfo(String firstName, String lastName, String address, String phone, String workPhone,
                                  String cellPhone, String email, String dob, String hin, String hinType,
                                  String hinVer, String sex, String age, String mrp) { }

    private static final class SavedRequestState {
        String editVersion;
        String directoryConsultantName = "";
        String appointmentNo;
        String providerNo;
        String specialist;
        String service;
        String specPhone;
        String specFax;
        String specAddr;
        String pwb;
        String siteName;
        String signatureImg;
        String letterheadName;
        String letterheadTitle;
        String letterheadAddress;
        String letterheadPhone;
        String letterheadFax;
        FaxRecipient specialistFaxLog;
        Set<FaxRecipient> copyToFaxLog = Set.of();

        static SavedRequestState empty() {
            return new SavedRequestState();
        }

        static SavedRequestState fromDetails(EctConsultationFormRequestUtil details) {
            SavedRequestState state = new SavedRequestState();
            state.editVersion = details.editVersion;
            state.directoryConsultantName = details.directoryConsultantName;
            state.appointmentNo = details.appointmentNo;
            state.providerNo = details.providerNo;
            state.specialist = details.specialist;
            state.service = details.service;
            state.specPhone = details.specPhone;
            state.specFax = details.specFax;
            state.specAddr = details.specAddr;
            state.pwb = details.pwb;
            state.siteName = details.siteName;
            state.signatureImg = details.signatureImg;
            state.letterheadName = details.letterheadName;
            state.letterheadTitle = details.letterheadTitle;
            state.letterheadAddress = details.letterheadAddress;
            state.letterheadPhone = details.letterheadPhone;
            state.letterheadFax = details.letterheadFax;
            state.specialistFaxLog = details.getSpecialistFaxLog();
            state.copyToFaxLog = details.getCopyToFaxLog() == null ? Set.of() : details.getCopyToFaxLog();
            return state;
        }
    }
}
