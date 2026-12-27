/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.report;

import java.io.Serial;
import java.util.List;

/** The report would not show every recorded answer, or the package refuses it for these answers. */
public final class ReportRefused extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;
    private final transient List<String> items;

    /** @param items link ids that caused the refusal */
    public ReportRefused(String message, List<String> items) {
        super(message);
        this.items = List.copyOf(items);
    }

    public List<String> items() {
        return items;
    }
}
