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
 * Prepared data for {@code tickler/ticklerSuggestedText.jsp}.
 *
 * @param activeTexts   active suggested text options
 * @param inactiveTexts inactive suggested text options
 * @param settings      client settings for {@code js/tickler/ticklerSuggestedText.js}
 * @since 2027-01-01
 */
public record TicklerSuggestedTextViewModel(
        List<Option> activeTexts,
        List<Option> inactiveTexts,
        Settings settings) {

    public TicklerSuggestedTextViewModel {
        activeTexts = List.copyOf(activeTexts);
        inactiveTexts = List.copyOf(inactiveTexts);
    }

    /**
     * One suggestion option.
     *
     * @param id   string representation of the suggestion identifier
     * @param text displayed suggestion text
     */
    public record Option(String id, String text) {
    }

    /**
     * Client settings for the suggested text editor script.
     *
     * @param emptyText localized label used when a select box becomes empty
     */
    public record Settings(String emptyText) {
    }
}
