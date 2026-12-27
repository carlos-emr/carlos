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
package io.github.carlos_emr.carlos.form.engine.compiler;

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Turns one immutable package directory into a plan. Reads every byte once and keeps no open file. */
public interface PackageCompiler {
    /**
     * Compiles a package as an installed one. Saved records are pinned to it, so from the first released engine on, a new rule must not
     * refuse here what a released engine of the same specification accepted. Such a rule refuses only when a package is checked before its
     * installation, and is a hint for an installed one. No rule needs this difference yet.
     *
     * @throws SpecException for a package that cannot be used, with every problem that could be found in one run, see {@link SpecException#all()}
     */
    FormPlan compile(Path directory) throws SpecException;

    /** @param hints takes what the author of a usable package probably did not intend, such as a sentence without its translation */
    default FormPlan compile(Path directory, Consumer<Hint> hints) throws SpecException {
        return compile(directory);
    }

    /**
     * Something that does not prevent the use of a package.
     *
     * @param pointer JSON pointer in the file, empty for the whole file
     */
    record Hint(String file, String pointer, String message) { }
}
