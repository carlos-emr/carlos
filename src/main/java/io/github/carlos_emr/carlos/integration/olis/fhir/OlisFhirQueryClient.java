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
package io.github.carlos_emr.carlos.integration.olis.fhir;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.parser.DataFormatException;
import ca.uhn.fhir.parser.IParser;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayConfig;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.DiagnosticReport;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.hl7.fhir.r4.model.Resource;

/**
 * Transport A client for Ontario Health OLIS FHIR R4 Provider Query ({@code v2.0.2} / {@code v2.0.1}).
 *
 * <p>Dispatches exclusively through {@link OneAccessGatewayClient} with {@code serviceCode="OLIS"},
 * {@code acceptHeader="application/fhir+json; fhirVersion=4.0"}, {@code _lab r} privilege,
 * {@code retainErrorBody(true)}, and {@link OneAccessGatewayConfig#HARD_MAX_RESPONSE_BYTES} (4 MiB).
 * Follows same-origin {@code Bundle.link[relation="next"]} pagination up to a bounded page/record
 * cap, automatically bisects multi-day date ranges when {@code REASON_RESPONSE_TOO_LARGE} is
 * returned without retaining partial pre-bisection bundles, enforces the required
 * {@code user/Observation.read} gateway scope when an active ONE ID profile is configured, and
 * surfaces {@code 320}/{@code 920} consent blocks via {@link OlisFhirConsentDetector}.</p>
 *
 * @since 2026-12-20
 */
public class OlisFhirQueryClient {

    /** Accept header required by Ontario Health OLIS FHIR R4 IG. */
    public static final String FHIR_R4_ACCEPT_HEADER = "application/fhir+json; fhirVersion=4.0";

    /** Default maximum FHIR bundle pages followed per query window. */
    public static final int DEFAULT_MAX_PAGES = 20;

    /** Default cumulative DiagnosticReport cap per query. */
    public static final int DEFAULT_MAX_RECORDS = 2000;

    /** Maximum recursive bisection depth for 4 MiB response-size windowing. */
    public static final int MAX_BISECTION_DEPTH = 6;

    /** Minimum time window duration (1 day) below which 4 MiB bisection stops. */
    public static final Duration MIN_BISECTION_WINDOW = Duration.ofDays(1);

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final FhirContext FHIR_R4 = FhirContext.forR4();

    private final OneAccessGatewayClient gatewayClient;
    private final SecurityInfoManager securityInfoManager;
    private final OlisFhirConsentDetector consentDetector;
    private final OneIdProfileRuntimeLoader profileLoader;
    private final Clock clock;
    private final int maxPages;
    private final int maxRecords;

    /**
     * Constructs the OLIS FHIR R4 client with default pagination and record bounds.
     *
     * @param gatewayClient       OneAccessGatewayClient ONE Access Gateway client
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param consentDetector     OlisFhirConsentDetector 320/920 detector
     * @param clock               Clock UTC clock
     */
    public OlisFhirQueryClient(
            OneAccessGatewayClient gatewayClient,
            SecurityInfoManager securityInfoManager,
            OlisFhirConsentDetector consentDetector,
            Clock clock) {
        this(gatewayClient, securityInfoManager, consentDetector, null, clock, DEFAULT_MAX_PAGES, DEFAULT_MAX_RECORDS);
    }

    /**
     * Constructs the OLIS FHIR R4 client wired to the active ONE ID runtime profile loader.
     *
     * @param gatewayClient       OneAccessGatewayClient ONE Access Gateway client
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param consentDetector     OlisFhirConsentDetector 320/920 detector
     * @param profileLoader       OneIdProfileRuntimeLoader active ONE ID profile loader (nullable in isolated tests)
     * @param clock               Clock UTC clock
     */
    public OlisFhirQueryClient(
            OneAccessGatewayClient gatewayClient,
            SecurityInfoManager securityInfoManager,
            OlisFhirConsentDetector consentDetector,
            OneIdProfileRuntimeLoader profileLoader,
            Clock clock) {
        this(gatewayClient, securityInfoManager, consentDetector, profileLoader, clock,
                DEFAULT_MAX_PAGES, DEFAULT_MAX_RECORDS);
    }

    /**
     * Constructs the OLIS FHIR R4 client with explicit pagination and record limits.
     *
     * @param gatewayClient       OneAccessGatewayClient ONE Access Gateway client
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param consentDetector     OlisFhirConsentDetector 320/920 detector
     * @param clock               Clock UTC clock
     * @param maxPages            int maximum pages followed via {@code Bundle.link[next]}
     * @param maxRecords          int cumulative DiagnosticReport cap
     */
    public OlisFhirQueryClient(
            OneAccessGatewayClient gatewayClient,
            SecurityInfoManager securityInfoManager,
            OlisFhirConsentDetector consentDetector,
            Clock clock,
            int maxPages,
            int maxRecords) {
        this(gatewayClient, securityInfoManager, consentDetector, null, clock, maxPages, maxRecords);
    }

    /**
     * Constructs the OLIS FHIR R4 client with explicit profile loader, pagination, and record limits.
     *
     * @param gatewayClient       OneAccessGatewayClient ONE Access Gateway client
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param consentDetector     OlisFhirConsentDetector 320/920 detector
     * @param profileLoader       OneIdProfileRuntimeLoader active ONE ID profile loader (nullable)
     * @param clock               Clock UTC clock
     * @param maxPages            int maximum pages followed via {@code Bundle.link[next]}
     * @param maxRecords          int cumulative DiagnosticReport cap
     */
    public OlisFhirQueryClient(
            OneAccessGatewayClient gatewayClient,
            SecurityInfoManager securityInfoManager,
            OlisFhirConsentDetector consentDetector,
            OneIdProfileRuntimeLoader profileLoader,
            Clock clock,
            int maxPages,
            int maxRecords) {
        this.gatewayClient = Objects.requireNonNull(gatewayClient, "gatewayClient");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.consentDetector = Objects.requireNonNull(consentDetector, "consentDetector");
        this.profileLoader = profileLoader;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.maxPages = Math.max(1, Math.min(maxPages, 100));
        this.maxRecords = Math.max(1, Math.min(maxRecords, 10_000));
    }

    /**
     * Validates that the granted OAuth2 scopes include the OLIS FHIR read scope
     * ({@code user/Observation.read}).
     *
     * @param grantedScopes Collection&lt;String&gt; space-split scopes granted to the ONE ID token
     * @return boolean {@code true} iff {@code user/Observation.read} is present
     */
    public static boolean hasRequiredScope(Collection<String> grantedScopes) {
        if (grantedScopes == null) {
            return false;
        }
        for (String scope : grantedScopes) {
            if (scope != null && OlisPrivileges.FHIR_OBSERVATION_READ_SCOPE.equals(scope.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Executes an OLIS FHIR R4 {@code GET /DiagnosticReport} query via
     * {@link OneAccessGatewayClient}.
     *
     * @param httpRequest    HttpServletRequest authenticated clinician servlet request
     * @param loggedInInfo   LoggedInInfo authenticated clinician session
     * @param criteria       OlisFhirQueryCriteria validated query parameters
     * @param serviceCode    String configured ONE Access service code (default {@code OLIS})
     * @param endpointPath   String configured relative path (default {@code /DiagnosticReport})
     * @param targetOrigin   String optional canonical HTTPS gateway origin (nullable to use active profile's)
     * @return OlisFhirQueryResult aggregated deduplicated result and correlation metadata
     * @throws SecurityException if caller lacks {@code _lab r} privilege
     */
    public OlisFhirQueryResult executeQuery(
            HttpServletRequest httpRequest,
            LoggedInInfo loggedInInfo,
            OlisFhirQueryCriteria criteria,
            String serviceCode,
            String endpointPath,
            String targetOrigin) {
        Objects.requireNonNull(criteria, "criteria");
        OlisPrivileges.requireClinicalAccess(
                securityInfoManager, loggedInInfo, "r", criteria.getDemographicNo());

        Instant startedAt = clock.instant();
        Instant effectiveEnd = criteria.getEndDate() != null ? criteria.getEndDate() : startedAt;
        if (effectiveEnd.isBefore(criteria.getStartDate())) {
            throw new OlisValidationException("End date must not be earlier than start date");
        }

        String effectiveOrigin = (targetOrigin != null && !targetOrigin.isBlank()) ? targetOrigin.trim() : null;
        if (profileLoader != null) {
            Optional<OneIdProfileRuntimeLoader.LoadedProfile> activeOpt = profileLoader.loadActiveProfile();
            if (activeOpt.isPresent()) {
                OneIdRegistrationProfile profile = activeOpt.get().profile();
                if (!hasRequiredScope(profile.getApprovedGatewayScopes())) {
                    long durationMs = Math.max(0L, Duration.between(startedAt, clock.instant()).toMillis());
                    return new OlisFhirQueryResult(
                            OlisTransactionLog.Outcome.UNAUTHORIZED,
                            403,
                            List.of(),
                            List.of(),
                            OlisFhirConsentDetector.ConsentDetectionResult.NONE,
                            null, null, null, null, null,
                            true,
                            "MISSING_REQUIRED_SCOPE",
                            OlisPrivileges.FHIR_OBSERVATION_READ_SCOPE,
                            0, 0, durationMs);
                }
                if (effectiveOrigin == null && profile.getGatewayBaseOrigin() != null
                        && !profile.getGatewayBaseOrigin().isBlank()) {
                    effectiveOrigin = profile.getGatewayBaseOrigin().trim();
                }
            }
        }

        String effectiveServiceCode = (serviceCode == null || serviceCode.isBlank())
                ? OlisConfig.DEFAULT_FHIR_SERVICE_CODE : serviceCode.trim();
        String effectiveEndpointPath = (endpointPath == null || endpointPath.isBlank())
                ? OlisConfig.DEFAULT_FHIR_ENDPOINT_PATH : endpointPath.trim();

        QueryAccumulator acc = new QueryAccumulator();
        OlisFhirQueryCriteria windowed = criteria.withDateWindow(criteria.getStartDate(), effectiveEnd);
        executeWindow(
                httpRequest,
                windowed,
                effectiveServiceCode,
                effectiveEndpointPath,
                effectiveOrigin,
                0,
                acc);

        long durationMs = Math.max(0L, Duration.between(startedAt, clock.instant()).toMillis());
        OlisTransactionLog.Outcome finalOutcome = resolveFinalOutcome(acc);

        return new OlisFhirQueryResult(
                finalOutcome,
                acc.lastHttpStatus,
                new ArrayList<>(acc.reportsById.values()),
                acc.bundles,
                acc.consentDetection,
                acc.xRequestId,
                acc.xCorrelationId,
                acc.xGtwyTxId,
                acc.xLobTxId,
                acc.supportRef,
                acc.reauthRequired,
                acc.errorCategory,
                acc.diagnosticCode,
                acc.pagesFetched,
                acc.windowBisections,
                durationMs);
    }

    private void executeWindow(
            HttpServletRequest httpRequest,
            OlisFhirQueryCriteria criteria,
            String serviceCode,
            String endpointPath,
            String targetOrigin,
            int depth,
            QueryAccumulator acc) {
        String queryString = criteria.toEncodedQueryString(criteria.getEndDate());
        String currentPath = endpointPath;
        String currentQuery = queryString;
        String currentOrigin = targetOrigin;

        List<Bundle> windowBundles = new ArrayList<>();
        OlisFhirConsentDetector.ConsentDetectionResult windowConsent =
                OlisFhirConsentDetector.ConsentDetectionResult.NONE;
        Set<String> windowReportKeys = new java.util.LinkedHashSet<>();

        for (int page = 0; page < maxPages; page++) {
            if (acc.pagesFetched >= maxPages || acc.reportsById.size() + windowReportKeys.size() >= maxRecords) {
                acc.truncated = true;
                if (acc.errorCategory == null) {
                    acc.errorCategory = "RESULT_TRUNCATED";
                }
                break;
            }
            OneAccessGatewayRequest.Builder reqBuilder = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode(serviceCode)
                    .operationName("olis-fhir-diagnostic-report-search")
                    .endpointPath(currentPath)
                    .queryString(currentQuery)
                    .acceptHeader(FHIR_R4_ACCEPT_HEADER)
                    .requiredClinicalPrivilege(OlisPrivileges.LAB, "r")
                    .demographicNo(criteria.getDemographicNo())
                    .retainErrorBody(true)
                    .maxResponseBytesOverride(OneAccessGatewayConfig.HARD_MAX_RESPONSE_BYTES);
            if (currentOrigin != null && !currentOrigin.isBlank()) {
                reqBuilder.targetOrigin(currentOrigin);
            }

            OneAccessGatewayResponse response = gatewayClient.execute(httpRequest, reqBuilder.build());
            acc.recordCorrelation(response);

            if (isResponseTooLarge(response) && canBisect(criteria, depth)) {
                // Discard partial pre-bisection pages so sub-windows never duplicate bundles or reports.
                Instant start = criteria.getStartDate();
                Instant end = criteria.getEndDate();
                Instant mid = start.plus(Duration.between(start, end).dividedBy(2));
                acc.windowBisections++;
                LOGGER.info("OLIS FHIR R4 response exceeded 4 MiB ceiling; bisecting window at depth {}", depth + 1);
                executeWindow(httpRequest, criteria.withDateWindow(start, mid),
                        serviceCode, endpointPath, targetOrigin, depth + 1, acc);
                if (acc.fatalFailure != null || acc.truncated) {
                    return;
                }
                executeWindow(httpRequest, criteria.withDateWindow(mid, end),
                        serviceCode, endpointPath, targetOrigin, depth + 1, acc);
                return;
            }

            if (!response.isSuccess()) {
                commitWindowResults(windowBundles, windowConsent, acc);
                inspectErrorBodyForConsent(response, acc);
                acc.fatalFailure = mapGatewayFailure(response);
                acc.errorCategory = response.getPreflightReasonCode() != null
                        ? response.getPreflightReasonCode()
                        : response.getOutcomeCategory().name();
                acc.diagnosticCode = response.getFhirIssueCode();
                acc.reauthRequired = acc.reauthRequired || response.isReauthRequired();
                return;
            }

            acc.pagesFetched++;
            Bundle bundle = parseBundle(response.getBodyUtf8(), acc);
            if (bundle == null) {
                commitWindowResults(windowBundles, windowConsent, acc);
                return;
            }
            windowBundles.add(bundle);
            windowConsent = windowConsent.merge(consentDetector.inspectBundle(bundle));
            trackWindowReports(bundle, acc, windowReportKeys);

            String nextUrl = findNextLinkUrl(bundle);
            int total = acc.reportsById.size() + windowReportKeys.size();
            if (total > maxRecords || (total >= maxRecords && nextUrl != null)) {
                acc.truncated = true;
                if (acc.errorCategory == null) {
                    acc.errorCategory = "RESULT_TRUNCATED";
                }
                break;
            }

            if (nextUrl == null) {
                break;
            }
            if (page + 1 >= maxPages || acc.pagesFetched >= maxPages) {
                acc.truncated = true;
                if (acc.errorCategory == null) {
                    acc.errorCategory = "RESULT_TRUNCATED";
                }
                break;
            }
            ValidatedNextLink validatedNext = validateSameOriginNextLink(nextUrl, currentOrigin, endpointPath);
            if (validatedNext == null) {
                commitWindowResults(windowBundles, windowConsent, acc);
                acc.fatalFailure = OlisTransactionLog.Outcome.TRANSPORT_ERROR;
                acc.errorCategory = "PAGINATION_ORIGIN_REJECTED";
                return;
            }
            currentPath = validatedNext.path();
            currentQuery = validatedNext.query();
        }
        commitWindowResults(windowBundles, windowConsent, acc);
    }

    private void trackWindowReports(Bundle bundle, QueryAccumulator acc, Set<String> windowReportKeys) {
        if (!bundle.hasEntry()) {
            return;
        }
        int counter = acc.reportsById.size() + windowReportKeys.size();
        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            if (entry != null && entry.hasResource() && entry.getResource() instanceof DiagnosticReport dr) {
                String key = resolveReportDedupKey(dr, entry, ++counter);
                if (!acc.reportsById.containsKey(key)) {
                    windowReportKeys.add(key);
                }
            }
        }
    }

    private void commitWindowResults(
            List<Bundle> windowBundles,
            OlisFhirConsentDetector.ConsentDetectionResult windowConsent,
            QueryAccumulator acc) {
        acc.consentDetection = acc.consentDetection.merge(windowConsent);
        for (Bundle bundle : windowBundles) {
            acc.bundles.add(bundle);
            collectDiagnosticReports(bundle, acc);
        }
    }

    private void collectDiagnosticReports(Bundle bundle, QueryAccumulator acc) {
        if (!bundle.hasEntry()) {
            return;
        }
        int unnamedCounter = acc.reportsById.size();
        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            if (entry == null || !entry.hasResource()) {
                continue;
            }
            Resource res = entry.getResource();
            if (res instanceof DiagnosticReport dr) {
                String key = resolveReportDedupKey(dr, entry, ++unnamedCounter);
                if (!acc.reportsById.containsKey(key) && acc.reportsById.size() >= maxRecords) {
                    acc.truncated = true;
                    if (acc.errorCategory == null) {
                        acc.errorCategory = "RESULT_TRUNCATED";
                    }
                    break;
                }
                acc.reportsById.putIfAbsent(key, dr);
            }
        }
    }

    private static String resolveReportDedupKey(
            DiagnosticReport dr, Bundle.BundleEntryComponent entry, int fallbackIndex) {
        if (dr.hasIdElement() && dr.getIdElement().hasIdPart()) {
            return "id:" + dr.getIdElement().getIdPart();
        }
        if (entry.hasFullUrl() && !entry.getFullUrl().isBlank()) {
            return "url:" + entry.getFullUrl();
        }
        return "anon:" + fallbackIndex;
    }

    private static IParser newParser() {
        IParser parser = FHIR_R4.newJsonParser();
        parser.setParserErrorHandler(new OlisFhirIssueCodeTolerance());
        return parser;
    }

    private Bundle parseBundle(String json, QueryAccumulator acc) {
        if (json == null || json.isBlank()) {
            acc.fatalFailure = OlisTransactionLog.Outcome.TRANSPORT_ERROR;
            acc.errorCategory = "EMPTY_FHIR_RESPONSE";
            return null;
        }
        try {
            IBaseResource parsed = newParser().parseResource(json);
            if (parsed instanceof Bundle bundle) {
                return bundle;
            }
            if (parsed instanceof OperationOutcome outcome) {
                acc.consentDetection = acc.consentDetection.merge(consentDetector.inspectOperationOutcome(outcome));
                if (!acc.consentDetection.hasConsentBlock()) {
                    acc.fatalFailure = OlisTransactionLog.Outcome.SERVER_ERROR;
                    acc.errorCategory = "UNEXPECTED_OPERATION_OUTCOME";
                }
                return null;
            }
            acc.fatalFailure = OlisTransactionLog.Outcome.TRANSPORT_ERROR;
            acc.errorCategory = "UNEXPECTED_FHIR_RESOURCE_TYPE";
            return null;
        } catch (DataFormatException ex) {
            LOGGER.warn("OLIS FHIR R4 response JSON could not be parsed: {}", ex.getClass().getSimpleName());
            acc.fatalFailure = OlisTransactionLog.Outcome.TRANSPORT_ERROR;
            acc.errorCategory = "MALFORMED_FHIR_JSON";
            return null;
        }
    }

    private void inspectErrorBodyForConsent(OneAccessGatewayResponse response, QueryAccumulator acc) {
        String errorJson = response.getErrorBodyUtf8();
        if (errorJson == null || errorJson.isBlank()) {
            return;
        }
        try {
            IBaseResource parsed = newParser().parseResource(errorJson);
            if (parsed instanceof OperationOutcome outcome) {
                acc.consentDetection = acc.consentDetection.merge(consentDetector.inspectOperationOutcome(outcome));
            }
        } catch (DataFormatException ignored) {
            // Non-FHIR error body is intentionally ignored without logging PHI.
        }
    }

    private static String findNextLinkUrl(Bundle bundle) {
        if (!bundle.hasLink()) {
            return null;
        }
        for (Bundle.BundleLinkComponent link : bundle.getLink()) {
            if (link != null && link.getRelation() != null
                    && "next".equals(link.getRelation().trim().toLowerCase(Locale.ROOT))
                    && link.getUrl() != null && !link.getUrl().isBlank()) {
                return link.getUrl().trim();
            }
        }
        return null;
    }

    /**
     * Validates a pagination {@code next} link against the expected gateway origin (same-origin
     * enforcement) or clean relative path format. Absolute URLs fail closed when
     * {@code expectedOrigin} is null or blank.
     *
     * @param nextUrl        String candidate {@code Bundle.link[next].url}
     * @param expectedOrigin String canonical HTTPS gateway origin (required for absolute links)
     * @return ValidatedNextLink validated relative path + query, or {@code null} if rejected
     */
    static ValidatedNextLink validateSameOriginNextLink(String nextUrl, String expectedOrigin) {
        return validateSameOriginNextLink(nextUrl, expectedOrigin, null);
    }

    /**
     * Validates a pagination {@code next} link against the expected gateway origin and configured
     * gateway path prefix so a compromised pagination link cannot pivot to sibling APIs on the
     * same host.
     *
     * @param nextUrl              String candidate {@code Bundle.link[next].url}
     * @param expectedOrigin       String canonical HTTPS gateway origin (required for absolute links)
     * @param expectedEndpointPath String configured gateway endpoint path prefix (nullable)
     * @return ValidatedNextLink validated relative path + query, or {@code null} if rejected
     */
    static ValidatedNextLink validateSameOriginNextLink(
            String nextUrl, String expectedOrigin, String expectedEndpointPath) {
        if (nextUrl == null || nextUrl.isBlank() || nextUrl.contains("\r") || nextUrl.contains("\n")) {
            return null;
        }
        ValidatedNextLink candidate;
        if (nextUrl.startsWith("/") && !nextUrl.startsWith("//")) {
            candidate = splitPathAndQuery(nextUrl);
        } else {
            if (expectedOrigin == null || expectedOrigin.isBlank()) {
                return null;
            }
            try {
                URI uri = new URI(nextUrl);
                String scheme = uri.getScheme();
                if (scheme == null
                        || !"https".equals(scheme.toLowerCase(Locale.ROOT))
                        || uri.getHost() == null
                        || uri.getRawUserInfo() != null
                        || uri.getRawFragment() != null) {
                    return null;
                }
                String linkOrigin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(nextUrl);
                String canonicalExpected = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(expectedOrigin);
                if (!canonicalExpected.equals(linkOrigin)) {
                    return null;
                }
                String rawPath = uri.getRawPath();
                if (rawPath == null || !rawPath.startsWith("/") || rawPath.contains("..")
                        || rawPath.contains("\\") || rawPath.contains(";")) {
                    return null;
                }
                candidate = new ValidatedNextLink(rawPath, uri.getRawQuery());
            } catch (URISyntaxException | IllegalArgumentException ex) {
                return null;
            }
        }
        if (candidate == null || !isWithinGatewayPathPrefix(candidate.path(), expectedEndpointPath)) {
            return null;
        }
        return candidate;
    }

    private static boolean isWithinGatewayPathPrefix(String path, String expectedEndpointPath) {
        if (expectedEndpointPath == null || expectedEndpointPath.isBlank()) {
            return true;
        }
        String cleanExpected = expectedEndpointPath.trim();
        int qIdx = cleanExpected.indexOf('?');
        if (qIdx >= 0) {
            cleanExpected = cleanExpected.substring(0, qIdx);
        }
        if (!cleanExpected.startsWith("/")) {
            return true;
        }
        int lastSlash = cleanExpected.lastIndexOf('/');
        String basePrefix = lastSlash > 0 ? cleanExpected.substring(0, lastSlash) : "";
        if (basePrefix.isEmpty()) {
            return path.equals(cleanExpected)
                    || path.startsWith(cleanExpected + "/")
                    || path.equals("/");
        }
        return path.equals(basePrefix) || path.startsWith(basePrefix + "/");
    }

    private static ValidatedNextLink splitPathAndQuery(String relative) {
        int hashIdx = relative.indexOf('#');
        String clean = hashIdx >= 0 ? relative.substring(0, hashIdx) : relative;
        int qIdx = clean.indexOf('?');
        String path = qIdx >= 0 ? clean.substring(0, qIdx) : clean;
        String query = qIdx >= 0 ? clean.substring(qIdx + 1) : null;
        if (path.contains("..") || path.contains("\\") || path.contains(";")) {
            return null;
        }
        return new ValidatedNextLink(path, query);
    }

    private static boolean isResponseTooLarge(OneAccessGatewayResponse response) {
        return response.getOutcomeCategory() == OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR
                && OneAccessGatewayClient.REASON_RESPONSE_TOO_LARGE.equals(response.getPreflightReasonCode());
    }

    private static boolean canBisect(OlisFhirQueryCriteria criteria, int depth) {
        if (depth >= MAX_BISECTION_DEPTH || criteria.getStartDate() == null || criteria.getEndDate() == null) {
            return false;
        }
        Duration span = Duration.between(criteria.getStartDate(), criteria.getEndDate());
        return span.compareTo(MIN_BISECTION_WINDOW) > 0;
    }

    private static OlisTransactionLog.Outcome mapGatewayFailure(OneAccessGatewayResponse response) {
        return switch (response.getOutcomeCategory()) {
            case UNAUTHORIZED_REAUTH_REQUIRED, FORBIDDEN -> OlisTransactionLog.Outcome.UNAUTHORIZED;
            case CLIENT_ERROR, NOT_FOUND, METHOD_NOT_ALLOWED, PREFLIGHT_DENIED ->
                    OlisTransactionLog.Outcome.CLIENT_ERROR;
            case SERVER_ERROR, CONCURRENCY_LIMITED -> OlisTransactionLog.Outcome.SERVER_ERROR;
            case TIMEOUT -> OlisTransactionLog.Outcome.TIMEOUT;
            default -> OlisTransactionLog.Outcome.TRANSPORT_ERROR;
        };
    }

    private static OlisTransactionLog.Outcome resolveFinalOutcome(QueryAccumulator acc) {
        if (acc.fatalFailure != null) {
            return acc.fatalFailure;
        }
        if (acc.consentDetection.blocked920()) {
            return OlisTransactionLog.Outcome.BLOCKED_920;
        }
        if (acc.consentDetection.blocked320()) {
            return OlisTransactionLog.Outcome.BLOCKED_320;
        }
        if (acc.truncated) {
            return OlisTransactionLog.Outcome.TRUNCATED;
        }
        return OlisTransactionLog.Outcome.SUCCESS;
    }

    /** Validated relative path and query extracted from a same-origin pagination link. */
    record ValidatedNextLink(String path, String query) {
    }

    private static final class QueryAccumulator {
        private final Map<String, DiagnosticReport> reportsById = new LinkedHashMap<>();
        private final List<Bundle> bundles = new ArrayList<>();
        private OlisFhirConsentDetector.ConsentDetectionResult consentDetection =
                OlisFhirConsentDetector.ConsentDetectionResult.NONE;
        private Integer lastHttpStatus;
        private String xRequestId;
        private String xCorrelationId;
        private String xGtwyTxId;
        private String xLobTxId;
        private String supportRef;
        private boolean reauthRequired;
        private boolean truncated;
        private OlisTransactionLog.Outcome fatalFailure;
        private String errorCategory;
        private String diagnosticCode;
        private int pagesFetched;
        private int windowBisections;

        private void recordCorrelation(OneAccessGatewayResponse response) {
            if (response.getHttpStatus() != null) {
                this.lastHttpStatus = response.getHttpStatus();
            }
            if (response.getXRequestIdGateway() != null) {
                this.xRequestId = response.getXRequestIdGateway();
            } else if (response.getXRequestIdSent() != null) {
                this.xRequestId = response.getXRequestIdSent();
            }
            if (response.getXCorrelationId() != null) {
                this.xCorrelationId = response.getXCorrelationId();
            }
            if (response.getXGtwyTxId() != null) {
                this.xGtwyTxId = response.getXGtwyTxId();
            }
            if (response.getXLobTxId() != null) {
                this.xLobTxId = response.getXLobTxId();
            }
            if (response.getSupportRef() != null) {
                this.supportRef = response.getSupportRef();
            }
        }
    }
}
