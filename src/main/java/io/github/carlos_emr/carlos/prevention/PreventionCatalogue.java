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

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import org.apache.commons.lang3.StringUtils;

/**
 * The same clinic choices for the prevention page and unattended CDS import.
 * A picklist name is a display key. Only the mapped SNOMED identifier can
 * establish that a catalogue entry replaces a configured vaccine.
 */
public record PreventionCatalogue(Map<String, CVCImmunization> details,
                                  Map<String, String> replacements,
                                  List<CVCImmunization> generics) {
    public static PreventionCatalogue resolve(Set<String> configured, CVCMappingDao mappings,
                                               CVCImmunizationDao vaccines, List<CVCImmunization> generics) {
        Map<String, CVCImmunization> details = new HashMap<>();
        Map<String, String> preferred = new HashMap<>();
        Set<String> used = new HashSet<>();
        for (String name : configured) {
            var mapping = mappings == null ? null : mappings.findByPreventionType(name);
            if (mapping == null || StringUtils.isBlank(mapping.getCvcSnomedId())) {
                continue;
            }
            String code = mapping.getCvcSnomedId();
            // A retired alias (Flu) can enrich the current choice (Inf),
            // but its preference cannot remove the current history key.
            if (Boolean.TRUE.equals(mapping.getPreferCVC()) && name.equals(mapping.getOscarName())) {
                preferred.put(name, code);
            } else {
                var vaccine = vaccines.findBySnomedConceptId(code);
                if (vaccine != null) {
                    details.put(name, vaccine);
                    used.add(code);
                }
            }
        }

        Map<String, CVCImmunization> offered = new LinkedHashMap<>();
        Set<String> ambiguous = new HashSet<>();
        for (var vaccine : generics) {
            String code = vaccine.getSnomedConceptId();
            String name = vaccine.getPicklistName();
            if (StringUtils.isBlank(name) || StringUtils.isBlank(code) || used.contains(code)) {
                continue;
            }
            // The add form resolves retired spellings to the current name.
            // A generic stored under a retired spelling would be unreachable.
            if (!name.equals(PreventionTypeAliases.current(name))) {
                continue;
            }
            if (configured.contains(name) && !code.equals(preferred.get(name))) {
                continue;
            }
            var previous = offered.putIfAbsent(name, vaccine);
            if (previous != null && !code.equals(previous.getSnomedConceptId())) {
                ambiguous.add(name);
            }
        }
        // Never pick an identity by catalogue row order. Keep the configured
        // item when its replacement is missing or has no unique display key.
        offered.keySet().removeAll(ambiguous);
        Map<String, List<String>> namesByCode = offered.values().stream().collect(
                java.util.stream.Collectors.groupingBy(CVCImmunization::getSnomedConceptId,
                        java.util.stream.Collectors.mapping(CVCImmunization::getPicklistName,
                                java.util.stream.Collectors.toList())));
        Map<String, String> replacements = new HashMap<>();
        preferred.forEach((name, code) -> {
            var names = namesByCode.getOrDefault(code, List.of());
            if (names.size() == 1) {
                replacements.put(name, names.getFirst());
            }
        });
        // Two picklist names for one code leave the configured item in place.
        // Do not append a generic with that same name and overwrite its lookup.
        offered.keySet().removeIf(name -> configured.contains(name) && !replacements.containsKey(name));
        return new PreventionCatalogue(Map.copyOf(details), Map.copyOf(replacements), List.copyOf(offered.values()));
    }
}
