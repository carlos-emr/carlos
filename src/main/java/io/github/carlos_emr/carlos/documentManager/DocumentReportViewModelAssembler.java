/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026: derived from documentReport.jsp and addDocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.documentManager.DocumentReportViewModel.AddDocumentPanel;
import io.github.carlos_emr.carlos.documentManager.DocumentReportViewModel.AddDocumentSettings;
import io.github.carlos_emr.carlos.documentManager.DocumentReportViewModel.DocumentCategory;
import io.github.carlos_emr.carlos.documentManager.DocumentReportViewModel.DocumentRow;
import io.github.carlos_emr.carlos.documentManager.DocumentReportViewModel.Settings;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles the immutable {@link DocumentReportViewModel} for {@code documentManager/documentReport.jsp}
 * and its included {@code documentManager/addDocument.jsp} panel.
 *
 * <p>Enforces DEF-074 for {@code function=provider}/{@code providers}: private documents are loaded only
 * for the signed-in provider's own record or when the caller holds {@code _admin.document} or {@code _admin}
 * read rights. Enforces DEF-085: {@code addDocument} is prepared only when the user holds {@code _edoc} write.</p>
 *
 * @since 2027-01-01
 */
@Service
public class DocumentReportViewModelAssembler {

    private static final String DEFAULT_DESC = "Enter Title";
    private static final String DEFAULT_HTML = "Enter Link URL";

    private final SecurityInfoManager rights;
    private final UserPropertyDAO userPropertyDao;
    private final CtlDocClassDao docClassDao;

    /**
     * Constructs the assembler with its required collaborators.
     *
     * @param rights          SecurityInfoManager privilege checks
     * @param userPropertyDao UserPropertyDAO preference lookup
     * @param docClassDao     CtlDocClassDao report class and subclass lookup
     */
    public DocumentReportViewModelAssembler(SecurityInfoManager rights,
            UserPropertyDAO userPropertyDao,
            CtlDocClassDao docClassDao) {
        this.rights = rights;
        this.userPropertyDao = userPropertyDao;
        this.docClassDao = docClassDao;
    }

    /**
     * Request inputs gathered by controllers forwarding to {@code documentReport.jsp}.
     *
     * @param contextPath    servlet context path
     * @param module         normalized module ({@code demographic}, {@code provider}, {@code providers}, or empty)
     * @param moduleId       owner identifier within {@code module}
     * @param view           active document type filter
     * @param viewStatus     active status filter ({@code active}, {@code deleted}, {@code all})
     * @param appointmentNo  optional appointment number
     * @param mode           optional add panel mode ({@code "add"} opens the add panel)
     * @param defaultDocType optional default document type override
     * @param parentAjaxId   optional opener refresh module id
     * @param updateParent   optional opener refresh flag ({@code "true"} or {@code "false"})
     * @param showScheduleNav whether the schedule navigation shell is active
     * @param completedForm  retried form values after a refused POST, or {@code null}
     * @param docErrors      document upload validation/save errors, or {@code null}
     * @param linkHtmlErrors link form validation/save errors, or {@code null}
     */
    public record Criteria(
            String contextPath,
            String module,
            String moduleId,
            String view,
            String viewStatus,
            String appointmentNo,
            String mode,
            String defaultDocType,
            String parentAjaxId,
            String updateParent,
            boolean showScheduleNav,
            AddEditDocument2Form completedForm,
            Map<String, String> docErrors,
            Map<String, String> linkHtmlErrors) {
    }

    /**
     * Builds the view model for one render of {@code documentReport.jsp}.
     *
     * @param user     LoggedInInfo current signed-in user
     * @param locale   Locale current request locale
     * @param criteria Criteria normalized request parameters and retry attributes
     * @return DocumentReportViewModel immutable page model
     */
    public DocumentReportViewModel assemble(LoggedInInfo user, Locale locale, Criteria criteria) {
        String contextPath = nonNull(criteria.contextPath());
        String module = nonNull(criteria.module());
        String moduleId = nonNull(criteria.moduleId());
        String view = isBlank(criteria.view()) ? "all" : criteria.view();
        String viewStatus = isBlank(criteria.viewStatus()) ? "active" : criteria.viewStatus();
        String curUser = user == null ? "" : nonNull(user.getLoggedInProviderNo());
        String parentAjaxId = nonNull(criteria.parentAjaxId());
        String updateParent = isBlank(criteria.updateParent()) ? "false" : criteria.updateParent();
        boolean showScheduleNav = criteria.showScheduleNav();
        boolean demographicModule = "demographic".equals(module);
        boolean providerModule = EDocUtil.isProviderModule(module);

        boolean canWriteEdoc = rights.hasPrivilege(user, "_edoc", SecurityInfoManager.WRITE, null);
        boolean canDeleteOthers = rights.hasPrivilege(user, "_admin", SecurityInfoManager.READ, null)
                || rights.hasPrivilege(user, "_admin.edocdelete", SecurityInfoManager.READ, null);

        UserProperty browserPref = userPropertyDao == null
                ? null
                : userPropertyDao.getProp(curUser, UserProperty.EDOC_BROWSER_IN_DOCUMENT_REPORT);
        boolean documentBrowserLink = browserPref != null && "yes".equals(browserPref.getValue());

        String moduleName = "";
        String patientNameAge = "";
        if (demographicModule) {
            moduleName = nonNull(EDocUtil.getDemographicName(user, moduleId));
            Integer demographicNo = parsePositiveInt(moduleId);
            if (demographicNo != null) {
                patientNameAge = nonNull(DemographicNameAgeString.getInstance().getNameAgeString(user, demographicNo));
            }
        } else if (providerModule) {
            moduleName = nonNull(EDocUtil.getProviderName(moduleId));
        }

        List<String> docTypes = safeList(EDocUtil.getActiveDocTypes(module));
        DocumentClassOptions classOptions = DocumentClassOptions.load(docClassDao);

        // DEF-074: Restrict another provider's private documents to document-management readers.
        boolean includePrivate = !providerModule || mayViewProviderPrivateDocuments(user, moduleId);
        List<List<EDoc>> rawCategories = new ArrayList<>();
        List<String> scopes = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        String privateLabel = LocaleUtils.getMessage(locale, "dms.documentReport.msgPrivateDocuments");
        String publicLabel = LocaleUtils.getMessage(locale, "dms.documentReport.msgPublicDocuments");

        if (includePrivate) {
            List<EDoc> privateDocs = safeDocs(
                    EDocUtil.listDocs(user, module, moduleId, view, EDocUtil.PRIVATE,
                            EDocUtil.EDocSort.OBSERVATIONDATE, viewStatus));
            String privateTitle = !moduleName.isEmpty() ? moduleName + " " + privateLabel : privateLabel;
            rawCategories.add(privateDocs);
            scopes.add("private");
            titles.add(privateTitle);
        }
        if (providerModule) {
            List<EDoc> publicDocs = safeDocs(
                    EDocUtil.listDocs(user, module, moduleId, view, EDocUtil.PUBLIC,
                            EDocUtil.EDocSort.OBSERVATIONDATE, viewStatus));
            rawCategories.add(publicDocs);
            scopes.add("public");
            titles.add(publicLabel);
        }

        Map<String, String> providerNames = EDocUtil.getDocumentProviderNames(rawCategories);
        if (providerNames == null) {
            providerNames = Map.of();
        }
        List<DocumentCategory> categories = new ArrayList<>(rawCategories.size());
        for (int i = 0; i < rawCategories.size(); i++) {
            String scope = scopes.get(i);
            LocalAddress browserAddress = LocalAddress.of("/documentManager/ViewDocumentBrowser")
                    .with("function", module)
                    .with("functionid", moduleId)
                    .with("categorykey", scope);
            if (showScheduleNav) {
                browserAddress.with("scheduleNav", "1");
            }
            List<DocumentRow> rows = new ArrayList<>(rawCategories.get(i).size());
            for (EDoc doc : rawCategories.get(i)) {
                String docId = nonNull(doc.getDocId());
                boolean creator = !curUser.isEmpty() && curUser.equalsIgnoreCase(nonNull(doc.getCreatorId()));
                boolean isHtml = doc.getStatus() == 'H';
                String viewUrl = contextPath + LocalAddress.of("/documentManager/ManageDocumentDisplay")
                        .with("doc_no", docId)
                        .with("providerNo", curUser);
                String editUrl = contextPath + LocalAddress.of(
                        isHtml ? "/documentManager/ViewAddEditHtml" : "/documentManager/ViewEditDocument")
                        .with("editDocumentNo", docId)
                        .with("function", module)
                        .with("functionid", moduleId);
                String ticklerUrl = demographicModule
                        ? contextPath + LocalAddress.of("/tickler/ForwardDemographicTickler")
                                .with("docType", "DOC")
                                .with("docId", docId)
                                .with("demographic_no", moduleId)
                        : "";
                rows.add(new DocumentRow(
                        docId,
                        doc.getType() == null ? "N/A" : doc.getType(),
                        nonNull(doc.getDescription()),
                        providerNames.getOrDefault(doc.getCreatorId(), ""),
                        providerNames.getOrDefault(doc.getResponsibleId(), ""),
                        nonNull(doc.getObservationDate()),
                        nonNull(doc.getContentDateTimeDisplay()),
                        doc.isPDF(),
                        doc.getStatus() == 'D',
                        isHtml,
                        creator || canDeleteOthers,
                        viewUrl,
                        editUrl,
                        ticklerUrl));
            }
            categories.add(new DocumentCategory(scope, titles.get(i), contextPath + browserAddress, rows));
        }

        AddDocumentPanel addDocument = canWriteEdoc
                ? buildAddPanel(criteria, contextPath, module, moduleId, curUser, parentAjaxId,
                        showScheduleNav, providerModule, classOptions)
                : null;

        return new DocumentReportViewModel(
                module,
                moduleId,
                view,
                viewStatus,
                curUser,
                parentAjaxId,
                updateParent,
                showScheduleNav,
                patientNameAge,
                documentBrowserLink,
                canWriteEdoc,
                docTypes,
                categories,
                addDocument,
                new Settings(classOptions.subClasses(), updateParent, parentAjaxId, showScheduleNav,
                        module, moduleId, view));
    }

    private boolean mayViewProviderPrivateDocuments(LoggedInInfo user, String targetProviderNo) {
        String target = nonNull(targetProviderNo).trim();
        String current = user == null ? "" : nonNull(user.getLoggedInProviderNo());
        if (!current.isBlank() && current.equals(target)) {
            return true;
        }
        return rights.hasPrivilege(user, "_admin.document", SecurityInfoManager.READ, null)
                || rights.hasPrivilege(user, "_admin", SecurityInfoManager.READ, null);
    }

    private static AddDocumentPanel buildAddPanel(Criteria criteria,
            String contextPath,
            String module,
            String moduleId,
            String curUser,
            String parentAjaxId,
            boolean showScheduleNav,
            boolean providerModule,
            DocumentClassOptions classOptions) {
        String defaultType = nonNull(CarlosProperties.getInstance().getProperty("eDocAddTypeDefault", ""));
        if (criteria.defaultDocType() != null) {
            defaultType = criteria.defaultDocType();
        }
        String todayDate = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");
        String appointmentNo = parseAppointmentDigits(criteria.appointmentNo());

        AddEditDocument2Form completedForm = criteria.completedForm();
        String function;
        String functionId;
        String docType;
        String docDesc;
        String docCreator;
        String observationDate;
        String docClass = "";
        String docSubClass = "";
        String docPublic = "";
        boolean restrictToProgram = false;
        String html;

        if (completedForm != null) {
            function = nonNull(completedForm.getFunction());
            functionId = nonNull(completedForm.getFunctionId());
            docType = nonNull(completedForm.getDocType());
            docDesc = nonNull(completedForm.getDocDesc());
            docCreator = nonNull(completedForm.getDocCreator());
            observationDate = nonNull(completedForm.getObservationDate());
            docClass = nonNull(completedForm.getDocClass());
            docSubClass = nonNull(completedForm.getDocSubClass());
            docPublic = nonNull(completedForm.getDocPublic());
            restrictToProgram = completedForm.isRestrictToProgram();
            html = nonNull(completedForm.getHtml());
            appointmentNo = nonNull(completedForm.getAppointmentNo());
        } else {
            function = module;
            functionId = moduleId;
            docType = defaultType;
            docDesc = defaultType.isEmpty() ? DEFAULT_DESC : defaultType;
            docCreator = curUser;
            observationDate = todayDate;
            html = DEFAULT_HTML;
        }

        List<String> docTypes = new ArrayList<>(safeList(EDocUtil.getActiveDocTypes(function)));
        if (completedForm != null && !docType.isEmpty() && !docTypes.contains(docType)) {
            docTypes.add(0, docType);
        }

        Map<String, String> docErrors = criteria.docErrors() == null ? Map.of() : criteria.docErrors();
        Map<String, String> linkErrors = criteria.linkHtmlErrors() == null ? Map.of() : criteria.linkHtmlErrors();
        boolean openDocPanel = !docErrors.isEmpty() || "add".equals(criteria.mode());
        boolean openLinkPanel = !linkErrors.isEmpty();

        String addHtmlUrl = contextPath + LocalAddress.of("/documentManager/ViewAddEditHtml")
                .with("function", module)
                .with("functionid", moduleId)
                .with("mode", "addHtml");
        LocalAddress cancelAddress = LocalAddress.of("/documentManager/ViewDocumentReport")
                .with("function", module)
                .with("functionid", moduleId);
        if (showScheduleNav) {
            cancelAddress.with("scheduleNav", "1");
        }
        int linkDescMaxLen = Document.DESCRIPTION_MAX_LENGTH - DocumentLink.DESCRIPTION_SUFFIX.length();

        return new AddDocumentPanel(
                module,
                moduleId,
                function,
                functionId,
                parentAjaxId,
                curUser,
                appointmentNo,
                docType,
                docDesc,
                docCreator,
                observationDate,
                docClass,
                docSubClass,
                docPublic,
                restrictToProgram,
                html,
                providerModule,
                showScheduleNav,
                addHtmlUrl,
                contextPath + cancelAddress,
                new ArrayList<>(docErrors.values()),
                docErrors.containsKey("descmissing") || docErrors.containsKey("desctoolong"),
                docErrors.containsKey("uploaderror"),
                new ArrayList<>(linkErrors.values()),
                linkErrors.containsKey("descmissing") || linkErrors.containsKey("desctoolong"),
                linkErrors.containsKey("urlinvalid") || linkErrors.containsKey("urlmissing"),
                docTypes,
                classOptions.reportClasses(),
                linkDescMaxLen,
                new AddDocumentSettings(
                        DEFAULT_DESC,
                        defaultType,
                        DEFAULT_HTML,
                        todayDate,
                        Document.DESCRIPTION_MAX_LENGTH,
                        linkDescMaxLen,
                        openDocPanel,
                        openLinkPanel));
    }

    private static String parseAppointmentDigits(String value) {
        if (value == null || value.isEmpty()) {
            return "0";
        }
        try {
            return String.valueOf(Integer.parseInt(value.trim()));
        } catch (NumberFormatException invalid) {
            return "0";
        }
    }

    private static Integer parsePositiveInt(String value) {
        if (value == null || !value.trim().matches("[0-9]{1,10}")) {
            return null;
        }
        long parsed = Long.parseLong(value.trim());
        return parsed > 0 && parsed <= Integer.MAX_VALUE ? (int) parsed : null;
    }

    private static List<String> safeList(List<String> list) {
        return list == null ? List.of() : list;
    }

    private static List<EDoc> safeDocs(List<EDoc> docs) {
        return docs == null ? List.of() : docs;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
