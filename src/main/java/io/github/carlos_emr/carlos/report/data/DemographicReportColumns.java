/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.data;

import io.github.carlos_emr.carlos.phone.PhoneColumn;

import java.util.Map;
import java.util.Set;

/**
 * Fixed SQL expressions for the demographic report checkboxes.
 * A new column needs a checkbox, title and an expression here.
 *
 * @since 2026-12-04
 */
public final class DemographicReportColumns {
    private static final Map<String, String> PROJECTIONS = Map.ofEntries(
            Map.entry("demographic_no", "d.demographic_no"),
            Map.entry("last_name", "d.last_name"),
            Map.entry("first_name", "d.first_name"),
            Map.entry("address", "d.address"),
            Map.entry("city", "d.city"),
            Map.entry("province", "d.province"),
            Map.entry("postal", "d.postal"),
            Map.entry("phone", "d.phone"),
            Map.entry("phone2", "d.phone2"),
            Map.entry("email", "d.email"),
            Map.entry("year_of_birth", "d.year_of_birth"),
            Map.entry("month_of_birth", "d.month_of_birth"),
            Map.entry("date_of_birth", "d.date_of_birth"),
            Map.entry("hin", "d.hin"),
            Map.entry("ver", "CAST(d.ver as CHAR)"),
            Map.entry("roster_status", "d.roster_status"),
            Map.entry("patient_status", "d.patient_status"),
            Map.entry("date_joined", "d.date_joined"),
            Map.entry("chart_no", "d.chart_no"),
            Map.entry("provider_no", "d.provider_no"),
            Map.entry("provider_name", "concat(p.last_name,', ',p.first_name) provider_name"),
            Map.entry("sex", "d.sex"),
            Map.entry("end_date", "d.end_date"),
            Map.entry("eff_date", "d.eff_date"),
            Map.entry("pcn_indicator", "d.pcn_indicator"),
            Map.entry("hc_type", "d.hc_type"),
            Map.entry("hc_renew_date", "d.hc_renew_date"),
            Map.entry("family_doctor", "d.family_doctor"),
            Map.entry("newsletter", "d.newsletter")
    );

    private DemographicReportColumns() {
    }

    /** Format only predefined current contact columns. Keep custom SQL reports as authored. */
    public static String display(String key, String value) {
        return "phone".equals(key) || "phone2".equals(key) ? PhoneColumn.shown(value) : value;
    }

    public static String projection(String key) {
        String expression = key == null ? null : PROJECTIONS.get(key);
        if (expression == null) {
            throw new IllegalArgumentException("Unknown demographic report column");
        }
        return expression;
    }

    public static void requireKnown(String[] select) {
        if (select != null) {
            for (String key : select) {
                projection(key);
            }
        }
    }

    public static Set<String> keys() {
        return PROJECTIONS.keySet();
    }
}
