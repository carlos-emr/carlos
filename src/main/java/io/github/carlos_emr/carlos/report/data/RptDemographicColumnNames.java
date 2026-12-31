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

package io.github.carlos_emr.carlos.report.data;

import java.util.Map;

/** The titles of the columns of the demographic report, as the table and the list "Order by" show them. */
public final class RptDemographicColumnNames {

    private static final Map<String, String> TITLES = Map.ofEntries(
            Map.entry("demographic_no", "Demographic #"),
            Map.entry("last_name", "Last Name"),
            Map.entry("first_name", "First Name"),
            Map.entry("address", "Address"),
            Map.entry("city", "City"),
            Map.entry("province", "Province"),
            Map.entry("postal", "Postal Code"),
            Map.entry("phone", "Phone"),
            Map.entry("phone2", "Phone 2"),
            Map.entry("year_of_birth", "Year of Birth"),
            Map.entry("month_of_birth", "Month of Birth"),
            Map.entry("date_of_birth", "Date of Birth"),
            Map.entry("hin", "HIN"),
            Map.entry("ver", "Version Code"),
            Map.entry("roster_status", "Roster Status"),
            Map.entry("patient_status", "Patient Status"),
            Map.entry("date_joined", "Date Joined"),
            Map.entry("chart_no", "Chart #"),
            Map.entry("provider_no", "Provider #"),
            Map.entry("provider_name", "Provider Name"),
            Map.entry("sex", "Sex"),
            Map.entry("end_date", "End Date"),
            Map.entry("eff_date", "Eff. Date"),
            Map.entry("pcn_indicator", "Pcn indicator"),
            Map.entry("hc_type", "HC Type"),
            Map.entry("hc_renew_date", "HC Renew Date"),
            Map.entry("family_doctor", "Family Doctor"),
            Map.entry("newsletter", "Newsletter"),
            Map.entry("email", "Email"));

    /** The provider is not a column of the patient, and the list does not offer the name. */
    private static final String PROVIDER_NAME = "provider_name";

    private RptDemographicColumnNames() {
    }

    /** @return {@code null} for a column that does not exist */
    public static String getColumnTitle(String column) {
        return column == null ? null : TITLES.get(column);
    }

    /**
     * What the rows are ordered by. The column carries the alias of the patient, because the provider has columns of the
     * same names.
     *
     * @param title as the list "Order by" offers it
     * @return {@code null} if the user chose no order
     */
    public static String getOrder(String title) {
        if ("Random".equals(title)) {
            return "rand()";
        }
        return TITLES.entrySet().stream()
                .filter(column -> column.getValue().equals(title) && !PROVIDER_NAME.equals(column.getKey()))
                .map(column -> "d." + column.getKey())
                .findFirst().orElse(null);
    }
}
