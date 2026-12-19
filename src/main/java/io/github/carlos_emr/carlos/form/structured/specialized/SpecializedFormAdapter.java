/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.specialized;

import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A form with its own clinical controller. Only the original controller can open or write its
 * records. This adapter admits the package, including the exact actions backed by that controller.
 */
public record SpecializedFormAdapter(String family, String id, String view, String formClass, String table,
                                     Set<String> capabilities, Set<String> operations, Set<String> childTables,
                                     Verifier verifier) implements NativeFormAdapter {
    @FunctionalInterface
    public interface Verifier {
        void verify(Definition definition) throws IOException;
    }

    public SpecializedFormAdapter(String family, String id, String view, String formClass, String table,
                                  Set<String> capabilities, Set<String> operations, Verifier verifier) {
        this(family, id, view, formClass, table, capabilities, operations, Set.of(), verifier);
    }

    public SpecializedFormAdapter {
        Objects.requireNonNull(verifier);
        capabilities = Set.copyOf(capabilities);
        operations = Set.copyOf(operations);
        childTables = Set.copyOf(childTables);
        if (operations.isEmpty() || operations.contains("open") || !view.matches("[A-Za-z][A-Za-z0-9_-]{0,95}")) {
            throw new IllegalArgumentException("Invalid controller registration");
        }
    }

    @Override public boolean supports(String route, String type, String storage) {
        return view.equals(route) && formClass.equals(type) && table.equals(storage);
    }

    @Override public String legacyTable(String route) { return view.equals(route) ? table : null; }

    @Override public void verify(Definition d) throws IOException {
        var workflow = d.asset("assets/workflow.json");
        if (!family.equals(d.family()) || !id.equals(d.bindings().id()) || !d.views().equals(List.of(view))
                || !supports(d.view(), d.formClass(), d.table()) || workflow == null
                || !id.equals(workflow.path("form").textValue()) || !d.bindings().edition().equals(workflow.path("edition").textValue())) {
            throw new IOException("Invalid specialized form identity");
        }
        var contract = workflow.path("controller");
        if (!contract.isObject() || contract.size() != 2
                || !contract.path("operations").isArray() || !contract.path("readOnly").isArray()) {
            throw new IOException("Missing controller contract");
        }
        var remaining = new HashSet<>(operations);
        for (var key : contract.path("operations")) {
            if (!key.isTextual() || !remaining.remove(key.textValue())) throw new IOException("Unknown controller action");
        }
        if (!remaining.isEmpty()) throw new IOException("Incomplete controller actions");
        for (var key : contract.path("readOnly")) {
            if (!key.isTextual() || !operations.contains(key.textValue()) || !remaining.add(key.textValue())) {
                throw new IOException("Invalid historical controller action");
            }
        }
        verifier.verify(d);
    }

    @Override public Opening open(LoggedInInfo actor, Definition d, int patient, int source, String route) {
        throw new IllegalArgumentException("Use the registered clinical controller");
    }

    @Override public int save(LoggedInInfo actor, Definition d, int patient, int source,
                              String fingerprint, Map<String, String> submitted) {
        throw new IllegalArgumentException("Use the registered clinical controller");
    }
}
