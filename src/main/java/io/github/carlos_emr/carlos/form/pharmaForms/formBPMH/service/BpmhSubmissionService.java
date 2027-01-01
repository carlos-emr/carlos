/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 * <p>
 * Modifications by CARLOS Contributors, 2027: extracted serializable review and history
 * persistence out of BpmhFormRetrieveController into a stateless transactional service.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.FormBPMHDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.Icd9SynonymDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business.BpmhForm2Handler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Claim;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs BPMH review reloads and snapshot saves inside a serializable transaction so concurrent
 * medication or indication changes cannot slip between review verification and persistence.
 *
 * @since 2027-01-01
 */
@Service
public class BpmhSubmissionService {

    private final SecurityInfoManager securityInfoManager;
    private final TransactionTemplate reviewTransaction;
    private final DemographicDao demographicDao;
    private final AllergyDao allergyDao;
    private final DemographicCustDao demographicCustDao;
    private final DrugDao drugDao;
    private final DrugReasonDao drugReasonDao;
    private final ProviderDao providerDao;
    private final Icd9Dao icd9Dao;
    private final Icd9SynonymDao dxCodeTranslationsDao;
    private final FormBPMHDao formBPMHDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final ContactSpecialtyDao specialtyDao;
    private final ProfessionalContactDao proContactDao;
    private final DemographicContactDao demographicContactDao;
    private final OriginalFormTable originalFormTable;
    private final CdsImportPreparationDao cdsImportPreparationDao;
    private final CdsImportConfigurationService cdsImportConfigurationService;

    /**
     * Outcome of attempting to validate and persist a reviewed BPMH snapshot.
     */
    public sealed interface SubmitResult permits SubmitResult.Saved, SubmitResult.ReviewChanged,
            SubmitResult.HistoryTooLarge, SubmitResult.MissingProvider, SubmitResult.InvalidReportedMedication {

        /**
         * The snapshot was persisted with {@code historyId}.
         *
         * @param historyId int generated {@code formBPMH} identifier
         */
        record Saved(int historyId) implements SubmitResult { }

        /**
         * The chart changed since the review token was issued.
         *
         * @param bean BpmhForm2Bean populated bean showing the current chart and preserved draft text
         */
        record ReviewChanged(BpmhForm2Bean bean) implements SubmitResult { }

        /**
         * The serialized snapshot exceeded database column capacity.
         *
         * @param bean BpmhForm2Bean populated bean preserving the clinician's draft
         */
        record HistoryTooLarge(BpmhForm2Bean bean) implements SubmitResult { }

        /**
         * The submitting provider could not be identified for the snapshot.
         *
         * @param bean BpmhForm2Bean populated bean preserving the clinician's draft
         */
        record MissingProvider(BpmhForm2Bean bean) implements SubmitResult { }

        /**
         * At least one patient-reported medication row had a blank medication name.
         *
         * @param bean BpmhForm2Bean populated bean preserving the clinician's draft
         */
        record InvalidReportedMedication(BpmhForm2Bean bean) implements SubmitResult { }
    }

    /**
     * Outcome of re-reading the chart to redisplay an unsaved BPMH draft.
     */
    public sealed interface RefreshResult permits RefreshResult.Refreshed, RefreshResult.ReviewChanged,
            RefreshResult.InvalidReportedMedication {

        /**
         * The chart matched the draft's review token and no reported row name was blank.
         *
         * @param bean BpmhForm2Bean refreshed bean ready for redisplay
         */
        record Refreshed(BpmhForm2Bean bean) implements RefreshResult { }

        /**
         * The chart changed relative to the draft's review token.
         *
         * @param bean BpmhForm2Bean bean showing the updated chart and preserved draft text
         */
        record ReviewChanged(BpmhForm2Bean bean) implements RefreshResult { }

        /**
         * At least one patient-reported medication row had a blank medication name.
         *
         * @param bean BpmhForm2Bean bean preserving the clinician's draft
         */
        record InvalidReportedMedication(BpmhForm2Bean bean) implements RefreshResult { }
    }

    /**
     * Creates the service with a serializable {@link TransactionTemplate} and the collaborators
     * passed to each per-request {@link BpmhForm2Handler}.
     *
     * @param securityInfoManager           SecurityInfoManager used to re-check patient privileges inside the transaction
     * @param platformTransactionManager    PlatformTransactionManager backing the serializable review transaction
     * @param demographicDao                DemographicDao loading patient demographics
     * @param allergyDao                    AllergyDao loading active allergies
     * @param demographicCustDao            DemographicCustDao loading family doctor fallback notes
     * @param drugDao                       DrugDao loading medications and renewal history
     * @param drugReasonDao                 DrugReasonDao loading drug indications
     * @param providerDao                   ProviderDao loading provider details
     * @param icd9Dao                       Icd9Dao loading ICD-9 descriptions
     * @param dxCodeTranslationsDao         Icd9SynonymDao loading patient-friendly ICD-9 translations
     * @param formBPMHDao                   FormBPMHDao loading and persisting BPMH snapshots
     * @param professionalSpecialistDao     ProfessionalSpecialistDao loading specialist family doctors
     * @param specialtyDao                  ContactSpecialtyDao resolving numeric contact roles
     * @param proContactDao                 ProfessionalContactDao loading professional contact family doctors
     * @param demographicContactDao         DemographicContactDao loading patient professional contacts
     * @param originalFormTable             OriginalFormTable guarding legacy table writes
     * @param cdsImportPreparationDao       CdsImportPreparationDao reading sealed CDS medication receipts
     * @param cdsImportConfigurationService CdsImportConfigurationService supplying baseline verification keys
     */
    public BpmhSubmissionService(
            SecurityInfoManager securityInfoManager,
            PlatformTransactionManager platformTransactionManager,
            DemographicDao demographicDao,
            AllergyDao allergyDao,
            DemographicCustDao demographicCustDao,
            DrugDao drugDao,
            DrugReasonDao drugReasonDao,
            ProviderDao providerDao,
            Icd9Dao icd9Dao,
            Icd9SynonymDao dxCodeTranslationsDao,
            FormBPMHDao formBPMHDao,
            ProfessionalSpecialistDao professionalSpecialistDao,
            ContactSpecialtyDao specialtyDao,
            ProfessionalContactDao proContactDao,
            DemographicContactDao demographicContactDao,
            OriginalFormTable originalFormTable,
            CdsImportPreparationDao cdsImportPreparationDao,
            CdsImportConfigurationService cdsImportConfigurationService) {
        this.securityInfoManager = securityInfoManager;
        this.reviewTransaction = new TransactionTemplate(platformTransactionManager);
        // MariaDB serializable reads hold the patient medication and indication
        // ranges through snapshot persistence, including inserts into either range.
        this.reviewTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_SERIALIZABLE);
        this.demographicDao = demographicDao;
        this.allergyDao = allergyDao;
        this.demographicCustDao = demographicCustDao;
        this.drugDao = drugDao;
        this.drugReasonDao = drugReasonDao;
        this.providerDao = providerDao;
        this.icd9Dao = icd9Dao;
        this.dxCodeTranslationsDao = dxCodeTranslationsDao;
        this.formBPMHDao = formBPMHDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.specialtyDao = specialtyDao;
        this.proContactDao = proContactDao;
        this.demographicContactDao = demographicContactDao;
        this.originalFormTable = originalFormTable;
        this.cdsImportPreparationDao = cdsImportPreparationDao;
        this.cdsImportConfigurationService = cdsImportConfigurationService;
    }

    /**
     * Builds a per-request form handler; a seam so unit tests can stand in for its data-access lookups.
     *
     * @param bean BpmhForm2Bean initial form bean passed to the handler
     * @return BpmhForm2Handler new handler instance bound to {@code bean}
     */
    public BpmhForm2Handler newHandler(BpmhForm2Bean bean) {
        return new BpmhForm2Handler(
                bean,
                demographicDao,
                allergyDao,
                demographicCustDao,
                drugDao,
                drugReasonDao,
                providerDao,
                icd9Dao,
                dxCodeTranslationsDao,
                formBPMHDao,
                professionalSpecialistDao,
                specialtyDao,
                proContactDao,
                demographicContactDao,
                originalFormTable,
                cdsImportPreparationDao,
                cdsImportConfigurationService);
    }

    /**
     * Verifies the review token, prepares the immutable snapshot, marks storage started on {@code claim},
     * and persists the history inside a single serializable transaction.
     *
     * @param postedForm BpmhForm2Bean editable values read from the request
     * @param loggedInInfo LoggedInInfo current signed-in session context
     * @param patient int verified patient demographic number
     * @param claim Claim active submission-guard claim whose storage-start mark is set immediately before persist
     * @param stage String[] single-element stage tracker updated for failure logging ({@code "prepare"} / {@code "save"})
     * @return SubmitResult saved history identifier or domain outcome carrying the per-request bean
     * @throws SecurityException if read or write privileges for the patient are missing inside the transaction
     * @throws IllegalStateException if {@code savePreparedHistory} returns null or a non-positive id
     */
    public SubmitResult submitSnapshot(BpmhForm2Bean postedForm, LoggedInInfo loggedInInfo, int patient,
            Claim claim, String[] stage) {
        BpmhForm2Handler[] currentHolder = new BpmhForm2Handler[1];
        try {
            int historyId = inReviewTransaction(() -> {
                stage[0] = "prepare";
                BpmhForm2Handler current = prepareForm(postedForm, loggedInInfo, patient, currentHolder);
                requireFormWrite(loggedInInfo, patient);
                var snapshot = current.prepareHistory();
                stage[0] = "save";
                claim.storageStarted();
                Integer savedId = current.savePreparedHistory(snapshot);
                if (savedId == null || savedId <= 0) {
                    throw new IllegalStateException("BPMH history was not saved");
                }
                return savedId;
            });
            return new SubmitResult.Saved(historyId);
        } catch (ReviewChanged _) {
            return new SubmitResult.ReviewChanged(currentHolder[0].getBpmhFormBean());
        } catch (BpmhForm2Handler.HistoryCapacityExceeded _) {
            return new SubmitResult.HistoryTooLarge(currentHolder[0].getBpmhFormBean());
        } catch (BpmhForm2Handler.MissingHistoryProvider _) {
            return new SubmitResult.MissingProvider(currentHolder[0].getBpmhFormBean());
        } catch (InvalidReportedMedication _) {
            return new SubmitResult.InvalidReportedMedication(currentHolder[0].getBpmhFormBean());
        }
    }

    /**
     * Re-reads the patient's chart inside a serializable transaction to redisplay an unsaved draft.
     *
     * @param postedForm BpmhForm2Bean editable values read from the request
     * @param loggedInInfo LoggedInInfo current signed-in session context
     * @param patient int verified patient demographic number
     * @return RefreshResult refreshed bean or conflict/validation outcome carrying the per-request bean
     * @throws SecurityException if read privileges for the patient are missing inside the transaction
     */
    public RefreshResult refreshDraft(BpmhForm2Bean postedForm, LoggedInInfo loggedInInfo, int patient) {
        BpmhForm2Handler[] currentHolder = new BpmhForm2Handler[1];
        try {
            BpmhForm2Handler refreshed = inReviewTransaction(
                    () -> prepareForm(postedForm, loggedInInfo, patient, currentHolder));
            return new RefreshResult.Refreshed(refreshed.getBpmhFormBean());
        } catch (ReviewChanged _) {
            return new RefreshResult.ReviewChanged(currentHolder[0].getBpmhFormBean());
        } catch (InvalidReportedMedication _) {
            return new RefreshResult.InvalidReportedMedication(currentHolder[0].getBpmhFormBean());
        }
    }

    /**
     * Checks both {@code _demographic} and {@code _form} read privileges on the requested patient.
     * Each refusal names the missing object so administrators can grant the right privilege.
     *
     * @param loggedInInfo LoggedInInfo current signed-in session context
     * @param patient int requested patient demographic number
     * @throws SecurityException if either read privilege is missing
     */
    public void requirePatientRead(LoggedInInfo loggedInInfo, int patient) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", patient)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", patient)) {
            throw new SecurityException("missing required sec object (_form)");
        }
    }

    /**
     * Checks {@code _form} write privilege on the requested patient.
     *
     * @param loggedInInfo LoggedInInfo current signed-in session context
     * @param patient int requested patient demographic number
     * @throws SecurityException if form write privilege is missing
     */
    public void requireFormWrite(LoggedInInfo loggedInInfo, int patient) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "w", patient)) {
            throw new SecurityException("missing required sec object (_form)");
        }
    }

    /**
     * Extracts only the editable fields carried by a submitted BPMH draft: patient and form id,
     * note, confirmation checkbox, and each medication row's identifiers and editable text.
     * Everything else on the form is populated from the patient's chart by {@link BpmhForm2Handler}.
     *
     * @param posted BpmhForm2Bean submitted draft bean (may be {@code null})
     * @return BpmhForm2Bean copy containing only editable fields
     */
    public static BpmhForm2Bean editableFields(BpmhForm2Bean posted) {
        BpmhForm2Bean editable = new BpmhForm2Bean();
        if (posted == null) {
            return editable;
        }
        editable.setDemographicNo(posted.getDemographicNo());
        editable.setFormId(posted.getFormId());
        editable.setNote(posted.getNote());
        editable.setConfirm(posted.isConfirm());
        List<BpmhDrug> rows = new ArrayList<>();
        editable.setDrugs(rows);
        if (posted.getDrugs() != null) {
            for (BpmhDrug postedRow : posted.getDrugs()) {
                if (postedRow == null) {
                    continue;
                }
                BpmhDrug row = new BpmhDrug();
                row.setInstruction(postedRow.getInstruction());
                row.setPatientReportedUse(postedRow.getPatientReportedUse());
                if (StringUtils.isNotBlank(postedRow.getId())) {
                    row.setId(postedRow.getId());
                    row.setReviewedVersion(postedRow.getReviewedVersion());
                } else if (postedRow.getReportedMedication() != null
                        || StringUtils.isNotBlank(postedRow.getPatientReportedUse())
                        || StringUtils.isNotBlank(postedRow.getInstruction())) {
                    row.setReportedMedication(postedRow.getReportedMedication());
                } else {
                    continue;
                }
                rows.add(row);
            }
        }
        return editable;
    }

    /**
     * Runs {@code action} inside the serializable review transaction. Protected as a test seam.
     *
     * @param action Supplier<T> transactional work to execute
     * @param <T> return type of {@code action}
     * @return T result returned by {@code action}
     */
    protected <T> T inReviewTransaction(Supplier<T> action) {
        return reviewTransaction.execute(status -> action.get());
    }

    private BpmhForm2Handler prepareForm(BpmhForm2Bean postedForm, LoggedInInfo loggedInInfo, int demographicNo,
            BpmhForm2Handler[] currentHolder) {
        BpmhForm2Handler handler = newHandler(editableFields(postedForm));
        currentHolder[0] = handler;
        handler.setDemographicNo(demographicNo);
        requirePatientRead(loggedInInfo, demographicNo);
        handler.populateFormBean();
        var reviewed = handler.getBpmhFormBean();
        reviewed.setProvider(loggedInInfo.getLoggedInProvider());
        reviewed.setFormId("0");
        String submittedToken = postedForm == null ? null : postedForm.getReviewToken();
        if (submittedToken == null || !Objects.equals(submittedToken, reviewed.getReviewToken())
                || !reviewed.getRemovedReviewRows().isEmpty()
                || reviewed.getDrugs() != null && reviewed.getDrugs().stream().anyMatch(BpmhDrug::isReviewChanged)) {
            throw new ReviewChanged();
        }
        if (hasBlankReportedMedication(reviewed)) {
            throw new InvalidReportedMedication();
        }
        Date now = new Date();
        reviewed.setFormDate(now);
        reviewed.setEditDate(now);
        return handler;
    }

    private static boolean hasBlankReportedMedication(BpmhForm2Bean bean) {
        if (bean == null || bean.getDrugs() == null) {
            return false;
        }
        for (BpmhDrug row : bean.getDrugs()) {
            if (row != null && StringUtils.isBlank(row.getId()) && StringUtils.isBlank(row.getReportedMedication())) {
                return true;
            }
        }
        return false;
    }

    private static final class ReviewChanged extends RuntimeException { }

    private static final class InvalidReportedMedication extends RuntimeException { }
}
