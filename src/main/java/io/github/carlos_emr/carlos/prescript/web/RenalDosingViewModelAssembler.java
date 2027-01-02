/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues;
import io.github.carlos_emr.carlos.prescript.util.DosingRecomendation;
import io.github.carlos_emr.carlos.prescript.util.RenalDosingFactory;
import io.github.carlos_emr.carlos.prescript.util.RenalDosingInput;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link RenalDosingViewModel} from renal dosing guidance, patient demographics,
 * measurements, and creatinine laboratory results.
 *
 * @since 2027-01-01
 */
@Service
public class RenalDosingViewModelAssembler {

    /**
     * Outcome of resolving renal dosing guidance for a patient and ATC code.
     *
     * @param state ResultState outcome classification
     * @param unusableObservations boolean {@code true} when {@code X-Carlos-Renal-State: unusable-observations} should be sent
     * @param viewModel RenalDosingViewModel when state is {@link ResultState#AVAILABLE}, otherwise {@code null}
     */
    public record AssemblyResult(ResultState state, boolean unusableObservations, RenalDosingViewModel viewModel) {
    }

    /** Outcome states for renal dosing lookup. */
    public enum ResultState {
        AVAILABLE,
        NO_GUIDANCE,
        SERVICE_UNAVAILABLE
    }

    /**
     * Looks up renal dosing guidance and builds the view model for rendering.
     *
     * @param user LoggedInInfo current authenticated caller
     * @param atcCode String medication ATC code
     * @param demographicNo String patient demographic number
     * @param divId String target container DOM id, defaulting to {@code "renalDosing"} when {@code null}
     * @return AssemblyResult describing whether guidance is available, absent, or unavailable
     */
    public AssemblyResult assemble(LoggedInInfo user, String atcCode, String demographicNo, String divId) {
        String atc = StringUtils.noNull(atcCode);
        String safeDemoNo = StringUtils.noNull(demographicNo);
        String targetDivId = divId == null ? "renalDosing" : divId;

        DosingRecomendation recommendation;
        try {
            recommendation = RenalDosingFactory.getDosingInformation(atc);
        } catch (IllegalStateException unavailable) {
            MiscUtils.getLogger().warn("Renal dosing reference unavailable: {}", LogSafe.exceptionTrace(unavailable));
            return new AssemblyResult(ResultState.SERVICE_UNAVAILABLE, false, null);
        }
        if (recommendation == null) {
            return new AssemblyResult(ResultState.NO_GUIDANCE, false, null);
        }

        Demographic demographic = new DemographicData().getDemographic(user, safeDemoNo);
        boolean invalidInput = demographic == null;
        int age = -1;
        boolean female = false;
        boolean knownSex = false;
        if (demographic != null) {
            age = RenalDosingInput.validBirthDate(demographic.getYearOfBirth(),
                    demographic.getMonthOfBirth(), demographic.getDateOfBirth()) ? demographic.getAgeInYears() : -1;
            female = DemographicData.isFemale(demographic);
            knownSex = "M".equalsIgnoreCase(demographic.getSex()) || "F".equalsIgnoreCase(demographic.getSex());
            invalidInput = age < 0;
        }

        double weight = -1;
        Date weightDate = null;
        Hashtable<String, Object> measurementHash = EctMeasurementsDataBeanHandler.getLast(safeDemoNo, "WT");
        if (measurementHash != null && measurementHash.get("value") != null) {
            weight = RenalDosingInput.weightKilograms((String) measurementHash.get("value"),
                    (String) measurementHash.get("measuringInstruction"));
            weightDate = (Date) measurementHash.get("dateObserved_date");
            invalidInput |= !Double.isFinite(weight) || weightDate == null;
        }

        double measurementsCr = -1;
        Date measurementsCrDate = null;
        measurementHash = EctMeasurementsDataBeanHandler.getLast(safeDemoNo, "sCr");
        if (measurementHash != null && measurementHash.get("value") != null) {
            measurementsCr = RenalDosingInput.creatinineMicromoles((String) measurementHash.get("value"),
                    (String) measurementHash.get("measuringInstruction"));
            measurementsCrDate = (Date) measurementHash.get("dateObserved_date");
            // An undated unusable reading cannot safely be ordered against a valid lab.
            invalidInput |= measurementsCrDate == null;
        }

        RenalDosingInput.Creatinine creatinine = RenalDosingInput.selectCreatinine(
                CommonLabTestValues.findValuesForTest("CML", Integer.valueOf(safeDemoNo), "CREATININE"),
                measurementsCr, measurementsCrDate);
        double serumCreatinine = creatinine.micromoles();
        Date serumCreatinineDate = creatinine.date();
        boolean undatedCreatinine = creatinine.hasUndatedLab();
        invalidInput |= creatinine.blocksHighlighting();

        boolean ageSupported = RenalDosingInput.supportsAge(age);
        boolean weightSupported = RenalDosingInput.supportsWeight(weight);
        boolean creatinineSupported = RenalDosingInput.supportsCreatinine(serumCreatinine);
        boolean equate = false;
        double clearance = 0;
        if (!invalidInput && knownSex && RenalDosingInput.supportsAutomaticHighlight(age, weight, serumCreatinine)) {
            try {
                // Conservative integer bands avoid both upward rounding and gaps between adjacent table rows.
                clearance = Math.floor(RxUtil.getClcrUnrounded(age, weight, serumCreatinine, female));
                equate = true;
            } catch (Exception calculationFailure) {
                MiscUtils.getLogger().warn("Renal clearance calculation skipped: {}",
                        LogSafe.exceptionTrace(calculationFailure));
                invalidInput = true;
            }
        }

        ArrayList<Hashtable<String, String>> rawDoses = recommendation.getDose();
        List<RenalDosingViewModel.DoseRow> doseRows = new ArrayList<>(rawDoses.size());
        for (Hashtable<String, String> dose : rawDoses) {
            boolean selected = equate && recommendation.valueInRangeOfDose(clearance, dose);
            doseRows.add(new RenalDosingViewModel.DoseRow(
                    String.valueOf(dose.get("clcrrange")),
                    String.valueOf(dose.get("recommendation")),
                    selected));
        }

        RenalDosingViewModel viewModel = new RenalDosingViewModel(
                targetDivId,
                atc,
                equate,
                undatedCreatinine,
                female,
                !equate,
                equate ? formatDecimal(clearance) : "",
                !ageSupported,
                ageSupported ? String.valueOf(age) : "",
                !weightSupported,
                weightSupported ? formatDecimal(weight) : "",
                !creatinineSupported,
                creatinineSupported ? formatDecimal(serumCreatinine) : "",
                UtilDateUtilities.DateToString(weightDate, "yyyy-MMM-dd"),
                UtilDateUtilities.DateToString(serumCreatinineDate, "yyyy-MMM-dd"),
                safeDemoNo,
                recommendation.getMoreinfo(),
                doseRows);

        return new AssemblyResult(ResultState.AVAILABLE, invalidInput, viewModel);
    }

    private static String formatDecimal(double value) {
        return BigDecimal.valueOf(value)
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString();
    }
}
