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
package io.github.carlos_emr.carlos.integration.dhdr.support;

import java.util.Locale;
import java.util.Map;

/**
 * The Ontario regulatory body behind a prescriber's licence number (DHDR06.01 f), told from the
 * naming system of the identifier. The table holds the licence and registration systems Ontario
 * Health publishes; a system it does not hold is shown as returned, so nothing is hidden.
 *
 * @since 2026-12-08
 */
public final class DhdrRegulatoryBodies {

    private static final Map<String, String> BY_SYSTEM_SUFFIX = Map.ofEntries(
            Map.entry("ca-on-license-physician", "College of Physicians and Surgeons of Ontario"),
            Map.entry("ca-on-license-nurse", "College of Nurses of Ontario"),
            Map.entry("ca-on-license-pharmacist", "Ontario College of Pharmacists"),
            Map.entry("ca-on-license-midwife", "College of Midwives of Ontario"),
            Map.entry("ca-on-dental-surgeon", "Royal College of Dental Surgeons of Ontario"),
            Map.entry("ca-on-license-optometrist", "College of Optometrists of Ontario"),
            Map.entry("ca-on-license-naturopath", "College of Naturopaths of Ontario"),
            Map.entry("ca-on-registration-chiropodist", "College of Chiropodists of Ontario"),
            Map.entry("ca-on-license-dental-hygienist", "College of Dental Hygienists of Ontario"),
            Map.entry("ca-on-license-chiropractor", "College of Chiropractors of Ontario"),
            Map.entry("ca-on-license-physiotherapist", "College of Physiotherapists of Ontario"),
            Map.entry("ca-on-license-optician", "College of Opticians of Ontario"),
            Map.entry("ca-on-license-denturist", "College of Denturists of Ontario"),
            Map.entry("ca-on-license-dietitian", "College of Dietitians of Ontario"),
            Map.entry("ca-on-license-massage-therapist", "College of Massage Therapists of Ontario"));

    private DhdrRegulatoryBodies() {
    }

    /**
     * @param identifierSystem String the naming system of a licence number, or {@code null}
     * @return String the regulatory body's name; the system itself when it is not in the table;
     *         {@code null} when no system was returned
     */
    public static String name(String identifierSystem) {
        if (identifierSystem == null || identifierSystem.isBlank()) {
            return null;
        }
        String system = identifierSystem.trim();
        String lower = system.toLowerCase(Locale.ROOT);
        String lastPart = lower.substring(lower.lastIndexOf('/') + 1);
        String known = BY_SYSTEM_SUFFIX.get(lastPart);
        return known != null ? known : system;
    }

    /**
     * @param identifierSystem String the naming system of a licence number, or {@code null}
     * @return boolean whether the table names a regulatory body for it
     */
    public static boolean isKnown(String identifierSystem) {
        if (identifierSystem == null || identifierSystem.isBlank()) {
            return false;
        }
        String lower = identifierSystem.trim().toLowerCase(Locale.ROOT);
        return BY_SYSTEM_SUFFIX.containsKey(lower.substring(lower.lastIndexOf('/') + 1));
    }
}
