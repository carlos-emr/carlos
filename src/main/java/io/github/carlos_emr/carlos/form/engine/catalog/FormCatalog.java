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
package io.github.carlos_emr.carlos.form.engine.catalog;

import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The installed generation. Every method answers from one consistent generation and never throws for a faulty package. */
public interface FormCatalog {
    /** Name of the generation in use, empty when nothing is installed. */
    String generation();

    /** Forms that can start new records, by id. */
    Map<String, FormPlan> active();

    Optional<FormPlan> active(String formId);

    /**
     * Current release of a form, also when it cannot start new records because another package claims the same thing. Its
     * saved records can be read.
     */
    default Optional<FormPlan> current(String formId) {
        return active(formId);
    }

    /** The one current release that opens records of a source which no release has pinned. */
    default Optional<FormPlan> reader(String source) {
        return active().values().stream().filter(plan -> grantedSources(plan.manifest()).contains(source)
                && (plan.registration().historySources().contains(source) || source.equals(plan.storage().source()))).findFirst();
    }

    /** Exact release of a saved record, also when it is no longer active. */
    Optional<FormPlan> release(String manifest);

    /** Why {@link #active(String)} is empty. */
    Optional<HandlerProblem> problem(String formId);

    /** Why {@link #release(String)} is empty. When it is present, why its records can only be read. */
    Optional<HandlerProblem> releaseProblem(String manifest);

    List<HandlerProblem> problems();

    /** Why no active form opens the records of a source that the policy grants to an installed package. */
    default Optional<HandlerProblem> sourceProblem(String source) {
        return Optional.empty();
    }

    /** Every package that the policy names, in its order. */
    default List<Installed> installed() {
        return List.of();
    }

    /** Form and entry for an original address, with the parameters it stands for. */
    Optional<Route> route(String path, Map<String, String[]> parameters);

    /** Form for an original registered name or form class. */
    Optional<FormPlan> byName(String name);

    /**
     * Why {@link #route} is empty for an original address that belongs to an active form. The form is installed but cannot be
     * used, for example because a file is damaged. The original page and writer must not answer then: a record that they save
     * beside the engine makes the whole source unusable.
     */
    default Optional<HandlerProblem> routeProblem(String path) {
        return Optional.empty();
    }

    /** The same for {@link #byName}, and for the original table of its records. */
    default Optional<HandlerProblem> nameProblem(String name) {
        return Optional.empty();
    }

    /** Active releases that the policy lets present the records of this manifest. */
    Optional<FormPlan> presenter(String manifest);

    /** Optional corrected copy of an earlier release. Never used to open, edit or export a saved response. */
    default Optional<FormPlan> printCorrection(String manifest) {
        return Optional.empty();
    }

    /** Source keys that the site granted to this package. */
    Set<String> grantedSources(String manifest);

    /**
     * @param state {@code active}, {@code history} or {@code revoked}
     * @param required the site expects this form
     * @param problem null when the package can be used
     */
    record Installed(String formId, String release, String manifest, String state, boolean required, Set<String> sources, HandlerProblem problem) { }

    record Route(FormPlan plan, String entry, String page, String patient, String record, String view) { }
}
