/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

/**
 * The mapping of one kind of hospital report to a category, as the administrator sends it.
 *
 * @param className         the class that HRM gives the report, for example "Diagnostic Imaging Report"
 * @param sendingFacilityId the hospital that sends the report; empty for all hospitals
 * @since 2026-12-29
 */
public record HrmSubClassMappingForm(
        String className,
        String subClassName,
        String subClassMnemonic,
        String subClassDescription,
        String sendingFacilityId,
        Integer hrmCategoryId) {
}
