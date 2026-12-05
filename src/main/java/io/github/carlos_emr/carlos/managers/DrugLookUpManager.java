/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;


import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;
import org.springframework.stereotype.Service;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;

import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * DrugRef-backed implementation of {@link DrugLookUp} for searching medications and loading
 * product detail records.
 *
 * @since 2017-11-01
 */
@Service
public class DrugLookUpManager implements DrugLookUp {

    private static Logger logger = MiscUtils.getLogger();

    RxDrugRef newRxDrugRef() {
        return new RxDrugRef();
    }

    /**
     * Searches DrugRef drug elements matching the supplied name fragment.
     *
     * @param s String the drug name or search prefix
     * @return List&lt;DrugSearchTo1&gt; matching drug entries, or {@code null} on backend failure
     * @since 2017-11-01
     */
    @Override
    public List<DrugSearchTo1> search(String s) {
        if (s == null || s.isBlank()) {
            return new ArrayList<>();
        }

        RxDrugRef dr = newRxDrugRef();

        try {
            return mapSearchResults(dr.list_drug_element3(s, false));
        } catch (Exception e) {
            logger.error("Drug lookup search failed", e);
            return null;
        }

    }

    /**
     * Performs a full DrugRef element search matching the supplied query.
     *
     * @param s String the drug search query
     * @return List&lt;DrugSearchTo1&gt; matching drug entries, or {@code null} on backend failure
     * @since 2017-11-01
     */
    @Override
    public List<DrugSearchTo1> fullSearch(String s) {
        if (s == null || s.isBlank()) {
            return new ArrayList<>();
        }

        RxDrugRef dr = newRxDrugRef();

        try {
            return mapSearchResults(dr.list_drug_element(s));
        } catch (Exception e) {
            logger.error("Drug lookup fullSearch failed", e);
            return null;
        }

    }

    /**
     * Searches branded drug products associated with the supplied DrugRef element identifier.
     *
     * @param s String the DrugRef element identifier
     * @return List&lt;DrugSearchTo1&gt; matching branded drug entries, or {@code null} on backend failure
     * @since 2017-11-01
     */
    @Override
    public List<DrugSearchTo1> searchByElement(String s) {
        Integer parsedElementId = parseOptionalInteger(s);
        if (parsedElementId == null || parsedElementId <= 0) {
            return new ArrayList<>();
        }

        RxDrugRef dr = newRxDrugRef();

        try {
            return mapSearchResults(dr.list_brands_from_element(parsedElementId.toString()));
        } catch (Exception e) {
            logger.error("Drug lookup searchByElement failed", e);
            return null;
        }

    }

    /**
     * Loads detailed DrugRef metadata (ATC, DIN/regional identifier, dosage form, product name,
     * active-ingredient components, and generic name) for a positive integer DrugRef search ID.
     *
     * @param id String the DrugRef {@code cd_drug_search} primary key
     * @return DrugSearchTo1 populated detail transfer object, or {@code null} if the ID is blank,
     *         non-numeric, non-positive, or not found in DrugRef
     * @throws Exception if the DrugRef XML-RPC service fails
     * @since 2017-11-01
     */
    @Override
    public DrugSearchTo1 details(String id) throws Exception {
        Integer parsedId = parseOptionalInteger(id);
        if (parsedId == null || parsedId <= 0) {
            return null;
        }
        String canonicalId = parsedId.toString();

        RxDrugRef dr = newRxDrugRef();
        Map<?, ?> drug = dr.getDrug2(canonicalId, true);
        if (drug == null || drug.isEmpty()) {
            return null;
        }

        DrugSearchTo1 toReturn = new DrugSearchTo1();
        populateDetails(toReturn, drug, canonicalId, dr);
        return toReturn;

    }

    protected void extractAndPopulateDetails(DrugSearchTo1 t, Hashtable<?, ?> h, String id) throws Exception {
        if (t == null || h == null) {
            return;
        }
        populateDetails(t, h, id, newRxDrugRef());
    }

    private static List<DrugSearchTo1> mapSearchResults(List<?> rawRows) {
        List<DrugSearchTo1> drugs = new ArrayList<>();
        for (Object element : rawRows) {
            DrugSearchTo1 mapped = toSearchResult(element);
            if (mapped != null) {
                drugs.add(mapped);
            }
        }
        return drugs;
    }

    private static DrugSearchTo1 toSearchResult(Object element) {
        if (!(element instanceof Map<?, ?> row)) {
            return null;
        }
        Integer rowId = parseOptionalInteger(row.get("id"));
        if (rowId == null || rowId <= 0) {
            // DrugRef returns a placeholder {id="0", category="", name="None found"} row when no drugs match.
            return null;
        }
        DrugSearchTo1 temp = new DrugSearchTo1();
        if (row.get("name") instanceof String name) {
            temp.setName(name);
        }
        if (row.get("isInactive") instanceof Boolean inactive) {
            temp.setActive(!inactive);
        }
        temp.setId(rowId);
        temp.setCategory(parseOptionalInteger(row.get("category")));
        return temp;
    }

    private static void populateDetails(DrugSearchTo1 t, Map<?, ?> h, String id, RxDrugRef dr) throws Exception {
        if (h.get("atc") instanceof String atc) {
            t.setAtc(atc);
        }
        t.setRegionalId(parseOptionalInteger(h.get("regional_identifier")));
        if (h.get("drugForm") instanceof String drugForm) {
            t.setForm(drugForm);
        }
        t.setName(resolveDisplayName(h));
        populateComponents(t, h.get("components"));
        t.setGenericName(resolveGenericName(t, id, dr));
    }

    private static String resolveDisplayName(Map<?, ?> h) {
        String product = h.get("product") instanceof String p ? p : null;
        if (product != null && !product.isBlank()) {
            return product;
        }
        String ingredientSummary = h.get("name") instanceof String n ? n : null;
        if (ingredientSummary != null && !ingredientSummary.isBlank()) {
            return ingredientSummary;
        }
        return product != null ? product : ingredientSummary;
    }

    private static void populateComponents(DrugSearchTo1 t, Object rawComponents) {
        // DrugRef XML-RPC serializes Float component strengths as Strings (e.g. "8.0"), while
        // in-JVM callers/mocks may supply Number instances. Preserve exact component indices when
        // an entry is not a Map so downstream converters cannot mistake a later ingredient for index 0.
        if (!(rawComponents instanceof List<?> components)) {
            return;
        }
        for (Object element : components) {
            DrugSearchTo1.DrugComponentTo1 comp = new DrugSearchTo1.DrugComponentTo1();
            if (element instanceof Map<?, ?> o) {
                if (o.get("name") instanceof String compName) {
                    comp.setName(compName);
                }
                comp.setStrength(parseOptionalStrength(o.get("strength")));
                if (o.get("unit") instanceof String compUnit) {
                    comp.setUnit(compUnit);
                }
            }
            t.addComponent(comp);
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String resolveGenericName(DrugSearchTo1 t, String id, RxDrugRef dr) throws Exception {
        // Generic Name : { name=STRING, category=INT, id=INT }
        Integer genericLookupId = parseOptionalInteger(id);
        Map<?, ?> generic = (genericLookupId == null || genericLookupId <= 0)
                ? null : dr.getGenericName(genericLookupId.toString());
        String gn = generic != null && generic.get("name") instanceof String genericName ? genericName : null;

        // DrugRef returns "None found" when no generic link exists; fall back to the first
        // non-blank active ingredient name or product name.
        if (gn != null && !gn.isBlank() && !"none found".equals(gn.trim().toLowerCase(Locale.ROOT))) {
            return gn;
        }
        String firstComponentName = t.getComponents().isEmpty() ? null : t.getComponents().get(0).getName();
        return (firstComponentName != null && !firstComponentName.isBlank()) ? firstComponentName : t.getName();
    }

    private static Integer parseOptionalInteger(Object raw) {
        if (raw instanceof Integer || raw instanceof Short || raw instanceof Byte) {
            return ((Number) raw).intValue();
        }
        if (raw instanceof Long value) {
            return (value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE) ? value.intValue() : null;
        }
        if (raw instanceof Number number) {
            double value = number.doubleValue();
            if (!Double.isFinite(value) || Double.compare(value, Math.rint(value)) != 0
                    || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
                return null;
            }
            return (int) value;
        }
        return raw instanceof String text ? parseStringInteger(text) : null;
    }

    private static Integer parseStringInteger(String text) {
        if (text.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(text.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static Double parseOptionalStrength(Object raw) {
        if (raw instanceof Number number) {
            double value = number.doubleValue();
            return Double.isFinite(value) ? value : null;
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                double value = Double.parseDouble(text.trim());
                return Double.isFinite(value) ? value : null;
            } catch (NumberFormatException _) {
                return null;
            }
        }
        return null;
    }

}
