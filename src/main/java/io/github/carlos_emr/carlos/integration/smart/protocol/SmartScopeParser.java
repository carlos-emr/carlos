/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.smart.protocol;

import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SMART-on-FHIR v2.0 CRUDS and v1 compatibility scope parser, allowlist intersector, and
 * resource-operation evaluator.
 *
 * @since 2026-12-21
 */
public final class SmartScopeParser {

    /** Known non-resource OIDC and SMART launch scopes. */
    public static final Set<String> SPECIAL_SCOPES = Set.of(
            "openid",
            "fhirUser",
            "launch",
            "launch/patient",
            "launch/encounter",
            "offline_access");

    /** Allowlisted FHIR R4 resource types permitted in SMART scopes. */
    public static final Set<String> ALLOWED_RESOURCES = Set.of(
            "*",
            "Patient",
            "Practitioner",
            "PractitionerRole",
            "Organization",
            "Location",
            "HealthcareService",
            "ServiceRequest",
            "Task",
            "Communication",
            "DocumentReference",
            "Binary",
            "Appointment",
            "Encounter",
            "Condition",
            "AllergyIntolerance",
            "MedicationRequest",
            "MedicationStatement",
            "Observation",
            "DiagnosticReport",
            "Immunization",
            "Questionnaire",
            "QuestionnaireResponse",
            "Consent",
            "Bundle",
            "MessageHeader",
            "OperationOutcome");

    private static final Pattern RESOURCE_SCOPE_PATTERN = Pattern.compile(
            "^(patient|user|system)/([A-Za-z]+|\\*)\\.([a-z*]+)(?:\\?([A-Za-z0-9_.,:=&%+-]{1,256}))?$");

    private static final Pattern V2_CRUDS_PATTERN = Pattern.compile("^c?r?u?d?s?$");

    private SmartScopeParser() {
    }

    /**
     * Parsed single SMART scope token.
     *
     * @param raw          String original scope token
     * @param special      boolean true for OIDC/launch/offline_access tokens
     * @param context      String {@code patient}, {@code user}, or {@code system} (null if special)
     * @param resourceType String FHIR resource type or {@code *} (null if special)
     * @param cruds        String normalized subset of {@code cruds} (null if special)
     * @param queryFilter  String optional SMART v2 query filter expression (nullable)
     */
    public record ParsedScope(
            String raw,
            boolean special,
            String context,
            String resourceType,
            String cruds,
            String queryFilter) {

        /**
         * Reports whether this scope permits the specified FHIR resource type and CRUDS action char.
         *
         * @param targetResource String FHIR resource name (e.g. {@code ServiceRequest})
         * @param actionChar     char one of {@code c}, {@code r}, {@code u}, {@code d}, {@code s}
         * @return boolean {@code true} if covered
         */
        public boolean allows(String targetResource, char actionChar) {
            if (special || resourceType == null || cruds == null || queryFilter != null) {
                return false;
            }
            boolean resourceMatch = "*".equals(resourceType) || resourceType.equals(targetResource);
            return resourceMatch && cruds.indexOf(actionChar) >= 0;
        }

        /**
         * Reports whether {@code this} scope is subsumed by an allowlisted client scope.
         *
         * @param allowed ParsedScope client allowlist scope
         * @return boolean {@code true} if {@code allowed} permits {@code this}
         */
        public boolean isSubsumedBy(ParsedScope allowed) {
            if (special) {
                return allowed.special && raw.equals(allowed.raw);
            }
            if (allowed.special || !context.equals(allowed.context)) {
                return false;
            }
            boolean resourceCovered = "*".equals(allowed.resourceType) || allowed.resourceType.equals(resourceType);
            if (!resourceCovered) {
                return false;
            }
            for (int i = 0; i < cruds.length(); i++) {
                if (allowed.cruds.indexOf(cruds.charAt(i)) < 0) {
                    return false;
                }
            }
            if (allowed.queryFilter != null && !allowed.queryFilter.equals(queryFilter)) {
                return false;
            }
            return true;
        }
    }

    /**
     * Parses and validates a space-delimited SMART scope string.
     *
     * @param rawScopes String space-delimited scopes
     * @return List&lt;ParsedScope&gt; deduplicated validated scopes in request order
     */
    public static List<ParsedScope> parse(String rawScopes) {
        if (rawScopes == null || rawScopes.isBlank() || rawScopes.length() > 1024) {
            throw new SmartProtocolException(400, "invalid_scope", "Missing or invalid scope parameter");
        }
        String[] tokens = rawScopes.trim().split("\\s+");
        Set<String> seen = new LinkedHashSet<>();
        List<ParsedScope> parsed = new ArrayList<>();
        for (String token : tokens) {
            if (!seen.add(token)) {
                continue;
            }
            parsed.add(parseSingle(token));
        }
        if (parsed.isEmpty()) {
            throw new SmartProtocolException(400, "invalid_scope", "At least one scope is required");
        }
        return Collections.unmodifiableList(parsed);
    }

    /**
     * Parses a single SMART v2 CRUDS, SMART v1, or special OIDC/launch scope token.
     *
     * @param token String single scope token
     * @return ParsedScope validated parsed token
     */
    public static ParsedScope parseSingle(String token) {
        if (token == null || token.isBlank()) {
            throw new SmartProtocolException(400, "invalid_scope", "Empty scope token");
        }
        if (SPECIAL_SCOPES.contains(token)) {
            return new ParsedScope(token, true, null, null, null, null);
        }
        Matcher matcher = RESOURCE_SCOPE_PATTERN.matcher(token);
        if (!matcher.matches()) {
            throw new SmartProtocolException(400, "invalid_scope", "Malformed SMART scope syntax");
        }
        String context = matcher.group(1);
        String resourceType = matcher.group(2);
        String rawPerm = matcher.group(3);
        String queryFilter = matcher.group(4);

        if (queryFilter != null) {
            throw new SmartProtocolException(
                    400, "invalid_scope", "SMART v2 query filter parameters are not supported");
        }
        if (!ALLOWED_RESOURCES.contains(resourceType)) {
            throw new SmartProtocolException(400, "invalid_scope", "Unsupported FHIR resource in scope");
        }
        String normalizedCruds = normalizePermissions(rawPerm, null);
        return new ParsedScope(token, false, context, resourceType, normalizedCruds, null);
    }

    /**
     * Verifies every requested scope is permitted by the client's registered allowlist, failing
     * closed with {@code invalid_scope} if any requested scope exceeds the allowlist.
     *
     * @param requestedRaw     String requested scope string
     * @param clientAllowedRaw String client's registered allowlist scope string
     * @return List&lt;ParsedScope&gt; validated scopes permitted for issuance
     */
    public static List<ParsedScope> validateAgainstAllowlist(String requestedRaw, String clientAllowedRaw) {
        List<ParsedScope> requested = parse(requestedRaw);
        if (!covers(clientAllowedRaw, requestedRaw)) {
            throw new SmartProtocolException(
                    400, "invalid_scope", "Requested scope exceeds client allowlist");
        }
        return requested;
    }

    /**
     * Tells whether one list of scopes permits everything that another one asks for.
     *
     * @param allowedRaw   String space-delimited scopes that are permitted
     * @param requestedRaw String space-delimited scopes to check
     * @return boolean {@code true} when every requested scope lies within one of the permitted scopes
     */
    public static boolean covers(String allowedRaw, String requestedRaw) {
        List<ParsedScope> allowed = parse(allowedRaw);
        return parse(requestedRaw).stream().allMatch(scope -> allowed.stream().anyMatch(scope::isSubsumedBy));
    }

    /**
     * Formats parsed scopes back into canonical space-delimited form.
     *
     * @param scopes List&lt;ParsedScope&gt; parsed scopes
     * @return String space-delimited scope string
     */
    public static String format(List<ParsedScope> scopes) {
        StringBuilder sb = new StringBuilder();
        for (ParsedScope s : scopes) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(s.raw());
        }
        return sb.toString();
    }

    /**
     * Checks whether a granted scope string authorizes {@code actionChar} ({@code c,r,u,d,s}) on
     * {@code resourceType}.
     *
     * @param grantedScopes String space-delimited granted scopes
     * @param resourceType  String FHIR resource type
     * @param actionChar    char one of {@code c}, {@code r}, {@code u}, {@code d}, {@code s}
     * @return boolean {@code true} if authorized
     */
    public static boolean authorizes(String grantedScopes, String resourceType, char actionChar) {
        if (grantedScopes == null || grantedScopes.isBlank() || resourceType == null) {
            return false;
        }
        for (ParsedScope scope : parse(grantedScopes)) {
            if (scope.allows(resourceType, actionChar)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reports whether a space-delimited scope string contains a specific exact token.
     *
     * @param scopes String space-delimited scope string
     * @param token  String exact scope token to look for
     * @return boolean {@code true} if present
     */
    public static boolean containsScope(String scopes, String token) {
        if (scopes == null || scopes.isBlank() || token == null) {
            return false;
        }
        for (String part : scopes.trim().split("\\s+")) {
            if (token.equals(part)) {
                return true;
            }
        }
        return false;
    }

    private static String normalizePermissions(String rawPerm, String queryFilter) {
        if ("read".equals(rawPerm)) {
            if (queryFilter != null) {
                throw new SmartProtocolException(400, "invalid_scope", "Query parameters require SMART v2 scopes");
            }
            return "rs";
        }
        if ("write".equals(rawPerm)) {
            if (queryFilter != null) {
                throw new SmartProtocolException(400, "invalid_scope", "Query parameters require SMART v2 scopes");
            }
            return "cud";
        }
        if ("*".equals(rawPerm)) {
            if (queryFilter != null) {
                throw new SmartProtocolException(400, "invalid_scope", "Query parameters require SMART v2 scopes");
            }
            return "cruds";
        }
        if (!rawPerm.isEmpty() && V2_CRUDS_PATTERN.matcher(rawPerm).matches()) {
            return rawPerm;
        }
        throw new SmartProtocolException(400, "invalid_scope", "Invalid SMART permission suffix");
    }
}
