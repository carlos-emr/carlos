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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;

/**
 * Resolves display subclass labels and clinician-facing display names for HRM reports.
 *
 * <p>Implements Spec-Authorized Fix {@code #6928 (W3B-D10-07)}: prefers the clinician-selected
 * {@code isActive == true} subclass row (deterministic lowest-{@code id} tie-breaker) for
 * Diagnostic Imaging / Cardio Respiratory reports, lazily resolves subclass repositories only
 * inside that branch, and preserves delimiter-less Medical Records subclasses verbatim.</p>
 *
 * @since 2026-12-18
 */
final class HrmDisplayNameResolver {

    private final Supplier<HrmReportSubClassAssignmentRepository> assignmentRepoSupplier;
    private final Supplier<HrmFacilitySubClassRuleRepository> ruleRepoSupplier;

    HrmDisplayNameResolver(
            Supplier<HrmReportSubClassAssignmentRepository> assignmentRepoSupplier,
            Supplier<HrmFacilitySubClassRuleRepository> ruleRepoSupplier) {
        this.assignmentRepoSupplier = assignmentRepoSupplier;
        this.ruleRepoSupplier = ruleRepoSupplier;
    }

    /**
     * Resolves the display subclass label for {@code document} and its parsed {@code report}.
     */
    String resolveDisplaySubClass(HRMDocument document, HRMReport report) {
        if (report == null) {
            return "";
        }
        String reportClass = report.getFirstReportClass();
        if ("Diagnostic Imaging Report".equalsIgnoreCase(reportClass)
                || "Cardio Respiratory Report".equalsIgnoreCase(reportClass)) {
            return resolveImagingOrCardioSubClass(document, report, reportClass);
        }
        return resolveOtherReportSubClass(report);
    }

    /**
     * Resolves the clinician-facing report display name with precedence:
     * non-empty {@code description} -> non-empty {@code displaySubClass} -> {@code reportType},
     * prefixing {@code "(Cancelled) "} when {@code reportStatus} is {@code "C"}.
     */
    String resolveDisplayName(HRMDocument document, String displaySubClass) {
        String base = "";
        if (document != null && document.getDescription() != null && !document.getDescription().isBlank()) {
            base = document.getDescription().trim();
        } else if (displaySubClass != null && !displaySubClass.isBlank()) {
            base = displaySubClass.trim();
        } else if (document != null && document.getReportType() != null) {
            base = document.getReportType().trim();
        }
        if (document != null && "C".equalsIgnoreCase(document.getReportStatus())) {
            return "(Cancelled) " + base;
        }
        return base;
    }

    private String resolveImagingOrCardioSubClass(
            HRMDocument document, HRMReport report, String reportClass) {
        HRMDocumentSubClass selected = selectPreferredSubClass(document);
        if (selected != null) {
            HrmFacilitySubClassRuleRepository ruleRepo = ruleRepoSupplier.get();
            if (ruleRepo != null) {
                HrmFacilitySubClassRule rule = ruleRepo.findApplicableRule(
                        reportClass,
                        selected.getSubClass(),
                        selected.getSendingFacilityId(),
                        selected.getSubClassMnemonic());
                if (rule != null && rule.getSubClassDescription() != null
                        && !rule.getSubClassDescription().isBlank()) {
                    return rule.getSubClassDescription().trim();
                }
            }
            if (selected.getSubClassDescription() != null && !selected.getSubClassDescription().isBlank()) {
                return selected.getSubClassDescription().trim();
            }
            if (selected.getSubClass() != null && !selected.getSubClass().isBlank()) {
                return selected.getSubClass().trim();
            }
        }
        String firstAccompanying = report.getFirstAccompanyingSubClass();
        return firstAccompanying == null ? "" : firstAccompanying.trim();
    }

    private HRMDocumentSubClass selectPreferredSubClass(HRMDocument document) {
        if (document == null) {
            return null;
        }
        List<HRMDocumentSubClass> rows = null;
        if (document.getAccompanyingSubClasses() != null && !document.getAccompanyingSubClasses().isEmpty()) {
            rows = List.copyOf(document.getAccompanyingSubClasses());
        } else if (document.getId() != null) {
            HrmReportSubClassAssignmentRepository repo = assignmentRepoSupplier.get();
            if (repo != null) {
                rows = repo.findByDocumentId(document.getId());
            }
        }
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        final List<HRMDocumentSubClass> candidates = rows;
        Comparator<HRMDocumentSubClass> byLowestId =
                Comparator.comparing(HRMDocumentSubClass::getId, Comparator.nullsLast(Comparator.naturalOrder()));
        return candidates.stream()
                .filter(HRMDocumentSubClass::isActive)
                .min(byLowestId)
                .orElseGet(() -> candidates.stream().min(byLowestId).orElse(null));
    }

    private static String resolveOtherReportSubClass(HRMReport report) {
        String raw = report.getFirstReportSubClass();
        if (raw == null || raw.isBlank()) {
            return "";
        }
        if (raw.contains("^")) {
            String[] parts = raw.split("\\^", -1);
            if (parts.length > 1 && !parts[1].isBlank()) {
                return parts[1].trim();
            }
            return parts[0].trim();
        }
        return raw.trim();
    }
}
