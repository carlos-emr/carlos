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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.time.YearMonth;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.data.AllergyAtcClass;

/**
 * The reaction form: what is recorded about an allergy.
 *
 * @param formDemographicNo the patient whom the form was drawn for
 * @param allergyToArchive  the allergy that this entry replaces, {@code null} for a new one
 * @param nonDrug           {@code on} or {@code off}; not sent for an allergen that DrugRef knows
 * @param saveToken         recognizes the repeat of a save, see {@link AllergySaveTokens}
 */
public record RxAllergyForm(Integer formDemographicNo, String name, String atc, String reactionDescription,
        String startDate, String ageOfOnset, String severityOfReaction, String onSetOfReaction, String lifeStage,
        Integer allergyToArchive, String nonDrug, String saveToken) {

    private static final Pattern START_DATE = Pattern.compile("(\\d{4})(?:-(\\d{1,2})(?:-(\\d{1,2}))?)?");

    public RxAllergyForm {
        atc = StringUtils.trimToNull(atc);
        startDate = StringUtils.trimToEmpty(startDate);
    }

    /**
     * The first field with an entry that is refused, or {@code null} if all can be saved.
     *
     * @param original the allergy that this entry replaces, or {@code null}
     */
    String findRefusedField(Allergy original) {
        // No prescription could be compared with an allergy to a class that does not exist.
        if (atc != null && AllergyAtcClass.classCode(atc) == null) {
            return "atc";
        }
        // The dates are read leniently: this one would be stored as another day.
        if (!isStartDate(startDate)) {
            return "startDate";
        }
        // An imported allergy can hold any text, and an amendment that leaves it alone keeps it.
        if (!isAgeOfOnset(ageOfOnset) && (original == null || !ageOfOnset.equals(original.getAgeOfOnset()))) {
            return "ageOfOnset";
        }
        return AllergySaveTokens.isAcceptable(saveToken) ? null : "saveToken";
    }

    /** Whether the text is empty or a real year, year and month, or day of the calendar. */
    private static boolean isStartDate(String text) {
        if (text.isEmpty()) {
            return true;
        }
        Matcher parts = START_DATE.matcher(text);
        if (!parts.matches()) {
            return false;
        }
        int year = Integer.parseInt(parts.group(1));
        int month = parts.group(2) == null ? 1 : Integer.parseInt(parts.group(2));
        int day = parts.group(3) == null ? 1 : Integer.parseInt(parts.group(3));
        return year > 0 && month >= 1 && month <= 12 && YearMonth.of(year, month).isValidDay(day);
    }

    private static boolean isAgeOfOnset(String text) {
        return StringUtils.isBlank(text) || text.trim().matches("\\d{1,3}");
    }
}
