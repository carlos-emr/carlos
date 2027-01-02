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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.Vector;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;

/** Finds the drugs, substances and drug classes in DrugRef that an allergy can be recorded against. */
@Service
public class AllergenSearchService {

    private static final String BRAND = String.valueOf(RxDrugRef.CAT_BRAND);

    /** The categories of DrugRef that an allergy can have as its type. */
    private static final List<String> CATEGORIES = List.of(String.valueOf(RxDrugRef.CAT_ATC),
            String.valueOf(RxDrugRef.CAT_AHFS), String.valueOf(RxDrugRef.CAT_GENERIC),
            String.valueOf(RxDrugRef.CAT_COMPOSITE_GENERIC), BRAND, String.valueOf(RxDrugRef.CAT_ACTIVE_INGREDIENT));

    /**
     * What a search found.
     *
     * @param byCategory the matches of each category
     * @param byName     the matches in the order of their names, one for each name
     * @param classes    the drug classes of the brands among them
     */
    public record Allergens(Map<String, List<Allergy>> byCategory, Map<String, Allergy> byName, DrugClasses classes) {

        private static final Allergens NONE = new Allergens(Map.of(), Map.of(), DrugClasses.NONE);
    }

    /**
     * The drug classes of some brands.
     *
     * @param byBrand  the classes by the DrugRef number of the brand
     * @param complete whether DrugRef gave a usable answer for all of the brands
     */
    public record DrugClasses(Map<String, List<DrugClass>> byBrand, boolean complete) {

        private static final DrugClasses NONE = new DrugClasses(Map.of(), true);
    }

    public record DrugClass(String id, String name) {
    }

    /** @return what was found, or {@code null} if DrugRef gave no answer that can be used */
    public Allergens search(String text, List<String> categories) {
        boolean wildcardRightOnly = Boolean.parseBoolean(CarlosProperties.getInstance()
                .getProperty("allergies.search_right_wildcard_only", "false"));
        Vector<?> rows = new RxDrugRef()
                .list_search_element_select_categories(text, new Vector<>(categories), wildcardRightOnly);
        if (rows == null) {
            return null;
        }
        if (rows.isEmpty() || isNoneFound(rows)) {
            return Allergens.NONE;
        }
        Map<String, List<Allergy>> byCategory = new HashMap<>();
        Map<String, Allergy> byName = new TreeMap<>();
        for (Object row : rows) {
            Allergy allergen = readAllergen(row);
            if (allergen == null) {
                return null;
            }
            byCategory.computeIfAbsent(String.valueOf(allergen.getTypeCode()), _ -> new ArrayList<>()).add(allergen);
            byName.putIfAbsent(allergen.getDescription(), allergen);
        }
        return new Allergens(byCategory, byName, findClasses(byCategory.getOrDefault(BRAND, List.of())));
    }

    /** DrugRef answers a search without a match with one row of this text. */
    private static boolean isNoneFound(List<?> rows) {
        return rows.size() == 1 && "None found".equals(text(rows.getFirst(), "name"))
                && "0".equals(text(rows.getFirst(), "id"));
    }

    private static Allergy readAllergen(Object row) {
        String id = text(row, "id");
        String name = text(row, "name");
        String category = text(row, "category");
        if (StringUtils.isAnyBlank(id, name) || "0".equals(id) || !CATEGORIES.contains(category)) {
            return null;
        }
        Allergy allergen = new Allergy();
        allergen.setTypeCode(Integer.valueOf(category));
        allergen.setDrugrefId(id);
        allergen.setDescription(name);
        return allergen;
    }

    private static DrugClasses findClasses(List<Allergy> brands) {
        boolean wanted = Boolean.parseBoolean(CarlosProperties.getInstance()
                .getProperty("allergies.include_ahfs_class_in_results", "true"));
        if (brands.isEmpty() || !wanted) {
            return DrugClasses.NONE;
        }
        Vector<String> brandIds = new Vector<>();
        brands.forEach(brand -> brandIds.add(brand.getDrugrefId()));
        Vector<?> rows = new RxDrugRef().list_drug_class(brandIds);
        if (rows == null) {
            return new DrugClasses(Map.of(), false);
        }
        Map<String, List<DrugClass>> byBrand = new HashMap<>();
        boolean complete = true;
        for (Object row : rows) {
            String brandId = text(row, "id_drug");
            DrugClass drugClass = new DrugClass(text(row, "id_class"), text(row, "name"));
            // DrugRef reports a failed query as a row about pharmaceutical forms, which has none of these.
            if (StringUtils.isAnyBlank(brandId, drugClass.id(), drugClass.name())) {
                complete = false;
            } else {
                byBrand.computeIfAbsent(brandId, _ -> new ArrayList<>()).add(drugClass);
            }
        }
        return new DrugClasses(byBrand, complete);
    }

    private static String text(Object row, String field) {
        return row instanceof Map<?, ?> fields ? Objects.toString(fields.get(field), "") : "";
    }
}
