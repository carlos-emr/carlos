/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.prescript.pageUtil;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * What the prescriber changed in one row of the list of favourites. A text that the request does not name is
 * {@code null} and stays as it is stored.
 *
 * @param quantityIncludesUnit whether {@code quantity} is the text with the unit
 * @param dispenseInternal     {@code true} or {@code false}; no page has a field for it
 * @param repeat               the refills; empty if the favourite has none recorded
 * @since 2026-12-29
 */
public record RxUpdateFavoriteForm(@NotNull Integer favoriteId, String favoriteName, String customName, String takeMin,
        String takeMax, String frequencyCode, String duration, String durationUnit, String quantity,
        boolean quantityIncludesUnit, @NotNull @Pattern(regexp = "|\\s*\\d{1,4}\\s*") String repeat, boolean nosubs,
        boolean prn, boolean customInstr, String dispenseInternal, String special) {

    /** The refills as a number; {@code null} if none are recorded. */
    Integer repeatCount() {
        return repeat.isEmpty() ? null : Integer.valueOf(repeat.trim());
    }
}
