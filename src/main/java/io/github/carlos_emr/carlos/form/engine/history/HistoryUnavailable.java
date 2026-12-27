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
package io.github.carlos_emr.carlos.form.engine.history;

import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import java.io.Serial;

/** Saved records could not be read. It must never be shown as an empty list. */
public final class HistoryUnavailable extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;
    private final transient HandlerProblem problem;

    public HistoryUnavailable(HandlerProblem problem) {
        super("Saved forms unavailable: " + problem.state() + " " + problem.detail());
        this.problem = problem;
    }

    public HandlerProblem problem() {
        return problem;
    }
}
