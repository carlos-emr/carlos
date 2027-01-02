/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * View model for the BC diagnosis reference picker fragment ({@code DxReference.jsp}).
 *
 * @param dxList List of recent distinct billing diagnoses ordered for display
 * @since 2027-01-01
 */
public record DxReferenceViewModel(List<DxEntry> dxList) {

    /**
     * Copies the diagnosis list so the view model stays immutable.
     */
    public DxReferenceViewModel {
        dxList = dxList == null ? List.of() : List.copyOf(dxList);
    }

    /**
     * Single diagnosis option shown in the picker.
     *
     * @param dx                String diagnosis code
     * @param desc              String diagnosis description, or {@code null} when unknown
     * @param numMonthSinceDate int whole months elapsed since the billing service date
     */
    public record DxEntry(String dx, String desc, int numMonthSinceDate) {
    }
}
