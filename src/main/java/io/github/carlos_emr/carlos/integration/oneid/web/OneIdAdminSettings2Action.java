/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdResponseMode;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Struts 2 action for {@code GET|POST /admin/oneId/settings} (§8.1): Draft -> Validate -> Activate
 * Ontario ONE ID &amp; ONE Access Provider Gateway administration workflow gated by
 * {@code _admin.oneid.config} ({@code r} for GET view, {@code w} for POST mutations).
 *
 * @since 2026-12-05
 */
public class OneIdAdminSettings2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileConfigService configService;
    private final transient OneIdProfileRuntimeLoader runtimeLoader;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAdminSettings2Action() {
        this(new OneIdFeatureAvailability(), null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAdminSettings2Action(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileConfigService configService,
            OneIdProfileRuntimeLoader runtimeLoader) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.configService = configService;
        this.runtimeLoader = runtimeLoader;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        String method = req.getMethod();
        boolean isGet = "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
        boolean isPost = "POST".equalsIgnoreCase(method);

        SecurityInfoManager sim = resolveBean(securityInfoManager, SecurityInfoManager.class);
        LoggedInInfo info = requirePrivilege(sim, req, OneIdPrivileges.ADMIN_CONFIG, isPost ? "w" : "r");

        applySensitiveHeaders(resp);

        if (!isGet && !isPost) {
            resp.setHeader("Allow", "GET, HEAD, POST");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (isGet && hasMutationIntentParam(req)) {
            resp.setHeader("Allow", "POST");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        OneIdProfileConfigService svc = resolveBean(configService, OneIdProfileConfigService.class);
        OneIdProfileRuntimeLoader loader = resolveBean(runtimeLoader, OneIdProfileRuntimeLoader.class);
        Integer actorSecNo = info.getLoggedInSecurity() != null ? info.getLoggedInSecurity().getSecurityNo() : null;

        if (isPost) {
            String op = req.getParameter("operation");
            OneIdProfileConfigService.ConfigActionOutcome outcome;
            if ("validate".equals(op)) {
                boolean validateGateway = "true".equalsIgnoreCase(req.getParameter("validateGateway"));
                outcome = svc.validateDraft(validateGateway, actorSecNo, req.getRemoteAddr());
            } else if ("activate".equals(op)) {
                boolean confirmMigration = "true".equalsIgnoreCase(req.getParameter("confirmIssuerMigration"));
                outcome = svc.activateDraft(confirmMigration, actorSecNo, info.getLoggedInProviderNo(), req.getRemoteAddr());
            } else if ("updateModes".equals(op)) {
                outcome = svc.updateModeSwitches(
                        "true".equalsIgnoreCase(req.getParameter("directLoginEnabled")),
                        "true".equalsIgnoreCase(req.getParameter("stepUpEnabled")),
                        "true".equalsIgnoreCase(req.getParameter("gatewayEnabled")),
                        actorSecNo,
                        info.getLoggedInProviderNo(),
                        req.getRemoteAddr());
            } else {
                long expectedVersion = parseLongOrZero(req.getParameter("configVersion"));
                OneIdProfileConfig existingCfg = svc.loadOrDefaultConfig();
                String deploymentId = loader.getTrustRoots().getDeploymentId();
                OneIdRegistrationProfile baseDraft = (existingCfg != null
                        && existingCfg.getDraftProfileJson() != null
                        && !existingCfg.getDraftProfileJson().isBlank())
                        ? OneIdProfileRuntimeLoader.parseProfileJson(existingCfg.getDraftProfileJson())
                        : OneIdRegistrationProfile.defaultDraft(deploymentId, OneIdEnvironment.PST);
                OneIdRegistrationProfile draft = bindDraftProfile(req, baseDraft, deploymentId);
                OneIdProfileRuntimeLoader.ProfileSecrets secrets = new OneIdProfileRuntimeLoader.ProfileSecrets(
                        req.getParameter("signingKeystorePassword"),
                        req.getParameter("signingKeyPassword"),
                        req.getParameter("decryptionKeystorePassword"),
                        req.getParameter("decryptionKeyPassword"),
                        req.getParameter("oidcMtlsKeystorePassword"),
                        req.getParameter("gatewayMtlsKeystorePassword"),
                        req.getParameter("gatewayClientSecret"));
                outcome = svc.saveDraft(
                        expectedVersion, draft, secrets, actorSecNo, info.getLoggedInProviderNo(), req.getRemoteAddr());
            }
            req.setAttribute("oneIdActionSuccess", outcome.success());
            req.setAttribute("oneIdErrors", outcome.errors());
            req.setAttribute("oneIdSupportRef", outcome.supportRef());
        }

        OneIdProfileConfig cfg = svc.loadOrDefaultConfig();
        OneIdRegistrationProfile draft = cfg.getDraftProfileJson() != null
                ? OneIdProfileRuntimeLoader.parseProfileJson(cfg.getDraftProfileJson())
                : OneIdRegistrationProfile.defaultDraft(loader.getTrustRoots().getDeploymentId(), OneIdEnvironment.PST);

        req.setAttribute("oneIdConfig", cfg);
        req.setAttribute("oneIdDraft", draft);
        req.setAttribute("oneIdSecretSentinel", OneIdProfileConfigService.MASKED_SECRET_SENTINEL);
        req.setAttribute("oneIdCanWrite",
                sim.hasPrivilege(info, OneIdPrivileges.ADMIN_CONFIG, "w", null));
        return SUCCESS;
    }

    private static boolean hasMutationIntentParam(HttpServletRequest req) {
        return req.getParameter("operation") != null
                || req.getParameter("directLoginEnabled") != null
                || req.getParameter("stepUpEnabled") != null
                || req.getParameter("gatewayEnabled") != null
                || req.getParameter("clientId") != null;
    }

    private static OneIdRegistrationProfile bindDraftProfile(
            HttpServletRequest req, OneIdRegistrationProfile existingDraft, String deploymentId) {
        OneIdRegistrationProfile p = existingDraft != null
                ? existingDraft
                : OneIdRegistrationProfile.defaultDraft(deploymentId, OneIdEnvironment.PST);
        p.setDeploymentId(deploymentId);

        String envRaw = req.getParameter("environment");
        if (envRaw != null && !envRaw.isBlank()) {
            p.setEnvironment(parseEnum(envRaw, OneIdEnvironment.class, p.getEnvironment()));
        }

        setIfNonBlank(req.getParameter("issuer"), p::setIssuer);
        setIfNonBlank(req.getParameter("authorizeUrl"), p::setAuthorizeUrl);
        setIfNonBlank(req.getParameter("tokenUrl"), p::setTokenUrl);
        setIfNonBlank(req.getParameter("tokenAssertionAudience"), p::setCanonicalAssertionAudience);
        setIfNonBlank(req.getParameter("revocationUrl"), p::setRevocationUrl);
        setIfNonBlank(req.getParameter("revocationAssertionAudience"), p::setRevocationAssertionAudience);
        setIfNonBlank(req.getParameter("endSessionUrl"), p::setEndSessionUrl);
        setIfNonBlank(req.getParameter("jwksUrl"), p::setJwksUrl);
        setIfNonBlank(req.getParameter("clientId"), p::setClientId);
        setIfNonBlank(req.getParameter("callbackUri"), p::setCallbackUri);
        setIfNonBlank(req.getParameter("postLogoutRedirectUri"), p::setPostLogoutRedirectUri);
        setIfNonBlank(req.getParameter("signingKeystorePath"), p::setSigningKeystorePath);
        setIfNonBlank(req.getParameter("activeSigningKeyAlias"), p::setActiveSigningKeyAlias);
        setIfNonBlank(req.getParameter("decryptionKeystorePath"), p::setDecryptionKeystorePath);
        setIfNonBlank(req.getParameter("activeDecryptionKeyAlias"), p::setActiveDecryptionKeyAlias);
        setIfNonBlank(req.getParameter("gatewayBaseOrigin"), p::setGatewayBaseOrigin);
        setIfNonBlank(req.getParameter("gatewayClientId"), p::setGatewayClientId);
        setIfNonBlank(req.getParameter("gatewayMtlsKeystorePath"), p::setGatewayMtlsKeystorePath);
        setIfNonBlank(req.getParameter("gatewayMtlsKeyAlias"), p::setGatewayMtlsKeyAlias);

        String responseModeRaw = req.getParameter("responseMode");
        if (responseModeRaw != null && !responseModeRaw.isBlank()) {
            p.setResponseMode(parseEnum(responseModeRaw, OneIdResponseMode.class, p.getResponseMode()));
        }
        String jweModeRaw = req.getParameter("jweMode");
        if (jweModeRaw != null && !jweModeRaw.isBlank()) {
            p.setJweMode(parseEnum(jweModeRaw, OneIdJweMode.class, p.getJweMode()));
        }
        String authorityModeRaw = req.getParameter("authorityMode");
        if (authorityModeRaw != null && !authorityModeRaw.isBlank()) {
            p.setAuthorityMode(parseEnum(authorityModeRaw,
                    io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode.class,
                    p.getAuthorityMode()));
        }
        String uaoSourceRaw = req.getParameter("uaoSelectionSource");
        if (uaoSourceRaw != null && !uaoSourceRaw.isBlank()) {
            p.setUaoSelectionSource(parseEnum(uaoSourceRaw,
                    io.github.carlos_emr.carlos.integration.oneid.config.OneIdUaoSelectionSource.class,
                    p.getUaoSelectionSource()));
        }
        if (req.getParameter("inboundBackchannelLogoutEnabled") != null
                || req.getParameter("inboundBackchannelLogoutSubmitted") != null) {
            p.setInboundBackchannelLogoutEnabled(
                    "true".equalsIgnoreCase(req.getParameter("inboundBackchannelLogoutEnabled")));
        }

        String rawProvisional = req.getParameter("provisionalFields");
        if (rawProvisional != null) {
            Set<String> provisional = new LinkedHashSet<>();
            for (String token : rawProvisional.split(",")) {
                String trimmed = token.trim();
                if (!trimmed.isEmpty()) {
                    provisional.add(trimmed);
                }
            }
            p.setProvisionalFields(provisional);
        } else if ("true".equalsIgnoreCase(req.getParameter("confirmOnboardingFields"))) {
            Set<String> remaining = new LinkedHashSet<>(p.getProvisionalFields());
            clearIfPopulated(remaining, "clientId", p.getClientId());
            clearIfPopulated(remaining, "issuer", p.getIssuer());
            clearIfPopulated(remaining, "authorizeUrl", p.getAuthorizeUrl());
            clearIfPopulated(remaining, "tokenUrl", p.getTokenUrl());
            clearIfPopulated(remaining, "canonicalAssertionAudience", p.getCanonicalAssertionAudience());
            clearIfPopulated(remaining, "revocationUrl", p.getRevocationUrl());
            clearIfPopulated(remaining, "revocationAssertionAudience", p.getRevocationAssertionAudience());
            clearIfPopulated(remaining, "endSessionUrl", p.getEndSessionUrl());
            clearIfPopulated(remaining, "jwksUrl", p.getJwksUrl());
            clearIfPopulated(remaining, "callbackUri", p.getCallbackUri());
            clearIfPopulated(remaining, "postLogoutRedirectUri", p.getPostLogoutRedirectUri());
            clearIfPopulated(remaining, "signingKeystorePath", p.getSigningKeystorePath());
            clearIfPopulated(remaining, "activeSigningKeyAlias", p.getActiveSigningKeyAlias());
            clearIfPopulated(remaining, "decryptionKeystorePath", p.getDecryptionKeystorePath());
            clearIfPopulated(remaining, "activeDecryptionKeyAlias", p.getActiveDecryptionKeyAlias());
            clearIfPopulated(remaining, "gatewayBaseOrigin", p.getGatewayBaseOrigin());
            clearIfPopulated(remaining, "gatewayClientId", p.getGatewayClientId());
            clearIfPopulated(remaining, "gatewayMtlsKeystorePath", p.getGatewayMtlsKeystorePath());
            clearIfPopulated(remaining, "gatewayMtlsKeyAlias", p.getGatewayMtlsKeyAlias());
            p.setProvisionalFields(remaining);
        }

        String rawScopes = req.getParameter("registeredGatewayScopes");
        if (rawScopes != null && !rawScopes.isBlank()) {
            List<String> scopes = Arrays.stream(rawScopes.trim().split("[\\s,]+"))
                    .filter(s -> !s.isBlank())
                    .toList();
            p.setApprovedGatewayScopes(scopes);
        }
        return p;
    }

    private static void clearIfPopulated(Set<String> provisional, String fieldName, String value) {
        if (value != null && !value.isBlank()) {
            provisional.remove(fieldName);
        }
    }

    private static void setIfNonBlank(String value, java.util.function.Consumer<String> setter) {
        if (value != null && !value.isBlank()) {
            setter.accept(value.trim());
        }
    }

    private static long parseLongOrZero(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private static <E extends Enum<E>> E parseEnum(String raw, Class<E> type, E fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, raw.trim());
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
