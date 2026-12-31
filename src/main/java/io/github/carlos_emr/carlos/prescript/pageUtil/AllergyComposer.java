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

import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.prescript.data.AllergyAtcClass;
import io.github.carlos_emr.carlos.prescript.data.AllergyDrugIdentifierResolver;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;

/** Makes an allergy from what was entered in the reaction form. */
@Component
public class AllergyComposer {

    /** The type of an allergen that DrugRef does not know. */
    private static final int FREE_TEXT_TYPE_CODE = 0;

    private static final AllergyDrugIdentifierResolver.DrugLookup DRUG_REF = new AllergyDrugIdentifierResolver.DrugLookup() {
        @Override
        public AllergyDrugIdentifierResolver.Product bySearchId(String searchId) throws Exception {
            return product(new RxDrugData().getDrug(searchId));
        }

        @Override
        public AllergyDrugIdentifierResolver.Product byDin(String din) throws Exception {
            return product(new RxDrugData().getDrugByDIN(din));
        }

        private AllergyDrugIdentifierResolver.Product product(RxDrugData.DrugMonograph monograph) {
            return monograph == null ? null
                    : new AllergyDrugIdentifierResolver.Product(monograph.product, monograph.regionalIdentifier, monograph.getAtc());
        }
    };

    /**
     * @param drugrefId the number of the allergen in DrugRef, empty if it has none
     * @param type      its category in DrugRef, 0 if DrugRef does not know it
     * @param original  the allergy that the entry replaces, or {@code null}
     */
    public Allergy compose(String drugrefId, int type, RxAllergyForm form, Allergy original) {
        // Old records hold the text "null" for an allergen without a number.
        String allergenNo = "null".equals(drugrefId) ? "" : drugrefId;
        Allergy allergy = new Allergy();
        setAllergen(allergy, allergenNo, type, form);
        setStartDate(allergy, form.startDate());
        allergy.setReaction(form.reactionDescription());
        allergy.setAgeOfOnset(form.ageOfOnset());
        allergy.setSeverityOfReaction(form.severityOfReaction());
        allergy.setOnsetOfReaction(form.onSetOfReaction());
        allergy.setLifeStage(form.lifeStage());
        if (original != null && isSameAllergen(allergy, original)) {
            keepWhatTheFormDoesNotShow(allergy, original);
        }
        if ("on".equals(form.nonDrug()) || "off".equals(form.nonDrug())) {
            allergy.setNonDrug("on".equals(form.nonDrug()));
        }
        // A number of the search in DrugRef names a product only for a brand. Generics, ingredients and classes
        // are compared with a drug by their type and name.
        if (type == AllergyDrugIdentifierResolver.BRAND_TYPE_CODE) {
            var codes = new AllergyDrugIdentifierResolver(DRUG_REF).resolve(form.name(), allergenNo, original);
            allergy.setRegionalIdentifier(codes.din());
            allergy.setAtc(codes.atc());
        }
        return allergy;
    }

    private static void setAllergen(Allergy allergy, String allergenNo, int type, RxAllergyForm form) {
        allergy.setDescription(form.name());
        // Penicillins and sulfonamides were recorded under numbers that name other products in the present DrugRef
        // data. An amendment of such an allergy files it under the ATC class instead (#4576).
        var shortcut = AllergyAtcClass.Shortcut.recordedByLegacyShortcut(allergenNo, type, form.name());
        if (shortcut != null) {
            allergy.setTypeCode(AllergyAtcClass.TYPE_CODE);
            allergy.setAtc(shortcut.atcClass());
            return;
        }
        allergy.setTypeCode(type);
        allergy.setDrugrefId(allergenNo);
        if (type == AllergyAtcClass.TYPE_CODE) {
            allergy.setAtc(AllergyAtcClass.classCode(form.atc()));
        }
    }

    private static void setStartDate(Allergy allergy, String startDate) {
        if (startDate.isEmpty()) {
            return;
        }
        switch (StringUtils.countMatches(startDate, '-')) {
            case 0 -> {
                allergy.setStartDate(RxUtil.StringToDate(startDate, "yyyy"));
                allergy.setStartDateFormat(PartialDate.YEARONLY);
            }
            case 1 -> {
                allergy.setStartDate(RxUtil.StringToDate(startDate, "yyyy-MM"));
                allergy.setStartDateFormat(PartialDate.YEARMONTH);
            }
            default -> allergy.setStartDate(RxUtil.StringToDate(startDate, "yyyy-MM-dd"));
        }
    }

    private static boolean isSameAllergen(Allergy allergy, Allergy original) {
        int type = allergy.getTypeCode();
        return Integer.valueOf(type).equals(original.getTypeCode())
                && Objects.equals(allergy.getDescription(), original.getDescription())
                && (type == FREE_TEXT_TYPE_CODE || Objects.equals(StringUtils.trimToNull(allergy.getDrugrefId()),
                        StringUtils.trimToNull(original.getDrugrefId())))
                && (type != AllergyAtcClass.TYPE_CODE || allergy.getAtc().isEmpty()
                        || allergy.getAtc().equals(original.getAtc()));
    }

    /** An import can know more about an allergen than the form asks for. */
    private static void keepWhatTheFormDoesNotShow(Allergy allergy, Allergy original) {
        allergy.setReactionType(original.getReactionType());
        int type = allergy.getTypeCode();
        if (type == FREE_TEXT_TYPE_CODE) {
            allergy.setRegionalIdentifier(original.getRegionalIdentifier());
        }
        if (type == FREE_TEXT_TYPE_CODE || type == AllergyAtcClass.TYPE_CODE) {
            allergy.setNonDrug(original.isNonDrug());
            // The form names only classes of at least four characters; an import can hold a group such as J01.
            if (allergy.getAtc().isEmpty()) {
                allergy.setAtc(StringUtils.trimToNull(original.getAtc()));
            }
        }
    }
}
