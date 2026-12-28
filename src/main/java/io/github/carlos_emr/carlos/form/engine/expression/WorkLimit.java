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
package io.github.carlos_emr.carlos.form.engine.expression;

/**
 * Work that one request may still spend on expressions. A context that serves a whole request returns the same object
 * for all of them. Not safe for concurrent use.
 */
public final class WorkLimit {
    /** Evaluated nodes per request. */
    public static final int NODES = 200_000;
    /** Characters of one calculated text. */
    static final int CHARACTERS = 1_000_000;
    private int left = NODES;

    void spend() {
        if (--left < 0) throw new IllegalStateException("Expression work limit exceeded");
    }

    /** Called before a text is built, so that repeated replacement cannot fill the memory. */
    static void characters(long length) {
        if (length > CHARACTERS) throw new IllegalStateException("Calculated text is too long");
    }
}
