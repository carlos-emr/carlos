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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.function.Function;

/**
 * The two checkboxes for a test are mutually exclusive declarations by the ordering clinician.
 * An unanswered pair is valid. A template or prenatal handoff can request review but cannot
 * declare a patient's eligibility or financial responsibility.
 */
public enum LabCoverage {
    PSA("PSA", "psa"),
    VITAMIN_D("Vitamin D", "vitd");

    private final String test;
    private final List<String> fields;

    LabCoverage(String test, String prefix) {
        this.test = test;
        fields = List.of(prefix + "_insured", prefix + "_uninsured");
    }

    /** The unnumbered requisition has neither declaration. */
    public static List<LabCoverage> forEdition(String edition) {
        return switch (edition) {
            case "LabReq07" -> List.of(PSA);
            case "LabReq10" -> List.of(PSA, VITAMIN_D);
            case null, default -> List.of();
        };
    }

    public List<String> fields() {
        return fields;
    }

    private static boolean requestsReview(String value) {
        return !Boolean.FALSE.equals(LabOrderPresets.flag(value));
    }

    private String manualReview(String origin, boolean supported) {
        if (!supported) return test + " coverage is unavailable on this edition. Review the " + origin + " manually.";
        return "The " + origin + " includes " + test + ". Verify OHIP eligibility or patient payment and choose coverage manually.";
    }

    /** Remove both keys from the local projection, retaining all other preset tests. */
    static void reviewPreset(Map<String, Set<String>> choices, Set<String> allowed, List<String> warnings) {
        for (var coverage : values()) {
            boolean review = false;
            for (String key : coverage.fields) {
                Set<String> entries = choices.remove(key);
                if (entries != null && entries.stream().anyMatch(LabCoverage::requestsReview)) review = true;
            }
            if (review) warnings.add(coverage.manualReview("preset", allowed.containsAll(coverage.fields)));
        }
    }

    /** Apply only to a detached draft, never the source session or a saved requisition. */
    public static void reviewDraft(String edition, Properties draft, List<String> warnings) {
        for (var coverage : values()) {
            boolean review = false;
            for (String key : coverage.fields) {
                String value = draft.getProperty(key);
                if (value == null) continue;
                review |= requestsReview(value);
                draft.remove(key);
                // A Properties object can inherit a checked value through its defaults.
                if (draft.getProperty(key) != null) draft.setProperty(key, "");
            }
            if (review) warnings.add(coverage.manualReview("prenatal order", forEdition(edition).contains(coverage)));
        }
    }

    private boolean ambiguous(Function<String, String> read) {
        boolean selected = false;
        for (String key : fields) {
            String raw = read.apply(key);
            if (raw == null) continue;
            Boolean value = LabOrderPresets.flag(raw);
            if (value == null || selected && value) return true;
            selected |= value;
        }
        return false;
    }

    /** Check the values from one revision or submission. Never infer a choice from the chart. */
    public static Optional<String> warning(String edition, Function<String, String> read) {
        var tests = forEdition(edition).stream().filter(coverage -> coverage.ambiguous(read))
                .map(coverage -> coverage.test).toList();
        if (tests.isEmpty()) return Optional.empty();
        return Optional.of("Review " + String.join(" and ", tests)
                + " coverage. Choose only one payment option per test before ordering.");
    }

    /** Keep conflicting history intact on unrelated edits. Refuse new or changed conflicts. */
    public static void validateEdits(String edition, Set<String> edited, Map<String, String> candidate) {
        for (var coverage : forEdition(edition)) {
            if (coverage.fields.stream().anyMatch(edited::contains) && coverage.ambiguous(candidate::get)) {
                throw new IllegalArgumentException("Conflicting test coverage");
            }
        }
    }

    /** The legacy PDF servlet treats any nonempty string, even "0", as a check mark. */
    public static void preparePrint(String edition, Properties projection) throws NativeReportIssue {
        if (warning(edition, projection::getProperty).isPresent()) {
            throw new NativeReportIssue(NativeReportIssue.Reason.AMBIGUOUS_ORDER);
        }
        for (var coverage : forEdition(edition)) {
            for (String key : coverage.fields) {
                String value = projection.getProperty(key);
                if (value != null && Boolean.FALSE.equals(LabOrderPresets.flag(value))) projection.setProperty(key, "");
            }
        }
    }
}
