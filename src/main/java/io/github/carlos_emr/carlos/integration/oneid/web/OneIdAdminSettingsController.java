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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdResponseMode;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2 action for {@code GET|POST /admin/oneId/settings} (§8.1): Draft -> Validate -> Activate
 * Ontario ONE ID &amp; ONE Access Provider Gateway administration workflow gated by
 * {@code _admin.oneid.config} ({@code r} for GET view, {@code w} for POST mutations).
 *
 * @since 2026-12-05
 */
@PageController
public class OneIdAdminSettingsController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    /** The fields of the page that hold a number of seconds, in the order of the page. */
    private static final List<String> SECONDS_FIELDS =
            List.of("maxIdleSeconds", "maxGrantLifetimeSeconds", "gatewayReadTimeoutSeconds");

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileConfigService configService;
    private final transient OneIdProfileRuntimeLoader runtimeLoader;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAdminSettingsController() {
        this(new OneIdFeatureAvailability(), null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAdminSettingsController(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileConfigService configService,
            OneIdProfileRuntimeLoader runtimeLoader) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.configService = configService;
        this.runtimeLoader = runtimeLoader;
    }

    @RequestMapping(path = "/admin/oneId/settings", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/oneid/settings.jsp")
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
            } else if ("withdrawKey".equals(op)) {
                outcome = svc.withdrawKey(
                        req.getParameter("withdrawKeyAlias"),
                        "true".equalsIgnoreCase(req.getParameter("confirmWithdrawKey")),
                        actorSecNo,
                        info.getLoggedInProviderNo(),
                        req.getRemoteAddr());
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
                        ? OneIdProfileRuntimeLoader.parseDraftProfileJson(existingCfg.getDraftProfileJson())
                        : OneIdRegistrationProfile.defaultDraft(deploymentId, OneIdEnvironment.PST);
                List<String> bindErrors = new ArrayList<>();
                OneIdRegistrationProfile draft = bindDraftProfile(req, baseDraft, deploymentId, bindErrors);
                if (!bindErrors.isEmpty()) {
                    // What was submitted cannot be stored as it was meant (a product named twice
                    // has no single version). Nothing is saved; the page says why.
                    outcome = new OneIdProfileConfigService.ConfigActionOutcome(false, bindErrors, existingCfg, null);
                } else {
                    OneIdProfileRuntimeLoader.ProfileSecrets secrets = new OneIdProfileRuntimeLoader.ProfileSecrets(
                            req.getParameter("signingKeystorePassword"),
                            req.getParameter("signingKeyPassword"),
                            req.getParameter("decryptionKeystorePassword"),
                            req.getParameter("decryptionKeyPassword"),
                            req.getParameter("oidcMtlsKeystorePassword"),
                            req.getParameter("gatewayMtlsKeystorePassword"),
                            // A browser can fill in the field on its own, so the box decides.
                            "true".equalsIgnoreCase(req.getParameter("removeGatewayClientSecret"))
                                    ? OneIdProfileConfigService.REMOVE_SECRET
                                    : req.getParameter("gatewayClientSecret"));
                    outcome = svc.saveDraft(
                            expectedVersion, draft, secrets, actorSecNo, info.getLoggedInProviderNo(),
                            req.getRemoteAddr());
                }
            }
            req.setAttribute("oneIdActionSuccess", outcome.success());
            req.setAttribute("oneIdErrors", outcome.errors());
            req.setAttribute("oneIdSupportRef", outcome.supportRef());
        }

        OneIdProfileConfig cfg = svc.loadOrDefaultConfig();
        OneIdRegistrationProfile draft = cfg.getDraftProfileJson() != null
                ? OneIdProfileRuntimeLoader.parseDraftProfileJson(cfg.getDraftProfileJson())
                : OneIdRegistrationProfile.defaultDraft(loader.getTrustRoots().getDeploymentId(), OneIdEnvironment.PST);

        req.setAttribute("oneIdConfig", cfg);
        req.setAttribute("oneIdDraft", draft);
        req.setAttribute("oneIdSecretSentinel", OneIdProfileConfigService.MASKED_SECRET_SENTINEL);
        req.setAttribute("oneIdGatewayClientSecretStored", svc.isGatewayClientSecretStored(cfg));
        req.setAttribute("oneIdKeys", svc.listKeys(cfg));
        req.setAttribute("oneIdWithdrawableKeys", svc.withdrawableKeys(cfg));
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
            HttpServletRequest req, OneIdRegistrationProfile existingDraft, String deploymentId,
            List<String> bindErrors) {
        OneIdRegistrationProfile p = existingDraft != null
                ? existingDraft
                : OneIdRegistrationProfile.defaultDraft(deploymentId, OneIdEnvironment.PST);
        p.setDeploymentId(deploymentId);

        OneIdEnvironment environment = parseEnum(
                req.getParameter("environment"), OneIdEnvironment.class, p.getEnvironment());
        String shownIssuer = p.getIssuer();
        String postedGatewayOrigin = req.getParameter("gatewayBaseOrigin");
        // The second test corrects a draft that was stored with the addresses of another environment:
        // the page has no field for most of them, so choosing the environment again must be enough.
        boolean addressesReplaced = environment != p.getEnvironment()
                || OneIdRegistrationProfileValidator.holdsAddressOfAnotherEnvironment(p);
        if (addressesReplaced) {
            if (postedGatewayOrigin != null && postedGatewayOrigin.trim().equals(p.getGatewayBaseOrigin())) {
                // The page sends back the origin it showed. That is the old environment's, not a choice.
                postedGatewayOrigin = null;
            }
            p.useEnvironment(environment);
        }

        // Every environment has its own issuer. The one posted with a new environment is still the
        // old environment's, unless the administrator typed another over it.
        String postedIssuer = req.getParameter("issuer");
        boolean issuerFollowsEnvironment = addressesReplaced
                && (postedIssuer == null || postedIssuer.isBlank() || postedIssuer.trim().equals(shownIssuer)
                || OneIdEnvironment.isBareBrokerOrigin(postedIssuer.trim()));
        if (!issuerFollowsEnvironment) {
            setIfNonBlank(postedIssuer, p::setIssuer);
        }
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
        setLinesIfSubmitted(req.getParameter("previousPublicKeyAliases"), p::setPreviousPublicKeyAliases);
        setLinesIfSubmitted(req.getParameter("previousDecryptionKeyAliases"), p::setPreviousDecryptionKeyAliases);
        setIfNonBlank(req.getParameter("decryptionKeystorePath"), p::setDecryptionKeystorePath);
        setIfNonBlank(req.getParameter("activeDecryptionKeyAlias"), p::setActiveDecryptionKeyAlias);
        String shownGatewayOrigin = p.getGatewayBaseOrigin();
        // Capitals, the standard port or a closing slash are no different address, so none is stored.
        setIfNonBlank(postedGatewayOrigin, typed -> p.setGatewayBaseOrigin(OneIdDeploymentTrustRoots.isHttpsOrigin(typed)
                ? OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(typed) : typed));
        p.setAllowedCoAudiences(withGatewayOrigin(p.getAllowedCoAudiences(), shownGatewayOrigin, p.getGatewayBaseOrigin()));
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

        if (req.getParameter("authTimeTrusted") != null || req.getParameter("authTimeTrustedSubmitted") != null) {
            p.setAuthTimeTrusted("true".equalsIgnoreCase(req.getParameter("authTimeTrusted")));
        }
        p.configureAssuranceValues(
                parseWordsIfSubmitted(req.getParameter("permittedAcrValues")),
                parseWordsIfSubmitted(req.getParameter("permittedAmrValues")));
        bindSeconds(req, Map.of(
                "maxIdleSeconds", p::setMaxIdleSeconds,
                "maxGrantLifetimeSeconds", p::setMaxGrantLifetimeSeconds,
                "gatewayReadTimeoutSeconds", p::setGatewayReadTimeoutSeconds), bindErrors);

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

        if (issuerFollowsEnvironment) {
            // The page showed the old environment's issuer, so a tick beside it did not confirm this one.
            Set<String> provisional = new LinkedHashSet<>(p.getProvisionalFields());
            provisional.add("issuer");
            p.setProvisionalFields(provisional);
        }

        String rawScopes = req.getParameter("registeredGatewayScopes");
        if (rawScopes != null && !rawScopes.isBlank()) {
            List<String> scopes = Arrays.stream(rawScopes.trim().split("[\\s,]+"))
                    .filter(s -> !s.isBlank())
                    .toList();
            p.setApprovedGatewayScopes(scopes);
        }

        // A submitted empty value clears this list, unlike most fields, which are left as they were
        // when submitted blank: going back to a release that does not know this field depends on
        // being able to empty it here (the stored profile is read strictly).
        setWordsIfSubmitted(req.getParameter("approvedResourceProfiles"), p::setApprovedResourceProfiles);

        String rawProducts = req.getParameter("gatewaySubscribedProductVersions");
        if (rawProducts != null && !rawProducts.isBlank()) {
            p.setGatewaySubscribedProductVersions(parseProductVersions(rawProducts, bindErrors));
        }
        return p;
    }

    /**
     * The co-audiences with the names of the gateway among them in place of those of the earlier one,
     * so that a token for a gateway the clinic no longer uses is not accepted.
     */
    private static List<String> withGatewayOrigin(List<String> coAudiences, String before, String now) {
        Set<String> audiences = new LinkedHashSet<>(coAudiences);
        audiences.remove(before);
        OneIdEnvironment.gatewayNames(before).forEach(audiences::remove);
        audiences.addAll(OneIdEnvironment.gatewayNames(now));
        return new ArrayList<>(audiences);
    }

    /**
     * Reads the subscribed gateway products, one to a line or separated by commas, each as a
     * product name and its four-part version ({@code DHDR=1.0.0.0}; a colon or a space also
     * separates the two). A line with no version keeps its name with an empty version, so the
     * validator names it instead of the line vanishing unnoticed. A product named twice is
     * reported in {@code bindErrors}: one of the two versions would otherwise be dropped silently.
     */
    private static Map<String, String> parseProductVersions(String raw, List<String> bindErrors) {
        Map<String, String> products = new LinkedHashMap<>();
        boolean repeated = false;
        for (String entry : raw.split("[\\r\\n,;]+")) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            // The name ends at the first '=', ':' or space. Scanned by hand rather than split with
            // a pattern: a pattern that tries "\s*[=:]\s*" at every space is quadratic on a long
            // run of spaces, and this text is typed into the form.
            int cut = 0;
            while (cut < trimmed.length() && !isProductSeparator(trimmed.charAt(cut))) {
                cut++;
            }
            String name = trimmed.substring(0, cut);
            if (name.isEmpty()) {
                // "=1.0.0.0": keep the line visible to the validator under a name it will refuse.
                name = trimmed;
            }
            if (products.putIfAbsent(name, versionAfter(trimmed, cut)) != null) {
                repeated = true;
            }
        }
        if (repeated) {
            // The name is not echoed: it is whatever was typed.
            bindErrors.add("gatewaySubscribedProductVersions names a product more than once; nothing was saved");
        }
        return products;
    }

    private static boolean isProductSeparator(char c) {
        return c == '=' || c == ':' || Character.isWhitespace(c);
    }

    /**
     * The version after a product name: spaces, then at most one '=' or ':', then spaces, are
     * skipped, and the rest is the version, trimmed ({@code "DHDR = 1.0.0.0"}, {@code "DHDR 1.0.0.0"}).
     *
     * @param entry String one trimmed product entry
     * @param from  int where the name ended
     * @return String the version, or empty when there is none
     */
    private static String versionAfter(String entry, int from) {
        int at = from;
        while (at < entry.length() && Character.isWhitespace(entry.charAt(at))) {
            at++;
        }
        if (at < entry.length() && (entry.charAt(at) == '=' || entry.charAt(at) == ':')) {
            at++;
        }
        return entry.substring(at).trim();
    }

    private static void clearIfPopulated(Set<String> provisional, String fieldName, String value) {
        if (value != null && !value.isBlank()) {
            provisional.remove(fieldName);
        }
    }

    /** Parses the words of a submitted field, each once; returns {@code null} when not submitted, or empty when cleared. */
    private static List<String> parseWordsIfSubmitted(String value) {
        return parsePartsIfSubmitted(value, "\\s+");
    }

    /** Stores the words of a submitted field, each once; a field submitted empty clears the list. */
    private static void setWordsIfSubmitted(String value, java.util.function.Consumer<List<String>> setter) {
        setPartsIfSubmitted(value, "\\s+", setter);
    }

    /** Stores the lines of a submitted field in the same way: a key alias can hold spaces. */
    private static void setLinesIfSubmitted(String value, java.util.function.Consumer<List<String>> setter) {
        setPartsIfSubmitted(value, "[\\r\\n]+", setter);
    }

    private static List<String> parsePartsIfSubmitted(String value, String separator) {
        if (value == null) {
            return null;
        }
        return Arrays.stream(value.split(separator))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .distinct()
                .toList();
    }

    private static void setPartsIfSubmitted(
            String value, String separator, java.util.function.Consumer<List<String>> setter) {
        List<String> parts = parsePartsIfSubmitted(value, separator);
        if (parts != null) {
            setter.accept(parts);
        }
    }

    /**
     * Stores the submitted numbers of seconds. A field that holds no whole number is named, by its label
     * on the page, in {@code bindErrors}, in the order of the page; what was typed is not repeated.
     */
    private static void bindSeconds(
            HttpServletRequest req, Map<String, java.util.function.IntConsumer> setters, List<String> bindErrors) {
        List<String> notANumber = new ArrayList<>();
        for (String field : SECONDS_FIELDS) {
            String typed = req.getParameter(field);
            if (typed == null || typed.isBlank()) {
                continue;
            }
            try {
                setters.get(field).accept(Integer.parseInt(typed.trim()));
            } catch (NumberFormatException e) {
                notANumber.add("oneid.admin.settings." + field);
            }
        }
        if (!notANumber.isEmpty()) {
            bindErrors.add("oneid.admin.settings.error.notANumber");
            bindErrors.addAll(notANumber);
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
