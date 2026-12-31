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

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.Objects;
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

    /** The copy or the archiving failed. Nothing is stored. */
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

    public RxSavedDrugService(RxManager rxManager, RxSourceVersionValidator versions, DrugDao drugDao) {
        this.rxManager = rxManager;
        this.versions = versions;
        this.drugDao = drugDao;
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
