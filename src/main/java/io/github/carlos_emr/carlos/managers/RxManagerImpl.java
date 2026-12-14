/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications made by CARLOS Contributors in 2026: preserve imported clinical uncertainty.
 */

package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.prescript.util.DrugStrength;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import org.apache.commons.lang3.time.DateUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LogSafe;

import io.github.carlos_emr.carlos.commn.dao.CtlSpecialInstructionsDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.commn.model.Favorite;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.RxStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.demographic.data.RxInformation;

import java.util.*;


/**
 * Manager class to access data regarding prescriptions.
 */
@Service
public class RxManagerImpl implements RxManager {

    private static Logger logger = MiscUtils.getLogger();
    private static final Set<String> DISCONTINUATION_REASONS = Set.of(Drug.ADVERSE_REACTION, Drug.ALLERGY,
            Drug.DISCONTINUED_BY_ANOTHER_PHYSICIAN, Drug.DRUG_INTERACTION, Drug.COST, Drug.DELETED,
            Drug.INCREASED_RISK_BENEFIT_RATIO, Drug.NEW_SCIENTIFIC_EVIDENCE, Drug.INEFFECTIVE_TREATMENT,
            Drug.NO_LONGER_NECESSARY, Drug.SIMPLIFYING_TREATMENT, Drug.PATIENT_REQUEST, Drug.PRESCRIBING_ERROR,
            Drug.UNKNOWN, Drug.OTHER);

    @Autowired
    protected SecurityInfoManager securityInfoManager;

    @Autowired
    protected PrescriptionManager prescriptionManager;

    @Autowired
    protected DrugDao drugDao;

    @Autowired
    protected FavoriteDao favoriteDao;

    @Autowired
    private CtlSpecialInstructionsDao ctlSpecialInstructionsDao;

    /**
     * Gets drugs for the given demographic that are marked as current.
     *
     * @param info          details regarding the current user
     * @param demographicNo the demographic to get current drugs for.
     * @param status        the status to filter on the meds, one of {ALL, CURRENT, ARCHIVED}
     * @return a list of the drugs that are marked as current in the demographics record.
     * @throws UnsupportedOperationException when a status that is not supported is requested.
     */
    @Override
    public List<Drug> getDrugs(LoggedInInfo info, int demographicNo, String status)
            throws UnsupportedOperationException {

        if (status == null) throw new UnsupportedOperationException("Missing drug status");
        RxStatus rxStatus;
        try {
            rxStatus = RxStatus.valueOf(status.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new UnsupportedOperationException("Unknown drug status: " + status, invalid);
        }
        return getDrugs(info, demographicNo, rxStatus);
    }

    @Override
    public List<Drug> getDrugs(LoggedInInfo info, int demographicNo, RxStatus status) {

        LogAction.addLogSynchronous(info, "RxManager.getDrugs", "demographicNo=" + demographicNo + " status=" + status);

        // Access control check.
        readCheck(info, demographicNo);

        List<Drug> drugs;

        // find drugs from the DAO based on status.
        switch (status) {
            case ALL:
                drugs = drugDao.findByDemographicId(demographicNo);
                break;
            case ARCHIVED:
                drugs = drugDao.findByDemographicId(demographicNo, true);
                break;
            case CURRENT:
                drugs = drugDao.findByDemographicId(demographicNo, false);
                break;
            case LONGTERM:
                drugs = drugDao.findLongTermDrugsByDemographic(demographicNo);
                break;
            default:
                drugs = Collections.emptyList();
                break;
        }

        return drugs;
    }


    /**
     * Get drug by id,  User is checked to make sure they have permissions to view drug by checking the patient it was prescribed too.
     *
     * @param info   details regarding the current user
     * @param drugId id of the drug to retreive
     * @return drug
     * @throws UnsupportedOperationException when a drug is not found.
     */
    @Override
    public Drug getDrug(LoggedInInfo info, int drugId) throws UnsupportedOperationException {

        Drug drug = drugDao.find(drugId);

        if (drug == null) {
            throw new RxManager.DrugNotFound();
        }
        //(LoggedInInfo loggedInInfo, String action, String content, String contentId, String demographicNo, String data)
        LogAction.addLog(info, "RxManager.getDrug", "drugs", "" + drugId, "" + drug.getDemographicId(), "Retrieved prescription");

        // Access control check.
        readCheck(info, drug.getDemographicId());


        return drug;
    }

    /**
     * Get a list of formatted medications the demographic has prescribed and are active. The returned list contains the drug's special field, or if one doesn't exist, the medication's name.
     *
     * @param loggedInInfo  Current user's logged in info
     * @param demographicNo The demographic number to get the medications for
     * @return List of medication information from the medication's special field
     */
    public List<String> getCurrentSingleLineMedications(LoggedInInfo loggedInInfo, int demographicNo) {
        List<String> singleLineMedications = new ArrayList<>();
        // List<Drug> medications = getDrugs(loggedInInfo, demographicNo, CURRENT);

        // for (Drug medication : medications) {
        //     if(medication.isCurrent() || (medication.isLongTerm() && !medication.isArchived())) {
        //         String prescription = medication.getSpecial();

        //         if (StringUtils.isNotEmpty(prescription)) {
        //             prescription = prescription.replace("\n", " ").replace("\r", " ");
        //             singleLineMedications.add(WordUtils.capitalizeFully(prescription));
        //         } else {
        //             singleLineMedications.add(medication.getDrugName());
        //         }
        //     }
        // }

        RxInformation rxInformation = new RxInformation();
        String[] medications = rxInformation.getCurrentMedication(String.valueOf(demographicNo)).split("\\n");
        for (String medication : medications) {
            singleLineMedications.add(medication);
        }

        return singleLineMedications;
    }

    /**
     * Adds a new drug to the database.
     *
     * @param info information regarding the logged in user.
     * @param d    the drug object to add to the database.
     * @return the drug object that was added.
     */
    @Override
    public Drug addDrug(LoggedInInfo info, Drug d) {
        return addDrug(info, d, null);
    }

    private Drug addDrug(LoggedInInfo info, Drug d, Drug source) {

        // Will throw an exception if access is denied.
        if (d == null || d.getDemographicId() == null) throw new IllegalArgumentException("A prescription patient is required");
        this.writeCheck(info, d.getDemographicId());

        if (source == null) d.validateRestStrengthEcho();
        d.requireValidRestDoseRange(source);
        PrescriptionDispensingFooter.requireConsistentDispensing(d.getSpecial(), d.getQuantity(), d.getUnitName(), d.getRepeat());

        // Have to set ID to null so that database
        // can auto-generate one for this drug.
        d.setId(null);
        d.setRowVersion(null);

        if (!this.drugDao.addNewDrug(d)) return null;
        LogAction.addLogSynchronous(info, "RxManager.addDrug", "providerNo=" + info.getLoggedInProviderNo()
                + " drugId=" + d.getId() + " demographicNo=" + d.getDemographicId());
        return d;

    }

    /**
     * Updates the a drug, d, that is passed in the database.
     * The update is completed by making a "new" entry for the updated
     * version of the drug and then setting the "old" version to archived.
     * This is done so that:
     * a) audit trail is maintained;
     * b) database state will remain workable for legacy versions.
     *
     * @param info information regarding the user making the request.
     * @param d    the drug to replace the old version with.
     * @return a drug object representing the new version, null otherwise.
     */
    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public Drug updateDrug(LoggedInInfo info, Drug d) {

        // Will throw an exception if access is denied.
        if (d == null || d.getDemographicId() == null) throw new IllegalArgumentException("A prescription patient is required");
        this.writeCheck(info, d.getDemographicId());

        if (d.getId() == null) {
            return null;
        }

        Drug old = this.drugDao.find(d.getId());

        if (old == null) {
            return null;
        }

        checkReplacementSource(d, old);
        CdsMedicationCompatibilityException.requireLegacyCompatible(d);
        var dispensing = CdsImportedDispenseUnitResolver.resolveWithHistory(List.of(old), drugDao::findByDemographicId);
        checkReplacementDispensing(d, old, dispensing);
        restoreOmittedImportedDates(d, old);
        d.prepareForReplacement(old, dispensing.state(old).effectiveUnit(old));
        return writeReplacement(info, d, old);
    }

    private static void checkReplacementSource(Drug d, Drug old) {
        // Cross-patient guard: 'old' is loaded by primary key alone, so a caller authorized for their
        // own patient could pass another patient's drugId and have that drug archived below. Reject when
        // the loaded drug does not belong to the demographic being updated — the same check discontinue()
        // and archiveDrug() already perform. Objects.equals (not !=) because getDemographicId() is a
        // nullable Integer and != would compare references. Done before addDrug() so a rejected request
        // never creates a replacement drug.
        if (!java.util.Objects.equals(old.getDemographicId(), d.getDemographicId())) {
            // Preserve the explicit authorization refusal. Existing IDs are update intents;
            // prescribe() aborts and rolls back rather than treating a failed update as an insert.
            logger.info("Drug demographic ({}) does not match input demographic ({}), update denied.",
                    LogSafe.sanitize(String.valueOf(old.getDemographicId())),
                    LogSafe.sanitize(String.valueOf(d.getDemographicId()))); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            throw new AccessDeniedException("_rx", "w", String.valueOf(d.getDemographicId()));
        }

        if (old.isArchived() || (d.getRowVersion() != null && !Objects.equals(d.getRowVersion(), old.getRowVersion()))) {
            throw new RxSourceVersionValidator.Conflict();
        }

        // Re-read the chart's uncertainty and authority on every detailed replacement.
        if (!d.hasDetailedRestOrder()) CdsMedicationCompatibilityException.requireLegacyCompatible(old);
    }

    private static void checkReplacementDispensing(Drug replacement, Drug source, CdsImportedDispenseUnitResolver evidence) {
        if (source.getCdsCurrentness() != null) {
            new RxPrescriptionData().toPrescription(source, source.getDemographicId(), evidence).requireSafeImportedRenewal();
        }
        if (!replacement.hasSameProduct(source)) return;
        var state = evidence.state(source);
        state.requireSafeRenewal();
        if (state == CdsImportedDispenseUnitResolver.State.HISTORICAL_DOSE_COPY) {
            // Legacy field preservation would put the old dose unit back on the replacement quantity.
            if (!replacement.hasDetailedRestOrder()) throw new CdsMedicationCompatibilityException();
            if (DrugStrength.sameIdentityText(replacement.getUnitName(), source.getUnitName())) {
                throw PrescriptionDispensingFooter.ConflictingInstructionsException.unconfirmedUnit();
            }
        }
    }

    private static void requireImportedRenewalEndDate(Drug replacement, Drug source) {
        // Older clients may omit the renewal prompt. With both issue dates supplied,
        // restore an omitted end only when the imported row covers the submitted start.
        if (source.getCdsCurrentness() == null || !replacement.hasDetailedRestOrder()
                || replacement.getWrittenDate() == null || replacement.getRxDate() == null || replacement.getEndDate() != null) {
            return;
        }
        if (source.getEndDate() == null
                || DateUtils.truncatedCompareTo(source.getEndDate(), replacement.getRxDate(), Calendar.DATE) < 0) {
            throw PrescriptionWriteException.missingRenewalEndDate();
        }
    }

    private static boolean restoreOmittedImportedDates(Drug replacement, Drug source) {
        requireImportedRenewalEndDate(replacement, source);
        if (source.getCdsCurrentness() == null || !replacement.hasDetailedRestOrder() || !replacement.hasSameProduct(source)) {
            return false;
        }
        // Detailed imported history omits these dates. Keep each anchor the client leaves out.
        if (replacement.getRxDate() == null) {
            replacement.setRxDate(source.getRxDate());
            replacement.setStartDateUnknown(source.getStartDateUnknown());
        }
        if (replacement.getWrittenDate() == null) replacement.setWrittenDate(source.getWrittenDate());
        if (replacement.getEndDate() == null) replacement.setEndDate(source.getEndDate());
        return true;
    }

    private Drug writeReplacement(LoggedInInfo info, Drug d, Drug old) {

        // Attempt to add the new drug first, if this fails
        // the don't try to update the old drug to archived.

        Drug temp = this.addDrug(info, d, old);

        if (temp == null) {
            return null;
        }

        if (temp.hasSameProduct(old)) {
            drugDao.copyVersionDetails(old.getId(), temp.getId(), sameMedicationDate(old.getWrittenDate(), temp.getWrittenDate()),
                    sameMedicationDate(old.getRxDate(), temp.getRxDate()));
        }
        // The legacy Rx UI uses this reason to identify a replaced prescription. The archive time
        // is the replacement's own creation time: CDS renewal history pairs the two by second,
        // and a second clock reading here can straddle a second boundary (#6480). The merge
        // below still stamps lastUpdateDate with the real write time.
        old.archive(Drug.REPRESCRIBED, temp.getCreateDate() != null ? temp.getCreateDate() : new Date());

        // Push changes on old drug into database.
        this.drugDao.merge(old);

        LogAction.addLogSynchronous(info, "RxManager.updateDrug", "providerNo=" +
                info.getLoggedInProviderNo()
                + " drugId=" + temp.getId() + " sourceDrugId=" + old.getId()
                + " demographicNo=" + d.getDemographicId());

        return temp;
    }

    /** Native prescription dates have SQL DATE precision. REST inputs may include a time on that day. */
    private static boolean sameMedicationDate(Date stored, Date replacement) {
        if (stored == null || replacement == null) return stored == replacement;
        return DateUtils.isSameDay(stored, replacement);
    }

    /**
     * Updates a drug entry in the database to be "discontinued", this entails:
     * a) marking the entry as archived;
     * b) setting a reason for archiving;
     * c) setting the archive date.
     *
     * @param info          information for the logged in user
     * @param drugId        the id of the drug to discontinue
     * @param demographicId the demographic for the drug to discontinue
     * @param reason        a word/phrase that describes why the drug is being discontinued, one of:
     *                      {"adverseReaction","allergy","discontinuedByAnotherPhysician",
     *                      "increasedRiskBenefitRatio", "newScientificEvidence", "noLongerNecessary"
     *                      "ineffectiveTreatment", "other", "cost", "drugInteraction",
     *                      "patientRequest", "unknown", "deleted", "simplifyingTreatment"}
     * @return true if the drug was successfully discontinued, false otherwise.
     * @throws UnsupportedOperationException if the reason for discontinuing the drug is not recognized.
     */
    @Override
    public boolean discontinue(LoggedInInfo info, int drugId, int demographicId, String reason) {

        // Check that this user is allowed to write to the demographic's
        // prescribing information.
        this.writeCheck(info, demographicId);

        Drug d = this.drugDao.find(drugId);

        if (d == null) { //make sure we have a drug to operate on.

            logger.info("No drug with drugId: {} found, failed to discontinue.", LogSafe.sanitize(String.valueOf(drugId))); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

            return false;

        } else if (!java.util.Objects.equals(d.getDemographicId(), demographicId)) {
            logger.info("Discontinuation refused because the prescription does not belong to the requested patient.");
            return false;

        } else {

            if (reason == null || !DISCONTINUATION_REASONS.contains(reason)) {
                throw new UnsupportedOperationException("Unsupported discontinue reason: " + reason);
            }

            if (d.isArchived()) {
                return false;
            }

            d.archive(reason, new Date());

            // persist the change to the database.
            this.drugDao.merge(d);

            LogAction.addLogSynchronous(info, "RxManager.discontinue", "providerNo=" +
                    info.getLoggedInProviderNo()
                    + " drugId=" + d.getId()
                    + " demographicNo=" + d.getDemographicId());

            return true;
        }

    }

    /**
     * Creates one new prescription which references all of the listed drugs. Requires the user
     * have write privileges. Marks old drugs as archived ("represcribed") and creates new versions
     * of the listed drugs to associate with the prescription.
     *
     * @param info   the current user's logged in information.
     * @param drugs  a non-empty list of the drugs to prescribe
     * @param demoNo the demographic to prescribe for.
     * @return a record of the prescription and drugs, or null for invalid/unprescribable inputs
     * @throws PrescriptionWriteException when a medication write fails; the entire batch rolls back
     * @throws RxSourceVersionValidator.Conflict when an original source version is stale
     */
    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public PrescriptionDrugs prescribe(LoggedInInfo info, List<Drug> drugs, Integer demoNo) {

        // sanity check on inputs
        if (info == null || drugs == null || drugs.size() < 1 || demoNo == null || demoNo < 0) {
            logger.error("Sanity Check Failed");
            return null;
        }

        // Check if we are allowed to write to this patient's chart.
        this.writeCheck(info, demoNo);

        // Detailed replacements can omit dates until their source has been checked.
        for (Drug d : drugs) {
            boolean deferredDates = d != null && d.getId() != null && d.getId() > 0 && d.hasDetailedRestOrder();
            if (!(deferredDates ? canPrescribe(d, true) : canPrescribe(d))) {
                logger.error("Can't prescribe drug returning null");
                return null;
            }
            // The prescription header and every medication must describe the same patient,
            // including new drugs with no source row to check later.
            if (!Objects.equals(d.getDemographicId(), demoNo)) {
                throw new AccessDeniedException("_rx", "w", String.valueOf(demoNo));
            }
        }

        // Complete every imported-source compatibility check before creating the
        // prescription or mutating any candidate. A mixed batch must not partly write.
        Map<Integer, Drug> replacements = new java.util.HashMap<>();
        for (Drug candidate : drugs) {
            CdsMedicationCompatibilityException.requireLegacyCompatible(candidate);
            Integer id = candidate.getId();
            if (id != null && id > 0) {
                Drug source = drugDao.find(id);
                if (source == null) throw new PrescriptionWriteException();
                checkReplacementSource(candidate, source);
                if (replacements.putIfAbsent(id, source) != null) throw new RxSourceVersionValidator.Conflict();
            }
        }

        // An all-new batch can be written without loading any replacement history.
        var dispensing = CdsImportedDispenseUnitResolver.resolveWithHistory(replacements.values(),
                patient -> drugDao.findByDemographicId(patient));
        for (Drug candidate : drugs) {
            Drug source = replacements.get(candidate.getId());
            if (source != null) checkReplacementDispensing(candidate, source, dispensing);
        }

        // The header and medication rows must snapshot the same reconciled instructions.
        for (Drug candidate : drugs) {
            Drug source = replacements.get(candidate.getId());
            if (source != null) {
                boolean importedDates = restoreOmittedImportedDates(candidate, source);
                if (!canPrescribe(candidate, importedDates)) return null;
                candidate.prepareForReplacement(source, dispensing.state(source).effectiveUnit(source));
            } else {
                candidate.validateRestStrengthEcho();
            }
            Drug.requireOrderableDose(candidate.getTakeMin(), candidate.getTakeMax());
            PrescriptionDispensingFooter.requireConsistentDispensing(candidate.getSpecial(), candidate.getQuantity(),
                    candidate.getUnitName(), candidate.getRepeat());
        }

        // p will contain the ID of the prescription in the DB.
        // use this ID and associate with drugs before doing updates.
        Prescription p = this.prescriptionManager.createNewPrescription(info, drugs, demoNo);
        if (p == null) throw new PrescriptionWriteException();

        // update drugs in the DB. This should be done
        // after all of the drugs are checked to see if they
        // can be prescribed.
        List<Drug> newDrugs = new ArrayList<>();
        for (Drug d : drugs) {
            d.setScriptNo(p.getId());
            // An existing ID represents an update intent. A failed update must never
            // be reinterpreted as permission to insert a new active medication.
            if (d.getId() != null && d.getId() <= 0) d.setId(null);
            Drug saved = d.getId() == null ? this.addDrug(info, d) : writeReplacement(info, d, replacements.get(d.getId()));
            if (saved == null) {
                throw new PrescriptionWriteException();
            }
            newDrugs.add(saved);
        }

        return new PrescriptionDrugs(p, newDrugs);

    }

    /**
     * Finds the history of a drug using its ATC code.
     *
     * @param id            the drug id to find the history of
     * @param info          the current users info
     * @param demographicNo the identifier for the demographic.
     * @return a list of previously documented drugs that make up the history,
     * empty list if no history could be found.
     */
    @Override
    public List<Drug> getHistory(Integer id, LoggedInInfo info, Integer demographicNo) {

        readCheck(info, demographicNo);

        List<Drug> potentialDrugs = drugDao.findByDemographicIdAndDrugId(demographicNo, id);

        List<Drug> historyDrugs;

        if (potentialDrugs.size() == 1 && potentialDrugs.get(0).getAtc() != null && !potentialDrugs.get(0).getAtc().trim().isEmpty()) {
            historyDrugs = drugDao.findByDemographicIdAndAtc(demographicNo, potentialDrugs.get(0).getAtc());
            if (historyDrugs.isEmpty()) { // not all drugs have ATC codes ie custom drugs.
                return potentialDrugs;
            }
        } else {
            historyDrugs = new ArrayList<Drug>();
        }

        return historyDrugs;
    }

    /**
     * Gets a list of the providers's favorite drugs.
     *
     * @param pid the provider id.
     * @return a list of favorite drugs, empty list if no favorites.
     */
    @Override
    public List<Favorite> getFavorites(String pid) {

        if (pid != null && !pid.isEmpty()) {
            return this.favoriteDao.findByProviderNo(pid);
        }

        return new ArrayList<Favorite>();
    }

    /**
     * Adds a new favorite prescription to the provider record.
     *
     * @param f the favorite to add.
     * @return true if added, false otherwise
     */
    @Override
    public Boolean addFavorite(Favorite f) {
        if (f == null) return false;
        Favorite saved = favoriteDao.createOrFind(f);
        if (saved != null && f.getId() == null) {
            f.setId(saved.getId());
        }
        return true;
    }

    /**
     * Determines if all of the information to create a valid prescription is
     * present in the drug object. Only check the bare minimum fields.
     *
     * @param d the drug to check.
     * @return true if the drug contains the required fields, false otherwise.
     */
    protected Boolean canPrescribe(Drug d) {
        return canPrescribe(d, false);
    }

    private static boolean canPrescribe(Drug d, boolean allowMissingDates) {
        if (d == null) {
            logger.debug("drug was null returning false");
            return false;
        }

        if (d.getProviderNo() == null || d.getProviderNo().equals("")) {
            logger.debug("providers was null or blank returning false");
            return false;
        }

        if (d.getDemographicId() == null || d.getDemographicId() < 0) {
            logger.debug("demographic was null returning false");
            return false;
        }

        Date start = d.getRxDate();
        Date end = d.getEndDate();
        boolean validDates = start == null || end == null ? allowMissingDates
                : !start.after(end) || allowMissingDates && sameMedicationDate(start, end);
        if (!validDates) {
            logger.debug("Prescription dates are missing or out of order");
            return false;
        }

        if (d.getSpecial() == null || d.getSpecial().equals("")) {
            logger.debug("drug special instructions was null returning false");
            return false;
        }

        return true;
    }

    /**
     * Access control check:
     * determines current user is allow to READ prescription information
     * for the current demographic.
     *
     * @param info          information regarding the user making the request.
     * @param demographicNo the identifier for the patient being accessed.
     * @throws AccessDeniedException if access is denied.
     */

    protected void readCheck(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_rx", "r", demographicNo)) {
            throw new AccessDeniedException("_rx", "r", demographicNo);
        }
    }

    /**
     * Access control check:
     * Determines if the current user is allowed to WRITE prescription information
     * to the chart of the current demographic.
     *
     * @param info          information regarding the user making the request.
     * @param demographicNo the identifier for the patient being accessed.
     * @throws AccessDeniedException if access is denied.
     */

    protected void writeCheck(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_rx", "w", demographicNo)) {
            throw new AccessDeniedException("_rx", "w", demographicNo);
        }
    }

    @Override
    public List<Drug> getLongTermDrugs(LoggedInInfo info, int demographicNo) {
        LogAction.addLogSynchronous(info, "RxManager.getLongTermDrugs", "demographicNo=" + demographicNo);

        // Access control check.
        readCheck(info, demographicNo);

        return drugDao.findLongTermDrugsByDemographic(demographicNo);

    }

    @Override
    public boolean archiveDrug(LoggedInInfo info, int drugId, int demographicId, String reason) {
        return archiveDrug(info, drugId, demographicId, reason, null, false);
    }

    @Override
    public boolean archiveDrug(LoggedInInfo info, int drugId, int demographicId, String reason, Date replacedAt) {
        return archiveDrug(info, drugId, demographicId, reason, replacedAt, true);
    }

    private boolean archiveDrug(LoggedInInfo info, int drugId, int demographicId, String reason,
                                Date replacedAt, boolean replacing) {
        // Check that this user is allowed to write to the demographic's
        // prescribing information.
        this.writeCheck(info, demographicId);

        Drug drug = this.drugDao.find(drugId);

        if (Objects.isNull(drug)) {
            logger.info("No drug with drugId: {} found, failed to archive.", drugId);
            return false;
        } else if (!Objects.equals(drug.getDemographicId(), demographicId)) {
            logger.info("Archive refused because the prescription does not belong to the requested patient.");
            return false;
        }
        try {
            // Read the clock just before the write: lastUpdateDate is the "changed since" sync
            // watermark, so it must not predate the authorization and lookup above. Without a
            // replacement the archive and update times are this one reading.
            Date now = new Date();
            int archived = !replacing
                    ? drugDao.archiveIfActive(drugId, demographicId, reason, now)
                    : drugDao.archiveIfActive(drugId, demographicId, reason, replacedAt != null ? replacedAt : now, now);
            if (archived != 1) return false;
        } catch (RuntimeException failure) {
            // MariaDB can reject a snapshot changed by a concurrent archive. Let the caller's
            // transaction roll back all replacement writes before reporting the conflict.
            if (!io.github.carlos_emr.carlos.utility.DatabaseWriteConflict.isConflict(failure)) throw failure;
            throw new RxSourceVersionValidator.Conflict();
        }

        LogAction.addLogSynchronous(info, "RxManager.archiveDrug",
                "providerNo=" + info.getLoggedInProviderNo()
                        + " drugId=" + drug.getId()
                        + " demographicNo=" + drug.getDemographicId());

        return true;
    }

    @Override
    public Set<String> getStoredInstructionsMatching(String storedInstructQuery) {
        if (storedInstructQuery == null || storedInstructQuery.trim().isEmpty()) {
            return Collections.emptySet();
        }

        List<String> specialInstructions = this.ctlSpecialInstructionsDao.findDescriptionsMatching(storedInstructQuery);
        List<String> drugStoredInstructions = this.drugDao.findSpecialInstructionsMatching(storedInstructQuery);

        Set<String> matchingResult = new HashSet<>();

        matchingResult.addAll(specialInstructions);
        matchingResult.addAll(drugStoredInstructions);

        return matchingResult;
    }

}
