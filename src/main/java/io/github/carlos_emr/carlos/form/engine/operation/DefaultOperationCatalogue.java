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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.catalog.SiteForms;
import io.github.carlos_emr.carlos.form.engine.contract.Contract;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Operations and links of the running application. */
@Component
public class DefaultOperationCatalogue implements OperationCatalogue {
    private final Map<String, FormOperation> operations = new TreeMap<>();
    private final SecurityInfoManager security;
    private final SiteSettings settings;
    private final EncounterFormDao registry;
    private final FormCatalog packages;

    /** @throws IllegalStateException when the application does not have exactly the declared operations */
    public DefaultOperationCatalogue(List<FormOperation> operations, SecurityInfoManager security, SiteSettings settings, EncounterFormDao registry, FormCatalog packages) {
        this.security = security;
        this.settings = settings;
        this.registry = registry;
        this.packages = packages;
        for (var operation : operations) {
            if (this.operations.putIfAbsent(operation.id(), operation) != null) {
                throw new IllegalStateException("Two form operations are named " + operation.id());
            }
        }
        var declared = DeclaredContracts.CONTRACTS.stream().map(Contract::id).collect(Collectors.toSet());
        if (!declared.equals(this.operations.keySet()) || operations.stream().anyMatch(operation -> !declaredBy(operation))) {
            throw new IllegalStateException("The form operations differ from their declarations");
        }
    }

    private static boolean declaredBy(FormOperation operation) {
        return operation instanceof ClinicalOperation clinical && DeclaredContracts.CONTRACTS.contains(clinical.contract);
    }

    @Override
    public Optional<FormOperation> find(String id) {
        return Optional.ofNullable(operations.get(id));
    }

    @Override
    public Set<String> ids() {
        return Collections.unmodifiableSet(operations.keySet());
    }

    @Override
    public Map<String, FormOperation.Port> link(String target) {
        return DeclaredContracts.linkParameters(target);
    }

    /** Looks where the address of the link will look. A site can have renamed or removed a form, and each province has its own list. */
    private boolean isKnown(String form) {
        return new SiteForms(registry.findAll()).named(form).isPresent() || packages.byName(form).isPresent() || packages.nameProblem(form).isPresent();
    }

    /** The address of an asset depends on the installed package, so the page host builds it and none is given here. */
    @Override
    public Optional<String> url(String target, Map<String, Object> parameters, OperationContext context) {
        var link = Links.TARGETS.get(target);
        if (link == null) throw new IllegalArgumentException("Unknown link target " + target);
        for (var parameter : parameters.entrySet()) {
            var port = link.parameters().get(parameter.getKey());
            if (port == null || parameter.getValue() != null && !port.type().accepts(parameter.getValue())) {
                throw new IllegalArgumentException("Parameter " + parameter.getKey() + " does not fit the link " + target);
            }
        }
        // A parameter that is bound to an empty answer is not an absent one: no page is opened with a value that nobody chose.
        boolean incomplete = parameters.values().stream().anyMatch(value -> value == null || value instanceof String text && text.isBlank())
                || link.parameters().entrySet().stream().anyMatch(port -> port.getValue().required() && !parameters.containsKey(port.getKey()));
        var input = new Input(parameters);
        boolean allowed = link.needs(context.right()).stream().allMatch(needed -> security.hasPrivilege(context.user(), needed.object(), needed.right(), context.demographicNo()));
        if (incomplete || !allowed) return Optional.empty();
        if (Links.FORM.equals(target) && !isKnown(input.text("name"))) return Optional.empty();
        if (Links.REFERENCE.equals(target)) return settings.reference(input.text("name"), input.text("topic"));
        return link.address() == null ? Optional.empty() : Optional.of(link.address().apply(context, input));
    }
}
