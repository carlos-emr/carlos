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
package io.github.carlos_emr.carlos.form.structured.service;

import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Read-only projection of clinic presets onto the permitted controls of a new lab order. */
public final class LabOrderPresets {
    private LabOrderPresets() {}

    /** Only the caller's form-specific view may translate these flags to legacy markup. */
    public record Result(LegacyFormValues defaults, List<String> warnings) {
        public Result {
            warnings = List.copyOf(warnings);
        }
    }

    /**
     * Supply the keys approved for preset use by the verified edition contract. Metadata, clinician
     * identities, payer selection and chart fields must never be derived from a preset.
     */
    public static Result resolve(FrmLabReqPreSetDao dao, int source, String preset,
                                 FormBindings bindings, Set<String> allowed) {
        var controls = new HashMap<String, Kind>();
        for (var field : bindings.fields()) {
            if (allowed.contains(field.key()) && !field.readOnly() && field.group() == null
                    && (field.kind() == Kind.TEXT || field.kind() == Kind.TEXTAREA || field.kind() == Kind.CHECKBOX)) {
                controls.put(field.key(), field.kind());
            }
        }
        if (!controls.keySet().equals(allowed)) {
            throw new IllegalArgumentException("Unsupported lab preset controls");
        }
        return resolve(dao, source, preset, controls);
    }

    /** Resolve only a new order. Never query, merge or reapply defaults to a stored revision. */
    public static Result resolve(FrmLabReqPreSetDao dao, int source, String preset, Map<String, Kind> controls) {
        var flags = new HashMap<String, Boolean>();
        var text = new HashMap<String, String>();
        var warnings = new ArrayList<String>();
        if (source == 0 && preset != null) {
            var choices = new TreeMap<String, Set<String>>();
            for (var row : dao.findActiveByLabType(preset)) {
                choices.computeIfAbsent(row.getPropertyName(), _ -> new TreeSet<>()).add(row.getPropertyValue());
            }
            if (choices.isEmpty()) {
                warnings.add("This lab preset has no active tests. Select the required tests manually.");
            }
            choices.forEach((key, values) -> {
                Kind kind = controls.get(key);
                String value = values.iterator().next();
                if (key.equals("vitd_insured") || key.equals("vitd_uninsured")) {
                    // Both choices make an eligibility or payment declaration for the individual patient.
                    warnings.add("A preset requested Vitamin D testing. Review eligibility and choose coverage manually.");
                } else if (kind == null) {
                    warnings.add("This edition cannot apply the preset field " + key + ".");
                } else if (values.size() != 1) {
                    warnings.add("Conflicting defaults for " + label(key) + " (“" + String.join("” and “", values)
                            + "”). No choice was made for this field.");
                } else if (kind == Kind.CHECKBOX && flag(value) != null) {
                    flags.put(key, flag(value));
                } else if (kind == Kind.TEXTAREA || kind == Kind.TEXT && !value.contains("\n") && !value.contains("\r")) {
                    text.put(key, value);
                } else {
                    warnings.add("Invalid default “" + value + "” for " + label(key) + ". This field was left unchanged.");
                }
            });
        }
        return new Result(new LegacyFormValues(text, flags, Map.of()), warnings);
    }

    /** Recognize only explicit legacy checkbox spellings, including prenatal handoff values. */
    public static Boolean flag(String value) {
        return switch (value) {
            case "checked", "checked='checked'", "checked=\"checked\"", "on", "1" -> true;
            case "", "off", "0" -> false;
            default -> null;
        };
    }

    private static String label(String key) {
        if (key.startsWith("o_otherTests")) return "additional test " + key.substring("o_otherTests".length());
        return "m_chlamydia".equals(key) ? "Chlamydia" : key;
    }
}
