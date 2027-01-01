/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.data.AttachmentLabResultData;
import io.github.carlos_emr.carlos.eform.EFormLibraryAccess;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormAttachmentsViewModel;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormListViewModel;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormRtlTemplatesViewModel;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormToolbarViewModel;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;

/**
 * Builds immutable page models for patient eForm lists, independent eForm lists, the attachment
 * picker and summary panel, the RTL template option list, and the floating toolbar fragment.
 *
 * @since 2027-01-01
 */
@Service
public class EFormListViewModelAssembler {

    private static final String CONFIRM_DELETE_DEFAULT = "Are you sure you want to delete this eform?";
    private static final String CONFIRM_RESTORE_DEFAULT = "Are you sure you want to restore this eform?";
    private static final String RELOAD_WARNING_DEFAULT = "This page did not finish loading. Please reload it and try again.";

    private final SecurityInfoManager securityInfoManager;
    private final DemographicManager demographicManager;
    private final UserPropertyDAO userPropertyDao;
    private final ProviderDao providerDao;
    private final EFormDataDao eFormDataDao;
    private final DocumentAttachmentManager attachmentManager;
    private final FormsManager formsManager;
    private final EmailComposeManager emailComposeManager;

    /**
     * Creates an assembler for patient/independent eForm lists, attachments, and toolbar fragments.
     */
    public EFormListViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            DemographicManager demographicManager,
            UserPropertyDAO userPropertyDao,
            ProviderDao providerDao,
            EFormDataDao eFormDataDao,
            DocumentAttachmentManager attachmentManager,
            FormsManager formsManager,
            EmailComposeManager emailComposeManager) {
        this.securityInfoManager = securityInfoManager;
        this.demographicManager = demographicManager;
        this.userPropertyDao = userPropertyDao;
        this.providerDao = providerDao;
        this.eFormDataDao = eFormDataDao;
        this.attachmentManager = attachmentManager;
        this.formsManager = formsManager;
        this.emailComposeManager = emailComposeManager;
    }

    /**
     * Assembles the model for {@code efmformslistadd.jsp}.
     *
     * @param user    LoggedInInfo current signed-in clinician
     * @param request HttpServletRequest current request
     * @return EFormListViewModel immutable model
     */
    public EFormListViewModel assembleFormsToAdd(LoggedInInfo user, HttpServletRequest request) {
        String demographicNo = paramOrEmpty(request, "demographic_no");
        String parentAjaxId = paramOrEmpty(request, "parentAjaxId");
        String appointment = paramOrEmpty(request, "appointment");
        String orderByRequest = paramOrEmpty(request, "orderby");
        String orderBy = resolveAddOrder(request.getParameter("orderby"));

        String groupView = request.getParameter("group_view");
        if (groupView == null) {
            UserProperty prop = userPropertyDao.getProp(user.getLoggedInProviderNo(), UserProperty.EFORM_FAVOURITE_GROUP);
            groupView = prop != null && prop.getValue() != null ? prop.getValue() : "";
        }

        String patientDisplayName = loadPatientDisplayName(user, demographicNo);
        String filterGroup = groupView.isEmpty() || "default".equals(groupView) ? null : groupView;
        List<HashMap<String, ? extends Object>> rawForms =
                EFormUtil.listEFormsForLogin(user, orderBy, EFormUtil.CURRENT, filterGroup);
        List<EFormListViewModel.FormItem> items = toFormItems(rawForms, false);
        List<EFormListViewModel.GroupItem> groups = toGroupItems(EFormUtil.getEFormGroups(), groupView);
        return buildListModel(
                user, request, demographicNo, patientDisplayName, appointment, parentAjaxId,
                orderByRequest, groupView, request.getContextPath() + "/eform/efmformslistadd", "", items, groups);
    }

    /**
     * Assembles the model for {@code efmpatientformlist.jsp}.
     *
     * @param user    LoggedInInfo current signed-in clinician
     * @param request HttpServletRequest current request
     * @return EFormListViewModel immutable model
     */
    public EFormListViewModel assemblePatientForms(LoggedInInfo user, HttpServletRequest request) {
        String demographicNo = paramOrEmpty(request, "demographic_no");
        String parentAjaxId = paramOrEmpty(request, "parentAjaxId");
        String appointment = paramOrEmpty(request, "appointment");
        String orderByRequest = paramOrEmpty(request, "orderby");
        String orderBy = resolvePatientOrder(request.getParameter("orderby"));
        String groupView = paramOrEmpty(request, "group_view");

        String patientDisplayName = loadPatientDisplayName(user, demographicNo);
        List<HashMap<String, ? extends Object>> rawForms =
                EFormUtil.listPatientEForms(user, orderBy, EFormUtil.CURRENT, demographicNo, groupView);
        List<EFormListViewModel.FormItem> items = toFormItems(rawForms, false);
        List<EFormListViewModel.GroupItem> groups = toGroupItems(EFormUtil.getEFormGroups(demographicNo), groupView);
        return buildListModel(
                user, request, demographicNo, patientDisplayName, appointment, parentAjaxId,
                orderByRequest, groupView, request.getContextPath() + "/eform/efmpatientformlist", "", items, groups);
    }

    /**
     * Assembles the model for {@code efmpatientformlistdeleted.jsp}.
     *
     * @param user    LoggedInInfo current signed-in clinician
     * @param request HttpServletRequest current request
     * @return EFormListViewModel immutable model
     */
    public EFormListViewModel assemblePatientDeletedForms(LoggedInInfo user, HttpServletRequest request) {
        String demographicNo = paramOrEmpty(request, "demographic_no");
        String parentAjaxId = paramOrEmpty(request, "parentAjaxId");
        String appointment = paramOrEmpty(request, "appointment");
        String orderByRequest = paramOrEmpty(request, "orderby");
        String orderBy = resolvePatientOrder(request.getParameter("orderby"));

        String patientDisplayName = loadPatientDisplayName(user, demographicNo);
        List<HashMap<String, ? extends Object>> rawForms =
                EFormUtil.listPatientEForms(user, orderBy, EFormUtil.DELETED, demographicNo, null);
        List<EFormListViewModel.FormItem> items = toFormItems(rawForms, false);
        return buildListModel(
                user, request, demographicNo, patientDisplayName, appointment, parentAjaxId,
                orderByRequest, "", "", "", items, List.of());
    }

    /**
     * Assembles the model for {@code efmpatientformlistsingle.jsp}.
     *
     * @param user    LoggedInInfo current signed-in clinician
     * @param request HttpServletRequest current request
     * @return EFormListViewModel immutable model
     */
    public EFormListViewModel assembleSinglePatientForm(LoggedInInfo user, HttpServletRequest request) {
        String demographicNo = paramOrEmpty(request, "demographic_no");
        String parentAjaxId = paramOrEmpty(request, "parentAjaxId");
        String appointment = paramOrEmpty(request, "appointment");
        String fdid = paramOrEmpty(request, "fdid");
        String orderByRequest = paramOrEmpty(request, "orderby");
        String orderBy = resolvePatientOrder(request.getParameter("orderby"));

        List<HashMap<String, ? extends Object>> rawForms = EFormUtil.getFormsSameFidSamePatient(user, fdid, orderBy);
        List<EFormListViewModel.FormItem> items = toFormItems(rawForms, false);
        return buildListModel(
                user, request, demographicNo, "", appointment, parentAjaxId,
                orderByRequest, "", "", fdid, items, List.of());
    }

    /**
     * Assembles the model for {@code efmmanageindependent.jsp} or {@code efmmanageindependentdeleted.jsp}.
     *
     * @param user    LoggedInInfo current signed-in clinician
     * @param request HttpServletRequest current request
     * @param deleted whether to list deleted independent instances
     * @return EFormListViewModel immutable model
     */
    public EFormListViewModel assembleIndependentForms(
            LoggedInInfo user, HttpServletRequest request, boolean deleted) {
        String orderByRequest = paramOrEmpty(request, "orderby");
        String orderBy = resolveIndependentOrder(request.getParameter("orderby"));
        String status = deleted ? EFormUtil.DELETED : EFormUtil.CURRENT;
        List<HashMap<String, ? extends Object>> rawForms = EFormUtil.listPatientIndependentEForms(orderBy, status);
        List<EFormListViewModel.FormItem> items = toFormItems(rawForms, true);
        return buildListModel(
                user, request, "", "", "", "",
                orderByRequest, "", "", "", items, List.of());
    }

    /**
     * Assembles the model for {@code efmformrtl_templates.jsp}.
     *
     * @return EFormRtlTemplatesViewModel immutable dropdown option list
     */
    public EFormRtlTemplatesViewModel assembleRtlTemplates() {
        List<String> templates = EFormUtil.listRichTextLetterTemplates();
        List<EFormRtlTemplatesViewModel.TemplateOption> options = new ArrayList<>();
        if (templates != null) {
            for (String template : templates) {
                if (!"blank.rtl".equalsIgnoreCase(template)) {
                    int dotIndex = template.lastIndexOf('.');
                    String displayName = dotIndex > 0 ? template.substring(0, dotIndex) : template;
                    options.add(new EFormRtlTemplatesViewModel.TemplateOption(template, displayName));
                }
            }
        }
        return new EFormRtlTemplatesViewModel(options);
    }

    /**
     * Assembles the model for {@code eformFloatingToolbar/eform_floating_toolbar.jspf}.
     *
     * @param request HttpServletRequest current request
     * @return EFormToolbarViewModel immutable toolbar flags and locale
     */
    public EFormToolbarViewModel assembleToolbar(HttpServletRequest request) {
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        boolean emailEnabled = Boolean.TRUE.equals(emailComposeManager.isEmailEnabled());
        return new EFormToolbarViewModel(locale.toLanguageTag(), FaxManager.isEnabled(), emailEnabled);
    }

    /**
     * Assembles the attachment picker model for {@code attachEform.jsp}.
     *
     * @param user    LoggedInInfo current signed-in clinician
     * @param request HttpServletRequest current request
     * @return EFormAttachmentsViewModel.Picker model encoding access outcome and rows
     */
    @SuppressWarnings("unchecked")
    public EFormAttachmentsViewModel.Picker assembleAttachmentPicker(LoggedInInfo user, HttpServletRequest request) {
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String langTag = locale.toLanguageTag();
        String demoNo = request.getParameter("demo");
        String requestId = request.getParameter("requestId");
        if (!StringUtils.isInteger(demoNo)) {
            return emptyPicker("BAD_DEMOGRAPHIC", langTag, demoNo, null);
        }

        Integer demographicNo = Integer.valueOf(demoNo);
        Integer fdid = StringUtils.isInteger(requestId) ? Integer.valueOf(requestId) : null;
        if (demographicNo <= 0
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, demographicNo)
                || !securityInfoManager.hasPrivilege(user, "_eform", SecurityInfoManager.READ, demographicNo)) {
            return emptyPicker("FORBIDDEN", langTag, demoNo, fdid);
        }
        if (fdid == null || fdid <= 0) {
            return emptyPicker("NEEDS_SAVE", langTag, demoNo, fdid);
        }
        EFormData owner = eFormDataDao.find(fdid.intValue());
        if (owner == null || !demographicNo.equals(owner.getDemographicId())) {
            return emptyPicker("FORBIDDEN", langTag, demoNo, fdid);
        }

        List<EDoc> allDocuments = securityInfoManager.hasPrivilege(user, "_edoc", SecurityInfoManager.READ, null)
                ? EDocUtil.listDocs(user, "demographic", demoNo, null, EDocUtil.PRIVATE, EDocUtil.EDocSort.OBSERVATIONDATE)
                : new ArrayList<>();
        ArrayList<HashMap<String, ? extends Object>> allHrmDocuments =
                securityInfoManager.hasPrivilege(user, "_hrm", SecurityInfoManager.READ, null)
                        ? HRMUtil.listHRMDocuments(user, "report_date", false, demoNo, true)
                        : new ArrayList<>();
        boolean canReadLabs = securityInfoManager.hasPrivilege(user, "_lab", SecurityInfoManager.READ, null)
                && securityInfoManager.hasPrivilege(user, "_lab", SecurityInfoManager.READ, demographicNo);
        List<AttachmentLabResultData> allLabs = canReadLabs
                ? attachmentManager.getAllLabsSortedByVersions(user, demoNo)
                : new ArrayList<>();
        boolean canReadForms = securityInfoManager.hasPrivilege(user, "_form", SecurityInfoManager.READ, null);
        List<EctFormData.PatientForm> allForms = new ArrayList<>();
        List<EctFormData.PatientForm> allFormVersions = new ArrayList<>();
        String formsUnavailableWarning = null;
        if (canReadForms) {
            try {
                formsUnavailableWarning = collectForms(
                        formsManager.getEncounterFormsbyDemographicNumber(user, demographicNo, false, true),
                        allForms,
                        formsUnavailableWarning);
                formsUnavailableWarning = collectForms(
                        formsManager.getEncounterFormsbyDemographicNumber(user, demographicNo, true, true),
                        allFormVersions,
                        formsUnavailableWarning);
            } catch (HistoryUnavailable unavailable) {
                MiscUtils.getLogger().warn("Encounter forms unavailable for eForm attachment picker (state={})",
                        unavailable.problem().state());
                formsUnavailableWarning = unavailable.problem().clinical();
            }
        }
        List<EFormData> allEForms = securityInfoManager.hasPrivilege(user, "_eform", SecurityInfoManager.READ, null)
                ? attachmentManager.getAllEFormsExpectFdid(user, demographicNo, fdid)
                : new ArrayList<>();

        Set<String> attachedDocIds = new HashSet<>(
                attachmentManager.getEFormAttachments(user, fdid, DocumentType.DOC, demographicNo));
        Set<String> attachedLabIds = canReadLabs
                ? new HashSet<>(attachmentManager.getEFormAttachments(user, fdid, DocumentType.LAB, demographicNo))
                : Collections.emptySet();
        Set<String> attachedHrmIds = new HashSet<>(
                attachmentManager.getEFormAttachments(user, fdid, DocumentType.HRM, demographicNo));
        Set<String> attachedEFormIds = new HashSet<>(
                attachmentManager.getEFormAttachments(user, fdid, DocumentType.EFORM, demographicNo));

        List<EFormAttachmentsViewModel.DocItem> docItems = new ArrayList<>(allDocuments.size());
        for (EDoc document : allDocuments) {
            String docId = String.valueOf(document.getDocId());
            docItems.add(new EFormAttachmentsViewModel.DocItem(
                    docId,
                    buildDomId("docNo", docId),
                    document.getDescription(),
                    document.getObservationDate(),
                    attachedDocIds.contains(docId)));
        }

        Set<String> offeredLabIds = new HashSet<>();
        List<EFormAttachmentsViewModel.LabItem> labItems = new ArrayList<>(allLabs.size());
        for (AttachmentLabResultData lab : allLabs) {
            String segId = lab.getLabType() + ":" + lab.getSegmentID();
            offeredLabIds.add(segId);
            List<EFormAttachmentsViewModel.LabVersionItem> versionItems = new ArrayList<>();
            for (Map.Entry<String, String> version : lab.getLabVersionIds().entrySet()) {
                String versionId = lab.getLabType() + ":" + version.getKey();
                offeredLabIds.add(versionId);
                versionItems.add(new EFormAttachmentsViewModel.LabVersionItem(
                        versionId,
                        buildDomId("labNo", segId, versionId),
                        buildDomId("labLabel", segId, versionId),
                        buildDomId("labDate", segId, versionId),
                        version.getValue(),
                        attachedLabIds.contains(versionId)));
            }
            labItems.add(new EFormAttachmentsViewModel.LabItem(
                    segId,
                    buildDomId("labNo", segId),
                    buildDomId("labLabel", segId),
                    buildDomId("labDate", segId),
                    lab.getLabName(),
                    lab.getLabDateFormated(),
                    attachedLabIds.contains(segId),
                    versionItems));
        }

        Set<String> unavailableLabIds = new HashSet<>(attachedLabIds);
        unavailableLabIds.removeAll(offeredLabIds);
        List<EFormAttachmentsViewModel.UnavailableLabItem> unavailableLabs = new ArrayList<>(unavailableLabIds.size());
        for (String missingLab : unavailableLabIds) {
            unavailableLabs.add(new EFormAttachmentsViewModel.UnavailableLabItem(
                    missingLab,
                    missingLab.replace("UNRESOLVED:", "")));
        }

        List<EFormAttachmentsViewModel.HrmItem> hrmItems = new ArrayList<>(allHrmDocuments.size());
        for (HashMap<String, ? extends Object> hrm : allHrmDocuments) {
            String id = String.valueOf(hrm.get("id"));
            String checkboxId = buildDomId("hrmNo", id);
            Object duplicates = hrm.get("duplicateLabIds");
            boolean hasVersions = duplicates != null && !String.valueOf(duplicates).isEmpty();
            List<EFormAttachmentsViewModel.HrmVersionItem> versionItems = new ArrayList<>();
            boolean versionsOpen = false;
            if (hasVersions) {
                List<HrmVersionService.Version> versions =
                        (List<HrmVersionService.Version>) hrm.get("versions");
                if (versions != null) {
                    for (HrmVersionService.Version version : versions) {
                        String versionId = String.valueOf(version.id());
                        boolean checked = attachedHrmIds.contains(versionId);
                        if (checked) {
                            versionsOpen = true;
                        }
                        versionItems.add(new EFormAttachmentsViewModel.HrmVersionItem(
                                versionId,
                                buildDomId("hrmNo", versionId),
                                version.label(),
                                checked));
                    }
                }
            }
            hrmItems.add(new EFormAttachmentsViewModel.HrmItem(
                    id,
                    checkboxId,
                    buildDomId(checkboxId, "label"),
                    buildDomId(checkboxId, "date"),
                    String.valueOf(hrm.get("name")),
                    String.valueOf(hrm.get("report_date")),
                    attachedHrmIds.contains(id),
                    hasVersions,
                    versionsOpen,
                    versionItems));
        }

        List<EFormAttachmentsViewModel.EFormItem> eformItems = new ArrayList<>(allEForms.size());
        for (EFormData eForm : allEForms) {
            String eformId = String.valueOf(eForm.getId());
            String checkboxId = buildDomId("eFormNo", eformId);
            String displayName = eForm.getSubject() == null || eForm.getSubject().isEmpty()
                    ? eForm.getFormName()
                    : eForm.getSubject();
            eformItems.add(new EFormAttachmentsViewModel.EFormItem(
                    eformId,
                    checkboxId,
                    buildDomId(checkboxId, "label"),
                    displayName,
                    attachedEFormIds.contains(eformId)));
        }

        Set<String> attachedFormIds = new HashSet<>();
        Set<String> currentFormIds = new HashSet<>();
        List<EctFormData.PatientForm> attachedOlderForms = new ArrayList<>();
        Map<String, EctFormData.PatientForm> allFormVersionsById = new HashMap<>();
        for (EctFormData.PatientForm form : allForms) {
            currentFormIds.add(form.getFormId());
        }
        for (EctFormData.PatientForm form : allFormVersions) {
            allFormVersionsById.put(form.getFormId(), form);
        }
        try {
            for (EctFormData.PatientForm form
                    : attachmentManager.getFormsAttachedToEForms(user, fdid, DocumentType.FORM, demographicNo)) {
                String attachedFormId = form.getFormId();
                attachedFormIds.add(attachedFormId);
                if (!currentFormIds.contains(attachedFormId)) {
                    EctFormData.PatientForm older = allFormVersionsById.get(attachedFormId);
                    if (older != null) {
                        attachedOlderForms.add(older);
                    }
                }
            }
        } catch (HistoryUnavailable unavailable) {
            MiscUtils.getLogger().warn("Attached encounter forms unavailable for eForm attachment picker (state={})",
                    unavailable.problem().state());
            if (formsUnavailableWarning == null) {
                formsUnavailableWarning = unavailable.problem().clinical();
            }
        }

        List<EFormAttachmentsViewModel.PatientFormItem> formItems = new ArrayList<>(allForms.size());
        for (EctFormData.PatientForm form : allForms) {
            String formId = form.getFormId();
            String checkboxId = buildDomId("formNo", formId);
            formItems.add(new EFormAttachmentsViewModel.PatientFormItem(
                    formId,
                    checkboxId,
                    buildDomId(checkboxId, "label"),
                    buildDomId(checkboxId, "date"),
                    form.getFormName(),
                    form.getEdited(),
                    attachedFormIds.contains(formId)));
        }

        List<EFormAttachmentsViewModel.PatientFormItem> olderFormItems = new ArrayList<>(attachedOlderForms.size());
        for (EctFormData.PatientForm form : attachedOlderForms) {
            String formId = form.getFormId();
            String checkboxId = buildDomId("formNo", formId);
            olderFormItems.add(new EFormAttachmentsViewModel.PatientFormItem(
                    formId,
                    checkboxId,
                    buildDomId(checkboxId, "label"),
                    buildDomId(checkboxId, "date"),
                    form.getFormName(),
                    form.getEdited(),
                    true));
        }

        return new EFormAttachmentsViewModel.Picker(
                "OK",
                langTag,
                demoNo,
                fdid,
                formsUnavailableWarning,
                docItems,
                labItems,
                new ArrayList<>(attachedLabIds),
                unavailableLabs,
                hrmItems,
                eformItems,
                formItems,
                olderFormItems);
    }

    /**
     * Assembles the attached files summary panel for {@code displayAttachedFiles.jsp}.
     * Returns {@code null} when the caller is forbidden to inspect the owning patient's attachments.
     *
     * @param user      LoggedInInfo current signed-in clinician
     * @param requestId raw {@code requestId} query parameter
     * @return EFormAttachmentsViewModel.Panel summary model, or {@code null} when forbidden (403)
     */
    public EFormAttachmentsViewModel.Panel assembleAttachedFilesPanel(LoggedInInfo user, String requestId) {
        if (!StringUtils.isInteger(requestId)) {
            return emptyPanel(false);
        }
        Integer fdid = Integer.valueOf(requestId);
        Integer demographicNo;
        try {
            EFormData eFormData = eFormDataDao.find(fdid.intValue());
            demographicNo = eFormData != null ? eFormData.getDemographicId() : null;
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Failed to load eForm metadata for attachments panel: {}",
                    LogSafe.exceptionTrace(e));
            return emptyPanel(true);
        }
        if (demographicNo == null) {
            return emptyPanel(false);
        }
        if (demographicNo <= 0
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, demographicNo)
                || !securityInfoManager.hasPrivilege(user, "_eform", SecurityInfoManager.READ, demographicNo)) {
            return null;
        }

        boolean canReadDocuments = securityInfoManager.hasPrivilege(user, "_edoc", SecurityInfoManager.READ, null);
        boolean canReadLabs = securityInfoManager.hasPrivilege(user, "_lab", SecurityInfoManager.READ, null)
                && securityInfoManager.hasPrivilege(user, "_lab", SecurityInfoManager.READ, demographicNo);
        boolean canReadHrm = securityInfoManager.hasPrivilege(user, "_hrm", SecurityInfoManager.READ, null);
        boolean canReadEforms = securityInfoManager.hasPrivilege(user, "_eform", SecurityInfoManager.READ, null);
        boolean canReadForms = securityInfoManager.hasPrivilege(user, "_form", SecurityInfoManager.READ, null);

        List<String> docIds;
        List<String> labIds;
        List<String> hrmIds;
        List<String> eformIds;
        List<EctFormData.PatientForm> attachedForms;
        try {
            docIds = canReadDocuments
                    ? safeList(attachmentManager.getEFormAttachments(user, fdid, DocumentType.DOC, demographicNo))
                    : List.of();
            labIds = canReadLabs
                    ? safeList(attachmentManager.getEFormAttachments(user, fdid, DocumentType.LAB, demographicNo))
                    : List.of();
            hrmIds = canReadHrm
                    ? safeList(attachmentManager.getEFormAttachments(user, fdid, DocumentType.HRM, demographicNo))
                    : List.of();
            eformIds = canReadEforms
                    ? safeList(attachmentManager.getEFormAttachments(user, fdid, DocumentType.EFORM, demographicNo))
                    : List.of();
            attachedForms = canReadForms
                    ? safeList(attachmentManager.getFormsAttachedToEForms(user, fdid, DocumentType.FORM, demographicNo))
                    : List.of();
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Failed to load eForm attachments panel: {}", LogSafe.exceptionTrace(e));
            return emptyPanel(true);
        }

        List<EFormAttachmentsViewModel.LabPanelItem> labItems = new ArrayList<>(labIds.size());
        for (String id : labIds) {
            labItems.add(new EFormAttachmentsViewModel.LabPanelItem(id, id != null && id.startsWith("UNRESOLVED:")));
        }
        List<String> formIds = new ArrayList<>(attachedForms.size());
        for (EctFormData.PatientForm form : attachedForms) {
            formIds.add(form.getFormId());
        }
        boolean noAttachments = docIds.isEmpty() && labItems.isEmpty() && hrmIds.isEmpty()
                && eformIds.isEmpty() && formIds.isEmpty();
        return new EFormAttachmentsViewModel.Panel(false, noAttachments, docIds, labItems, hrmIds, eformIds, formIds);
    }

    private EFormListViewModel buildListModel(
            LoggedInInfo user,
            HttpServletRequest request,
            String demographicNo,
            String patientDisplayName,
            String appointment,
            String parentAjaxId,
            String orderByRequest,
            String groupView,
            String groupActionUrl,
            String fdid,
            List<EFormListViewModel.FormItem> items,
            List<EFormListViewModel.GroupItem> groups) {
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String ctx = request.getContextPath();
        String dtCode = LocaleUtils.getMessage(locale, "global.i18n.datatablescode");
        String allLabel = LocaleUtils.getMessage(locale, "demographic.search.All");
        boolean canWrite = EFormLibraryAccess.canWrite(securityInfoManager, user);
        return new EFormListViewModel(
                RequestNegotiation.isAjax(request),
                demographicNo,
                patientDisplayName,
                appointment,
                parentAjaxId,
                orderByRequest,
                groupView,
                groupActionUrl,
                fdid,
                canWrite,
                items,
                groups,
                new EFormListViewModel.Settings(
                        ctx,
                        parentAjaxId,
                        ctx + "/library/DataTables/i18n/" + dtCode + ".json",
                        allLabel,
                        appointment,
                        orderByRequest,
                        CONFIRM_DELETE_DEFAULT,
                        CONFIRM_RESTORE_DEFAULT,
                        RELOAD_WARNING_DEFAULT,
                        ctx + "/eform/unRemoveEForm",
                        ctx + "/html2pdf"));
    }

    private List<EFormListViewModel.FormItem> toFormItems(
            List<HashMap<String, ? extends Object>> rawForms, boolean includeProvider) {
        if (rawForms == null) {
            return List.of();
        }
        List<EFormListViewModel.FormItem> items = new ArrayList<>(rawForms.size());
        for (HashMap<String, ? extends Object> cur : rawForms) {
            String providerName = includeProvider
                    ? providerDao.getProviderNameLastFirst(stringVal(cur.get("providerNo")))
                    : "";
            items.add(new EFormListViewModel.FormItem(
                    stringVal(cur.get("fid")),
                    stringVal(cur.get("fdid")),
                    stringVal(cur.get("formName")),
                    stringVal(cur.get("formSubject")),
                    stringVal(cur.get("formDate")),
                    providerName,
                    Boolean.TRUE.equals(cur.get("replaced"))));
        }
        return items;
    }

    private static List<EFormListViewModel.GroupItem> toGroupItems(
            List<HashMap<String, String>> rawGroups, String activeGroup) {
        if (rawGroups == null) {
            return List.of();
        }
        List<EFormListViewModel.GroupItem> items = new ArrayList<>(rawGroups.size());
        for (HashMap<String, String> cur : rawGroups) {
            String groupName = stringVal(cur.get("groupName"));
            items.add(new EFormListViewModel.GroupItem(
                    groupName,
                    stringVal(cur.get("count")),
                    groupName.equals(activeGroup)));
        }
        return items;
    }

    private String loadPatientDisplayName(LoggedInInfo user, String demographicNo) {
        if (demographicNo.isEmpty()) {
            return "";
        }
        Demographic demographic = demographicManager.getDemographic(user, demographicNo);
        return demographic != null ? stringVal(demographic.getDisplayName()) : "";
    }

    private static String collectForms(
            List<EctFormData.PatientForm> loaded, List<EctFormData.PatientForm> target, String warning) {
        if (loaded == null) {
            return warning;
        }
        String currentWarning = warning;
        for (EctFormData.PatientForm form : loaded) {
            if (form.problem != null) {
                if (currentWarning == null) {
                    currentWarning = form.problem;
                }
                continue;
            }
            target.add(form);
        }
        return currentWarning;
    }

    private static EFormAttachmentsViewModel.Picker emptyPicker(
            String state, String langTag, String demoNo, Integer fdid) {
        return new EFormAttachmentsViewModel.Picker(
                state, langTag, demoNo, fdid, "", List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of());
    }

    private static EFormAttachmentsViewModel.Panel emptyPanel(boolean hasError) {
        return new EFormAttachmentsViewModel.Panel(
                hasError, !hasError, List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static String resolveAddOrder(String orderByRequest) {
        if (orderByRequest == null) {
            return EFormUtil.NAME;
        }
        if ("form_subject".equals(orderByRequest)) {
            return EFormUtil.SUBJECT;
        }
        if ("form_date".equals(orderByRequest)) {
            return EFormUtil.DATE;
        }
        return "";
    }

    private static String resolvePatientOrder(String orderByRequest) {
        if (orderByRequest == null) {
            return EFormUtil.DATE;
        }
        if ("form_subject".equals(orderByRequest)) {
            return EFormUtil.SUBJECT;
        }
        if ("form_name".equals(orderByRequest)) {
            return EFormUtil.NAME;
        }
        return "";
    }

    private static String resolveIndependentOrder(String orderByRequest) {
        if (orderByRequest == null) {
            return EFormUtil.DATE;
        }
        return orderByRequest;
    }

    private static String buildDomId(String prefix, String... parts) {
        StringBuilder builder = new StringBuilder(prefix);
        for (String part : parts) {
            if (part == null || part.isEmpty()) {
                continue;
            }
            builder.append('-');
            for (int i = 0; i < part.length(); i++) {
                char ch = part.charAt(i);
                builder.append(Character.isLetterOrDigit(ch) || ch == '-' || ch == '_' || ch == ':' || ch == '.'
                        ? ch
                        : '_');
            }
        }
        return builder.toString();
    }

    private static String paramOrEmpty(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        return value == null ? "" : value;
    }

    private static String stringVal(Object value) {
        return value == null ? "" : value.toString();
    }
}
