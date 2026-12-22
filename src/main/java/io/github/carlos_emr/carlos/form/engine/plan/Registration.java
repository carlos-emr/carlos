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
package io.github.carlos_emr.carlos.form.engine.plan;

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What the chart offers and which original addresses and identities lead to this form. */
public record Registration(Map<String, String> names, List<Entry> entries, Set<String> aliasNames, Set<String> aliasClasses,
                           List<PathAlias> aliasPaths, Map<String, Parameter> parameters, int width, int height,
                           Access access, boolean longitudinal, List<Presentation> presentations, Set<String> historySources,
                           String badgeOperation, String attachableReport, String chartPrintReport) {

    /** Something a clinician can start. {@code provinces} empty means everywhere. */
    public record Entry(String id, String label, Set<String> provinces, Menu menu, Map<String, Menu> menuByProvince,
                        String page, Map<String, String> parameters) { }

    public record Menu(boolean offerNew, int order) { }

    /** Exact original address. {@code patient} and {@code record} name its request parameters. */
    public record PathAlias(String path, Map<String, String> query, String entry, String page, String patient, String record, String view) { }

    public record Parameter(String type, int maxLength, Set<String> values) { }

    /** Restrictions on top of {@code _form} and {@code _demographic}. */
    public record Access(List<Privilege> require, Set<String> denyWhenExcluded, boolean authorOnly) { }

    public record Privilege(String object, boolean read, boolean write) { }

    /** Alternate questionnaire for records of the listed origins. */
    public record Presentation(String alternate, Set<String> origins, Expression when) { }
}
