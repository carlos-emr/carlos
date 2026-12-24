/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.demographic.data.ProvinceNames;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Static helper methods for demographic edit and add JSP pages.
 *
 * <p>These methods were extracted from {@code <%! %>} declaration blocks in
 * {@code demographiceditdemographic.jsp} so they can be shared across
 * {@code <jsp:include>} fragments (which compile as separate classes and
 * cannot access the parent JSP's declaration-scope methods).</p>
 *
 * @since 2026-04-04
 */
public final class DemographicEditHelper {

    /** The entries of the title list in {@code edit-form-personal.jsp}. One missing here is shown twice, never lost. */
    private static final Set<String> TITLES = Set.of("DR", "MS", "MISS", "MRS", "MR", "MSSR", "PROF", "REEVE", "REV",
            "RT_HON", "SEN", "SGT", "SR", "MADAM", "MME", "MLLE", "MAJOR", "MAYOR", "BRO", "CAPT", "CHIEF", "CST",
            "CORP", "FR", "HON", "LT");

    /** The entries of the health card type list in {@code edit-form-personal.jsp} without configured provinces. */
    private static final Set<String> HEALTH_CARD_TYPES = Set.of(
            "OT", "AB", "BC", "MB", "NB", "NL", "NT", "NS", "NU", "ON", "PE", "QC", "SK", "YT", "US", "US-AK",
            "US-AL", "US-AR", "US-AZ", "US-CA", "US-CO", "US-CT", "US-CZ", "US-DC", "US-DE", "US-FL", "US-GA",
            "US-GU", "US-HI", "US-IA", "US-ID", "US-IL", "US-IN", "US-KS", "US-KY", "US-LA", "US-MA", "US-MD",
            "US-ME", "US-MI", "US-MN", "US-MO", "US-MS", "US-MT", "US-NC", "US-ND", "US-NE", "US-NH", "US-NJ",
            "US-NM", "US-NU", "US-NV", "US-NY", "US-OH", "US-OK", "US-OR", "US-PA", "US-PR", "US-RI", "US-SC",
            "US-SD", "US-TN", "US-TX", "US-UT", "US-VA", "US-VI", "US-VT", "US-WA", "US-WI", "US-WV", "US-WY");

    private DemographicEditHelper() {
        // utility class
    }

    /**
     * Returns an HTML {@code disabled="disabled"} attribute string if the given
     * demographic field is configured as disabled in {@code CarlosProperties}.
     *
     * <p>Checks the property {@code demographic.edit.<fieldName>} for the value
     * {@code "disabled"}.</p>
     *
     * @param fieldName String the demographic field name (e.g. "lastName", "hin")
     * @return String either {@code " disabled=\"disabled\" "} or {@code ""}
     */
    public static String getDisabled(String fieldName) {
        String val = CarlosProperties.getInstance().getProperty("demographic.edit." + fieldName, "");
        if (val != null && val.equals("disabled")) {
            return " disabled=\"disabled\" ";
        }
        return "";
    }

    /**
     * Returns an HTML {@code selected="selected"} attribute if the given admission
     * matches the specified program ID.
     *
     * @param admission Admission the admission to check (may be null)
     * @param programId Integer the program ID to match against
     * @return String either {@code " selected=\"selected\" "} or {@code ""}
     */
    public static String isProgramSelected(Admission admission, Integer programId) {
        if (admission != null && admission.getProgramId() != null && admission.getProgramId().equals(programId)) {
            return " selected=\"selected\" ";
        }
        return "";
    }

    /**
     * Returns an HTML {@code checked="checked"} attribute if any admission in the
     * list matches the specified program ID.
     *
     * @param admissions List&lt;Admission&gt; the admissions to search
     * @param programId Integer the program ID to match against
     * @return String either {@code " checked=\"checked\" "} or {@code ""}
     */
    public static String isProgramSelected(List<Admission> admissions, Integer programId) {
        for (Admission admission : admissions) {
            if (admission.getProgramId() != null && admission.getProgramId().equals(programId)) {
                return " checked=\"checked\" ";
            }
        }
        return "";
    }

    /**
     * Maps the stored sex code to the shared demographic gender i18n key.
     *
     * @param sexCode String the stored sex code (for example "M", "F", "X", "O")
     * @return String the oscarResources key for display
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static String getGenderMessageKey(String sexCode) {
        String normalizedSexCode = sexCode == null ? "U" : sexCode.trim().toUpperCase(Locale.ENGLISH);
        switch (normalizedSexCode) {
            case "M":
                return "global.gender.male";
            case "F":
                return "global.gender.female";
            case "X":
                return "global.gender.intersex";
            case "O":
                return "global.gender.other";
            default:
                return "global.gender.undisclosed";
        }
    }

    /**
     * Returns the localized display text for the stored sex code, falling back
     * to English and then to the key if the locale bundle is incomplete.
     *
     * @param locale Locale the request locale
     * @param sexCode String the stored sex code
     * @return String the localized display text
     */
    public static String getGenderDisplayText(Locale locale, String sexCode) {
        return LocaleUtils.getMessage(locale, getGenderMessageKey(sexCode));
    }

    /**
     * The stored value of a Master Record list that has no entry for it, which the page then adds as one.
     * An import or an older list leaves such values. A browser shows the first entry of a list in which
     * none is selected and posts it, so the next save of the patient would replace the value unseen.
     *
     * @param stored String the value the patient's row holds (may be null)
     * @param offered Collection&lt;String&gt; the values the list offers
     * @return String {@code stored}, or null when it is empty or offered
     */
    public static String unlistedValue(String stored, Collection<String> offered) {
        return stored == null || stored.isEmpty() || offered.contains(stored) ? null : stored;
    }

    /**
     * {@link #unlistedValue} for the title list, which finds its entry whatever the letter case.
     *
     * @param stored String the title the patient's row holds (may be null)
     * @return String {@code stored}, or null when it is empty or offered
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static String unlistedTitle(String stored) {
        return stored == null || TITLES.contains(stored.toUpperCase(Locale.ROOT)) ? null : unlistedValue(stored, TITLES);
    }

    /**
     * The health card types the Master Record offers: "Other" and the clinic's configured provinces, or
     * without that setting the provinces, territories and states the page lists itself.
     *
     * @param configured ProvinceNames the clinic's own list, each code followed by its label
     * @return Set&lt;String&gt; the codes
     */
    public static Set<String> healthCardTypes(ProvinceNames configured) {
        if (!configured.isDefined()) {
            return HEALTH_CARD_TYPES;
        }
        Set<String> types = new HashSet<>();
        types.add("OT");
        for (int code = 0; code < configured.size(); code += 2) {
            types.add(configured.get(code));
        }
        return types;
    }
}
