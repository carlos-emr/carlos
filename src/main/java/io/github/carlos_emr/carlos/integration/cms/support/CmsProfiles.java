/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.cms.support;

import java.util.Objects;
import java.util.Set;

/**
 * The profile address every resource CARLOS sends to CMS carries in {@code meta.profile}, in the
 * form the guide's usage notes and samples give:
 * {@code http://ehealthontario.ca/fhir/StructureDefinition/ca-on-cms-profile-<Resource>|1.0.0}.
 *
 * @since 2026-12-08
 */
public final class CmsProfiles {

    /** The profile version CARLOS was built against. */
    public static final String VERSION = "1.0.0";

    private static final String BASE = "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-cms-profile-";

    private static final Set<String> RESOURCES = Set.of("Organization", "Practitioner", "Location", "Patient",
            "Parameters");

    private CmsProfiles() {
    }

    /**
     * @param resourceType String one of {@code Organization}, {@code Practitioner}, {@code Location},
     *                     {@code Patient} and {@code Parameters}
     * @return String the profile address with its version
     * @throws IllegalArgumentException for any other resource type, which CMS has no profile for
     */
    public static String of(String resourceType) {
        Objects.requireNonNull(resourceType, "resourceType");
        if (!RESOURCES.contains(resourceType)) {
            throw new IllegalArgumentException("CMS has no profile for " + resourceType);
        }
        return BASE + resourceType + "|" + VERSION;
    }
}
