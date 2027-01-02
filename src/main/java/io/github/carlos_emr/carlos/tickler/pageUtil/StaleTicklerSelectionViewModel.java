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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.List;

/**
 * Prepared data for {@code ticklerStaleSelection.jspf}.
 *
 * @param parameterName hidden form field name carrying rendered statuses
 * @param items         ticklers refused by the previous bulk status action
 * @since 2027-01-01
 */
public record StaleTicklerSelectionViewModel(String parameterName, List<Item> items) {

    public StaleTicklerSelectionViewModel {
        items = List.copyOf(items);
    }

    /**
     * One tickler that another user changed before the previous bulk action ran.
     *
     * @param ticklerNo   tickler identifier
     * @param patientName formatted patient name
     * @param message     truncated tickler message
     * @param statusKey   resource bundle key for the current status label
     */
    public record Item(int ticklerNo, String patientName, String message, String statusKey) {
    }
}
