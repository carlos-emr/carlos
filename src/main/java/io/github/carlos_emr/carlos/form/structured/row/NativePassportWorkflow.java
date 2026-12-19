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
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Chart defaults for a new passport only. Never infer a new record from a partially filled second page. */
final class NativePassportWorkflow {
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
                () -> new RxPrescriptionData().getPrescriptionsByPatient(patient),
                () -> PreventionData.getPreventionData(actor, patient));
    }

    /** Publish each complete source atomically. Include any warning in the draft fingerprint. */
    static Map<String, String> populate(Map<String, String> row, int patient, boolean prescriptions,
                                       boolean preventions, Supplier<Prescription[]> drugs,
                                       Supplier<List<Map<String, Object>>> immunizations) {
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
                vaccines(values, immunizations.get(), notices);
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

    private static void medications(Map<String, String> values, int patient, Prescription[] drugs,
                                    Map<String, String> notices) {
        if (drugs.length > 2 * MEDICATION_ROWS) {
            notices.put("moreDrugs", "The passport holds 28 medications. Review additional prescriptions in the chart.");
        }
        for (int index = 0; index < Math.min(drugs.length, 2 * MEDICATION_ROWS); index++) {
            var drug = drugs[index];
            if (drug.getDemographicNo() != patient) throw new SecurityException("Medication patient mismatch");
            var prefix = index < MEDICATION_ROWS ? "pg1_" : "pg2_";
            var line = index % MEDICATION_ROWS + 1;
            var brand = text(drug.getBrandName());
            var name = brand.isBlank() ? text(drug.getCustomName()) : brand;
            if (name.isBlank()) notices.put("unnamed", "A prescription is missing its name. Check the chart.");
            values.put(prefix + "medName" + line, name);
            values.put(prefix + "date" + line, date(drug.getRxDate()));
            values.put(prefix + "dose" + line, text(drug.getDosageDisplay()));
            // The legacy frequency formatter concatenates the literal "null" when the code is absent.
            values.put(prefix + "howOften" + line, text(drug.getFrequencyCode()).isBlank()
                    ? "" : text(drug.getFullFrequency()));
        }
    }

    private static void vaccines(Map<String, String> values, List<Map<String, Object>> events,
                                 Map<String, String> notices) {
        var dates = new HashMap<String, Integer>();
        var others = new HashMap<String, Integer>();
        for (var event : events) {
            var status = (String) event.get("refused");
            // The clinical source reports refused (1) and ineligible (2) alongside performed
            // (0) and completed externally (3). Only performed vaccinations have administration dates.
            if ("1".equals(status) || "2".equals(status)) continue;
            var code = PreventionTypeAliases.current((String) event.get("type"));
            if (!("0".equals(status) || "3".equals(status)) || code == null || code.isBlank()
                    || !(event.get("prevention_date_asDate") instanceof Date administered)) {
                notices.put("uncertain", "Some immunization records have incomplete details. Review the original chart.");
                continue;
            }
            var occurrence = dates.merge(code, 1, Integer::sum);
            var vaccine = VACCINES.get(code);
            boolean continued = "Inf".equals(code) && occurrence > DATE_COLUMNS;
            if (continued) occurrence -= DATE_COLUMNS;
            if (occurrence > DATE_COLUMNS) {
                moreDates(notices);
                continue;
            }
            var page = continued ? "pg2_" : "pg1_";
            if (vaccine == null) {
                int slot = others.computeIfAbsent(code, _ -> others.size());
                if (slot > 5) {
                    moreDates(notices);
                    continue;
                }
                if (slot > 0) page = "pg2_";
                String suffix = slot == 0 ? "" : Integer.toString(slot);
                values.put(page + "otherVac" + suffix, code);
                vaccine = "other" + suffix;
            }
            values.put(page + vaccine + "Date" + occurrence, date(administered));
        }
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
