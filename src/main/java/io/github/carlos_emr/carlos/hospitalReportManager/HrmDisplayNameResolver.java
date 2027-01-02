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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner;
import java.util.Comparator;
import java.util.List;

/**
 * Resolves the clinical subclass display label and human-readable report display name
 * for an HRM document, honoring active subclass priority, facility rule descriptions,
 * delimiter-less subclass preservation (#6928 W3B-D10-07), and cancelled-report prefixes.
 *
 * @since 2026-12-19
 */
final class HrmDisplayNameResolver {

    private static final String CANCELLED_PREFIX = "(Cancelled) ";

    private HrmDisplayNameResolver() {
    }

    /**
     * Immutable resolved presentation labels for a single HRM document.
     *
     * @param displaySubClass String resolved subclass label (never {@code null})
     * @param displayName     String final display name with optional {@code "(Cancelled) "} prefix
     */
    record ResolvedLabels(String displaySubClass, String displayName) {
    }

    /**
     * Resolves subclass and display name for {@code document} and its parsed {@code report}.
     * Lazily resolves subclass/rule repositories ONLY when the report class is Diagnostic
     * Imaging or Cardio Respiratory.
     *
     * @param document     HRMDocument stored metadata record
     * @param report       HRMReport parsed XML report (may be {@code null})
     * @param subClassRepo HrmReportSubClassAssignmentRepository optional repository for stored subclasses
     * @param ruleRepo     HrmFacilitySubClassRuleRepository optional repository for facility rule descriptions
     * @return ResolvedLabels non-null presentation labels
     */
    static ResolvedLabels resolve(
            HRMDocument document,
            HRMReport report,
            HrmReportSubClassAssignmentRepository subClassRepo,
            HrmFacilitySubClassRuleRepository ruleRepo) {
        String reportClass = resolveReportClass(document, report);
        String displaySubClass = resolveDisplaySubClass(document, report, reportClass, subClassRepo, ruleRepo);
        String description = document == null || document.getDescription() == null
                ? ""
                : document.getDescription().trim();

        String baseName;
        if (!description.isEmpty()) {
            baseName = description;
        } else if (!displaySubClass.isEmpty()) {
            baseName = displaySubClass;
        } else {
            baseName = reportClass;
        }

        String status = resolveStatus(document, report);
        String finalName = HrmReportStatusBanner.isCancelled(status) ? CANCELLED_PREFIX + baseName : baseName;
        return new ResolvedLabels(displaySubClass, finalName);
    }

    static String resolveDisplaySubClass(
            HRMDocument document,
            HRMReport report,
            String reportClass,
            HrmReportSubClassAssignmentRepository subClassRepo,
            HrmFacilitySubClassRuleRepository ruleRepo) {
        if (HRMReportParser.isImagingOrCardioClass(reportClass)) {
            return resolveImagingOrCardioSubClass(document, report, reportClass, subClassRepo, ruleRepo);
        }
        return extractNonImagingSubClass(document, report);
    }

    private static String resolveImagingOrCardioSubClass(
            HRMDocument document,
            HRMReport report,
            String reportClass,
            HrmReportSubClassAssignmentRepository subClassRepo,
            HrmFacilitySubClassRuleRepository ruleRepo) {
        List<HRMDocumentSubClass> storedSubClasses = loadStoredSubClasses(document, subClassRepo);
        HRMDocumentSubClass preferred = selectPreferredSubClass(storedSubClasses);

        if (preferred != null) {
            String fromRule = resolveFacilityRuleDescription(
                    reportClass,
                    preferred.getSubClass(),
                    preferred.getSendingFacilityId(),
                    preferred.getSubClassMnemonic(),
                    ruleRepo);
            if (!fromRule.isEmpty()) {
                return fromRule;
            }
            if (preferred.getSubClassDescription() != null && !preferred.getSubClassDescription().isBlank()) {
                return preferred.getSubClassDescription().trim();
            }
            if (preferred.getSubClass() != null && !preferred.getSubClass().isBlank()) {
                return preferred.getSubClass().trim();
            }
        }

        if (report != null) {
            for (HRMReport.AccompanyingObservation obs : report.getAccompanyingObservations()) {
                String fromRule = resolveFacilityRuleDescription(
                        reportClass,
                        obs.subClass(),
                        report.getSendingFacilityId(),
                        obs.mnemonic(),
                        ruleRepo);
                if (!fromRule.isEmpty()) {
                    return fromRule;
                }
                if (obs.description() != null && !obs.description().isBlank()) {
                    return obs.description().trim();
                }
                if (obs.subClass() != null && !obs.subClass().isBlank()) {
                    return obs.subClass().trim();
                }
            }
        }

        return extractNonImagingSubClass(document, report);
    }

    /**
     * Prefers active ({@code isActive() == true}) rows tie-broken deterministically by lowest
     * {@code id}, falling back to the lowest-{@code id} row only when none is active (#6928 W3B-D10-07).
     */
    static HRMDocumentSubClass selectPreferredSubClass(List<HRMDocumentSubClass> rows) {
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        Comparator<HRMDocumentSubClass> byIdAsc = Comparator.comparing(
                HRMDocumentSubClass::getId, Comparator.nullsLast(Comparator.naturalOrder()));
        return rows.stream()
                .filter(s -> s != null && s.isActive())
                .min(byIdAsc)
                .orElseGet(() -> rows.stream()
                        .filter(s -> s != null)
                        .min(byIdAsc)
                        .orElse(null));
    }

    /**
     * Preserves delimiter-less subclasses verbatim while extracting part {@code [1]} (falling
     * back to trimmed part {@code [0]}) when {@code ^} is present (#6928 W3B-D10-07).
     */
    static String parseCaretOrPlainSubClass(String rawSubClass) {
        if (rawSubClass == null || rawSubClass.isBlank()) {
            return "";
        }
        String trimmed = rawSubClass.trim();
        if (!trimmed.contains("^")) {
            return trimmed;
        }
        String[] parts = trimmed.split("\\^", -1);
        if (parts.length > 1 && !parts[1].trim().isEmpty()) {
            return parts[1].trim();
        }
        return parts[0].trim();
    }

    private static String extractNonImagingSubClass(HRMDocument document, HRMReport report) {
        String reportSubClass = report == null ? null : report.getFirstReportSubClass();
        String parsed = parseCaretOrPlainSubClass(reportSubClass);
        if (!parsed.isEmpty()) {
            return parsed;
        }
        String docSubClass = document == null ? null : document.getSubClassName();
        return parseCaretOrPlainSubClass(docSubClass);
    }

    private static List<HRMDocumentSubClass> loadStoredSubClasses(
            HRMDocument document, HrmReportSubClassAssignmentRepository repo) {
        if (document == null) {
            return List.of();
        }
        if (document.getAccompanyingSubClasses() != null && !document.getAccompanyingSubClasses().isEmpty()) {
            return List.copyOf(document.getAccompanyingSubClasses());
        }
        if (document.getId() == null || repo == null) {
            return List.of();
        }
        try {
            List<HRMDocumentSubClass> rows = repo.findByDocumentId(document.getId());
            if (rows != null) {
                return rows;
            }
        } catch (RuntimeException ignored) {
            // Repository unavailable in isolated unit test; fall back cleanly.
        }
        return List.of();
    }

    private static String resolveFacilityRuleDescription(
            String reportClass, String subClassName, String sendingFacilityId, String mnemonic,
            HrmFacilitySubClassRuleRepository ruleRepo) {
        if (reportClass == null || subClassName == null || subClassName.isBlank() || ruleRepo == null) {
            return "";
        }
        try {
            // findApplicable already checks blank mnemonics for both the sending facility and wildcard rules.
            HrmFacilitySubClassRule rule =
                    ruleRepo.findApplicable(reportClass, subClassName, sendingFacilityId, mnemonic);
            if (rule != null && rule.getSubClassDescription() != null && !rule.getSubClassDescription().isBlank()) {
                return rule.getSubClassDescription().trim();
            }
        } catch (RuntimeException ignored) {
            // Rule repository unavailable in isolated unit test; fall back cleanly.
        }
        return "";
    }

    private static String resolveReportClass(HRMDocument document, HRMReport report) {
        if (report != null && report.getFirstReportClass() != null && !report.getFirstReportClass().isBlank()) {
            return report.getFirstReportClass().trim();
        }
        if (document != null && document.getClassName() != null && !document.getClassName().isBlank()) {
            return document.getClassName().trim();
        }
        if (document != null && document.getReportType() != null && !document.getReportType().isBlank()) {
            return document.getReportType().trim();
        }
        return "";
    }

    private static String resolveStatus(HRMDocument document, HRMReport report) {
        if (report != null && report.getResultStatus() != null && !report.getResultStatus().isBlank()) {
            return report.getResultStatus().trim();
        }
        if (document != null && document.getReportStatus() != null && !document.getReportStatus().isBlank()) {
            return document.getReportStatus().trim();
        }
        return "";
    }
}
