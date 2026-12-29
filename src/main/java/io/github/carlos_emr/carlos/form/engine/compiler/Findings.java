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

import io.github.carlos_emr.carlos.form.engine.compiler.PackageCompiler.Hint;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Problems and hints of one package. A problem is kept while the rest can still be understood, so that an author sees them
 * all in one run and does not find the next one only after the last one is corrected.
 */
final class Findings {
    /** So many texts or questions a hint names. The author corrects them and sees the next ones. */
    static final int NAMED = 20;

    /** The same place can be compiled several times, for example for every use of a command. */
    private final Map<List<Object>, SpecException> problems = new LinkedHashMap<>();
    private final Set<Hint> hints = new LinkedHashSet<>();
    /** File and pointer of wordings, commands, operations and links that something else in the package uses. */
    private final Set<List<String>> used = new HashSet<>();
    /** Keys that a locale file lacks, by file. */
    private final Map<String, Set<String>> missing = new HashMap<>();
    private String user = "";
    private SpecException thrown;

    @FunctionalInterface
    interface Step {
        void run() throws SpecException;
    }

    @FunctionalInterface
    interface Source<T> {
        T get() throws SpecException;
    }

    void add(SpecException found) {
        for (var problem : found.all()) {
            // What is too much stays too much with every further part of the package.
            problems.putIfAbsent(problem.code() == Code.LIMIT ? List.of(problem.file(), problem.getMessage())
                    : List.of(problem.file(), problem.pointer(), problem.getMessage()), user.isEmpty() ? problem
                    : new SpecException(problem.code(), problem.file(), problem.pointer(), problem.getMessage() + user));
        }
    }

    void hint(Cursor at, String message) {
        hints.add(new Hint(at.file(), at.pointer(), message));
    }

    void use(Cursor part) {
        used.add(List.of(part.file(), part.pointer()));
    }

    void miss(Cursor messages, String key) {
        missing.computeIfAbsent(messages.file(), _ -> new LinkedHashSet<>()).add(key);
    }

    /**
     * @param messages of a locale file, whose wordings the whole package could have used by now
     * @param language in which the page shows a wording that the file lacks
     */
    void hintWordings(Cursor messages, String language) {
        var lacks = missing.getOrDefault(messages.file(), Set.of());
        if (!lacks.isEmpty()) {
            hint(messages, "lacks " + lacks.size() + " of the texts, which a window in this language shows in " + language + ": "
                    + lacks.stream().limit(NAMED).map(key -> '"' + key + '"').collect(Collectors.joining(", ")) + (lacks.size() > NAMED ? " and others" : ""));
        }
        hintUnused(messages);
    }

    /** @param parts named parts of one file, which every presentation of the package could have used by now */
    void hintUnused(Cursor parts) {
        for (var part : parts.entries()) if (!used.contains(List.of(part.file(), part.pointer()))) hint(part, "is used nowhere in the package");
    }

    Set<Hint> hints() {
        return hints;
    }

    void attempt(Step step) {
        try {
            step.run();
        } catch (SpecException problem) {
            add(problem);
        }
    }

    /**
     * @param place uses what the step checks, null when nothing does. A command can be right for one question and wrong for another,
     *              so its problems name the place
     */
    void attempt(Cursor place, Step step) {
        user = place == null ? "" : ". Used by " + place.file() + '#' + place.pointer();
        attempt(step);
        user = "";
    }

    /** @return null when there is a problem, which {@link #stop} then reports */
    <T> T get(Source<T> source) {
        try {
            return source.get();
        } catch (SpecException problem) {
            add(problem);
            return null;
        }
    }

    boolean isEmpty() {
        return problems.isEmpty();
    }

    /** @param last what ended the compilation: {@link #stop}, or one more problem */
    SpecException all(SpecException last) {
        if (last != thrown) add(last);
        return SpecException.of(problems.values());
    }

    /** @throws SpecException when anything was found so far, with all of it */
    void stop() throws SpecException {
        if (problems.isEmpty()) return;
        thrown = SpecException.of(problems.values());
        throw thrown;
    }
}
