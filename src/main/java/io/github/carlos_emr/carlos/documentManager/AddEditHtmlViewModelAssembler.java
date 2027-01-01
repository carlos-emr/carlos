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
 * Modifications by CARLOS Contributors, 2026: derived from addedithtmldocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.AddEditHtmlViewModel.ProviderOption;
import io.github.carlos_emr.carlos.documentManager.AddEditHtmlViewModel.Settings;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles the immutable {@link AddEditHtmlViewModel} for {@code documentManager/addedithtmldocument.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class AddEditHtmlViewModelAssembler {

    private static final String DEFAULT_DESC = "Enter Title";

    private final CtlDocClassDao docClassDao;
    private final DocumentReviewService documentReviewService;

    /**
     * Constructs the assembler with its required collaborators.
     *
     * @param docClassDao           CtlDocClassDao loading report classes and subclasses
     * @param documentReviewService DocumentReviewService computing edit baselines
     */
    public AddEditHtmlViewModelAssembler(CtlDocClassDao docClassDao,
            DocumentReviewService documentReviewService) {
        this.docClassDao = docClassDao;
        this.documentReviewService = documentReviewService;
    }

    /**
     * Builds the view model for adding or editing an HTML document.
     *
     * @param user                   LoggedInInfo current signed-in user
     * @param editDocumentNo         document number being edited, or empty when creating
     * @param module                 request module name
     * @param moduleId               request module owner identifier
     * @param completedForm          retried form values after refusal, or {@code null}
     * @param docErrors              optional document error map (suppresses baseline re-read)
     * @param linkHtmlErrors         validation/save errors for the HTML editor
     * @param postedContentRevision  echoed content revision on refusal
     * @param postedMetadataRevision echoed metadata revision on refusal
     * @return AddEditHtmlViewModel immutable page model
     */
    public AddEditHtmlViewModel assemble(LoggedInInfo user,
            String editDocumentNo,
            String module,
            String moduleId,
            AddEditDocument2Form completedForm,
            Map<String, String> docErrors,
            Map<String, String> linkHtmlErrors,
            String postedContentRevision,
            String postedMetadataRevision) {
        String safeDocNo = nonNull(editDocumentNo);
        String safeModule = nonNull(module);
        String safeModuleId = nonNull(moduleId);
        Map<String, String> errors = linkHtmlErrors == null ? Map.of() : linkHtmlErrors;
        boolean hasErrors = !errors.isEmpty() || (docErrors != null && !docErrors.isEmpty());

        DocumentReviewService.Baseline baseline = null;
        if (safeDocNo.matches("[1-9][0-9]*") && !hasErrors) {
            baseline = documentReviewService.baseline(user, Integer.parseInt(safeDocNo));
        }
        String contentRevision = baseline == null ? nonNull(postedContentRevision) : nonNull(baseline.content());
        String metadataRevision = baseline == null ? nonNull(postedMetadataRevision) : nonNull(baseline.metadata());
        boolean sourceUnavailable = baseline != null && baseline.content().isEmpty();

        String defaultType = nonNull(CarlosProperties.getInstance().getProperty("eDocAddTypeDefault", ""));
        String userNo = user == null ? "" : nonNull(user.getLoggedInProviderNo());

        String function = safeModule;
        String functionId = safeModuleId;
        String docType = "";
        String docClass = "";
        String docSubClass = "";
        String docDesc = "";
        String docCreator = userNo;
        String responsibleId = "";
        String lastUpdate = "--";
        String contentDateTime = "";
        String source = "";
        String sourceFacility = "";
        String observationDate = "";
        String docPublic = "";
        String reviewerId = "";
        String reviewDateTime = "";
        String html = "";
        boolean oldDoc;

        if (completedForm != null) {
            function = nonNull(completedForm.getFunction());
            functionId = nonNull(completedForm.getFunctionId());
            docType = nonNull(completedForm.getDocType());
            docClass = nonNull(completedForm.getDocClass());
            docSubClass = nonNull(completedForm.getDocSubClass());
            docDesc = nonNull(completedForm.getDocDesc());
            docCreator = nonNull(completedForm.getDocCreator());
            responsibleId = nonNull(completedForm.getResponsibleId());
            contentDateTime = nonNull(completedForm.getContentDateTime());
            source = nonNull(completedForm.getSource());
            sourceFacility = nonNull(completedForm.getSourceFacility());
            observationDate = nonNull(completedForm.getObservationDate());
            docPublic = nonNull(completedForm.getDocPublic());
            reviewerId = nonNull(completedForm.getReviewerId());
            reviewDateTime = nonNull(completedForm.getReviewDateTime());
            html = nonNull(completedForm.getHtml());
            oldDoc = safeDocNo.matches("[1-9][0-9]*");
            lastUpdate = nonNull(EDocUtil.getDmsDateTime());
        } else if (!safeDocNo.isEmpty()) {
            EDoc currentDoc = EDocUtil.getDoc(safeDocNo);
            if (currentDoc != null) {
                function = nonNull(currentDoc.getModule());
                functionId = nonNull(currentDoc.getModuleId());
                docType = nonNull(currentDoc.getType());
                docClass = nonNull(currentDoc.getDocClass());
                docSubClass = nonNull(currentDoc.getDocSubClass());
                docDesc = nonNull(currentDoc.getDescription());
                docPublic = "1".equals(currentDoc.getDocPublic()) ? "checked" : "";
                docCreator = nonNull(currentDoc.getCreatorId());
                responsibleId = nonNull(currentDoc.getResponsibleId());
                source = nonNull(currentDoc.getSource());
                sourceFacility = nonNull(currentDoc.getSourceFacility());
                observationDate = nonNull(currentDoc.getObservationDate());
                reviewerId = nonNull(currentDoc.getReviewerId());
                reviewDateTime = nonNull(currentDoc.getReviewDateTime());
                contentDateTime = nonNull(currentDoc.getContentDateTimeDisplay(EDocUtil.CONTENT_DATETIME_FORMAT));
                html = nonNull(currentDoc.getHtml());
                lastUpdate = nonNull(currentDoc.getDateTimeStamp());
            }
            oldDoc = true;
        } else {
            docType = defaultType;
            docDesc = defaultType.isEmpty() ? DEFAULT_DESC : defaultType;
            observationDate = UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd");
            oldDoc = false;
        }

        String effectiveModule = !function.isEmpty() ? function : safeModule;
        List<String> docTypes = new ArrayList<>();
        List<String> rawDocTypes = EDocUtil.getDoctypes(effectiveModule);
        if (rawDocTypes != null) {
            docTypes.addAll(rawDocTypes);
        }
        if (completedForm != null && !docType.isEmpty() && !docTypes.contains(docType)) {
            docTypes.add(0, docType);
        }

        DocumentClassOptions classOptions = DocumentClassOptions.load(docClassDao);
        List<ProviderOption> providers = loadProviders();

        return new AddEditHtmlViewModel(
                safeDocNo,
                oldDoc ? "updateHtmlDocument" : "addHtmlDocument",
                effectiveModule,
                safeModuleId,
                function,
                functionId,
                docType,
                docClass,
                docSubClass,
                docDesc,
                docCreator,
                safeProviderName(docCreator),
                responsibleId,
                lastUpdate,
                contentDateTime,
                source,
                sourceFacility,
                observationDate,
                docPublic,
                reviewerId,
                reviewerId.isEmpty() ? "" : safeProviderName(reviewerId),
                reviewDateTime,
                html,
                contentRevision,
                metadataRevision,
                sourceUnavailable,
                oldDoc,
                EDocUtil.isProviderModule(effectiveModule),
                errors.containsKey("uploaderror") || errors.containsKey("urlmissing"),
                errors.containsKey("descmissing") || errors.containsKey("desctoolong"),
                new ArrayList<>(errors.values()),
                docTypes,
                classOptions.reportClasses(),
                providers,
                new Settings(classOptions.subClasses(), DEFAULT_DESC, defaultType, Document.DESCRIPTION_MAX_LENGTH));
    }

    private static List<ProviderOption> loadProviders() {
        List<Map<String, String>> rawProviders = ProviderData.getProviderList();
        if (rawProviders == null) {
            return List.of();
        }
        List<ProviderOption> options = new ArrayList<>(rawProviders.size());
        for (Map<String, String> entry : rawProviders) {
            options.add(new ProviderOption(entry.get("providerNo"), entry.get("lastName"), entry.get("firstName")));
        }
        return options;
    }

    private static String safeProviderName(String providerNo) {
        if (providerNo == null || providerNo.isEmpty()) {
            return "";
        }
        return nonNull(EDocUtil.getProviderName(providerNo));
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
