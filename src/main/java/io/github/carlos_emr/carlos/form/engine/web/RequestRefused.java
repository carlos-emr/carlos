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
package io.github.carlos_emr.carlos.form.engine.web;

import java.io.Serial;

/** A request that is not well formed. It is refused before the lifecycle sees it. */
final class RequestRefused extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;
    private final int status;

    /** @param message what is wrong with the request, never a value from it */
    RequestRefused(int status, String message) {
        super(message);
        this.status = status;
    }

    RequestRefused(String message) {
        this(400, message);
    }

    int status() {
        return status;
    }
}
