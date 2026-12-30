/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.EformTextOverflowException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import org.springframework.context.annotation.Lazy;

import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.util.EFormBrowserPdfService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApproval;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import org.springframework.transaction.annotation.Transactional;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;

@Service
public class EformDataManagerImpl implements EformDataManager {

    private static final org.apache.logging.log4j.Logger logger =
            io.github.carlos_emr.carlos.utility.MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;

    @Autowired
    EFormDataDao eFormDataDao;

    @Autowired
    DocumentManager documentManager;

    @Autowired
    @Lazy
    private DocumentAttachmentManager documentAttachmentManager;

    @Autowired
    private FormsManager formsManager;


    private final EFormBrowserPdfService eFormBrowserPdfService;

    /**
     * @param securityInfoManager authorization gate for {@code _eform} privilege checks
     * @param eFormBrowserPdfService headless-browser renderer used to produce saved-eForm PDFs
     */
    @Autowired
    public EformDataManagerImpl(SecurityInfoManager securityInfoManager, EFormBrowserPdfService eFormBrowserPdfService) {
        this.securityInfoManager = securityInfoManager;
        this.eFormBrowserPdfService = eFormBrowserPdfService;
    }

    // @Autowired
    // public void setDocumentAttachmentManager(DocumentAttachmentManager documentAttachmentManager) {
    //     this.documentAttachmentManager = documentAttachmentManager;
    // }

    @Override
    @Transactional
    public Integer saveEformData(LoggedInInfo loggedInInfo, EForm eform) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.UPDATE, null)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }

        PatientRecordAccess.require(securityInfoManager, loggedInInfo, eform.getDemographicNo(), "_eform", "w");
        int patient = Integer.parseInt(eform.getDemographicNo());
        eFormDataDao.lockPatientForSave(patient);
        String priorId = eform.getFdid();
        if (priorId != null && !priorId.isBlank() && !"0".equals(priorId)) {
            var prior = eFormDataDao.find(Integer.valueOf(priorId));
            if (prior == null || !Integer.valueOf(patient).equals(prior.getDemographicId())
                    || !java.util.Objects.equals(eform.getFid(), String.valueOf(prior.getFormId()))) {
                throw new SecurityException("Saved eForm does not match patient and template");
            }
        }
        // The chart orders by the save timestamp, then fdid. Assign both under the patient lock.
        EFormData eFormData = EFormUtil.toEFormData(eform);
        eFormDataDao.persist(eFormData);
        Integer formid = eFormData.getId();

        LogAction.addLogStrict(loggedInInfo, LogConst.ADD, "eform", formid.toString(),
                Integer.toString(patient), "Saved eform: " + eform.getFormName());
        return formid;
    }

    public Integer saveEFormWithAttachmentsAsEDoc(LoggedInInfo loggedInInfo, String fdid, String demographicId, Path eFormPDFPath) throws PDFGenerationException {
        EFormData eForm = eFormDataDao.find(Integer.parseInt(fdid));
        if (eForm == null || eForm.getDemographicId() == null) {
            throw new PDFGenerationException("Unable to archive an unknown eForm.");
        }
        String storedDemographicId = String.valueOf(eForm.getDemographicId());
        if (!storedDemographicId.equals(demographicId)) {
            throw new SecurityException("eForm demographic does not match fdid");
        }
        if (!securityInfoManager.hasPrivilege(
                loggedInInfo, "_eform", SecurityInfoManager.UPDATE, storedDemographicId)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }
        EDoc eDoc = ConvertToEdoc.from(eForm, eFormPDFPath);
        eDoc.setCreatorId(loggedInInfo.getLoggedInProviderNo());
        documentManager.moveDocumentToOscarDocuments(loggedInInfo, eDoc.getDocument(), eDoc.getFilePath());
        eDoc.setFilePath(null);
        return documentManager.saveDocument(loggedInInfo, eDoc);
    }

    public EFormData findByFdid(LoggedInInfo loggedInInfo, Integer fdid) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }
        return eFormDataDao.find(fdid);
    }

    /**
     * Renders a saved eForm as a browser-generated PDF in a managed temporary location.
     *
     * @param loggedInInfo current user; must hold demographic-scoped {@code _eform} READ for the
     *        eForm's patient. Also used for audit logging.
     * @param fdid saved eForm data identifier, looked up via {@code eFormDataDao.find(fdid)}
     * @return readable path to an {@code eform-browser-render-*.pdf} file; never {@code null}
     *         (an unreadable result throws instead). Callers are responsible for cleanup.
     * @throws SecurityException {@code missing required sec object (_eform)} when the demographic-scoped
     *         {@code _eform} READ privilege is absent
     * @throws PDFGenerationException when the eForm is not found, the browser render fails (the
     *         renderer's own message is preserved; other runtime failures are wrapped), or the
     *         renderer produces a null / unreadable output file
     */
    public Path createEformPDF(LoggedInInfo loggedInInfo, int fdid) throws PDFGenerationException {
        return createEformPDF(loggedInInfo, fdid, null);
    }

    @Override
    public Path createEformPDF(
            LoggedInInfo loggedInInfo, int fdid, EFormRenderApproval approval) throws PDFGenerationException {
        return createEformPdfWithCompleteness(loggedInInfo, fdid, approval).path();
    }

    @Override
    public EformPdfRender createEformPdfWithCompleteness(
            LoggedInInfo loggedInInfo, int fdid, EFormRenderApproval approval) throws PDFGenerationException {
        EFormData eformData = eFormDataDao.find(fdid);
        if (eformData == null) {
            logger.warn("EForm PDF generation failed: no saved eForm found for fdid={}", fdid);
            throw new PDFGenerationException("EForm PDF generation failed because the eForm was not found.");
        }

        String demographicId = eformData.getDemographicId() == null ? null : String.valueOf(eformData.getDemographicId());
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demographicId)) {
            throw new SecurityException("missing required sec object (_eform)");
        }

        logger.debug("Generating eForm PDF via browser renderer: fdid={}", fdid);
        Path path;
        EFormRenderCompletenessReport completeness;
        java.util.List<String> severeConsoleDetails;
        try {
            // The caller owns cleanup of the returned renderer output.
            EFormBrowserPdfService.RenderedEformPdf rendered =
                    eFormBrowserPdfService.renderSavedEformPdf(loggedInInfo, fdid, approval);
            path = rendered.path();
            completeness = rendered.completeness();
            severeConsoleDetails = rendered.severeConsoleDetails();
        } catch (EformContentUnavailableException | EformTextOverflowException e) {
            throw e;
        } catch (PDFGenerationException e) {
            // The renderer owns detailed diagnostics. Its message can contain page-generated text,
            // URLs, or paths, so callers receive a stable message with no original cause chain.
            // Retryable transient failures (renderer at capacity, render never started) are
            // recognized structurally via isRetryable() rather than by matching the renderer's
            // message text, which is free to be reworded without keeping this guard in sync.
            if (e.isRetryable()) {
                throw new PDFGenerationException(e.getMessage(), true);
            }
            logger.warn("EForm PDF generation failed during browser rendering");
            throw new PDFGenerationException("EForm PDF generation failed during browser rendering.");
        } catch (RuntimeException e) {
            // Only genuinely-unexpected non-renderer errors (NPE/Spring/etc.) reach here — the renderer
            // de-chains WebDriver exceptions internally, so this carries no PHI; keep the stack for triage.
            logger.error("EForm PDF generation errored during browser rendering: fdid={} type={}", fdid, e.getClass().getName(), e);
            throw new PDFGenerationException("EForm PDF generation failed during browser rendering.", e);
        }

        if (Files.isReadable(path)) {
            logger.debug("EForm PDF generation succeeded: fdid={}", fdid);
            LogAction.addLogSynchronous(loggedInInfo, "EformDataManager.saveEformDataAsPDF", "Document saved at " + path.toString());
        } else {
            LogAction.addLogSynchronous(loggedInInfo, "EformDataManager.saveEformDataAsPDF", "Document failed to save for eform id " + fdid);
            throw new PDFGenerationException("EForm PDF generation produced an unreadable temporary file.");
        }

        return new EformPdfRender(path, completeness, Map.of(fdid, completeness), severeConsoleDetails);
    }


    /**
     * Get all current eForms by demographic number but do not include the HTML data.
     * This is a good method for getting just the list and status of eForms. It's a little lighter on the database.
     * <p>
     * Returns a map - not an entity
     */
    public List<Map<String, Object>> findCurrentByDemographicIdNoData(LoggedInInfo loggedInInfo, Integer demographicId) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }

        List<Map<String, Object>> results = eFormDataDao.findByDemographicIdCurrentNoData(demographicId, Boolean.TRUE);

        if (results != null && results.size() > 0) {
            LogAction.addLogSynchronous(loggedInInfo, "FormsManager.findCurrentByDemographicIdNoData", "demo" + demographicId);
        }

        return results;
    }

    public ArrayList<HashMap<String, ? extends Object>> getHRMDocumentsAttachedToEForm(LoggedInInfo loggedInInfo, String fdid, String demographicId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demographicId)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }

        List<String> attachedHRMDocumentIds = documentAttachmentManager.getEFormAttachments(loggedInInfo, Integer.parseInt(fdid), DocumentType.HRM, Integer.parseInt(demographicId));
        // Do not enumerate the patient's full HRM history merely to filter it down to an empty
        // attachment set. Fax preparation calls this for every eForm packet, and most packets have
        // no HRM attachments at all.
        if (attachedHRMDocumentIds.isEmpty()) {
            return new ArrayList<>();
        }
        ArrayList<HashMap<String, ? extends Object>> allHRMDocuments = HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, demographicId, false);
        ArrayList<HashMap<String, ? extends Object>> filteredHRMDocuments = new ArrayList<>(attachedHRMDocumentIds.size());
        for (String hrmId : attachedHRMDocumentIds) {
            for (HashMap<String, ? extends Object> hrmDocument : allHRMDocuments) {
                if (Integer.parseInt(hrmId) == (Integer) hrmDocument.get("id")) {
                    filteredHRMDocuments.add(hrmDocument);
                }
            }
        }
        //return the subset of listHRMDocuments that is attached
        return filteredHRMDocuments;
    }

    @Override
    public List<EctFormData.PatientForm> getFormsAttachedToEForm(LoggedInInfo loggedInInfo, String fdid, String demographicId) {
        try {
            return resolveFormsForPdf(loggedInInfo, fdid, demographicId);
        } catch (PDFGenerationException failure) {
            throw new IllegalStateException("Cannot resolve all attached encounter forms.", failure);
        }
    }

    @Override
    public List<EctFormData.PatientForm> resolveFormsForPdf(LoggedInInfo loggedInInfo, String fdid, String demographicId)
            throws PDFGenerationException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demographicId)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }

        List<String> attachedForms = documentAttachmentManager.getEFormAttachments(loggedInInfo, Integer.parseInt(fdid), DocumentType.FORM, Integer.parseInt(demographicId));
        // As with HRMs, avoid loading every encounter form when this eForm has none attached.
        if (attachedForms.isEmpty()) {
            return List.of();
        }
        // The picker can lose a form when a package stops providing its attachment report.
        // Stored links carry only a number, which can also occur in two different sources.
        Map<String, List<EctFormData.PatientForm>> byId;
        try {
            byId = formsManager.getEncounterFormsbyDemographicNumber(loggedInInfo, Integer.parseInt(demographicId), true, true)
                    .stream().collect(Collectors.groupingBy(EctFormData.PatientForm::getFormId));
        } catch (HistoryUnavailable unavailable) {
            throw new PDFGenerationException("Cannot prepare the eForm PDF because the attached form history is unavailable.", unavailable);
        }
        List<EctFormData.PatientForm> filteredForms = new ArrayList<>(attachedForms.size());
        for (String formId : attachedForms) {
            List<EctFormData.PatientForm> matches = byId.getOrDefault(formId, List.of());
            if (matches.size() != 1) {
                throw new PDFGenerationException("Cannot prepare the eForm PDF because an attached form is missing or ambiguous.");
            }
            filteredForms.add(matches.getFirst());
        }
        return filteredForms;
    }

    @Transactional
    public void removeEFormData(LoggedInInfo loggedInInfo, int fdid, int expectedPatient) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.DELETE, null)) {
            throw new SecurityException("missing required sec object (_eform)");
        }
        EFormData eFormData = eFormDataDao.lockForAttachmentSync(fdid);
        if (eFormData == null || !Integer.valueOf(expectedPatient).equals(eFormData.getDemographicId())) {
            throw new SecurityException("Saved eForm patient changed");
        }
        io.github.carlos_emr.carlos.utility.PatientRecordAccess.require(securityInfoManager, loggedInInfo,
                Integer.toString(expectedPatient), "_eform", SecurityInfoManager.DELETE);
        eFormData.setCurrent(false);
        eFormDataDao.merge(eFormData);
    }
}
