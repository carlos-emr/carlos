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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.medication.AllergyAlerts;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** Compares a drug with the allergies of the patient it is prescribed to. */
@Service
public class RxAllergyWarningService {

    private final SystemPreferencesDao systemPreferencesDao;

    public RxAllergyWarningService(SystemPreferencesDao systemPreferencesDao) {
        this.systemPreferencesDao = systemPreferencesDao;
    }

    /**
     * What the prescriber is told about a drug.
     *
     * @param results           the allergies that speak against the drug
     * @param additionalMatches how many more there are, if the clinic shows only the most severe one
     * @param unchecked         the allergies that could not be compared: the prescriber has to review them
     * @param checkComplete     whether every allergy was compared with the drug
     * @param checkFailed       whether the comparison broke off
     * @param disabled          whether the clinic has switched the comparison off
     */
    public record AllergyCheck(List<AllergyWarning> results, int additionalMatches, List<AllergyWarning> unchecked,
            boolean checkComplete, boolean checkFailed, boolean disabled) {
    }

    /** An allergy as the warning on the prescription names it. */
    public record AllergyWarning(@JsonProperty("DESCRIPTION") String description, String reaction, String severity) {

        private static List<AllergyWarning> of(Collection<Allergy> allergies) {
            return allergies.stream()
                    .map(allergy -> new AllergyWarning(StringUtils.trimToEmpty(allergy.getDescription()),
                            StringUtils.trimToEmpty(allergy.getReaction()),
                            StringUtils.trimToEmpty(allergy.getSeverityOfReactionDesc())))
                    .toList();
        }
    }

    /** Compares the drug with the active allergies on this chart and on the charts that are merged with it. */
    public AllergyCheck check(LoggedInInfo user, int demographicNo, String atcCode, String din) {
        if ("true".equals(CarlosProperties.getInstance().getProperty("rx.disable_allergy_warnings", "false"))) {
            return new AllergyCheck(List.of(), 0, List.of(), false, false, true);
        }
        Allergy[] allergies = new Allergy[0];
        try {
            allergies = RxPatientData.getPatient(user, demographicNo).getActiveAllergies();
            var review = CarlosRxAllergyWrite.forSidebar(user, demographicNo, allergies);
            allergies = review.entries();
            if (review.complete()) {
                return compare(allergies, atcCode, din);
            }
            MiscUtils.getLogger().error("Unable to complete prescription allergy check: linked charts not readable");
        } catch (Exception e) {
            MiscUtils.getLogger().error("Unable to complete prescription allergy check: {}", LogSafe.exceptionTrace(e));
        }
        // A check that broke off must not look like a drug without a warning: the prescriber gets the known allergies.
        List<Allergy> toReview = Arrays.stream(allergies).filter(AllergyAlerts::needsDrugReview).toList();
        return new AllergyCheck(List.of(), 0, AllergyWarning.of(toReview), false, true, false);
    }

    private AllergyCheck compare(Allergy[] allergies, String atcCode, String din) throws Exception {
        List<Allergy> unchecked = new ArrayList<>();
        List<Allergy> matches = List.of(new RxDrugData().getAllergyWarnings(atcCode, allergies, unchecked, din));
        List<Allergy> shown = matches;
        if (matches.size() > 1 && systemPreferencesDao.isReadBooleanPreference(
                SystemPreferences.RX_PREFERENCE_KEYS.rx_show_highest_allergy_warning)) {
            shown = List.of(Collections.min(matches, AllergyAlerts.DISPLAY_ORDER));
        }
        return new AllergyCheck(AllergyWarning.of(shown), matches.size() - shown.size(), AllergyWarning.of(unchecked),
                unchecked.isEmpty(), false, false);
    }
}
