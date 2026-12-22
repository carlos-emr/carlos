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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/** The clinic's list of preventions. */
@Component
class PreventionCatalogue {
    /** Entry of a type under its current or its stored name, or null. */
    Map<String, String> find(String type) {
        var preventions = PreventionDisplayConfig.getInstance();
        var current = preventions.getPrevention(PreventionTypeAliases.current(type));
        return current != null ? current : preventions.getPrevention(type);
    }

    /**
     * Whether the vaccine catalogue has no unique code for this recorded name. CARLOS then lists the vaccine without a type of
     * Health Canada, and with a warning in the place of the description.
     */
    static boolean isUncertain(Map<String, String> item) {
        return item != null && Boolean.parseBoolean(item.get("catalogueUncertain"));
    }

    /** What the list calls this type, or null when it does not have it. */
    static String name(Map<String, String> item) {
        return item == null ? null : item.get(isUncertain(item) ? "name" : "desc");
    }

    /** {@code immunization}, {@code screening} or null when the list does not say. */
    static String category(Map<String, String> item) {
        if (item == null) return null;
        if (isUncertain(item)) return "immunization";
        var heading = item.get("headingName");
        var layout = item.get("layout");
        boolean injection = "injection".equals(layout) || "h1n1".equals(layout);
        boolean screening = "Screenings".equals(heading);
        if (Row.blankToNull(item.get("healthCanadaType")) != null) return injection && !screening ? "immunization" : null;
        if (screening) return injection || Set.of("PAPMAM", "history").contains(Objects.requireNonNullElse(layout, "")) ? "screening" : null;
        if (!"Other".equals(heading)) return null;
        return "OtherA".equals(item.get("name")) && "injection".equals(layout) ? "immunization"
                : "OtherB".equals(item.get("name")) && "PAPMAM".equals(layout) ? "screening" : null;
    }
}
