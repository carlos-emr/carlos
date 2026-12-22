/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** Chart defaults for a new passport only. Never infer a new record from a partially filled second page. */
final class NativePassportWorkflow {
    private static final Pattern AS_NEEDED = Pattern.compile("\\bPRN\\b", Pattern.CASE_INSENSITIVE);
    private static final int MEDICATION_ROWS = 14;
    private static final int DATE_COLUMNS = 7;
    private static final Map<String, String> VACCINES = Map.of(
            "Inf", "flu", "Pneu-C", "pneumoVacc", "Td", "td", "HA", "hepa", "HB", "hepb");

    private NativePassportWorkflow() {}

    static void physician(Map<String, String> values, Demographic chart) {
        var providerNo = chart.getProviderNo();
        if (providerNo == null || providerNo.isBlank()) return;
        var provider = SpringUtils.getBean(ProviderManager.class).getProvider(providerNo);
        physician(values, provider);
    }

    static void physician(Map<String, String> values, Provider provider) {
        if (provider == null) return;
        values.put("pg1_msp", text(provider.getOhipNo()));
        if (!text(provider.getLastName()).isBlank()) values.put("pg1_md", "Dr. " + provider.getLastName());
    }

    static Map<String, String> populate(Map<String, String> row, LoggedInInfo actor, SecurityInfoManager security,
                                        int patient) {
        var owner = Integer.toString(patient);
        boolean prescriptions = security.hasPrivilege(actor, "_rx", SecurityInfoManager.READ, owner);
        boolean preventions = security.hasPrivilege(actor, "_prevention", SecurityInfoManager.READ, owner);
        return populate(row, patient, prescriptions, preventions,
                () -> SpringUtils.getBean(DrugDao.class).findByDemographicIdOrderByPosition(patient, false),
                () -> PreventionData.getPreventionData(actor, patient),
                code -> PreventionDisplayConfig.getInstance().getPrevention(code));
    }

    /** Publish each complete source atomically. Include any warning in the draft fingerprint. */
    static Map<String, String> populate(Map<String, String> row, int patient, boolean prescriptions,
                                       boolean preventions, Supplier<List<Drug>> drugs,
                                       Supplier<List<Map<String, Object>>> immunizations,
                                       Function<String, Map<String, String>> catalogue) {
        if (!Integer.toString(patient).equals(row.get("demographic_no"))) {
            throw new SecurityException("Passport patient mismatch");
        }
        var notices = new HashMap<String, String>();
        if (!prescriptions) {
            notices.put("rx", "Medication history could not be read. Verify medications before saving.");
        } else {
            var values = new HashMap<String, String>();
            try {
                medications(values, patient, drugs.get(), notices);
                row.putAll(values);
            } catch (SecurityException denied) {
                throw denied;
            } catch (RuntimeException unavailable) {
                MiscUtils.getLogger().warn("Health passport prescription read unavailable ({})",
                        unavailable.getClass().getSimpleName());
                notices.put("rx", "Medication history could not be loaded. Check the chart and reload before saving.");
            }
        }
        if (!preventions) {
            notices.put("immunizations", "Immunization history could not be read. Verify dates before saving.");
        } else {
            var values = new HashMap<String, String>();
            try {
                vaccines(values, immunizations.get(), notices, catalogue);
                row.putAll(values);
            } catch (SecurityException denied) {
                throw denied;
            } catch (RuntimeException unavailable) {
                MiscUtils.getLogger().warn("Health passport immunization read unavailable ({})",
                        unavailable.getClass().getSimpleName());
                notices.put("immunizations", "Immunization dates could not be loaded. Check the chart and reload before saving.");
            }
        }
        return Map.copyOf(notices);
    }

    private static void medications(Map<String, String> values, int patient, List<Drug> drugs,
                                    Map<String, String> notices) {
        if (drugs.size() > 2 * MEDICATION_ROWS) {
            notices.put("moreDrugs", "The passport holds 28 medications. Review additional prescriptions in the chart.");
        }
        for (int index = 0; index < Math.min(drugs.size(), 2 * MEDICATION_ROWS); index++) {
            var drug = drugs.get(index);
            if (!Objects.equals(drug.getDemographicId(), patient)) throw new SecurityException("Medication patient mismatch");
            var prefix = index < MEDICATION_ROWS ? "pg1_" : "pg2_";
            var line = index % MEDICATION_ROWS + 1;
            var brand = text(drug.getBrandName());
            var name = brand.isBlank() ? text(drug.getCustomName()) : brand;
            if (name.isBlank()) notices.put("unnamed", "A prescription is missing its name. Check the chart.");
            values.put(prefix + "medName" + line, name);
            values.put(prefix + "date" + line, date(drug.getRxDate()));
            // Drug's primitive getters and the old Prescription projection turn SQL NULL into zero.
            var low = drug.recordedTakeMin();
            var high = drug.recordedTakeMax();
            String range = low == null || high == null ? "" : DoseText.range(low, high);
            String dose = Objects.requireNonNullElse(drug.getCdsDoseText(), range);
            if (dose.isBlank()) {
                notices.put("dose", "A medication dose is missing or incomplete. Verify the original prescription.");
            }
            values.put(prefix + "dose" + line, dose);
            values.put(prefix + "howOften" + line, frequency(drug, range));
        }
    }

    private static String frequency(Drug drug, String range) {
        // Keep the recorded PRN flag even if there is no schedule. Never prefix an imported
        // textual dose with a placeholder zero from its legacy numeric columns.
        String code = text(drug.getFreqCode()).strip();
        String directions = code;
        if (!range.isEmpty() && !("0".equals(range) && (code.isEmpty() || drug.getCdsDoseText() != null))) {
            directions = code.isEmpty() ? range : range + " " + code;
        }
        if (!drug.isPrn() || AS_NEEDED.matcher(directions).find()) return directions;
        return directions.isEmpty() ? "PRN" : directions + " PRN";
    }

    private enum Category { VACCINE, SCREENING, REVIEW }

    /** Follow the prevention catalogue. Injection layout alone also covers screening skin tests. */
    private static Category category(Map<String, String> item) {
        if (item == null) return Category.REVIEW;
        if (uncertain(item)) return Category.VACCINE;
        String heading = item.get("headingName");
        String layout = item.get("layout");
        String name = item.get("name");
        boolean injection = "injection".equals(layout) || "h1n1".equals(layout);
        boolean screening = "Screenings".equals(heading);
        if (!text(item.get("healthCanadaType")).isBlank()) {
            return injection && !screening ? Category.VACCINE : Category.REVIEW;
        }
        if (screening && (injection || "PAPMAM".equals(layout) || "history".equals(layout))) {
            return Category.SCREENING;
        }
        if ("Other".equals(heading)) return other(name, layout);
        return Category.REVIEW;
    }

    /** The vaccine catalogue has no unique code for the recorded name. The dose itself is not in doubt. */
    private static boolean uncertain(Map<String, String> item) {
        return item != null && Boolean.parseBoolean(item.get("catalogueUncertain"));
    }

    private static Category other(String name, String layout) {
        if ("OtherA".equals(name) && "injection".equals(layout)) return Category.VACCINE;
        if ("OtherB".equals(name) && "PAPMAM".equals(layout)) return Category.SCREENING;
        return Category.REVIEW;
    }

    private static void vaccines(Map<String, String> values, List<Map<String, Object>> events,
                                 Map<String, String> notices, Function<String, Map<String, String>> catalogue) {
        var dates = new HashMap<String, Integer>();
        var others = new HashMap<String, Integer>();
        for (var event : events) {
            addEvent(event, catalogue, values, notices, dates, others);
        }
    }

    private static void addEvent(Map<String, Object> event, Function<String, Map<String, String>> catalogue,
                                 Map<String, String> values, Map<String, String> notices,
                                 Map<String, Integer> dates, Map<String, Integer> others) {
        var status = (String) event.get("refused");
        // The clinical source reports refused (1) and ineligible (2) alongside performed
        // (0) and completed externally (3). Only performed vaccinations have administration dates.
        if ("1".equals(status) || "2".equals(status)) return;
        var original = (String) event.get("type");
        var code = PreventionTypeAliases.current(original);
        var item = code == null || code.isBlank() ? null : catalogue.apply(code);
        if (item == null && !Objects.equals(code, original)) item = catalogue.apply(original);
        var kind = category(item);
        if (kind == Category.SCREENING) return;
        if (kind == Category.REVIEW || uncertain(item)) {
            notices.put("unclassified", "Some prevention types could not be classified. Verify vaccinations in the chart.");
        }
        if (kind == Category.REVIEW) return;
        if (!("0".equals(status) || "3".equals(status))
                || !(event.get("prevention_date_asDate") instanceof Date administered)) {
            notices.put("uncertain", "Some immunization records have incomplete details. Review the original chart.");
            return;
        }
        addVaccine(values, notices, dates, others, code, administered);
    }

    private static void addVaccine(Map<String, String> values, Map<String, String> notices,
                                   Map<String, Integer> dates, Map<String, Integer> others, String code,
                                   Date administered) {
        var occurrence = dates.merge(code, 1, Integer::sum);
        var vaccine = VACCINES.get(code);
        boolean continued = "Inf".equals(code) && occurrence > DATE_COLUMNS;
        if (continued) occurrence -= DATE_COLUMNS;
        if (occurrence > DATE_COLUMNS) {
            moreDates(notices);
            return;
        }
        var page = continued ? "pg2_" : "pg1_";
        if (vaccine == null) {
            int slot = others.computeIfAbsent(code, _ -> others.size());
            if (slot > 5) {
                moreDates(notices);
                return;
            }
            if (slot > 0) page = "pg2_";
            String suffix = slot == 0 ? "" : Integer.toString(slot);
            values.put(page + "otherVac" + suffix, code);
            vaccine = "other" + suffix;
        }
        values.put(page + vaccine + "Date" + occurrence, date(administered));
    }

    private static void moreDates(Map<String, String> notices) {
        notices.put("moreDates", "Some immunizations do not fit on the passport. Review the remaining dates in the chart.");
    }

    private static String date(Date value) {
        if (value == null) return null;
        if (value instanceof java.sql.Date local) return local.toLocalDate().toString();
        return value.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().toString();
    }

    private static String text(String value) {
        return "null".equalsIgnoreCase(value) ? "" : Objects.requireNonNullElse(value, "");
    }
}
