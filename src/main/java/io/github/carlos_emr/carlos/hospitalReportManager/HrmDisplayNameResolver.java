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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmSubClassMappingDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmSubClassMapping;
import org.apache.commons.lang3.StringUtils;

/**
 * Resolves patient-facing HRM subclass labels and display names with Spec-Authorized Fix
 * {@code #6928} ({@code W3B-D10-07}) active-subclass preference and delimiter-less Medical Records
 * subclass preservation.
 *
 * @since 2026-12-18
 */
public final class HrmDisplayNameResolver {

    public static final String DIAGNOSTIC_IMAGING_CLASS = "Diagnostic Imaging Report";
    public static final String CARDIO_RESPIRATORY_CLASS = "Cardio Respiratory Report";
    private static final String CANCELLED_PREFIX = "(Cancelled) ";

    private static final Comparator<HRMDocumentSubClass> BY_ID_NULLS_LAST =
            Comparator.comparing(HRMDocumentSubClass::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private HrmDisplayNameResolver() {
    }

    /**
     * Checks whether a report class uses accompanying OBR subclass rows.
     *
     * @param reportClass report class label (nullable)
     * @return {@code true} for Diagnostic Imaging Report or Cardio Respiratory Report
     */
    public static boolean isImagingOrCardioClass(String reportClass) {
        return DIAGNOSTIC_IMAGING_CLASS.equalsIgnoreCase(reportClass)
                || CARDIO_RESPIRATORY_CLASS.equalsIgnoreCase(reportClass);
    }

    /**
     * Resolves the displayable subclass text for an HRM document, lazily touching subclass and
     * mapping DAOs only for Diagnostic Imaging and Cardio Respiratory reports.
     *
     * @param document stored HRM document entity
     * @param report parsed HRM report XML
     * @param subClassDaoSupplier lazy supplier for {@link HrmDocumentSubClassDao}
     * @param mappingDaoSupplier lazy supplier for {@link HrmSubClassMappingDao}
     * @return resolved subclass display label, never {@code null}
     */
    public static String resolveDisplaySubClass(
            HRMDocument document,
            HRMReport report,
            Supplier<HrmDocumentSubClassDao> subClassDaoSupplier,
            Supplier<HrmSubClassMappingDao> mappingDaoSupplier) {
        String reportClass = report != null && StringUtils.isNotBlank(report.getFirstReportClass())
                ? report.getFirstReportClass()
                : (document != null ? document.getReportType() : null);

        if (isImagingOrCardioClass(reportClass)) {
            return resolveImagingOrCardioSubClass(
                    document, report, reportClass, subClassDaoSupplier, mappingDaoSupplier);
        }
        return resolveTextReportSubClass(report);
    }

    /**
     * Builds the patient-facing display name according to precedence:
     * non-empty {@code description} -&gt; non-empty {@code subClass} -&gt; {@code reportType},
     * prefixed with {@code "(Cancelled) "} when {@code reportStatus} is {@code "C"}.
     *
     * @param description clinician-edited document description
     * @param subClass resolved display subclass
     * @param reportType document report type
     * @param reportStatus report status code
     * @return formatted display name, never {@code null}
     */
    public static String buildDisplayName(
            String description,
            String subClass,
            String reportType,
            String reportStatus) {
        String base;
        if (StringUtils.isNotBlank(description)) {
            base = description;
        } else if (StringUtils.isNotBlank(subClass)) {
            base = subClass;
        } else {
            base = StringUtils.defaultString(reportType);
        }
        if ("C".equalsIgnoreCase(reportStatus)) {
            return CANCELLED_PREFIX + base;
        }
        return base;
    }

    private static String resolveImagingOrCardioSubClass(
            HRMDocument document,
            HRMReport report,
            String reportClass,
            Supplier<HrmDocumentSubClassDao> subClassDaoSupplier,
            Supplier<HrmSubClassMappingDao> mappingDaoSupplier) {
        List<HRMDocumentSubClass> subClasses = loadSubClasses(document, subClassDaoSupplier);
        HRMDocumentSubClass selected = selectPreferredSubClass(subClasses);

        if (selected != null) {
            HrmSubClassMappingDao mappingDao = mappingDaoSupplier.get();
            if (mappingDao != null) {
                HrmSubClassMapping mapping = mappingDao.findApplicable(
                        reportClass,
                        selected.getSubClass(),
                        selected.getSubClassMnemonic(),
                        selected.getSendingFacilityId());
                if (mapping != null && StringUtils.isNotBlank(mapping.getSubClassDescription())) {
                    return mapping.getSubClassDescription();
                }
            }
            if (StringUtils.isNotBlank(selected.getSubClassDescription())) {
                return selected.getSubClassDescription();
            }
            if (StringUtils.isNotBlank(selected.getSubClass())) {
                return selected.getSubClass();
            }
        }
        return report != null ? StringUtils.defaultString(report.getFirstAccompanyingSubClass()) : "";
    }

    private static List<HRMDocumentSubClass> loadSubClasses(
            HRMDocument document,
            Supplier<HrmDocumentSubClassDao> subClassDaoSupplier) {
        if (document == null) {
            return List.of();
        }
        List<HRMDocumentSubClass> fromDao = null;
        if (document.getId() != null) {
            HrmDocumentSubClassDao dao = subClassDaoSupplier.get();
            if (dao != null) {
                fromDao = dao.findByHrmDocumentId(document.getId());
            }
        }
        if (fromDao != null && !fromDao.isEmpty()) {
            return fromDao;
        }
        Collection<HRMDocumentSubClass> attached = document.getAccompanyingSubClasses();
        if (attached != null && !attached.isEmpty()) {
            return new ArrayList<>(attached);
        }
        return List.of();
    }

    /**
     * Selects the active subclass row first (tie-breaking deterministically by lowest {@code id}),
     * falling back to the lowest-{@code id} row only when no row is marked active.
     *
     * @param subClasses candidate document subclass rows
     * @return chosen subclass row, or {@code null} when empty
     */
    static HRMDocumentSubClass selectPreferredSubClass(Collection<HRMDocumentSubClass> subClasses) {
        if (subClasses == null || subClasses.isEmpty()) {
            return null;
        }
        return subClasses.stream()
                .filter(row -> row != null && row.isActive())
                .min(BY_ID_NULLS_LAST)
                .orElseGet(() -> subClasses.stream()
                        .filter(row -> row != null)
                        .min(BY_ID_NULLS_LAST)
                        .orElse(null));
    }

    private static String resolveTextReportSubClass(HRMReport report) {
        if (report == null) {
            return "";
        }
        String raw = report.getFirstReportSubClass();
        if (StringUtils.isBlank(raw)) {
            return "";
        }
        if (raw.indexOf('^') >= 0) {
            String[] parts = raw.split("\\^");
            if (parts.length > 1 && StringUtils.isNotBlank(parts[1])) {
                return parts[1].trim();
            }
            return parts.length > 0 ? parts[0].trim() : "";
        }
        // Spec-Authorized Fix #6928 (W3B-D10-07): preserve delimiter-less subclass names verbatim.
        return raw.trim();
    }
}
