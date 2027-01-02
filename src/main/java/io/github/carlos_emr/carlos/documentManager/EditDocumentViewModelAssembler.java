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
 * Modifications by CARLOS Contributors, 2026: derived from editDocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentExtraReviewerDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.DocumentExtraReviewer;
import io.github.carlos_emr.carlos.documentManager.EditDocumentViewModel.ExtraReviewerRow;
import io.github.carlos_emr.carlos.documentManager.EditDocumentViewModel.ProviderOption;
import io.github.carlos_emr.carlos.documentManager.EditDocumentViewModel.Settings;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles the immutable {@link EditDocumentViewModel} for {@code documentManager/editDocument.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class EditDocumentViewModelAssembler {

    private final DocumentExtraReviewerDao documentExtraReviewerDao;
    private final CtlDocClassDao docClassDao;
    private final DocumentReviewService documentReviewService;

    /**
     * Constructs the assembler with its required collaborators.
     *
     * @param documentExtraReviewerDao DocumentExtraReviewerDao loading additional reviewers
     * @param docClassDao              CtlDocClassDao loading report classes and subclasses
     * @param documentReviewService    DocumentReviewService computing stored edit baselines
     */
    public EditDocumentViewModelAssembler(DocumentExtraReviewerDao documentExtraReviewerDao,
            CtlDocClassDao docClassDao,
            DocumentReviewService documentReviewService) {
        this.documentExtraReviewerDao = documentExtraReviewerDao;
        this.docClassDao = docClassDao;
        this.documentReviewService = documentReviewService;
    }

    /**
     * Builds the view model for opening or retrying the edit document popup.
     *
     * @param user                   LoggedInInfo current signed-in user
     * @param editDocumentNo         document number being edited
     * @param module                 request module name
     * @param moduleId               request module owner identifier
     * @param completedForm          retried form values after a refused POST, or {@code null}
     * @param docErrors              validation/save error keys by field, or {@code null}
     * @param linkHtmlErrors         optional link/HTML error map (suppresses baseline re-read)
     * @param postedContentRevision  echoed content revision on refusal
     * @param postedMetadataRevision echoed metadata revision on refusal
     * @return EditDocumentViewModel immutable page model
     */
    public EditDocumentViewModel assemble(LoggedInInfo user,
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
        Map<String, String> errors = docErrors == null ? Map.of() : docErrors;
        boolean hasErrors = !errors.isEmpty() || (linkHtmlErrors != null && !linkHtmlErrors.isEmpty());

        DocumentReviewService.Baseline baseline = null;
        if (safeDocNo.matches("[1-9][0-9]*") && !hasErrors) {
            baseline = documentReviewService.baseline(user, Integer.parseInt(safeDocNo));
        }
        String contentRevision = baseline == null ? nonNull(postedContentRevision) : nonNull(baseline.content());
        String metadataRevision = baseline == null ? nonNull(postedMetadataRevision) : nonNull(baseline.metadata());
        boolean sourceUnavailable = baseline != null && baseline.content().isEmpty();

        String userNo = user == null ? "" : nonNull(user.getLoggedInProviderNo());
        String function = safeModule;
        String functionId = "";
        String docType = "";
        String docClass = "";
        String docSubClass = "";
        String docDesc = "";
        String observationDate = "";
        String docCreator = "";
        String responsibleId = "";
        String lastUpdate = "";
        String contentDateTime = "";
        String source = "";
        String sourceFacility = "";
        String docPublic = "";
        String fileName = "";
        boolean restrictToProgram = false;
        String receivedDate = "";
        String abnormal = "";
        String reviewerId = "";
        String reviewDateTime = "";
        List<ExtraReviewerRow> extraReviewers = new ArrayList<>();
        boolean reviewedByMe = false;

        if (completedForm != null) {
            function = completedForm.getFunction() == null ? safeModule : completedForm.getFunction();
            functionId = nonNull(completedForm.getFunctionId());
            docType = nonNull(completedForm.getDocType());
            docClass = nonNull(completedForm.getDocClass());
            docSubClass = nonNull(completedForm.getDocSubClass());
            docDesc = nonNull(completedForm.getDocDesc());
            observationDate = nonNull(completedForm.getObservationDate());
            docCreator = nonNull(completedForm.getDocCreator());
            responsibleId = nonNull(completedForm.getResponsibleId());
            contentDateTime = nonNull(completedForm.getContentDateTime());
            source = nonNull(completedForm.getSource()).trim();
            sourceFacility = nonNull(completedForm.getSourceFacility()).trim();
            docPublic = nonNull(completedForm.getDocPublic());
            restrictToProgram = completedForm.isRestrictToProgram();
            receivedDate = nonNull(completedForm.getReceivedDate());
            abnormal = nonNull(completedForm.getAbnormal());
            reviewerId = nonNull(completedForm.getReviewerId());
            reviewDateTime = nonNull(completedForm.getReviewDateTime());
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
                observationDate = nonNull(currentDoc.getObservationDate());
                source = nonNull(currentDoc.getSource()).trim();
                sourceFacility = nonNull(currentDoc.getSourceFacility()).trim();
                reviewerId = nonNull(currentDoc.getReviewerId());
                reviewDateTime = nonNull(currentDoc.getReviewDateTime());
                contentDateTime = nonNull(currentDoc.getContentDateTimeDisplay(EDocUtil.CONTENT_DATETIME_FORMAT));
                restrictToProgram = currentDoc.isRestrictToProgram();
                lastUpdate = nonNull(currentDoc.getDateTimeStamp());
                fileName = nonNull(IncomingDocumentStorageName.displayName(currentDoc.getFileName()));
                abnormal = "true".equals(currentDoc.getAbnormal()) ? "checked" : "";
                receivedDate = nonNull(currentDoc.getReceivedDate());
            }
            if (safeDocNo.matches("[1-9][0-9]*") && documentExtraReviewerDao != null) {
                List<DocumentExtraReviewer> storedReviewers =
                        documentExtraReviewerDao.findByDocumentNo(Integer.parseInt(safeDocNo));
                if (storedReviewers != null) {
                    for (DocumentExtraReviewer reviewer : storedReviewers) {
                        if (userNo.equals(reviewer.getReviewerProviderNo())) {
                            reviewedByMe = true;
                        }
                        extraReviewers.add(new ExtraReviewerRow(
                                safeProviderName(reviewer.getReviewerProviderNo()),
                                reviewer.getReviewDateTime() == null ? "" : String.valueOf(reviewer.getReviewDateTime())));
                    }
                }
            }
        }

        if (!reviewerId.isEmpty() && reviewerId.equals(userNo)) {
            reviewedByMe = true;
        }

        List<String> docTypes = new ArrayList<>();
        List<String> rawDocTypes = EDocUtil.getDoctypes(function);
        if (rawDocTypes != null) {
            docTypes.addAll(rawDocTypes);
        }
        if (completedForm != null && !docType.isEmpty() && !docTypes.contains(docType)) {
            docTypes.add(0, docType);
        }

        DocumentClassOptions classOptions = DocumentClassOptions.load(docClassDao);
        List<ProviderOption> providers = loadProviders();
        boolean updatableContent = CarlosProperties.getInstance()
                .getBooleanProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "false");

        return new EditDocumentViewModel(
                safeDocNo,
                safeModule,
                safeModuleId,
                function,
                functionId,
                docType,
                docClass,
                docSubClass,
                docDesc,
                observationDate,
                docCreator,
                safeProviderName(docCreator),
                responsibleId,
                lastUpdate,
                contentDateTime,
                source,
                sourceFacility,
                docPublic,
                fileName,
                restrictToProgram,
                receivedDate,
                abnormal,
                reviewerId,
                reviewerId.isEmpty() ? "" : safeProviderName(reviewerId),
                reviewDateTime,
                contentRevision,
                metadataRevision,
                sourceUnavailable,
                EDocUtil.isProviderModule(safeModule),
                updatableContent,
                reviewedByMe,
                !safeDocNo.isEmpty(),
                errors.containsKey("typemissing"),
                errors.containsKey("descmissing") || errors.containsKey("desctoolong"),
                errors.containsKey("uploaderror"),
                new ArrayList<>(errors.values()),
                docTypes,
                classOptions.reportClasses(),
                providers,
                extraReviewers,
                new Settings(classOptions.subClasses(), Document.DESCRIPTION_MAX_LENGTH));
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
