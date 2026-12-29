/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.CVCMapping;
import org.apache.commons.lang3.StringUtils;

/**
 * The same clinic choices for the prevention page and unattended CDS import.
 * A picklist name is a display key. Only the mapped SNOMED identifier can
 * establish that a catalogue entry replaces a configured vaccine.
 */
public record PreventionCatalogue(Map<String, CVCImmunization> details,
                                  Map<String, String> replacements,
                                  List<CVCImmunization> generics,
                                  List<CVCImmunization> historyOnly,
                                  Map<String, List<String>> historicalNames,
                                  List<String> uncertainNames) {
    public PreventionCatalogue(Map<String, CVCImmunization> details, Map<String, String> replacements,
                               List<CVCImmunization> generics, List<CVCImmunization> historyOnly,
                               Map<String, List<String>> historicalNames) {
        this(details, replacements, generics, historyOnly, historicalNames, List.of());
    }

    public PreventionCatalogue(Map<String, CVCImmunization> details, Map<String, String> replacements,
                               List<CVCImmunization> generics) {
        this(details, replacements, generics, List.of(), Map.of());
    }

    public static PreventionCatalogue resolve(Set<String> configured, CVCMappingDao mappings,
                                               CVCImmunizationDao vaccines, List<CVCImmunization> generics) {
        Map<String, CVCImmunization> details = new HashMap<>();
        Map<String, String> configuredCodes = new HashMap<>();
        Map<String, String> preferred = new HashMap<>();
        Set<String> used = new HashSet<>();
        Set<String> disputedCodes = new HashSet<>();
        for (String name : configured) {
            // The DAO coalesces aliases only when code and preference both agree.
            // Keep every disputed code for finding saved names without choosing one.
            List<CVCMapping> candidates = mappings == null ? List.of() : mappings.findMultipleByOscarName(name);
            if (candidates.size() != 1) {
                for (var candidate : candidates) {
                    disputedCodes.add(candidate.getCvcSnomedId());
                }
                continue;
            }
            var mapping = candidates.getFirst();
            if (StringUtils.isBlank(name) || StringUtils.isBlank(mapping.getCvcSnomedId())) {
                continue;
            }
            String code = mapping.getCvcSnomedId();
            configuredCodes.put(name, code);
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

        // A stored name can still identify a dose even when no reliable code identifies
        // the vaccine. Keep just the name for those reads, never an arbitrary source row.
        Set<String> uncertain = new TreeSet<>();
        var offered = uniqueGenerics(configured, preferred, generics, disputedCodes, uncertain);
        // Index all distinct, coded names before filtering choices. A single concept
        // may have several historical spellings and no unique preferred replacement.
        var history = offered.values().stream()
                .filter(vaccine -> !configured.contains(vaccine.getPicklistName()))
                .toList();
        // A mapped concept already has an add option. OSCAR could have saved
        // earlier doses under its generic label, so retain that label for reads.
        // Never create a second lookup for an existing configured key.
        var historyOnly = history.stream()
                .filter(vaccine -> used.contains(vaccine.getSnomedConceptId()))
                .toList();
        offered.values().removeIf(vaccine -> used.contains(vaccine.getSnomedConceptId()));
        var replacements = uniqueReplacements(offered, preferred);
        // Two picklist names for one code leave the configured item in place.
        // Do not append a generic with that same name and overwrite its lookup.
        offered.keySet().removeIf(name -> configured.contains(name) && !replacements.containsKey(name));
        return new PreventionCatalogue(Map.copyOf(details), Map.copyOf(replacements),
                List.copyOf(offered.values()), historyOnly, indexHistory(history, configuredCodes),
                List.copyOf(uncertain));
    }

    /**
     * Every label for a uniquely mapped code can use its configured type, even
     * when there is no single preferred display label. Preserve the label itself
     * if several configured types own the code, including for lot lookups.
     */
    Map<String, String> addTypes() {
        Map<String, String> types = new HashMap<>();
        historicalNames.forEach((type, labels) ->
                labels.forEach(label -> types.merge(label, type, (first, other) -> label)));
        // A picklist entry named exactly like its configured type has no separate history key.
        replacements.values().forEach(label -> types.putIfAbsent(label, label));
        return types;
    }

    private static Map<String, CVCImmunization> uniqueGenerics(Set<String> configured,
                                                               Map<String, String> preferred,
                                                               List<CVCImmunization> generics,
                                                               Set<String> disputedCodes, Set<String> uncertain) {
        Map<String, CVCImmunization> offered = new LinkedHashMap<>();
        for (var vaccine : generics) {
            String code = vaccine.getSnomedConceptId();
            String name = vaccine.getPicklistName();
            if (!isEligible(name, code, configured, preferred)) {
                continue;
            }
            if (StringUtils.isBlank(code) || (!configured.contains(name) && disputedCodes.contains(code))) {
                uncertain.add(name);
                continue;
            }
            var previous = offered.putIfAbsent(name, vaccine);
            if (previous != null && !code.equals(previous.getSnomedConceptId())) {
                uncertain.add(name);
            }
        }
        // Never pick an identity by catalogue row order. Keep the configured
        // item when its replacement is missing or has no unique display key.
        offered.keySet().removeAll(uncertain);
        return offered;
    }

    private static boolean isEligible(String name, String code, Set<String> configured, Map<String, String> preferred) {
        if (StringUtils.isBlank(name)) {
            return false;
        }
        // The add form resolves retired spellings to the current name.
        // A generic stored under a retired spelling would be unreachable.
        return name.equals(PreventionTypeAliases.current(name))
                && (!configured.contains(name) || (preferred.containsKey(name) && preferred.get(name).equals(code)));
    }

    private static Map<String, List<String>> picklistNames(Collection<CVCImmunization> vaccines) {
        return vaccines.stream().collect(Collectors.groupingBy(CVCImmunization::getSnomedConceptId,
                Collectors.mapping(CVCImmunization::getPicklistName, Collectors.toUnmodifiableList())));
    }

    private static Map<String, List<String>> indexHistory(List<CVCImmunization> historicalVaccines,
                                                          Map<String, String> configuredCodes) {
        // A classic set can list just one of several configured names for a code.
        // Include its generic history even when another item supplies the add option.
        var byCode = picklistNames(historicalVaccines);
        Map<String, List<String>> history = new HashMap<>();
        configuredCodes.forEach((name, code) -> history.put(name, byCode.getOrDefault(code, List.of())));
        return Map.copyOf(history);
    }

    private static Map<String, String> uniqueReplacements(Map<String, CVCImmunization> offered,
                                                           Map<String, String> preferred) {
        var namesByCode = picklistNames(offered.values());
        Map<String, String> replacements = new HashMap<>();
        preferred.forEach((name, code) -> {
            var names = namesByCode.getOrDefault(code, List.of());
            if (names.size() == 1) {
                replacements.put(name, names.getFirst());
            }
        });
        return replacements;
    }
}
