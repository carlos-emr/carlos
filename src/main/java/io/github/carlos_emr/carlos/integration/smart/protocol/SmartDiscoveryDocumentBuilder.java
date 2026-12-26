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

import ca.uhn.fhir.context.FhirContext;
import io.github.carlos_emr.carlos.integration.fhir.utils.FhirJsonCompatibility;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.hl7.fhir.r4.model.CapabilityStatement;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.UriType;

/**
 * Builds SMART-on-FHIR v2.0 discovery documents ({@code /.well-known/smart-configuration},
 * {@code /.well-known/openid-configuration} and FHIR R4 {@code CapabilityStatement} for {@code /fhir/r4/metadata}).
 *
 * <p>Advertises EHR-launch-only capabilities (deliberately omitting {@code launch-standalone}
 * because SMART browser login-resume is not wired into the native login forms).</p>
 *
 * @since 2026-12-21
 */
public final class SmartDiscoveryDocumentBuilder {

    /** SMART OAuth URIs StructureDefinition URL. */
    public static final String OAUTH_URIS_EXTENSION_URL =
            "http://fhir-registry.smarthealthit.org/StructureDefinition/oauth-uris";

    /** HL7 restful security service code system. */
    public static final String RESTFUL_SECURITY_SERVICE_SYSTEM =
            "http://terminology.hl7.org/CodeSystem/restful-security-service";

    private static final FhirContext R4_CONTEXT = FhirContext.forR4();

    private SmartDiscoveryDocumentBuilder() {
    }

    /**
     * Builds the {@code GET /fhir/r4/.well-known/smart-configuration} JSON object.
     *
     * @param fhirBaseUrl             String canonical {@code <baseUrl>/fhir/r4} URL
     * @param idTokenSigningAlgorithm String signature type of the identity tokens issued now
     * @return Map&lt;String, Object&gt; SMART v2.0 discovery payload
     */
    public static Map<String, Object> buildSmartConfiguration(String fhirBaseUrl, String idTokenSigningAlgorithm) {
        return buildSmartConfiguration(fhirBaseUrl, normalizeAlgorithms(
                idTokenSigningAlgorithm == null ? List.of() : List.of(idTokenSigningAlgorithm)));
    }

    /**
     * Builds the {@code GET /fhir/r4/.well-known/smart-configuration} JSON object advertising all
     * distinct signing algorithms of the currently published identity-token verification keys.
     *
     * @param fhirBaseUrl              String canonical {@code <baseUrl>/fhir/r4} URL
     * @param idTokenSigningAlgorithms List&lt;String&gt; distinct JWS algorithms for published keys
     * @return Map&lt;String, Object&gt; SMART v2.0 discovery payload
     */
    public static Map<String, Object> buildSmartConfiguration(
            String fhirBaseUrl, List<String> idTokenSigningAlgorithms) {
        String base = normalizeBase(fhirBaseUrl);
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("issuer", base);
        doc.put("jwks_uri", base + "/smart/jwks");
        doc.put("authorization_endpoint", base + "/smart/authorize");
        doc.put("token_endpoint", base + "/smart/token");
        doc.put("grant_types_supported", List.of("authorization_code", "refresh_token"));
        doc.put("response_types_supported", List.of("code"));
        doc.put("code_challenge_methods_supported", List.of("S256"));
        doc.put("authorization_response_iss_parameter_supported", Boolean.TRUE);
        doc.put("token_endpoint_auth_methods_supported", List.of("private_key_jwt", "client_secret_basic"));
        doc.put("token_endpoint_auth_signing_alg_values_supported", List.of("RS384", "ES384"));
        doc.put("id_token_signing_alg_values_supported", normalizeAlgorithms(idTokenSigningAlgorithms));
        doc.put("scopes_supported", List.of(
                "openid",
                "fhirUser",
                "launch",
                "offline_access",
                "patient/*.rs",
                "user/*.cruds",
                "patient/*.read",
                "user/*.read",
                "user/*.write"));
        doc.put("capabilities", List.of(
                "launch-ehr",
                "client-confidential-asymmetric",
                "client-confidential-symmetric",
                "context-ehr-patient",
                "context-ehr-encounter",
                "sso-openid-connect",
                "permission-v2",
                "permission-v1",
                "permission-user",
                "permission-patient",
                "permission-offline",
                "authorize-post"));
        return doc;
    }

    /**
     * Builds the {@code GET /fhir/r4/.well-known/openid-configuration} JSON object, which an application
     * fetches at the issuer of an identity token to check that token. It holds what OpenID Connect Discovery
     * 1.0 section 3 requires; everything about launches is in the SMART configuration.
     *
     * @param fhirBaseUrl             String canonical {@code <baseUrl>/fhir/r4} URL, the issuer of the tokens
     * @param idTokenSigningAlgorithm String signature type of the identity tokens issued now
     * @return Map&lt;String, Object&gt; OpenID provider metadata
     */
    public static Map<String, Object> buildOpenIdConfiguration(String fhirBaseUrl, String idTokenSigningAlgorithm) {
        return buildOpenIdConfiguration(fhirBaseUrl, normalizeAlgorithms(
                idTokenSigningAlgorithm == null ? List.of() : List.of(idTokenSigningAlgorithm)));
    }

    /**
     * Builds the {@code GET /fhir/r4/.well-known/openid-configuration} JSON object advertising all
     * distinct signing algorithms of the currently published identity-token verification keys.
     *
     * @param fhirBaseUrl              String canonical {@code <baseUrl>/fhir/r4} URL, the issuer of the tokens
     * @param idTokenSigningAlgorithms List&lt;String&gt; distinct JWS algorithms for published keys
     * @return Map&lt;String, Object&gt; OpenID provider metadata
     */
    public static Map<String, Object> buildOpenIdConfiguration(
            String fhirBaseUrl, List<String> idTokenSigningAlgorithms) {
        String base = normalizeBase(fhirBaseUrl);
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("issuer", base);
        doc.put("authorization_endpoint", base + "/smart/authorize");
        doc.put("token_endpoint", base + "/smart/token");
        doc.put("jwks_uri", base + "/smart/jwks");
        doc.put("response_types_supported", List.of("code"));
        doc.put("subject_types_supported", List.of("public"));
        doc.put("authorization_response_iss_parameter_supported", Boolean.TRUE);
        doc.put("token_endpoint_auth_methods_supported", List.of("private_key_jwt", "client_secret_basic"));
        doc.put("token_endpoint_auth_signing_alg_values_supported", List.of("RS384", "ES384"));
        doc.put("id_token_signing_alg_values_supported", normalizeAlgorithms(idTokenSigningAlgorithms));
        return doc;
    }

    private static List<String> normalizeAlgorithms(List<String> algorithms) {
        if (algorithms == null) {
            return List.of("RS256");
        }
        List<String> cleaned = algorithms.stream()
                .filter(alg -> alg != null && !alg.isBlank())
                .distinct()
                .toList();
        return cleaned.isEmpty() ? List.of("RS256") : cleaned;
    }

    /**
     * Builds and encodes the FHIR R4 {@code CapabilityStatement} served at {@code GET /fhir/r4/metadata}.
     *
     * @param fhirBaseUrl String canonical {@code <baseUrl>/fhir/r4} URL
     * @return String FHIR R4 JSON representation
     */
    public static String buildCapabilityStatementJson(String fhirBaseUrl) {
        String base = normalizeBase(fhirBaseUrl);
        CapabilityStatement cs = new CapabilityStatement();
        cs.setId("carlos-smart-r4-metadata");
        cs.setStatus(Enumerations.PublicationStatus.ACTIVE);
        cs.setDateElement(new DateTimeType("2026-12-21T00:00:00Z"));
        cs.setKind(CapabilityStatement.CapabilityStatementKind.INSTANCE);
        cs.setFhirVersion(Enumerations.FHIRVersion._4_0_1);
        cs.setPublisher("CARLOS EMR");
        cs.addFormat("application/fhir+json");
        cs.addFormat("json");

        CapabilityStatement.CapabilityStatementImplementationComponent impl =
                new CapabilityStatement.CapabilityStatementImplementationComponent();
        impl.setDescription("CARLOS EMR SMART-on-FHIR v2.0 / Ontario eReferral-eConsult FHIR R4 Server");
        impl.setUrl(base);
        cs.setImplementation(impl);

        CapabilityStatement.CapabilityStatementRestComponent rest =
                new CapabilityStatement.CapabilityStatementRestComponent();
        rest.setMode(CapabilityStatement.RestfulCapabilityMode.SERVER);

        CapabilityStatement.CapabilityStatementRestSecurityComponent security =
                new CapabilityStatement.CapabilityStatementRestSecurityComponent();
        security.setCors(true);
        security.addService(new CodeableConcept().addCoding(
                new Coding()
                        .setSystem(RESTFUL_SECURITY_SERVICE_SYSTEM)
                        .setCode("SMART-on-FHIR")
                        .setDisplay("OAuth2 using SMART-on-FHIR profile")));

        Extension oauthUris = new Extension(OAUTH_URIS_EXTENSION_URL);
        oauthUris.addExtension(new Extension("authorize", new UriType(base + "/smart/authorize")));
        oauthUris.addExtension(new Extension("token", new UriType(base + "/smart/token")));
        security.addExtension(oauthUris);
        rest.setSecurity(security);

        addResourceCapability(rest, "Patient");
        addResourceCapability(rest, "Practitioner");
        addResourceCapability(rest, "PractitionerRole");
        addResourceCapability(rest, "ServiceRequest");
        addResourceCapability(rest, "Task");
        addResourceCapability(rest, "Communication");
        addResourceCapability(rest, "DocumentReference");
        addResourceCapability(rest, "Questionnaire");
        addResourceCapability(rest, "QuestionnaireResponse");
        addResourceCapability(rest, "Appointment");
        addResourceCapability(rest, "HealthcareService");
        addResourceCapability(rest, "Organization");
        addResourceCapability(rest, "Location");

        rest.addOperation()
                .setName("process-message")
                .setDefinition("http://hl7.org/fhir/OperationDefinition/MessageHeader-process-message");

        cs.addRest(rest);
        return FhirJsonCompatibility.encode(R4_CONTEXT, cs);
    }

    private static void addResourceCapability(
            CapabilityStatement.CapabilityStatementRestComponent rest, String resourceType) {
        CapabilityStatement.CapabilityStatementRestResourceComponent res =
                new CapabilityStatement.CapabilityStatementRestResourceComponent();
        res.setType(resourceType);
        res.addInteraction().setCode(CapabilityStatement.TypeRestfulInteraction.READ);
        res.addInteraction().setCode(CapabilityStatement.TypeRestfulInteraction.SEARCHTYPE);
        rest.addResource(res);
    }

    private static String normalizeBase(String fhirBaseUrl) {
        if (fhirBaseUrl == null || fhirBaseUrl.isBlank()) {
            throw new IllegalArgumentException("fhirBaseUrl must not be blank");
        }
        String trimmed = fhirBaseUrl.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
