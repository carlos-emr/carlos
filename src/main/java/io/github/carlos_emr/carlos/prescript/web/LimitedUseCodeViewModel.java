/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.prescript.util.LimitedUseCode;
import io.github.carlos_emr.carlos.util.StringUtils;

/**
 * Immutable page model for {@code WEB-INF/jsp/{rx,carlosrx}/LimitedUseCode.jsp}.
 *
 * @param available boolean {@code true} when limited-use code data exists for the requested DIN
 * @param targetId String DOM identifier of the prescription instructions field to update
 * @param codes List of limited-use code entries to display
 * @since 2027-01-01
 */
public record LimitedUseCodeViewModel(
        boolean available,
        String targetId,
        List<CodeItem> codes) {

    public LimitedUseCodeViewModel {
        codes = List.copyOf(codes);
    }

    /**
     * Builds a view model from lookup results.
     *
     * @param randomId String staged medication card identifier
     * @param lookupResults List of {@link LimitedUseCode} records, or {@code null} when none exist
     * @return LimitedUseCodeViewModel ready for JSTL rendering
     */
    public static LimitedUseCodeViewModel from(String randomId, List<LimitedUseCode> lookupResults) {
        String safeRandomId = StringUtils.noNull(randomId);
        if (lookupResults == null) {
            return new LimitedUseCodeViewModel(false, "instructions_" + safeRandomId, List.of());
        }
        List<CodeItem> items = new ArrayList<>(lookupResults.size());
        for (LimitedUseCode entry : lookupResults) {
            items.add(new CodeItem(entry.getUseId(), entry.getTxt()));
        }
        return new LimitedUseCodeViewModel(true, "instructions_" + safeRandomId, items);
    }

    /**
     * Display representation of one limited-use code entry.
     *
     * @param useId String code identifier
     * @param description String clinical criteria description text
     */
    public record CodeItem(String useId, String description) {
    }
}
