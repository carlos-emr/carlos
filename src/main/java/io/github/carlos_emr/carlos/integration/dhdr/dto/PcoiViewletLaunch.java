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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.util.Objects;

/**
 * Where the PCOI consent viewlet is loaded from, or why it cannot be (DHDR09.01, VF04.01).
 *
 * <p>{@code launchUrl} is the address the frame loads: the toolbar's PCOI address with the hub
 * topic as {@code launch}, the FHIR issuer as {@code iss} and the authorisation identifier as
 * {@code inheritanceID}. It is given only to the page that runs the consent step and is never
 * logged or stored; {@link #endpoint()} is the part that may be recorded.</p>
 *
 * @param origin    String the viewlet's HTTPS origin, or {@code null} when unusable
 * @param path      String the viewlet's path, {@code /} for the root, or {@code null} when unusable
 * @param launchUrl String the full launch address, or {@code null} when unusable
 * @param problem   Problem why the viewlet cannot be loaded, or {@code null} when it can
 * @since 2026-12-08
 */
public record PcoiViewletLaunch(String origin, String path, String launchUrl, Problem problem) {

    /** Why no launch address could be built. */
    public enum Problem {
        /** The toolbar has no PCOI address under the configured key. */
        ADDRESS_MISSING,
        /** The PCOI address is not a plain HTTPS address. */
        ADDRESS_INVALID,
        /** The PCOI address's origin is not in {@code oneid.viewlet.allowedOrigins}. */
        ORIGIN_NOT_ALLOWED,
        /** The toolbar has no usable FHIR issuer. */
        ISSUER_MISSING,
        /** The grant holds no authorisation identifier. */
        AUTHORIZATION_MISSING
    }

    /** Requires either a full address or a problem. */
    public PcoiViewletLaunch {
        if (problem == null) {
            Objects.requireNonNull(origin, "origin");
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(launchUrl, "launchUrl");
        }
    }

    /**
     * @param origin    String the viewlet's origin
     * @param path      String its path
     * @param launchUrl String the full launch address
     * @return PcoiViewletLaunch a usable launch
     */
    public static PcoiViewletLaunch of(String origin, String path, String launchUrl) {
        return new PcoiViewletLaunch(origin, path, launchUrl, null);
    }

    /**
     * @param problem Problem why there is none
     * @return PcoiViewletLaunch an unusable launch
     */
    public static PcoiViewletLaunch unusable(Problem problem) {
        return new PcoiViewletLaunch(null, null, null, Objects.requireNonNull(problem, "problem"));
    }

    /**
     * @return boolean whether the viewlet can be loaded
     */
    public boolean isUsable() {
        return problem == null;
    }

    /**
     * @return String the origin and path, without the launch query, as a viewlet attempt records it
     */
    public String endpoint() {
        return isUsable() ? origin + path : null;
    }

    @Override
    public String toString() {
        // The launch address carries the hub topic and the authorisation identifier.
        return "PcoiViewletLaunch[origin=" + origin + ", problem=" + problem + "]";
    }
}
