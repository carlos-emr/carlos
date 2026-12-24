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
package io.github.carlos_emr.carlos.integration.oneid.protocol;

/**
 * Compares "under the authority of" (UAO) identifiers, which ONE ID writes in two ways.
 *
 * <p>Ontario Health's ONE ID specification gives the organisation's Unique Provider Identifier
 * (UPI) both with its namespace, as {@code 2.16.840.1.113883.3.239.9:100000000001} (the claim
 * tables and most samples), and without it, as {@code 160065055990} (one sample token and the
 * sample authorisation requests). Nothing in it says which a given token, or the request
 * parameter, will use. An exact string comparison would therefore refuse a clinician whose
 * organisation an administrator entered one way and ONE ID wrote the other, or whose two tokens
 * differ only in this.</p>
 *
 * <p>So two identifiers name the same organisation when they are equal once the UPI namespace
 * prefix is removed. Only that one prefix is recognised. Every other form, such as a regulated
 * college address followed by a licence number, is compared exactly, and so is the case of the
 * characters. Stored values keep the notation they arrived in; this class is used to compare,
 * and to give the bare UPI where a message needs it.</p>
 *
 * @since 2026-12-08
 */
public final class OneIdUaoIdentifier {

    /** The OID of Ontario's Unique Provider Identifier namespace, as ONE ID writes it before a UPI. */
    public static final String UPI_NAMESPACE_OID = "2.16.840.1.113883.3.239.9";

    private static final String UPI_NAMESPACE_PREFIX = UPI_NAMESPACE_OID + ":";

    private OneIdUaoIdentifier() {
    }

    /**
     * Returns the identifier without surrounding white space and without the UPI namespace prefix.
     *
     * @param identifier String an organisation identifier in either notation, or {@code null}
     * @return String the comparable form, or {@code null} when the identifier is null or blank, or
     *         is the prefix with nothing after it
     */
    public static String canonical(String identifier) {
        if (identifier == null) {
            return null;
        }
        String trimmed = identifier.trim();
        if (trimmed.startsWith(UPI_NAMESPACE_PREFIX)) {
            trimmed = trimmed.substring(UPI_NAMESPACE_PREFIX.length()).trim();
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Says whether two identifiers name the same organisation.
     *
     * @param first  String an organisation identifier, or {@code null}
     * @param second String an organisation identifier, or {@code null}
     * @return boolean {@code true} only when both are present and equal in comparable form; a
     *         missing identifier is the same as nothing, including another missing one
     */
    public static boolean same(String first, String second) {
        String a = canonical(first);
        String b = canonical(second);
        return a != null && a.equals(b);
    }

    /**
     * Returns all equivalent notation forms (bare and {@code 2.16.840.1.113883.3.239.9:<upi>})
     * for an Ontario UPI identifier, or just the trimmed identifier when another namespace is used.
     *
     * @param identifier String raw organisation identifier
     * @return java.util.List&lt;String&gt; non-empty distinct equivalent forms, or empty list when blank
     */
    public static java.util.List<String> equivalentForms(String identifier) {
        String bare = canonical(identifier);
        if (bare == null) {
            return java.util.List.of();
        }
        String trimmed = identifier.trim();
        java.util.LinkedHashSet<String> forms = new java.util.LinkedHashSet<>();
        forms.add(trimmed);
        forms.add(bare);
        if (!bare.contains(":")) {
            forms.add(UPI_NAMESPACE_PREFIX + bare);
        }
        return java.util.List.copyOf(forms);
    }
}
