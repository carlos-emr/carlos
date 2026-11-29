/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.encounter.display;

import io.github.carlos_emr.carlos.commn.model.SystemPreferences.ECHART_CALCULATOR_KEYS;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * The entries of the eChart Calculators menu ({@code encounter/ViewCalculators}), in menu order.
 *
 * <p>This is the single list both the menu and the administrator's on/off switches read
 * (Administration &gt; eChart &gt; eChart Display Settings), so a calculator added here appears in
 * both. Each one is switched clinic-wide through its {@link ECHART_CALCULATOR_KEYS} system
 * preference; see {@link EchartCalculatorResolver}.</p>
 *
 * <p>A target is either an absolute {@code https://} address of an outside site, which is opened
 * as-is, or a context-relative CARLOS path. Only CARLOS's own calculators receive the patient's sex
 * and age, so no patient detail is ever placed in an outside site's URL.</p>
 *
 * @since 2026-11-29
 */
public enum EchartCalculator {

    BODY_MASS_INDEX(ECHART_CALCULATOR_KEYS.echart_calculator_bmi, "encounter.Index.bodyMass",
            "https://www.mcw.edu/calculators/body-mass-index", false, 650, 775, "BodyMassIndex"),
    CORONARY_ARTERY_DISEASE(ECHART_CALCULATOR_KEYS.echart_calculator_coronary, "encounter.Index.coronary",
            "/encounter/calculators/ViewCoronaryArteryDiseaseRiskPrediction", true, 525, 775,
            "CoronaryArteryDiseaseRisk"),
    FRAMINGHAM_UKPDS(ECHART_CALCULATOR_KEYS.echart_calculator_framingham_ukpds, "encounter.Index.framinghamUkpds",
            "/encounter/calculators/riskcalc/index.html", true, 525, 775, "CoronaryArteryDiseaseRisk"),
    CV_RISK(ECHART_CALCULATOR_KEYS.echart_calculator_cv_risk, "encounter.Index.cvRisk",
            "https://cvrisk.mvm.ed.ac.uk/calculator/calc.asp", false, 525, 775, "CVRisk"),
    OSTEOPOROTIC_FRACTURE(ECHART_CALCULATOR_KEYS.echart_calculator_osteoporotic_fracture,
            "encounter.Index.msgOsteoporotic", "/encounter/calculators/ViewOsteoporoticFracture", true, 525, 775,
            "OsteoporoticFracture"),
    PREGNANCY(ECHART_CALCULATOR_KEYS.echart_calculator_pregnancy, "encounter.Index.pregnancy",
            "https://www.mcw.edu/calculators/pregnancy-date", false, 650, 775, "PregancyCalculator"),
    SIMPLE(ECHART_CALCULATOR_KEYS.echart_calculator_simple, "encounter.Index.simpleCalculator",
            "/encounter/calculators/ViewSimpleCalculator", false, 400, 500, "SimpleCalc"),
    GENERAL_CONVERSIONS(ECHART_CALCULATOR_KEYS.echart_calculator_general_conversions,
            "encounter.Index.generalConversions", "/encounter/calculators/ViewGeneralCalculators", false, 650, 775,
            "GeneralConversions");

    private static final String EXTERNAL_PREFIX = "https://";

    private final ECHART_CALCULATOR_KEYS preferenceKey;
    private final String labelKey;
    private final String target;
    private final boolean passesSexAndAge;
    private final int popupHeight;
    private final int popupWidth;
    private final String windowName;

    EchartCalculator(ECHART_CALCULATOR_KEYS preferenceKey, String labelKey, String target, boolean passesSexAndAge,
                     int popupHeight, int popupWidth, String windowName) {
        this.preferenceKey = preferenceKey;
        this.labelKey = labelKey;
        this.target = target;
        this.passesSexAndAge = passesSexAndAge;
        this.popupHeight = popupHeight;
        this.popupWidth = popupWidth;
        this.windowName = windowName;
    }

    public ECHART_CALCULATOR_KEYS getPreferenceKey() {
        return preferenceKey;
    }

    /** @return the {@code oscarResources} key of the menu label */
    public String getLabelKey() {
        return labelKey;
    }

    /** @return {@code true} when the calculator is an outside website rather than part of CARLOS */
    public boolean isExternal() {
        return target.startsWith(EXTERNAL_PREFIX);
    }

    public int getPopupHeight() {
        return popupHeight;
    }

    public int getPopupWidth() {
        return popupWidth;
    }

    public String getWindowName() {
        return windowName;
    }

    /**
     * Builds the address the menu opens.
     *
     * @param contextPath the application context path, prefixed to CARLOS's own calculators
     * @param sex the patient's sex, or {@code null}; sent only to CARLOS calculators that read it
     * @param age the patient's age, or {@code null}; sent only to CARLOS calculators that read it
     * @return an unencoded-for-markup URL whose query values are already URI-component encoded; the
     *         caller still encodes it for the markup context it is written into
     */
    public String url(String contextPath, String sex, String age) {
        if (isExternal()) {
            return target;
        }
        String url = (contextPath == null ? "" : contextPath) + target;
        if (passesSexAndAge) {
            url += "?sex=" + SafeEncode.forUriComponent(sex) + "&age=" + SafeEncode.forUriComponent(age);
        }
        return url;
    }
}
