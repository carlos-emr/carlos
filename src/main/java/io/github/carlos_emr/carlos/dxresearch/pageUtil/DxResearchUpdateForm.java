/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

/**
 * What the registry page sends to change one diagnosis.
 *
 * @param did       the number of the diagnosis in the registry
 * @param status    {@code C} to resolve it, {@code D} to delete it, empty to leave its status
 * @param startdate the day on which it began; the year or the month alone is enough
 * @since 2026-12-29
 */
public record DxResearchUpdateForm(String did, String demographicNo, String providerNo, String status, String startdate) {
}
