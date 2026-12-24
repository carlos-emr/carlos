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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrEndpoint;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrFhirSystems;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrGenders;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Builds the query string of a DHDR search for each of the three shapes Ontario Health has
 * published, and of a following page from a Bundle's {@code next} link.
 *
 * <p>Parameter names are sent exactly as each statement spells them, including letter case
 * ({@code birthdate} in the current shape, {@code birthDate} in the other two). Every value is
 * percent-encoded here, so the {@code |} between an identifier's system and its value leaves as
 * {@code %7C}; the gateway client refuses a query that holds a raw one. No caller assembles a
 * query by hand.</p>
 *
 * <p>The composer holds no state and reads nothing but its arguments.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrSearchRequestComposer {

    /** The most parameters a {@code next} link may carry. */
    static final int MAX_NEXT_LINK_PARAMETERS = 64;

    /** The longest {@code next} link that is read. */
    static final int MAX_NEXT_LINK_LENGTH = 4_096;

    private static final DateTimeFormatter ISO_DAY = DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT);
    private static final String HEX = "0123456789ABCDEF";

    /**
     * Builds the query of a search's first page.
     *
     * @param profile  DhdrQueryProfile the search shape
     * @param patient  DhdrPatientIdentity the EMR patient; the health card number and the date of
     *                 birth must be present
     * @param from     LocalDate the first dispensed day to return
     * @param to       LocalDate the last dispensed day to return, or {@code null} for no upper limit
     * @param pageSize int the page size to ask for, used by the shape that has such a parameter
     * @return String the query string, without a leading {@code ?}
     * @throws IllegalArgumentException when the health card number or the date of birth is missing
     */
    public String compose(
            DhdrQueryProfile profile, DhdrPatientIdentity patient, LocalDate from, LocalDate to, int pageSize) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(patient, "patient");
        Objects.requireNonNull(from, "from");
        if (patient.healthCardNumber() == null || patient.birthDate() == null) {
            throw new IllegalArgumentException("a DHDR search needs the health card number and the date of birth");
        }
        String identifier = DhdrFhirSystems.HEALTH_CARD_NUMBER + "|" + patient.healthCardNumber();
        String birthDate = ISO_DAY.format(patient.birthDate());
        Optional<String> gender = DhdrGenders.searchValue(patient.gender());
        String documentType = DhdrFhirSystems.LOINC + "|" + DhdrFhirSystems.MEDICATION_DISPENSE_DOCUMENT;

        List<String[]> parameters = new ArrayList<>();
        switch (profile) {
            case DOCUMENT_BUNDLE_2025 -> {
                parameters.add(pair("composition.patient.identifier", identifier));
                parameters.add(pair("composition.patient.birthdate", birthDate));
                gender.ifPresent(value -> parameters.add(pair("composition.patient.gender", value)));
                parameters.add(pair("composition.type", documentType));
                addPeriod(parameters, "composition.medicationdispense.whenprepared", from, to);
                parameters.add(pair("_sort", "-whenprepared"));
                if (pageSize > 0) {
                    parameters.add(pair("_count", Integer.toString(pageSize)));
                }
            }
            case DOCUMENT_BUNDLE_2023 -> {
                parameters.add(pair("patient.identifier", identifier));
                parameters.add(pair("patient.birthDate", birthDate));
                gender.ifPresent(value -> parameters.add(pair("patient.gender", value)));
                addPeriod(parameters, "whenprepared", from, to);
                parameters.add(pair("composition-type", documentType));
            }
            case MEDICATION_DISPENSE_LEGACY -> {
                parameters.add(pair("patient.identifier", identifier));
                parameters.add(pair("patient.birthDate", birthDate));
                gender.ifPresent(value -> parameters.add(pair("patient.gender", value)));
                addPeriod(parameters, "whenprepared", from, to);
            }
            default -> throw new IllegalArgumentException("unknown DHDR query profile");
        }
        return join(parameters);
    }

    /**
     * Builds the query of a following page from the Bundle's {@code next} link. The link is
     * followed only when it points at the address the search itself was sent to: the same origin
     * and the same path. Its query is taken apart and encoded again here, never passed on as
     * received.
     *
     * @param endpoint DhdrEndpoint where the search was sent
     * @param nextLink String the {@code next} link as returned; absolute, or relative to the search address
     * @return Optional&lt;String&gt; the query string of the next page, or empty when the link is
     *         not one CARLOS follows
     */
    public Optional<String> composeNextPage(DhdrEndpoint endpoint, String nextLink) {
        if (endpoint == null || !endpoint.isUsable() || nextLink == null || nextLink.isBlank()
                || nextLink.length() > MAX_NEXT_LINK_LENGTH) {
            return Optional.empty();
        }
        String link = nextLink.trim();
        for (int i = 0; i < link.length(); i++) {
            char c = link.charAt(i);
            if (c <= ' ' || c == '\\' || c == 0x7F) {
                return Optional.empty();
            }
        }
        URI resolved;
        try {
            // A raw '|' is common in FHIR links and is not a legal URI character; it is
            // encoded before parsing and decoded again with every other value below.
            String searchAddress = endpoint.origin() + endpoint.path();
            String encodedLink = link.replace("|", "%7C");
            // java.net.URI resolves a reference that is only a query by dropping the last path
            // segment, so that form is joined to the search address directly.
            resolved = encodedLink.startsWith("?")
                    ? new URI(searchAddress + encodedLink)
                    : new URI(searchAddress).resolve(new URI(encodedLink));
        } catch (URISyntaxException | IllegalArgumentException malformed) {
            return Optional.empty();
        }
        if (resolved.getRawUserInfo() != null || resolved.getRawFragment() != null || resolved.getHost() == null) {
            return Optional.empty();
        }
        String origin;
        try {
            origin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(
                    resolved.getScheme() + "://" + resolved.getRawAuthority());
        } catch (IllegalArgumentException notHttps) {
            return Optional.empty();
        }
        if (!origin.equals(endpoint.origin()) || !samePath(endpoint.path(), resolved.getRawPath())) {
            return Optional.empty();
        }
        String rawQuery = resolved.getRawQuery();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return Optional.empty();
        }
        List<String[]> parameters = new ArrayList<>();
        for (String part : rawQuery.split("&")) {
            if (part.isEmpty()) {
                continue;
            }
            int equals = part.indexOf('=');
            String name = decode(equals < 0 ? part : part.substring(0, equals));
            String value = decode(equals < 0 ? "" : part.substring(equals + 1));
            if (name == null || value == null || name.isEmpty()) {
                return Optional.empty();
            }
            parameters.add(pair(name, value));
            if (parameters.size() > MAX_NEXT_LINK_PARAMETERS) {
                return Optional.empty();
            }
        }
        return parameters.isEmpty() ? Optional.empty() : Optional.of(join(parameters));
    }

    /**
     * Percent-encodes one parameter name or value: every byte of its UTF-8 form except the
     * unreserved characters of RFC 3986 (letters, digits, {@code -}, {@code .}, {@code _},
     * {@code ~}).
     *
     * @param text String the name or value
     * @return String the encoded text
     */
    static String encode(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~') {
                out.append((char) c);
            } else {
                out.append('%').append(HEX.charAt(c >> 4)).append(HEX.charAt(c & 0x0F));
            }
        }
        return out.toString();
    }

    private static void addPeriod(List<String[]> parameters, String name, LocalDate from, LocalDate to) {
        parameters.add(pair(name, "ge" + ISO_DAY.format(from)));
        if (to != null) {
            parameters.add(pair(name, "le" + ISO_DAY.format(to)));
        }
    }

    private static String[] pair(String name, String value) {
        return new String[] {name, value};
    }

    private static String join(List<String[]> parameters) {
        StringBuilder query = new StringBuilder();
        for (String[] parameter : parameters) {
            if (query.length() > 0) {
                query.append('&');
            }
            query.append(encode(parameter[0])).append('=').append(encode(parameter[1]));
        }
        return query.toString();
    }

    private static boolean samePath(String endpointPath, String linkPath) {
        if (linkPath == null) {
            return false;
        }
        return stripTrailingSlash(endpointPath).equals(stripTrailingSlash(linkPath));
    }

    private static String stripTrailingSlash(String path) {
        return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }

    /**
     * Decodes one percent-encoded query part as UTF-8, reading {@code +} as a space.
     *
     * @return String the decoded text, or {@code null} when the encoding is malformed or the text
     *         holds a control character
     */
    private static String decode(String encoded) {
        byte[] bytes = new byte[encoded.length()];
        int length = 0;
        for (int i = 0; i < encoded.length(); i++) {
            char c = encoded.charAt(i);
            if (c == '%') {
                if (i + 2 >= encoded.length()) {
                    return null;
                }
                int high = Character.digit(encoded.charAt(i + 1), 16);
                int low = Character.digit(encoded.charAt(i + 2), 16);
                if (high < 0 || low < 0) {
                    return null;
                }
                bytes[length++] = (byte) ((high << 4) | low);
                i += 2;
            } else if (c == '+') {
                bytes[length++] = ' ';
            } else if (c > 0x7E) {
                return null;
            } else {
                bytes[length++] = (byte) c;
            }
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, 0, length))
                    .toString();
        } catch (CharacterCodingException malformed) {
            return null;
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isISOControl(text.charAt(i))) {
                return null;
            }
        }
        return text;
    }
}
