/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * What the cover page of a consultation fax lists: the attachments the faxed packet contains and those it
 * cannot. The caller has verified the consultation's patient.
 *
 * @since 2026-12-29
 */
@Service
class ConsultationFaxCoverAttachmentsLoader {

    private final AttachmentOwnershipService ownership;
    private final ConsultationManager consultationManager;

    ConsultationFaxCoverAttachmentsLoader(AttachmentOwnershipService ownership, ConsultationManager consultationManager) {
        this.ownership = ownership;
        this.consultationManager = consultationManager;
    }

    /**
     * The fax cover page's attachment lists.
     *
     * @param documents names of what the faxed packet contains
     * @param labsNotIncluded names of the attached labs the faxed PDF cannot draw (issue #4693)
     */
    record FaxCoverAttachments(List<String> documents, List<String> labsNotIncluded, List<String> attachmentsNotIncluded) {
    }

    /** Puts the lists where the cover page reads them. */
    void publish(HttpServletRequest request, LoggedInInfo info, String requestId, String demographicNo) {
        FaxCoverAttachments attachments = load(info, requestId, demographicNo, LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("documents", attachments.documents());
        request.setAttribute(ConsultationLabsNotIncluded.REQUEST_ATTRIBUTE, attachments.labsNotIncluded());
        request.setAttribute(ConsultationAttachmentsNotIncluded.REQUEST_ATTRIBUTE, attachments.attachmentsNotIncluded());
    }

    /**
     * Names of the consultation's attachments for the fax cover page: what the faxed packet
     * contains, and, apart from those, the attached labs it cannot include.
     *
     * <p>Issue #3867: document descriptions, lab disciplines and eForm names are PHI, and the
     * lookups below resolve attachments by consultation id alone. The cover page lists only the
     * patient's own documents, HL7 labs (by listed lab type as well as number) and eForms, i.e. what the faxed packet itself contains
     * ({@code renderConsultationFormWithAttachments} applies the same filter). HRMs and forms are
     * already looked up per patient.</p>
     *
     * <p>Issue #4693: the CML, MDS, PathNet and unconfirmed-source labs the packet cannot draw are
     * named apart, from the same lab listing, so the sender knows before sending that the fax will
     * name them on a page instead of including them.</p>
     *
     * @param demographicNo the consultation's verified (stored) patient
     * @param locale the reader's locale for the lab names
     */
    FaxCoverAttachments load(LoggedInInfo loggedInInfo, String requestId, String demographicNo, Locale locale) {
        Integer ownerDemographicNo = Integer.valueOf(demographicNo);
        List<String> documents = new ArrayList<>();
        List<EDoc> ownedDocumentList = ownership.retainOwned(DocumentType.DOC, ownerDemographicNo,
                EDocUtil.listDocs(loggedInInfo, demographicNo, requestId, EDocUtil.ATTACHED), EDoc::getDocId);
        List<EDoc> attachedDocumentList = ownedDocumentList == null ? null
                : ownedDocumentList.stream().filter(EDoc::isPrintable).toList();
        CommonLabResultData commonLabResultData = new CommonLabResultData();
        List<LabResultData> listedLabs = commonLabResultData.populateLabResultsData(
                loggedInInfo, demographicNo, requestId, CommonLabResultData.ATTACHED);
        List<LabResultData> attachedLabList = ownership.retainOwned(DocumentType.LAB, ownerDemographicNo,
                AttachmentOwnershipService.renderableLabsOnly(listedLabs), LabResultData::getSegmentID);
        List<String> labsNotIncluded = ConsultationLabsNotIncluded.describe(
                AttachmentOwnershipService.labsNotRenderable(listedLabs), locale);

        List<EctFormData.PatientForm> attachedFormsList = consultationManager.getAttachedForms(loggedInInfo, Integer.parseInt(requestId), Integer.parseInt(demographicNo));

        List<EFormData> attachedEFormsList = ownership.retainOwned(DocumentType.EFORM, ownerDemographicNo,
                consultationManager.getAttachedEForms(requestId),
                eForm -> eForm.getId() == null ? null : String.valueOf(eForm.getId()));

        ArrayList<HashMap<String, ? extends Object>> attachedHRMDocumentsList = consultationManager.getAttachedHRMDocuments(loggedInInfo, demographicNo, requestId);

        if (attachedDocumentList != null) {
            for (EDoc documentItem : attachedDocumentList) {
                String description = documentItem.getDescription();
                if (StringUtils.isEmpty(description)) {
                    description = documentItem.getFileName();
                }
                documents.add(description);
            }
        }

        if (attachedLabList != null) {
            for (LabResultData labResultData : attachedLabList) {
                documents.add(labResultData.getDisciplineDisplayString());
            }
        }

        if (attachedFormsList != null && !attachedFormsList.isEmpty()) {
            for (EctFormData.PatientForm attachedForm : attachedFormsList) {
                documents.add(attachedForm.formName);
            }
        }

        if (attachedEFormsList != null && !attachedEFormsList.isEmpty()) {
            for (EFormData attachedEForm : attachedEFormsList) {
                documents.add(attachedEForm.getFormName());
            }
        }

        if (attachedHRMDocumentsList != null && !attachedHRMDocumentsList.isEmpty()) {
            for (HashMap<String, ? extends Object> attachedHRMDocument : attachedHRMDocumentsList) {
                documents.add(attachedHRMDocument.get("name") + "");
            }
        }
        return new FaxCoverAttachments(documents, labsNotIncluded,
                ConsultationAttachmentsNotIncluded.describe(consultationManager, loggedInInfo,
                        Integer.parseInt(requestId), attachedDocumentList, attachedEFormsList, attachedFormsList,
                        attachedHRMDocumentsList, locale));
    }
}
