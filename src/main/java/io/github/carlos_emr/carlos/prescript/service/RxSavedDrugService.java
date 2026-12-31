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


package io.github.carlos_emr.carlos.prescript.service;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Changes of a drug that is saved in the chart.
 *
 * @since 2026-12-31
 */
@Service
public class RxSavedDrugService {

    /** What became of a change; everything except {@link #DONE} left the drug as it was. */
    public enum Outcome {
        DONE,
        /** There is no such drug. */
        NOT_FOUND,
        /** The drug belongs to another patient. */
        OTHER_PATIENT,
        /** The list shows an older version of the drug. */
        CHANGED_SINCE_SHOWN,
        /** The drug has left the current list. */
        ARCHIVED,
        /** The type of the treatment says the opposite and has to be reviewed first. */
        TREATMENT_TYPE_REQUIRES_REVIEW
    }

    /** A step of the change failed. Nothing is stored. */
    public static final class NotSavedException extends RuntimeException {
        NotSavedException(String step) {
            super(step);
        }
    }

    private static final Set<String> SHORT_TREATMENTS = Set.of("ACU", "ONET", "PRNS", "PRN Short-term");
    private static final Set<String> LONG_TREATMENTS = Set.of("CHRON", "PRNL", "PRN Long-term");

    private final RxManager rxManager;
    private final RxSourceVersionValidator versions;
    private final DrugDao drugDao;
    private final CaseManagementManager notes;
    private final CaseManagementNoteLinkDAO noteLinks;
    private final SecRoleDao roles;

    public RxSavedDrugService(RxManager rxManager, RxSourceVersionValidator versions, DrugDao drugDao,
            CaseManagementManager notes, CaseManagementNoteLinkDAO noteLinks, SecRoleDao roles) {
        this.rxManager = rxManager;
        this.versions = versions;
        this.drugDao = drugDao;
        this.notes = notes;
        this.noteLinks = noteLinks;
        this.roles = roles;
    }

    /** The patient of a drug, or nothing if there is no such drug. */
    @Transactional(readOnly = true)
    public Optional<Integer> patientOf(int drugId) {
        return Optional.ofNullable(drugDao.find(drugId)).map(Drug::getDemographicId);
    }

    /**
     * Archives a drug that was entered by mistake. Of two requests at the same time only one finds it active, and the
     * reason of an earlier archiving stays.
     */
    @Transactional
    public Outcome delete(int demographicNo, int drugId) {
        return archive(drugDao.find(drugId), demographicNo, Drug.DELETED);
    }

    /**
     * Discontinues a drug and files a note about it in the chart, linked to the drug. All of it or nothing, so that
     * the user can try again after a failure and the reason still reaches the chart.
     *
     * @param comment   {@code null} for none
     * @param programNo the program of the note
     */
    @Transactional
    public Outcome discontinue(LoggedInInfo user, int demographicNo, int drugId, String reason, String comment,
            String programNo) {
        Drug drug = drugDao.find(drugId);
        Outcome outcome = archive(drug, demographicNo, reason);
        if (outcome == Outcome.DONE) {
            fileNote(user.getLoggedInProviderNo(), drug, programNo, Objects.toString(drug.getSpecial(), "")
                    + "\nDiscontinued reason: " + reason + "\nDiscontinued comment: " + Objects.toString(comment, ""));
        }
        return outcome;
    }

    private Outcome archive(Drug drug, int demographicNo, String reason) {
        if (drug == null) {
            return Outcome.NOT_FOUND;
        }
        if (!Objects.equals(drug.getDemographicId(), demographicNo)) {
            return Outcome.OTHER_PATIENT;
        }
        // The update decides between two requests at the same time, not the row that was read above.
        return drugDao.archiveIfActive(drug.getId(), demographicNo, reason, new Date()) == 1
                ? Outcome.DONE : Outcome.ARCHIVED;
    }

    private void fileNote(String providerNo, Drug drug, String programNo, String text) {
        Date now = new Date();
        SecRole doctor = roles.findByName("doctor");
        CaseManagementNote note = new CaseManagementNote();
        note.setUpdate_date(now);
        note.setObservation_date(now);
        note.setDemographic_no(String.valueOf(drug.getDemographicId()));
        note.setProviderNo(providerNo);
        note.setNote(text);
        note.setHistory(text);
        note.setSigned(true);
        note.setSigning_provider_no(providerNo);
        note.setProgram_no(programNo);
        // A clinic can rename or remove the role. The note is still filed, without a role.
        note.setReporter_caisi_role(doctor == null || doctor.getId() == null ? "0" : doctor.getId().toString());
        note.setReporter_program_team("0");
        note.setLocked(false);
        Long noteId = notes.saveNoteSimpleReturnID(note);
        if (noteId == null || noteId <= 0) {
            throw new NotSavedException("note");
        }
        CaseManagementNoteLink link = new CaseManagementNoteLink();
        link.setTableName(CaseManagementNoteLink.DRUGS);
        link.setTableId(drug.getId().longValue());
        link.setNoteId(noteId);
        noteLinks.save(link);
    }

    /**
     * Shows a drug in the medications of the chart, or hides it there.
     *
     * @throws RxSourceVersionValidator.Conflict if the patient does not have the drug any more
     */
    @Transactional
    public void hideFromChart(int demographicNo, int drugId, boolean hide) {
        if (drugDao.setHideFromCpp(drugId, demographicNo, hide) != 1) {
            throw new RxSourceVersionValidator.Conflict();
        }
    }

    /**
     * Two drugs of the patient change places in the list. Both or none.
     *
     * @throws RxSourceVersionValidator.Conflict if one of them belongs to another chart, has no place of its own or
     *                                           was moved meanwhile
     */
    @Transactional
    public void swapPositions(int demographicNo, int drugId, int otherDrugId) {
        // By number, so that two requests for the same pair wait for each other instead of blocking each other.
        List<Drug> pair = drugDao.findSelectedForPatient(demographicNo, List.of(drugId, otherDrugId)).stream()
                .sorted(Comparator.comparing(Drug::getId)).toList();
        if (pair.size() != 2 || !RxPatientData.canSwapPositions(demographicNo, pair.getFirst(), pair.getLast())) {
            throw new RxSourceVersionValidator.Conflict();
        }
        int first = pair.getFirst().getPosition();
        int second = pair.getLast().getPosition();
        if (drugDao.movePosition(pair.getFirst().getId(), demographicNo, first, second) != 1
                || drugDao.movePosition(pair.getLast().getId(), demographicNo, second, first) != 1) {
            throw new RxSourceVersionValidator.Conflict();
        }
    }

    /**
     * Marks a drug as long-term medication or not. A drug that was prescribed here is saved as a copy with the new
     * mark, and the original is archived; an imported drug keeps its row and its receipt. Both rows or none.
     *
     * @param shownVersion the version of the row that the list showed, {@code null} if the page did not say
     * @throws RxSourceVersionValidator.Conflict if somebody else has changed the drug meanwhile
     * @throws NotSavedException                 if a step of the change failed
     */
    @Transactional
    public Outcome changeLongTerm(LoggedInInfo user, int demographicNo, int drugId, Long shownVersion,
            boolean longTerm) {
        RxPrescriptionData.Prescription drug = new RxPrescriptionData().getPrescriptionIfPresent(drugId);
        if (drug == null) {
            return Outcome.NOT_FOUND;
        }
        if (drug.getDemographicNo() != demographicNo) {
            return Outcome.OTHER_PATIENT;
        }
        boolean imported = drug.getCdsCurrentness() != null;
        if ((shownVersion != null || imported) && !Objects.equals(shownVersion, drug.getSourceRowVersion())) {
            return Outcome.CHANGED_SINCE_SHOWN;
        }
        if (drug.isArchived()) {
            return Outcome.ARCHIVED;
        }
        String treatment = Objects.toString(drug.getETreatmentType(), "");
        if ((longTerm ? SHORT_TREATMENTS : LONG_TREATMENTS).contains(treatment)) {
            return Outcome.TREATMENT_TYPE_REQUIRES_REVIEW;
        }
        if (imported) {
            versions.updateImportedLongTerm(user.getLoggedInProviderNo(), demographicNo, drugId, shownVersion, longTerm);
            return Outcome.DONE;
        }
        // Locks the row and compares its version with the one that was read above.
        versions.checkSources(demographicNo, Collections.singletonMap(drugId, drug.getSourceRowVersion()));
        drug.setLongTerm(longTerm);
        if (longTerm) {
            drug.setShortTerm(false);
        }
        if (!drug.saveRecordedCopy(drug.getScript_no())) {
            throw new NotSavedException("copy");
        }
        if (!rxManager.archiveDrug(user, drugId, demographicNo,
                longTerm ? Drug.ARCHIVED_REASON_LT_ENABLED : Drug.ARCHIVED_REASON_LT_DISABLED,
                // Same instant as the copy's create_date (#6480).
                drug.getSavedCreateDate())) {
            throw new NotSavedException("archive");
        }
        drugDao.copyVersionDetails(drugId, drug.getDrugId(), true, true);
        return Outcome.DONE;
    }
}
