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

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Operations and link targets that this application has. */
public interface OperationCatalogue {
    Optional<FormOperation> find(String id);

    Set<String> ids();

    /** Declared parameters of a link target, or null when the target does not exist. */
    Map<String, FormOperation.Port> link(String target);

    /**
     * Address of a link, relative to the context path unless it is a published site reference.
     *
     * @return empty when the user or this installation cannot use it
     */
    Optional<String> url(String target, Map<String, Object> parameters, OperationContext context);
}
