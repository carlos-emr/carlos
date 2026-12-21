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
package io.github.carlos_emr.carlos.integration.ereferral.service;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartCredentialVaultDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartCredentialVaultEntry;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.utility.ValidatedHttpEndpoint;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.DefaultClientTlsStrategy;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.util.Timeout;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.MessageHeader;
import org.springframework.transaction.annotation.Transactional;

/**
 * Outbound FHIR R4 {@code $process-message} transport supporting BOTH:
 * <ul>
 *   <li>Provincial Ontario Health PCCG routing over {@link OneAccessGatewayClient}, and</li>
 *   <li>Direct partner OAuth2 / mTLS HTTPS endpoints via Apache HttpClient 5 +
 *       {@link ValidatedHttpEndpoint} (TLS 1.2+, HTTPS-only, pinned DNS, SSRF-blocked,
 *       credentials encrypted via {@link SmartKeyEnvelopeService}).</li>
 * </ul>
 *
 * <p>Records strictly non-PHI delivery receipts, exponential retry schedules, and dead-letter
 * transitions in {@code ereferral_message_log}.</p>
 *
 * @since 2026-12-21
 */
public class EReferralOutboundTransport {

    private static final Logger LOG = LogManager.getLogger(EReferralOutboundTransport.class);
    private static final String FHIR_JSON_CONTENT_TYPE = "application/fhir+json; fhirVersion=4.0; charset=UTF-8";
    private static final String ALLOWLIST_PROPERTY = "ereferral.partner.allowedPrivateHosts";
    private static final long INITIAL_BACKOFF_SECONDS = 60L;

    /** Result of an outbound {@code $process-message} delivery attempt (zero PHI). */
    public record DeliveryResult(
            boolean delivered,
            int httpStatus,
            String messageHeaderId,
            String correlationId,
            String responseBody,
            String errorCategory,
            boolean deadLettered) {

        @Override
        public String toString() {
            return "DeliveryResult{delivered=" + delivered
                    + ", httpStatus=" + httpStatus
                    + ", messageHeaderId='" + messageHeaderId + '\''
                    + ", correlationId='" + correlationId + '\''
                    + ", errorCategory='" + errorCategory + '\''
                    + ", deadLettered=" + deadLettered
                    + '}';
        }
    }

    /** Pluggable HTTPS wire executor for isolated unit testing without live sockets. */
    @FunctionalInterface
    public interface PartnerHttpExecutor {
        WireResponse postFhirJson(
                ValidatedHttpEndpoint endpoint,
                byte[] bodyBytes,
                String bearerToken,
                int connectTimeoutSeconds,
                int readTimeoutSeconds) throws IOException;
    }

    /** Raw HTTP response wrapper from partner transport. */
    public record WireResponse(int statusCode, String body) {
    }

    private final SmartFeatureAvailability availability;
    private final SmartPlatformConfigDao configDao;
    private final SmartCredentialVaultDao credentialVaultDao;
    private final SmartKeyEnvelopeService keyEnvelopeService;
    private final EReferralMessageLogDao messageLogDao;
    private final OneAccessGatewayClient oneAccessGatewayClient;
    private final Clock clock;
    private PartnerHttpExecutor partnerHttpExecutor = EReferralOutboundTransport::defaultPostFhirJson;

    public EReferralOutboundTransport(
            SmartFeatureAvailability availability,
            SmartPlatformConfigDao configDao,
            SmartCredentialVaultDao credentialVaultDao,
            SmartKeyEnvelopeService keyEnvelopeService,
            EReferralMessageLogDao messageLogDao,
            OneAccessGatewayClient oneAccessGatewayClient,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.credentialVaultDao = credentialVaultDao;
        this.keyEnvelopeService = keyEnvelopeService;
        this.messageLogDao = Objects.requireNonNull(messageLogDao, "messageLogDao");
        this.oneAccessGatewayClient = oneAccessGatewayClient;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public void setPartnerHttpExecutor(PartnerHttpExecutor partnerHttpExecutor) {
        if (partnerHttpExecutor != null) {
            this.partnerHttpExecutor = partnerHttpExecutor;
        }
    }

    /**
     * Dispatches an outbound FHIR R4 message bundle via the Ontario Health PCCG gateway.
     */
    @Transactional
    public DeliveryResult sendViaProvincialGateway(
            HttpServletRequest httpRequest,
            Bundle messageBundle,
            EReferralEventCode eventCode,
            String serviceRequestRef,
            Integer demographicNo,
            String actorUser,
            String correlationId) {
        String corr = normalizeCorrelationId(correlationId);
        if (!availability.isOntarioBillingRegion()) {
            return new DeliveryResult(false, 503, extractHeaderId(messageBundle), corr, null, "NON_ONTARIO_REGION", false);
        }
        Optional<SmartPlatformConfig> configOpt = configDao.findSingleton();
        if (configOpt.isEmpty() || !configOpt.get().isEnabled() || !configOpt.get().isDirectMessagingEnabled()) {
            return new DeliveryResult(false, 503, extractHeaderId(messageBundle), corr, null, "DIRECT_MESSAGING_DISABLED", false);
        }
        if (oneAccessGatewayClient == null || httpRequest == null) {
            return recordOutcome(extractHeaderId(messageBundle), eventCode, serviceRequestRef, corr,
                    503, null, "GATEWAY_UNAVAILABLE", configOpt.get(), actorUser);
        }

        byte[] payload = EReferralMessageBundleBuilder.encode(messageBundle).getBytes(StandardCharsets.UTF_8);
        String endpointPath = resolveGatewayPath(configOpt.get().getPccgEndpointUrl());
        OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                .httpMethod("POST")
                .serviceCode("EREFERRAL")
                .operationName(eventCode.getCode())
                .endpointPath(endpointPath)
                .acceptHeader(FHIR_JSON_CONTENT_TYPE)
                .contentType(FHIR_JSON_CONTENT_TYPE)
                .bodyBytes(payload)
                .requiredClinicalPrivilege(SmartPrivileges.EREFERRAL, "w")
                .demographicNo(demographicNo)
                .idempotencyRequestId(corr)
                .readTimeoutOverrideSeconds(configOpt.get().getReadTimeoutSeconds())
                .build();

        OneAccessGatewayResponse resp = oneAccessGatewayClient.execute(httpRequest, gwReq);
        int status = resp.getHttpStatus() != null ? resp.getHttpStatus() : 502;
        String responseBody = resp.getBodyUtf8();
        boolean ok = resp.isSuccess() && status >= 200 && status < 300;
        String errCat = ok ? null
                : (resp.getOutcomeCategory() != null ? resp.getOutcomeCategory().name() : "PCCG_HTTP_" + status);
        return recordOutcome(extractHeaderId(messageBundle), eventCode, serviceRequestRef, corr,
                status, responseBody, errCat, configOpt.get(), actorUser);
    }

    /**
     * Dispatches an outbound FHIR R4 message bundle directly to a validated HTTPS partner endpoint,
     * persisting delivery outcome and retry metadata in {@code ereferral_message_log}.
     */
    @Transactional
    public DeliveryResult sendViaDirectPartner(
            String targetEndpointUrl,
            String credentialKey,
            Bundle messageBundle,
            EReferralEventCode eventCode,
            String serviceRequestRef,
            String actorUser,
            String correlationId) {
        String corr = normalizeCorrelationId(correlationId);
        String headerId = extractHeaderId(messageBundle);
        if (!availability.isOntarioBillingRegion()) {
            return new DeliveryResult(false, 503, headerId, corr, null, "NON_ONTARIO_REGION", false);
        }
        Optional<SmartPlatformConfig> configOpt = configDao.findSingleton();
        if (configOpt.isEmpty() || !configOpt.get().isEnabled() || !configOpt.get().isDirectMessagingEnabled()) {
            return new DeliveryResult(false, 503, headerId, corr, null, "DIRECT_MESSAGING_DISABLED", false);
        }
        SmartPlatformConfig config = configOpt.get();
        DeliveryResult wireOutcome = executeDirectPartnerWire(
                targetEndpointUrl, credentialKey, messageBundle, headerId, corr, config);
        return recordOutcome(headerId, eventCode, serviceRequestRef, corr,
                wireOutcome.httpStatus(), wireOutcome.responseBody(), wireOutcome.errorCategory(), config, actorUser);
    }

    /**
     * Redelivers an outbound FHIR R4 message bundle directly to a validated HTTPS partner endpoint
     * WITHOUT mutating {@code ereferral_message_log}, so {@code EReferralRetryWorkerService} remains
     * the single authoritative owner of {@code retryCount}, backoff, and dead-letter transitions.
     *
     * @param targetEndpointUrl String HTTPS partner {@code $process-message} endpoint
     * @param credentialKey     String credential vault key name for partner bearer token
     * @param messageBundle     Bundle FHIR R4 message bundle to transmit
     * @param correlationId     String non-PHI correlation identifier
     * @return DeliveryResult wire outcome without modifying message-log state
     */
    public DeliveryResult redeliverViaDirectPartnerWithoutLogging(
            String targetEndpointUrl,
            String credentialKey,
            Bundle messageBundle,
            String correlationId) {
        String corr = normalizeCorrelationId(correlationId);
        String headerId = extractHeaderId(messageBundle);
        if (!availability.isOntarioBillingRegion()) {
            return new DeliveryResult(false, 503, headerId, corr, null, "NON_ONTARIO_REGION", false);
        }
        Optional<SmartPlatformConfig> configOpt = configDao.findSingleton();
        if (configOpt.isEmpty() || !configOpt.get().isEnabled() || !configOpt.get().isDirectMessagingEnabled()) {
            return new DeliveryResult(false, 503, headerId, corr, null, "DIRECT_MESSAGING_DISABLED", false);
        }
        return executeDirectPartnerWire(
                targetEndpointUrl, credentialKey, messageBundle, headerId, corr, configOpt.get());
    }

    private DeliveryResult executeDirectPartnerWire(
            String targetEndpointUrl,
            String credentialKey,
            Bundle messageBundle,
            String headerId,
            String corr,
            SmartPlatformConfig config) {
        ValidatedHttpEndpoint validated;
        try {
            validated = ValidatedHttpEndpoint.resolve(targetEndpointUrl, ALLOWLIST_PROPERTY);
            if (!validated.isHttps()) {
                return new DeliveryResult(false, 400, headerId, corr, null, "HTTPS_REQUIRED", false);
            }
        } catch (ValidatedHttpEndpoint.ValidationException ex) {
            LOG.warn("Rejected unsafe partner eReferral endpoint [correlationId={}]", corr);
            return new DeliveryResult(false, 400, headerId, corr, null, "INVALID_PARTNER_ENDPOINT", false);
        }

        String bearerToken = resolvePartnerSecret(credentialKey);
        byte[] payload = EReferralMessageBundleBuilder.encode(messageBundle).getBytes(StandardCharsets.UTF_8);
        try {
            WireResponse wire = partnerHttpExecutor.postFhirJson(
                    validated,
                    payload,
                    bearerToken,
                    Math.max(1, config.getConnectTimeoutSeconds()),
                    Math.max(1, config.getReadTimeoutSeconds()));
            boolean ok = wire.statusCode() >= 200 && wire.statusCode() < 300;
            String errCat = ok ? null : "PARTNER_HTTP_" + wire.statusCode();
            return new DeliveryResult(ok, wire.statusCode(), headerId, corr, wire.body(), errCat, false);
        } catch (IOException ex) {
            LOG.warn("Partner eReferral transport error [correlationId={}, type={}]", corr, ex.getClass().getSimpleName());
            return new DeliveryResult(false, 502, headerId, corr, null, "TRANSPORT_IO_ERROR", false);
        }
    }

    private DeliveryResult recordOutcome(
            String messageHeaderId,
            EReferralEventCode eventCode,
            String serviceRequestRef,
            String correlationId,
            int httpStatus,
            String responseBody,
            String errorCategory,
            SmartPlatformConfig config,
            String actorUser) {
        LocalDateTime now = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        boolean delivered = errorCategory == null && httpStatus >= 200 && httpStatus < 300;

        EReferralMessageLog log = messageLogDao.findByMessageHeaderId(messageHeaderId).orElseGet(() -> {
            EReferralMessageLog created = new EReferralMessageLog();
            created.setMessageHeaderId(messageHeaderId);
            created.setEventCode(eventCode.getCode());
            created.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
            created.setServiceRequestRef(serviceRequestRef);
            created.setCreatedAt(now);
            return created;
        });
        log.setCorrelationId(correlationId);
        log.setHttpStatus(httpStatus);
        log.setErrorCategory(errorCategory);
        log.setLastUpdateUser(actorUser);
        log.setLastUpdateDate(now);

        boolean deadLettered = false;
        if (delivered) {
            log.setOutcome(EReferralMessageLog.OUTCOME_SENT);
            log.setNextRetryAt(null);
            log.setDeadLettered(false);
        } else {
            int nextCount = log.getRetryCount() + 1;
            log.setRetryCount(nextCount);
            int maxRetries = Math.max(1, config.getMaxRetryAttempts());
            boolean permanentClientError = httpStatus >= 400 && httpStatus < 500 && httpStatus != 408 && httpStatus != 429;
            if (permanentClientError || nextCount >= maxRetries) {
                deadLettered = true;
                log.setDeadLettered(true);
                log.setOutcome(EReferralMessageLog.OUTCOME_DEAD_LETTER);
                log.setNextRetryAt(null);
            } else {
                long delaySeconds = INITIAL_BACKOFF_SECONDS * (1L << Math.min(nextCount - 1, 6));
                log.setDeadLettered(false);
                log.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
                log.setNextRetryAt(now.plusSeconds(delaySeconds));
            }
        }
        if (log.getId() == null) {
            messageLogDao.persist(log);
        } else {
            messageLogDao.merge(log);
        }
        return new DeliveryResult(delivered, httpStatus, messageHeaderId, correlationId,
                responseBody, errorCategory, deadLettered);
    }

    private String resolvePartnerSecret(String credentialKey) {
        if (credentialKey == null || credentialKey.isBlank()
                || credentialVaultDao == null || keyEnvelopeService == null) {
            return null;
        }
        Optional<SmartCredentialVaultEntry> entryOpt = credentialVaultDao.findByCredentialKey(credentialKey)
                .filter(SmartCredentialVaultEntry::isActive);
        if (entryOpt.isEmpty() || entryOpt.get().getEncryptedValue() == null) {
            return null;
        }
        return keyEnvelopeService.decrypt(entryOpt.get().getEncryptedValue());
    }

    private static WireResponse defaultPostFhirJson(
            ValidatedHttpEndpoint endpoint,
            byte[] bodyBytes,
            String bearerToken,
            int connectTimeoutSeconds,
            int readTimeoutSeconds) throws IOException {
        var connManager = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(endpoint.pinnedDnsResolver())
                .setTlsSocketStrategy(DefaultClientTlsStrategy.createDefault())
                .build();
        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofSeconds(connectTimeoutSeconds))
                .setResponseTimeout(Timeout.ofSeconds(readTimeoutSeconds))
                .setRedirectsEnabled(false)
                .build();
        try (CloseableHttpClient client = HttpClients.custom()
                .setConnectionManager(connManager)
                .setDefaultRequestConfig(requestConfig)
                .disableRedirectHandling()
                .build()) {
            HttpPost post = new HttpPost(endpoint.uri());
            post.setHeader("Accept", FHIR_JSON_CONTENT_TYPE);
            if (bearerToken != null && !bearerToken.isBlank()) {
                post.setHeader("Authorization", "Bearer " + bearerToken);
            }
            post.setEntity(new ByteArrayEntity(bodyBytes, ContentType.parse(FHIR_JSON_CONTENT_TYPE)));
            return client.execute(post, response -> {
                int code = response.getCode();
                String body = response.getEntity() != null
                        ? EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8)
                        : "";
                return new WireResponse(code, body);
            });
        }
    }

    private static String resolveGatewayPath(String configuredUrl) {
        if (configuredUrl == null || configuredUrl.isBlank()) {
            return "/fhir/r4/$process-message";
        }
        String trimmed = configuredUrl.trim();
        if (trimmed.startsWith("/")) {
            return trimmed;
        }
        return "/fhir/r4/$process-message";
    }

    private static String extractHeaderId(Bundle bundle) {
        if (bundle != null && !bundle.getEntry().isEmpty()
                && bundle.getEntry().getFirst().getResource() instanceof MessageHeader mh
                && mh.getIdElement() != null && !mh.getIdElement().isEmpty()) {
            return mh.getIdElement().getIdPart();
        }
        return "mh-" + UUID.randomUUID();
    }

    private static String normalizeCorrelationId(String correlationId) {
        return (correlationId == null || correlationId.isBlank()) ? UUID.randomUUID().toString() : correlationId;
    }
}
