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
     * The type that a vaccine of the vaccine catalogue stands for in the clinic's list, or null. The recorded name and its SNOMED code must agree,
     * as for the reminders and the flowsheets.
     */
    String confirmed(String recordedType, String snomedCode) {
        return PreventionDisplayConfig.getInstance().confirmedType(recordedType, snomedCode);
    }

    /** What the clinic calls it. The entry of a vaccine without one certain code has a warning in this place; then it is the name under which the vaccine is recorded. */
    static String name(Map<String, String> item) {
        return item == null ? null : item.get(uncertain(item) ? "name" : "desc");
    }

    /** Only the vaccine catalogue has such entries. The name is certain, the code is not. */
    static boolean uncertain(Map<String, String> item) {
        return item != null && Boolean.parseBoolean(item.get("catalogueUncertain"));
    }

    /** {@code immunization}, {@code screening} or null when the list does not say. */
    static String category(Map<String, String> item) {
        if (item == null) return null;
        if (uncertain(item)) return "immunization";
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
