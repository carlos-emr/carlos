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
package io.github.carlos_emr.carlos.form;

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
 *
 * <p>Policy: any requisition with conflicting or unreadable payment choices is blocked outright
 * from both saving and printing—even when editing an unrelated field—until the clinician resolves
 * the conflict to at most one option per test.</p>
 *
 * @since 2026-12-24
 */
public enum LabCoverage {
    PSA("PSA", "psa"),
    VITAMIN_D("Vitamin D", "vitd");

    /**
     * Raised when a lab requisition submission or print projection contains conflicting or
     * unreadable test payment declarations.
     */
    public static final class ConflictException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public ConflictException(String message) {
            super(message);
        }
    }

    private final String test;
    private final List<String> fields;

    LabCoverage(String test, String prefix) {
        this.test = test;
        fields = List.of(prefix + "_insured", prefix + "_uninsured");
    }

    /**
     * Returns the payment coverage groups enforced for the given lab requisition edition.
     * The unnumbered requisition has neither declaration.
     *
     * @param edition String the form class name (for example {@code LabReq07} or {@code LabReq10})
     * @return List of {@link LabCoverage} groups applicable to that edition
     */
    public static List<LabCoverage> forEdition(String edition) {
        return switch (edition) {
            case "LabReq07" -> List.of(PSA);
            case "LabReq10" -> List.of(PSA, VITAMIN_D);
            case null, default -> List.of();
        };
    }

    /**
     * Returns the insured and uninsured checkbox field names for this test.
     *
     * @return List of two checkbox field names
     */
    public List<String> fields() {
        return fields;
    }

    /**
     * Recognizes explicit legacy checkbox spellings, including prenatal handoff values.
     *
     * @param value String the raw stored or submitted field value
     * @return Boolean {@code true} if checked, {@code false} if explicitly unchecked, or {@code null} if unrecognized
     */
    public static Boolean flag(String value) {
        if (value == null) return false;
        return switch (value) {
            case "checked", "checked='checked'", "checked=\"checked\"", "on", "1" -> true;
            case "", "off", "0" -> false;
            default -> null;
        };
    }

    private static boolean requestsReview(String value) {
        return !Boolean.FALSE.equals(flag(value));
    }

    private String manualReview(String origin, boolean supported) {
        if (!supported) return test + " coverage is unavailable on this edition. Review the " + origin + " manually.";
        return "The " + origin + " includes " + test + ". Verify OHIP eligibility or patient payment and choose coverage manually.";
    }

    /**
     * Removes both payment keys from a preset projection while retaining all other preset tests.
     *
     * @param choices  Map of preset property names to configured values (mutated in place)
     * @param allowed  Set of editable control names supported by the target edition
     * @param warnings List to append manual review messages to
     */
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

    /**
     * Strips payment selections from a detached prenatal handoff draft and records manual review warnings.
     * Apply only to a detached draft, never to the source session or a saved requisition.
     *
     * @param edition  String the form class name
     * @param draft    Properties the detached draft properties (mutated in place)
     * @param warnings List to append manual review messages to
     */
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
            Boolean value = flag(raw);
            if (value == null || selected && value) return true;
            selected |= value;
        }
        return false;
    }

    /**
     * Checks a single revision or submission for conflicting or unreadable payment declarations.
     * Never infers a choice from the chart.
     *
     * @param edition String the form class name
     * @param read    Function returning the value for a given checkbox name, or {@code null} if absent
     * @return Optional warning message when any coverage group is ambiguous
     */
    public static Optional<String> warning(String edition, Function<String, String> read) {
        var tests = forEdition(edition).stream().filter(coverage -> coverage.ambiguous(read))
                .map(coverage -> coverage.test).toList();
        if (tests.isEmpty()) return Optional.empty();
        return Optional.of("Review " + String.join(" and ", tests)
                + " coverage. Choose only one payment option per test before saving or printing.");
    }

    /**
     * Blocks any candidate revision outright if any payment coverage group is ambiguous, regardless
     * of whether the payment fields themselves were edited.
     *
     * @param edition   String the form class name
     * @param candidate Map of resulting field values for the submission
     * @throws ConflictException if any coverage group has both options selected or an unreadable value
     */
    public static void validateSubmission(String edition, Map<String, String> candidate) {
        warning(edition, candidate::get).ifPresent(message -> {
            throw new ConflictException(message);
        });
    }

    /**
     * Validates a print projection and clears explicit false strings ({@code "0"}, {@code "off"})
     * because {@code FrmPDFServlet} prints any non-empty string as a check mark.
     *
     * @param edition    String the form class name
     * @param projection Properties the merged print projection (mutated in place)
     * @throws ConflictException if any coverage group has conflicting or unreadable payment choices
     */
    public static void preparePrint(String edition, Properties projection) {
        warning(edition, projection::getProperty).ifPresent(message -> {
            throw new ConflictException(message);
        });
        for (var coverage : forEdition(edition)) {
            for (String key : coverage.fields) {
                String value = projection.getProperty(key);
                if (value != null && Boolean.FALSE.equals(flag(value))) projection.setProperty(key, "");
            }
        }
    }
}
