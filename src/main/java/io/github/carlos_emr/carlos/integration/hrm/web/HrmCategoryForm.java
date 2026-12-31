/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

/**
 * A category of hospital reports as the administrator sends it.
 *
 * @param categoryId the stored category to change, or {@code null} for a new one
 * @since 2026-12-29
 */
public record HrmCategoryForm(
        Integer categoryId, String categoryName, String subClassNameMnemonic, String sendingFacilityId) {
}
