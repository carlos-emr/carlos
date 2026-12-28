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
package io.github.carlos_emr.carlos.form.engine.spec;

import java.io.Serial;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * A package file breaks the specification. The message never contains an answer or a file path outside the package.
 */
public final class SpecException extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;
    /** More than an author reads at once. */
    private static final int MOST = 50;
    private final Code code;
    private final String file;
    private final String pointer;

    /** Stable reason, shown to administrators and used by the installer. */
    public enum Code { UNREADABLE, LIMIT, DIGEST, SCHEMA, REFERENCE, TYPE, CYCLE, COVERAGE, UNSUPPORTED }

    public SpecException(Code code, String file, String pointer, String message) {
        super(message);
        this.code = code;
        this.file = file;
        this.pointer = pointer;
    }

    /**
     * One exception for everything that was found. It is the first problem, and {@link #all()} gives up to 49 others too.
     *
     * @param problems at least one
     */
    public static SpecException of(Collection<SpecException> problems) {
        var first = problems.iterator().next();
        if (problems.size() == 1) return first;
        var all = new SpecException(first.code, first.file, first.pointer, first.getMessage());
        problems.stream().limit(MOST).skip(1).forEach(all::addSuppressed);
        return all;
    }

    /** This problem and the others that were found with it, in the order in which they were found. */
    public List<SpecException> all() {
        var result = new ArrayList<SpecException>(List.of(this));
        for (var other : getSuppressed()) if (other instanceof SpecException problem) result.add(problem);
        return result;
    }

    public Code code() {
        return code;
    }

    public String file() {
        return file;
    }

    /** JSON pointer inside {@link #file()}, empty for the whole file. */
    public String pointer() {
        return pointer;
    }

    @Override
    public String toString() {
        return code + " " + file + (pointer.isEmpty() ? "" : "#" + pointer) + ": " + getMessage();
    }
}
