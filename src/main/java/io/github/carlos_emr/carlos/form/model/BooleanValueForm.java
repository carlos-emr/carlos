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


package io.github.carlos_emr.carlos.form.model;

import io.github.carlos_emr.carlos.form.StaleFormRevisionException;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntFunction;

public interface BooleanValueForm {

    Integer getId();

    Map<String, FormBooleanValue> getBooleanValueMap();

    void setBooleanValueMap(Map<String, FormBooleanValue> booleanValueMap);

    String getFormTable();

    /** The legacy demographic getters have different return types. Validate ownership before unboxing. */
    Integer choiceOwner();

    private static Map<String, String> groups(String[] names, String[] suffixes) {
        var groups = new HashMap<String, String>();
        for (String name : names) {
            for (String suffix : suffixes) groups.put(name + suffix, name);
        }
        return groups;
    }

    /** Keep missing choices unanswered, and never use a stored field name to replace scalar patient data. */
    default void projectBooleanValues(Properties props, String[] names, String[] suffixes) {
        var groups = groups(names, suffixes);
        var empty = new TreeSet<String>();
        var unavailable = new TreeSet<String>();
        for (var entry : getBooleanValueMap().entrySet()) {
            String key = entry.getKey();
            String group = groups.get(key);
            var flag = entry.getValue();
            if (flag.unsupported()) props.setProperty("__unavailableChoices", "true");
            if (group == null || props.containsKey(key)) continue;
            props.setProperty(key, Boolean.TRUE.equals(flag.getValue()) ? "checked='checked'" : "");
            // A standalone checkbox has no discussion default. A recorded radio option,
            // even a zero or SQL null, distinguishes an empty group from an absent one.
            if (!key.equals(group) && !Boolean.TRUE.equals(flag.getValue())) empty.add(group);
            if (flag.unsupported()) unavailable.add(key);
        }
        if (!empty.isEmpty()) props.setProperty("__emptyChoices", String.join(" ", empty));
        if (!unavailable.isEmpty()) {
            props.setProperty("__unavailableFields", String.join(" ", unavailable));
        }
    }

    /**
     * Earlier pages submitted display-only defaults as checked, even when they sent a clear list.
     * Only a handler that filters those hints can distinguish a new selection on a saved visit.
     */
    private void verifyDiscussionChoices(Properties props, String cleared, Map<String, FormBooleanValue> stored) {
        if (cleared != null && "2".equals(props.getProperty("__choiceHistoryVersion"))) return;
        for (var entry : getBooleanValueMap().entrySet()) {
            String name = entry.getKey();
            if (!name.endsWith("NotDiscussed") || !Boolean.TRUE.equals(entry.getValue().getValue())) continue;
            var previous = stored.get(name);
            if (previous == null || !Boolean.TRUE.equals(previous.getValue())) throw new StaleFormRevisionException();
        }
    }

    /**
     * The legacy stem/suffix inventory includes historical options with no input in the editor.
     * Without a clear list, an absent positive could be an unchecked control or an invisible one.
     * Require the current editor to confirm any clearing of a stored positive.
     */
    private Set<String> confirmedClears(String marker, Set<String> known, Map<String, FormBooleanValue> stored) {
        if (marker != null) return Set.copyOf(Arrays.asList(marker.split(" ")));
        var submitted = getBooleanValueMap();
        for (var entry : stored.entrySet()) {
            String key = entry.getKey();
            if (known.contains(key) && Boolean.TRUE.equals(entry.getValue().getValue()) && !submitted.containsKey(key)) {
                throw new StaleFormRevisionException();
            }
        }
        return Set.of();
    }

    /** Full HTML posts omit unchecked fields. Never infer that an omitted, unrendered choice was cleared. */
    default void preserveBooleanValues(Properties props, IntFunction<? extends BooleanValueForm> load,
                                       String[] names, String[] suffixes) {
        String revision = props.getProperty("formId");
        if (revision == null || revision.isBlank()) return;
        int id = Integer.parseInt(revision);
        if (id <= 0) return;
        var source = load.apply(id);
        if (source == null || !Integer.valueOf(id).equals(source.getId()) || !getFormTable().equals(source.getFormTable())
                || choiceOwner() == null || !choiceOwner().equals(source.choiceOwner())) {
            throw new SecurityException("Exact form revision unavailable");
        }
        var groups = groups(names, suffixes);
        var stored = source.getBooleanValueMap();
        String marker = props.getProperty("__clearedChoices");
        verifyDiscussionChoices(props, marker, stored);
        Set<String> cleared = confirmedClears(marker, groups.keySet(), stored);
        for (var entry : stored.entrySet()) {
            String key = entry.getKey();
            var flag = entry.getValue();
            if (flag.unsupported()) {
                throw new IllegalStateException("Review the original recorded choices before editing");
            }
            // Ancillary imported fields have no controls. Never take their values from the request.
            if (!groups.containsKey(key) || !Boolean.TRUE.equals(flag.getValue()) || !cleared.contains(key)) {
                var copy = new FormBooleanValue(getFormTable(), getId(), key, flag.getValue());
                getBooleanValueMap().putIfAbsent(key, copy);
            }
        }
    }
}
