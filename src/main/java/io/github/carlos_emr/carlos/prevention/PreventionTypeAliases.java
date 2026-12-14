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
package io.github.carlos_emr.carlos.prevention;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The prevention type codes CARLOS retired, and the code each one is recorded under now
 * (issue #6987).
 *
 * <p>OSCAR 19 recorded immunizations under clinic-facing names: {@code Flu}, {@code Pneumovax},
 * {@code MMRV}. CARLOS records them under the Health Canada abbreviations of
 * {@code PreventionItems.xml}: {@code Inf}, {@code Pneu-P-23}, {@code MMR-Var}. The OSCAR 19 import
 * rewrites stored rows with the same table ({@code PREVENTION_TYPE_MAP} in
 * {@code debian/assets/o19-manifest/o19map_schema.json}); {@code PreventionTypeAliasesUnitTest}
 * fails when the two differ.</p>
 *
 * <p>Whatever names a prevention type may use either code: shipped flowsheets, flowsheets a clinic
 * customised before it migrated, report definitions, and rows that reached the table without
 * passing through the import. A lookup by type therefore asks for every code the type has been
 * stored under ({@link #storedNames(String)}), and a page that needs the type's definition asks
 * for the current one ({@link #current(String)}).</p>
 *
 * <p>Codes are compared exactly. {@code dTap} is a retired code for {@code Tdap}, and
 * {@code DTaP} is a different vaccine.</p>
 *
 * @since 2026-12-08
 */
public final class PreventionTypeAliases {

    private static final Map<String, String> RETIRED_TO_CURRENT = Map.ofEntries(
            Map.entry("CHOLERA", "Chol-O"),
            Map.entry("DTaP-HBV-IPV-Hib", "DTaP-HB-IPV-Hib"),
            Map.entry("Flu", "Inf"),
            Map.entry("HPV Vaccine", "HPV"),
            Map.entry("HepA", "HA"),
            Map.entry("HepAB", "HAHB"),
            Map.entry("HepB", "HB"),
            Map.entry("MMRV", "MMR-Var"),
            Map.entry("MenC-C", "Men-C-C"),
            Map.entry("Pneumovax", "Pneu-P-23"),
            Map.entry("Rabies", "Rab"),
            Map.entry("Typhoid", "Typh-I"),
            Map.entry("VZ", "Var"),
            Map.entry("Zostavax", "LZV"),
            Map.entry("dTap", "Tdap"));

    private PreventionTypeAliases() {
    }

    /**
     * The retired codes and the code that replaced each.
     *
     * @return an unmodifiable map from retired code to current code
     */
    public static Map<String, String> retiredToCurrent() {
        return RETIRED_TO_CURRENT;
    }

    /**
     * The code a prevention type is recorded under now.
     *
     * @param type a prevention type code, current or retired; may be null
     * @return the current code when {@code type} is a retired one, otherwise {@code type} unchanged
     */
    public static String current(String type) {
        return type == null ? null : RETIRED_TO_CURRENT.getOrDefault(type, type);
    }

    /**
     * Every code a prevention type may be stored under.
     *
     * @param type a prevention type code, current or retired; may be null
     * @return the current code first, then the retired codes it replaced in alphabetical order;
     *         only {@code type} itself when no code was ever retired for it; empty for a null
     *         type, which no record is stored under
     */
    public static List<String> storedNames(String type) {
        if (type == null) {
            return List.of();
        }
        String current = current(type);
        List<String> names = new ArrayList<>();
        names.add(current);
        RETIRED_TO_CURRENT.entrySet().stream()
                .filter(entry -> entry.getValue().equals(current))
                .map(Map.Entry::getKey)
                .sorted()
                .forEach(names::add);
        return List.copyOf(names);
    }
}
