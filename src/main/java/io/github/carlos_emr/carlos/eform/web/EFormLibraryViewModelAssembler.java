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

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.text.StringEscapeUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.eform.EFormEditorResolver;
import io.github.carlos_emr.carlos.eform.EFormLibraryAccess;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormEditViewModel;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormGeneratorViewModel;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormGroupsViewModel;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormImageManagerViewModel;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormManagerViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.ScheduleNav;

/**
 * Builds immutable page models for the eForm library administration screens.
 *
 * @since 2027-01-01
 */
@Service
public class EFormLibraryViewModelAssembler {

    private static final int GROUP_NAME_LIMIT = 20;
    private static final String SCHEDULE_NAV_SUFFIX = "?scheduleNav=1";
    private static final String SCHEDULE_NAV_QUERY = "&scheduleNav=1";

    private final SecurityInfoManager securityInfoManager;
    private final SecRoleDao secRoleDao;

    /**
     * Creates an assembler for eForm library pages.
     *
     * @param securityInfoManager SecurityInfoManager used for editor/action capability flags
     * @param secRoleDao          SecRoleDao used to populate the editor's role restriction dropdown
     */
    public EFormLibraryViewModelAssembler(SecurityInfoManager securityInfoManager, SecRoleDao secRoleDao) {
        this.securityInfoManager = securityInfoManager;
        this.secRoleDao = secRoleDao;
    }

    /**
     * Assembles the current eForm library manager page model.
     *
     * @param user    LoggedInInfo current signed-in clinician
     * @param request HttpServletRequest current request
     * @return EFormManagerViewModel immutable model for {@code efmformmanager.jsp}
     */
    public EFormManagerViewModel assembleManager(LoggedInInfo user, HttpServletRequest request) {
        String orderBy = resolveLibraryOrder(request.getParameter("orderby"), "");
        boolean canWrite = EFormLibraryAccess.canWrite(securityInfoManager, user);
        boolean canRead = securityInfoManager.hasPrivilege(user, "_eform", SecurityInfoManager.READ, null);
        String input = request.getParameter("input");
        if (input == null) {
            input = (String) request.getAttribute("input");
        }
        boolean openImport = "import".equals(input);

        List<HashMap<String, ? extends Object>> rawForms = EFormUtil.listEFormsWithEditor(orderBy, EFormUtil.CURRENT);
        List<EFormManagerViewModel.FormRow> rows = new ArrayList<>(rawForms.size());
        for (HashMap<String, ? extends Object> curForm : rawForms) {
            EFormEditorResolver.EditorKind kind = canWrite && canRead
                    ? (EFormEditorResolver.EditorKind) curForm.get("editorKind")
                    : EFormEditorResolver.EditorKind.HTML;
            rows.add(new EFormManagerViewModel.FormRow(
                    stringVal(curForm.get("fid")),
                    stringVal(curForm.get("formName")),
                    stringVal(curForm.get("formSubject")),
                    stringVal(curForm.get("formFileName")),
                    stringVal(curForm.get("formDate")),
                    stringVal(curForm.get("formTime")),
                    stringVal(curForm.get("roleType")),
                    kind != null ? kind.name() : EFormEditorResolver.EditorKind.HTML.name(),
                    canWrite,
                    canRead));
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String ctx = request.getContextPath();
        boolean scheduleNav = ScheduleNav.isActive(request);
        return new EFormManagerViewModel(
                RequestNegotiation.isAjax(request),
                scheduleNav,
                scheduleNav ? SCHEDULE_NAV_SUFFIX : "",
                canWrite,
                canRead,
                openImport,
                rows,
                new EFormManagerViewModel.Settings(
                        ctx,
                        ctx + "/eform/delEForm",
                        ctx + "/eform/restoreEForm",
                        LocaleUtils.getMessage(locale, "eform.uploadhtml.confirmDelete"),
                        LocaleUtils.getMessage(locale, "eform.uploadhtml.deleteTokenUnavailable"),
                        LocaleUtils.getMessage(locale, "eform.calldeletedformdata.restoreTokenUnavailable"),
                        LocaleUtils.getMessage(locale, "eform.uploadhtml.msgFileMissing"),
                        LocaleUtils.getMessage(locale, "eform.uploadimages.processing"),
                        openImport));
    }

    /**
     * Assembles the deleted eForm library page model.
     *
     * @param user    LoggedInInfo current signed-in clinician
     * @param request HttpServletRequest current request
     * @return EFormManagerViewModel immutable model for {@code efmformmanagerdeleted.jsp}
     */
    public EFormManagerViewModel assembleDeletedManager(LoggedInInfo user, HttpServletRequest request) {
        String orderBy = resolveLibraryOrder(request.getParameter("orderby"), "");
        boolean canWrite = EFormLibraryAccess.canWrite(securityInfoManager, user);
        boolean canRead = securityInfoManager.hasPrivilege(user, "_eform", SecurityInfoManager.READ, null);

        List<HashMap<String, ? extends Object>> rawForms = EFormUtil.listEForms(orderBy, EFormUtil.DELETED);
        List<EFormManagerViewModel.FormRow> rows = new ArrayList<>(rawForms.size());
        for (HashMap<String, ? extends Object> curForm : rawForms) {
            rows.add(new EFormManagerViewModel.FormRow(
                    stringVal(curForm.get("fid")),
                    stringVal(curForm.get("formName")),
                    stringVal(curForm.get("formSubject")),
                    stringVal(curForm.get("formFileName")),
                    stringVal(curForm.get("formDate")),
                    stringVal(curForm.get("formTime")),
                    stringVal(curForm.get("roleType")),
                    EFormEditorResolver.EditorKind.HTML.name(),
                    canWrite,
                    canRead));
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String ctx = request.getContextPath();
        boolean scheduleNav = ScheduleNav.isActive(request);
        return new EFormManagerViewModel(
                RequestNegotiation.isAjax(request),
                scheduleNav,
                scheduleNav ? SCHEDULE_NAV_SUFFIX : "",
                canWrite,
                canRead,
                false,
                rows,
                new EFormManagerViewModel.Settings(
                        ctx,
                        ctx + "/eform/delEForm",
                        ctx + "/eform/restoreEForm",
                        LocaleUtils.getMessage(locale, "eform.uploadhtml.confirmDelete"),
                        LocaleUtils.getMessage(locale, "eform.uploadhtml.deleteTokenUnavailable"),
                        LocaleUtils.getMessage(locale, "eform.calldeletedformdata.restoreTokenUnavailable"),
                        LocaleUtils.getMessage(locale, "eform.uploadhtml.msgFileMissing"),
                        LocaleUtils.getMessage(locale, "eform.uploadimages.processing"),
                        false));
    }

    /**
     * Assembles the HTML source editor page model from an initial GET or generator POST request.
     *
     * @param request HttpServletRequest current request
     * @return EFormEditViewModel immutable model for {@code efmformmanageredit.jsp}
     */
    @SuppressWarnings("unchecked")
    public EFormEditViewModel assembleEditor(HttpServletRequest request) {
        Map<String, Object> curform;
        Map<String, String> errors = Map.of();
        if (request.getAttribute("submitted") instanceof Map<?, ?> submittedMap) {
            curform = new HashMap<>((Map<String, Object>) submittedMap);
            if (request.getAttribute("errors") instanceof Map<?, ?> errorMap) {
                errors = (Map<String, String>) errorMap;
            }
        } else if (request.getParameter("fid") != null) {
            curform = new HashMap<>(EFormUtil.loadEForm(request.getParameter("fid")));
        } else {
            curform = new HashMap<>();
        }
        String formHtmlG = request.getParameter("formHtmlG");
        if (formHtmlG != null) {
            curform.put("formHtml", StringEscapeUtils.unescapeHtml4(formHtmlG));
        }
        boolean saved = request.getAttribute("success") != null && errors.isEmpty();
        return buildEditorModel(curform, errors, saved, request.getParameter("fid") != null, request);
    }

    /**
     * Assembles the HTML source editor page model after {@code POST /eform/editForm}.
     *
     * @param submitted submitted form values merged with persisted metadata
     * @param errors    validation error keys by field
     * @param saved     whether the save succeeded without validation errors
     * @param request   HttpServletRequest current request
     * @return EFormEditViewModel immutable model for {@code efmformmanageredit.jsp}
     */
    public EFormEditViewModel assembleEditorFromSubmission(
            Map<String, Object> submitted,
            Map<String, String> errors,
            boolean saved,
            HttpServletRequest request) {
        boolean editingExisting = request.getParameter("fid") != null && !request.getParameter("fid").isEmpty();
        return buildEditorModel(submitted, errors, saved, editingExisting, request);
    }

    private EFormEditViewModel buildEditorModel(
            Map<String, Object> curform,
            Map<String, String> errors,
            boolean saved,
            boolean editingExisting,
            HttpServletRequest request) {
        String fid = stringVal(curform.get("fid"));
        String formName = stringVal(curform.get("formName"));
        String formSubject = stringVal(curform.get("formSubject"));
        String formFileName = stringVal(curform.get("formFileName"));
        String formHtml = stringVal(curform.get("formHtml"));
        String roleType = stringVal(curform.get("roleType"));
        String formDate = curform.get("formDate") == null ? "--" : stringVal(curform.get("formDate"));
        String formTime = curform.get("formTime") == null ? "--" : stringVal(curform.get("formTime"));
        boolean showLatestFormOnly = Boolean.TRUE.equals(curform.get("showLatestFormOnly"));
        boolean patientIndependent = Boolean.TRUE.equals(curform.get("patientIndependent"));
        String formNameErrorKey = "";
        if (errors != null) {
            if (errors.containsKey("formNameMissing")) {
                formNameErrorKey = stringVal(errors.get("formNameMissing"));
            } else if (errors.containsKey("formNameExists")) {
                formNameErrorKey = stringVal(errors.get("formNameExists"));
            }
        }

        List<SecRole> roles = secRoleDao.findAll();
        List<String> roleNames = new ArrayList<>(roles == null ? 0 : roles.size());
        if (roles != null) {
            for (SecRole role : roles) {
                roleNames.add(role.getName());
            }
        }

        String ctx = request.getContextPath();
        boolean scheduleNav = ScheduleNav.isActive(request);
        String previewUrl = ctx + "/eform/efmshowform_data?fid=" + SafeEncode.forUriComponent(fid);
        return new EFormEditViewModel(
                RequestNegotiation.isAjax(request),
                scheduleNav,
                scheduleNav ? SCHEDULE_NAV_SUFFIX : "",
                editingExisting,
                saved,
                fid,
                formName,
                formSubject,
                formFileName,
                formHtml,
                roleType,
                formDate,
                formTime,
                showLatestFormOnly,
                patientIndependent,
                formNameErrorKey,
                roleNames,
                new EFormEditViewModel.Settings(
                        ctx,
                        ctx + "/library/bootstrap/5.3.8/css/bootstrap.min.css",
                        ctx + "/eform/efmformmanager",
                        previewUrl,
                        saved));
    }

    /**
     * Assembles the eForm image library page model.
     *
     * @param request HttpServletRequest current request
     * @return EFormImageManagerViewModel immutable model for {@code efmimagemanager.jsp}
     */
    public EFormImageManagerViewModel assembleImageManager(HttpServletRequest request) {
        List<String> rawImages = EFormUtil.listImages();
        String ctx = request.getContextPath();
        List<EFormImageManagerViewModel.ImageRow> rows = new ArrayList<>(rawImages.size());
        for (String image : rawImages) {
            rows.add(new EFormImageManagerViewModel.ImageRow(
                    image,
                    ctx + "/eform/displayImage?imagefile=" + SafeEncode.forUriComponent(image)));
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        boolean scheduleNav = ScheduleNav.isActive(request);
        String suffix = scheduleNav ? SCHEDULE_NAV_SUFFIX : "";
        return new EFormImageManagerViewModel(
                RequestNegotiation.isAjax(request),
                scheduleNav,
                suffix,
                rows,
                new EFormImageManagerViewModel.Settings(
                        ctx,
                        ctx + "/eform/deleteImage" + suffix,
                        LocaleUtils.getMessage(locale, "eform.uploadimages.imgDelete"),
                        LocaleUtils.getMessage(locale, "eform.uploadimages.deleteTokenUnavailable")));
    }

    /**
     * Assembles the eForm groups administration page model.
     *
     * @param user    LoggedInInfo current signed-in clinician
     * @param request HttpServletRequest current request
     * @return EFormGroupsViewModel immutable model for {@code efmmanageformgroups.jsp}
     */
    public EFormGroupsViewModel assembleGroups(LoggedInInfo user, HttpServletRequest request) {
        List<HashMap<String, String>> rawGroups = EFormUtil.getEFormGroups();
        List<HashMap<String, ? extends Object>> rawAllForms = EFormUtil.listEForms(EFormUtil.NAME, EFormUtil.CURRENT);

        String groupView = request.getParameter("group_view");
        if (groupView == null) {
            groupView = (String) request.getAttribute("group_view");
        }
        if (groupView == null) {
            groupView = rawGroups.isEmpty() ? "" : stringVal(rawGroups.get(0).get("groupName"));
        }

        String orderByRequest = request.getParameter("orderby");
        String orderByKey = isRecognizedGroupSortKey(orderByRequest) ? orderByRequest : "";
        String orderBy = resolveLibraryOrder(orderByRequest, EFormUtil.DATE);

        List<EFormGroupsViewModel.GroupRow> groupRows = new ArrayList<>(rawGroups.size());
        for (HashMap<String, String> curhash : rawGroups) {
            String groupName = stringVal(curhash.get("groupName"));
            groupRows.add(new EFormGroupsViewModel.GroupRow(
                    groupName,
                    stringVal(curhash.get("count")),
                    groupName.equals(groupView)));
        }

        List<EFormGroupsViewModel.GroupFormRow> groupFormRows = new ArrayList<>();
        if (!groupView.isEmpty()) {
            List<HashMap<String, ? extends Object>> rawGroupForms =
                    EFormUtil.listEFormsForLogin(user, orderBy, EFormUtil.CURRENT, groupView);
            for (HashMap<String, ? extends Object> curForm : rawGroupForms) {
                groupFormRows.add(new EFormGroupsViewModel.GroupFormRow(
                        stringVal(curForm.get("fid")),
                        stringVal(curForm.get("formName")),
                        stringVal(curForm.get("formSubject")),
                        stringVal(curForm.get("formFileName")),
                        stringVal(curForm.get("formDate"))));
            }
        }

        List<EFormGroupsViewModel.SelectableFormRow> selectableForms = new ArrayList<>(rawAllForms.size());
        for (HashMap<String, ? extends Object> curhash : rawAllForms) {
            selectableForms.add(new EFormGroupsViewModel.SelectableFormRow(
                    stringVal(curhash.get("fid")),
                    stringVal(curhash.get("formName")),
                    stringVal(curhash.get("formDate"))));
        }

        boolean scheduleNav = ScheduleNav.isActive(request);
        return new EFormGroupsViewModel(
                RequestNegotiation.isAjax(request),
                scheduleNav,
                scheduleNav ? SCHEDULE_NAV_SUFFIX : "",
                scheduleNav ? SCHEDULE_NAV_QUERY : "",
                orderByKey,
                groupView,
                GROUP_NAME_LIMIT,
                groupRows,
                groupFormRows,
                selectableForms);
    }

    /**
     * Assembles the eForm Generator page model.
     *
     * @param request HttpServletRequest current request
     * @return EFormGeneratorViewModel immutable model for {@code eformGenerator.jsp}
     */
    public EFormGeneratorViewModel assembleGenerator(HttpServletRequest request) {
        CarlosProperties props = CarlosProperties.getInstance();
        boolean printEnabled = props.isPropertyActive("eform_generator_indivica_print_enabled");
        boolean faxEnabled = props.isPropertyActive("eform_generator_indivica_fax_enabled");
        boolean sigEnabled = props.isPropertyActive("eform_generator_indivica_signature_enabled");

        String imagePath = props.getEformImageDirectory();
        String[] fileNames = null;
        if (imagePath == null) {
            MiscUtils.getLogger().debug("Please provide a valid image path for EFORM_IMAGES_DIR in properties");
        } else {
            fileNames = new File(imagePath).list();
            if (fileNames == null) {
                MiscUtils.getLogger().debug("No files found in the supplied EFORM_IMAGES_DIR directory");
            } else {
                Arrays.sort(fileNames);
            }
        }
        List<String> imageNames = fileNames == null ? List.of() : Arrays.asList(fileNames);

        List<String> dbTagNames = EFormLoader.getInstance().getNames();
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        return new EFormGeneratorViewModel(
                printEnabled,
                faxEnabled,
                sigEnabled,
                imageNames,
                dbTagNames == null ? List.of() : dbTagNames,
                new EFormGeneratorViewModel.Settings(
                        request.getContextPath(),
                        printEnabled,
                        faxEnabled,
                        sigEnabled,
                        LocaleUtils.getMessage(locale, "global.javascript.calendar"),
                        LocaleUtils.getMessage(locale, "eFormGenerator.loadFileAgain"),
                        LocaleUtils.getMessage(locale, "eFormGenerator.Again"),
                        LocaleUtils.getMessage(locale, "eFormGenerator.stampRefused"),
                        LocaleUtils.getMessage(locale, "eform.floatingToolbar.ticklerNotCreated"),
                        LocaleUtils.getMessage(locale, "eFormGenerator.layoutSaved"),
                        LocaleUtils.getMessage(locale, "eFormGenerator.layoutNotSaved"),
                        LocaleUtils.getMessage(locale, "eFormGenerator.layoutNotRestored")));
    }

    private static boolean isRecognizedGroupSortKey(String orderByRequest) {
        return "form_subject".equals(orderByRequest)
                || "form_name".equals(orderByRequest)
                || "file_name".equals(orderByRequest);
    }

    private static String resolveLibraryOrder(String orderByRequest, String fallback) {
        if (orderByRequest == null) {
            return EFormUtil.DATE;
        }
        if ("form_subject".equals(orderByRequest)) {
            return EFormUtil.SUBJECT;
        }
        if ("form_name".equals(orderByRequest)) {
            return EFormUtil.NAME;
        }
        if ("file_name".equals(orderByRequest)) {
            return EFormUtil.FILE_NAME;
        }
        return fallback;
    }

    private static String stringVal(Object value) {
        return value == null ? "" : value.toString();
    }
}
