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
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
import io.github.carlos_emr.carlos.integration.cms.support.CmsIdentifierSystems;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Reads a user's ONE ID {@code rid} values (real identity) into the identifier their Practitioner
 * resource carries.
 *
 * <p>ONE ID's OAuth2 specification shows the spellings {@code <system address>|<number>},
 * {@code URI:<system address>|<number>}, {@code <AUTHORITY>:<number>} (for example
 * {@code CPSO:12345}) and {@code UPI:<value>}, each optionally followed by {@code :<status>}
 * (for example {@code :Unverified}), and {@code URP} for a user who is not a regulated provider.
 * All are read. When the values disagree, a licence or UPI wins over {@code URP}, and the first
 * one listed wins among several. A value that names an authority this release does not know is
 * not guessed at: it is reported as unrecognised, and no identifier is sent for it.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class CmsRealIdentityParser {

    /** {@code rid} of a user who is not a regulated provider. */
    static final String NOT_REGULATED = "URP";

    /** A licence number or UPI: letters, digits and hyphens. */
    private static final Pattern NUMBER = Pattern.compile("^[A-Za-z0-9-]{1,64}$");

    /** A naming system address. */
    private static final Pattern SYSTEM = systemPattern();

    private static final int MAX_VALUE_LENGTH = 512;

    // FindSecBugs REDOS: linear by construction. No host, port or segment character is a colon or a slash, so the
    // address splits into host, port and segments one way only; the value is at most 512 characters.
    @SuppressFBWarnings(value = "REDOS", justification = "linear by construction: no host, port or segment character is a colon or a slash, so the address splits into host, port and segments one way only; the value is at most 512 characters")
    private static Pattern systemPattern() {
        return Pattern.compile("^https?://[A-Za-z0-9.-]++(?::\\d{1,5})?+(?:/[A-Za-z0-9._~-]++)++$");
    }

    /**
     * @param ridValues List&lt;String&gt; the {@code rid} values of the grant, or {@code null}
     * @return CmsRealIdentity what they say
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public CmsRealIdentity parse(List<String> ridValues) {
        if (ridValues == null || ridValues.isEmpty()) {
            return CmsRealIdentity.without(CmsRealIdentity.Kind.ABSENT);
        }
        boolean anyValue = false;
        boolean notRegulated = false;
        for (String raw : ridValues) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            anyValue = true;
            String value = raw.trim();
            if (stripStatus(value).equalsIgnoreCase(NOT_REGULATED)) {
                notRegulated = true;
                continue;
            }
            Optional<CmsRealIdentity> read = readOne(value);
            if (read.isPresent()) {
                return read.get();
            }
        }
        if (notRegulated) {
            return CmsRealIdentity.without(CmsRealIdentity.Kind.NOT_REGULATED);
        }
        return CmsRealIdentity.without(anyValue ? CmsRealIdentity.Kind.UNRECOGNISED : CmsRealIdentity.Kind.ABSENT);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static Optional<CmsRealIdentity> readOne(String value) {
        if (value.length() > MAX_VALUE_LENGTH) {
            return Optional.empty();
        }
        String text = value;
        if (text.regionMatches(true, 0, "URI:", 0, 4)) {
            text = text.substring(4);
        }
        int bar = text.indexOf('|');
        if (bar > 0) {
            String system = text.substring(0, bar);
            String number = numberBeforeStatus(text.substring(bar + 1));
            if (SYSTEM.matcher(system).matches() && number != null) {
                return Optional.of(new CmsRealIdentity(CmsRealIdentity.Kind.LICENCE, system, number));
            }
            return Optional.empty();
        }
        int colon = text.indexOf(':');
        if (colon <= 0) {
            return Optional.empty();
        }
        String authority = text.substring(0, colon).toUpperCase(Locale.ROOT);
        String number = numberBeforeStatus(text.substring(colon + 1));
        if (number == null) {
            return Optional.empty();
        }
        if ("UPI".equals(authority)) {
            return Optional.of(new CmsRealIdentity(CmsRealIdentity.Kind.REGISTRY_ID,
                    CmsIdentifierSystems.PRACTITIONER_UPI, number));
        }
        return CmsIdentifierSystems.forAuthority(authority)
                .map(system -> new CmsRealIdentity(CmsRealIdentity.Kind.LICENCE, system, number));
    }

    /** The part before an optional {@code :<status>}, if it is a plain number. */
    private static String numberBeforeStatus(String text) {
        int colon = text.indexOf(':');
        String number = (colon >= 0 ? text.substring(0, colon) : text).trim();
        return NUMBER.matcher(number).matches() ? number : null;
    }

    private static String stripStatus(String value) {
        int colon = value.indexOf(':');
        return colon >= 0 ? value.substring(0, colon).trim() : value;
    }
}
