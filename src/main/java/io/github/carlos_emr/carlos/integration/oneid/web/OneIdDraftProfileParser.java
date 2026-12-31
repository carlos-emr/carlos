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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdResponseMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdUaoSelectionSource;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.ProfileSecrets;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Reads what an administrator typed into the ONE ID settings and changes the stored draft with it.
 *
 * <p>A field that was not sent and a field that was sent empty mean different things here, and not the same for each
 * field: most keep what is stored when they are empty, some lists are cleared. So this class reads the request itself
 * instead of a form.</p>
 *
 * @since 2026-12-31
 */
final class OneIdDraftProfileParser {

    /** The fields of the page that hold a number of seconds, in the order of the page. */
    private static final List<String> SECONDS_FIELDS =
            List.of("maxIdleSeconds", "maxGrantLifetimeSeconds", "gatewayReadTimeoutSeconds");

    private static final String ISSUER = "issuer";

    private final HttpServletRequest form;
    private final List<String> errors = new ArrayList<>();

    OneIdDraftProfileParser(HttpServletRequest form) {
        this.form = form;
    }

    /** The version of the settings that the page showed: 0 without one, and -1, which none has, if it is unreadable. */
    long expectedVersion() {
        return parseLongOrZero(form.getParameter("configVersion"));
    }

    /** The passwords as typed; the service keeps the stored one for each that is empty. */
    ProfileSecrets secrets() {
        return new ProfileSecrets(
                form.getParameter("signingKeystorePassword"),
                form.getParameter("signingKeyPassword"),
                form.getParameter("decryptionKeystorePassword"),
                form.getParameter("decryptionKeyPassword"),
                form.getParameter("oidcMtlsKeystorePassword"),
                form.getParameter("gatewayMtlsKeystorePassword"),
                // A browser can fill in the field on its own, so the box decides.
                "true".equalsIgnoreCase(form.getParameter("removeGatewayClientSecret"))
                        ? OneIdProfileConfigService.REMOVE_SECRET
                        : form.getParameter("gatewayClientSecret"));
    }

    /** What cannot be stored as it was meant, as texts or their keys; with one of them nothing may be saved. */
    List<String> errors() {
        return List.copyOf(errors);
    }

    /** Changes the draft to what was typed. */
    void applyTo(OneIdRegistrationProfile draft) {
        boolean issuerFollowsEnvironment = applyEnvironmentAndIssuer(draft);
        applyAddressesAndKeys(draft);
        applyModesAndLimits(draft);
        applyProvisionalFields(draft);
        if (issuerFollowsEnvironment) {
            // The page showed the old environment's issuer, so a tick beside it did not confirm this one.
            Set<String> provisional = new LinkedHashSet<>(draft.getProvisionalFields());
            provisional.add(ISSUER);
            draft.setProvisionalFields(provisional);
        }
        applyGatewayProducts(draft);
    }

    /** @return whether the issuer is the one of the environment, not one that was typed */
    private boolean applyEnvironmentAndIssuer(OneIdRegistrationProfile draft) {
        OneIdEnvironment environment = parseEnum(
                form.getParameter("environment"), OneIdEnvironment.class, draft.getEnvironment());
        String shownIssuer = draft.getIssuer();
        String postedGatewayOrigin = form.getParameter("gatewayBaseOrigin");
        // The second test corrects a draft that was stored with the addresses of another environment:
        // the page has no field for most of them, so choosing the environment again must be enough.
        boolean addressesReplaced = environment != draft.getEnvironment()
                || OneIdRegistrationProfileValidator.holdsAddressOfAnotherEnvironment(draft);
        if (addressesReplaced) {
            if (postedGatewayOrigin != null && postedGatewayOrigin.trim().equals(draft.getGatewayBaseOrigin())) {
                // The page sends back the origin it showed. That is the old environment's, not a choice.
                postedGatewayOrigin = null;
            }
            draft.useEnvironment(environment);
        }

        // Every environment has its own issuer. The one posted with a new environment is still the
        // old environment's, unless the administrator typed another over it.
        String postedIssuer = form.getParameter(ISSUER);
        boolean issuerFollowsEnvironment = addressesReplaced
                && (postedIssuer == null || postedIssuer.isBlank() || postedIssuer.trim().equals(shownIssuer)
                || OneIdEnvironment.isBareBrokerOrigin(postedIssuer.trim()));
        if (!issuerFollowsEnvironment) {
            setIfNonBlank(postedIssuer, draft::setIssuer);
        }
        applyGatewayOrigin(draft, postedGatewayOrigin);
        return issuerFollowsEnvironment;
    }

    private static void applyGatewayOrigin(OneIdRegistrationProfile draft, String posted) {
        String shown = draft.getGatewayBaseOrigin();
        // Capitals, the standard port or a closing slash are no different address, so none is stored.
        setIfNonBlank(posted, typed -> draft.setGatewayBaseOrigin(OneIdDeploymentTrustRoots.isHttpsOrigin(typed)
                ? OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(typed) : typed));
        draft.setAllowedCoAudiences(
                withGatewayOrigin(draft.getAllowedCoAudiences(), shown, draft.getGatewayBaseOrigin()));
    }

    private void applyAddressesAndKeys(OneIdRegistrationProfile draft) {
        setIfNonBlank(form.getParameter("authorizeUrl"), draft::setAuthorizeUrl);
        setIfNonBlank(form.getParameter("tokenUrl"), draft::setTokenUrl);
        setIfNonBlank(form.getParameter("tokenAssertionAudience"), draft::setCanonicalAssertionAudience);
        setIfNonBlank(form.getParameter("revocationUrl"), draft::setRevocationUrl);
        setIfNonBlank(form.getParameter("revocationAssertionAudience"), draft::setRevocationAssertionAudience);
        setIfNonBlank(form.getParameter("endSessionUrl"), draft::setEndSessionUrl);
        setIfNonBlank(form.getParameter("jwksUrl"), draft::setJwksUrl);
        setIfNonBlank(form.getParameter("clientId"), draft::setClientId);
        setIfNonBlank(form.getParameter("callbackUri"), draft::setCallbackUri);
        setIfNonBlank(form.getParameter("postLogoutRedirectUri"), draft::setPostLogoutRedirectUri);
        setIfNonBlank(form.getParameter("signingKeystorePath"), draft::setSigningKeystorePath);
        setIfNonBlank(form.getParameter("activeSigningKeyAlias"), draft::setActiveSigningKeyAlias);
        setLinesIfSubmitted(form.getParameter("previousPublicKeyAliases"), draft::setPreviousPublicKeyAliases);
        setLinesIfSubmitted(form.getParameter("previousDecryptionKeyAliases"), draft::setPreviousDecryptionKeyAliases);
        setIfNonBlank(form.getParameter("decryptionKeystorePath"), draft::setDecryptionKeystorePath);
        setIfNonBlank(form.getParameter("activeDecryptionKeyAlias"), draft::setActiveDecryptionKeyAlias);
        setIfNonBlank(form.getParameter("gatewayClientId"), draft::setGatewayClientId);
        setIfNonBlank(form.getParameter("gatewayMtlsKeystorePath"), draft::setGatewayMtlsKeystorePath);
        setIfNonBlank(form.getParameter("gatewayMtlsKeyAlias"), draft::setGatewayMtlsKeyAlias);
    }

    private void applyModesAndLimits(OneIdRegistrationProfile draft) {
        draft.setResponseMode(
                parseEnum(form.getParameter("responseMode"), OneIdResponseMode.class, draft.getResponseMode()));
        draft.setJweMode(parseEnum(form.getParameter("jweMode"), OneIdJweMode.class, draft.getJweMode()));
        draft.setAuthorityMode(
                parseEnum(form.getParameter("authorityMode"), OneIdAuthorityMode.class, draft.getAuthorityMode()));
        draft.setUaoSelectionSource(parseEnum(form.getParameter("uaoSelectionSource"),
                OneIdUaoSelectionSource.class, draft.getUaoSelectionSource()));
        if (form.getParameter("inboundBackchannelLogoutEnabled") != null
                || form.getParameter("inboundBackchannelLogoutSubmitted") != null) {
            draft.setInboundBackchannelLogoutEnabled(
                    "true".equalsIgnoreCase(form.getParameter("inboundBackchannelLogoutEnabled")));
        }

        if (form.getParameter("authTimeTrusted") != null || form.getParameter("authTimeTrustedSubmitted") != null) {
            draft.setAuthTimeTrusted("true".equalsIgnoreCase(form.getParameter("authTimeTrusted")));
        }
        draft.configureAssuranceValues(
                wordsIfSubmitted(form.getParameter("permittedAcrValues")),
                wordsIfSubmitted(form.getParameter("permittedAmrValues")));
        bindSeconds(Map.of(
                "maxIdleSeconds", draft::setMaxIdleSeconds,
                "maxGrantLifetimeSeconds", draft::setMaxGrantLifetimeSeconds,
                "gatewayReadTimeoutSeconds", draft::setGatewayReadTimeoutSeconds));
    }

    /** The fields that the onboarding package of the clinic still has to confirm. */
    private void applyProvisionalFields(OneIdRegistrationProfile draft) {
        String rawProvisional = form.getParameter("provisionalFields");
        if (rawProvisional != null) {
            Set<String> provisional = new LinkedHashSet<>();
            for (String token : rawProvisional.split(",")) {
                String trimmed = token.trim();
                if (!trimmed.isEmpty()) {
                    provisional.add(trimmed);
                }
            }
            draft.setProvisionalFields(provisional);
        } else if ("true".equalsIgnoreCase(form.getParameter("confirmOnboardingFields"))) {
            Set<String> remaining = new LinkedHashSet<>(draft.getProvisionalFields());
            clearIfPopulated(remaining, "clientId", draft.getClientId());
            clearIfPopulated(remaining, ISSUER, draft.getIssuer());
            clearIfPopulated(remaining, "authorizeUrl", draft.getAuthorizeUrl());
            clearIfPopulated(remaining, "tokenUrl", draft.getTokenUrl());
            clearIfPopulated(remaining, "canonicalAssertionAudience", draft.getCanonicalAssertionAudience());
            clearIfPopulated(remaining, "revocationUrl", draft.getRevocationUrl());
            clearIfPopulated(remaining, "revocationAssertionAudience", draft.getRevocationAssertionAudience());
            clearIfPopulated(remaining, "endSessionUrl", draft.getEndSessionUrl());
            clearIfPopulated(remaining, "jwksUrl", draft.getJwksUrl());
            clearIfPopulated(remaining, "callbackUri", draft.getCallbackUri());
            clearIfPopulated(remaining, "postLogoutRedirectUri", draft.getPostLogoutRedirectUri());
            clearIfPopulated(remaining, "signingKeystorePath", draft.getSigningKeystorePath());
            clearIfPopulated(remaining, "activeSigningKeyAlias", draft.getActiveSigningKeyAlias());
            clearIfPopulated(remaining, "decryptionKeystorePath", draft.getDecryptionKeystorePath());
            clearIfPopulated(remaining, "activeDecryptionKeyAlias", draft.getActiveDecryptionKeyAlias());
            clearIfPopulated(remaining, "gatewayBaseOrigin", draft.getGatewayBaseOrigin());
            clearIfPopulated(remaining, "gatewayClientId", draft.getGatewayClientId());
            clearIfPopulated(remaining, "gatewayMtlsKeystorePath", draft.getGatewayMtlsKeystorePath());
            clearIfPopulated(remaining, "gatewayMtlsKeyAlias", draft.getGatewayMtlsKeyAlias());
            draft.setProvisionalFields(remaining);
        }
    }

    private void applyGatewayProducts(OneIdRegistrationProfile draft) {
        String rawScopes = form.getParameter("registeredGatewayScopes");
        if (rawScopes != null && !rawScopes.isBlank()) {
            List<String> scopes = Arrays.stream(rawScopes.trim().split("[\\s,]+"))
                    .filter(s -> !s.isBlank())
                    .toList();
            draft.setApprovedGatewayScopes(scopes);
        }

        // A submitted empty value clears this list, unlike most fields, which are left as they were
        // when submitted blank: going back to a release that does not know this field depends on
        // being able to empty it here (the stored profile is read strictly).
        setWordsIfSubmitted(form.getParameter("approvedResourceProfiles"), draft::setApprovedResourceProfiles);

        String rawProducts = form.getParameter("gatewaySubscribedProductVersions");
        if (rawProducts != null && !rawProducts.isBlank()) {
            draft.setGatewaySubscribedProductVersions(parseProductVersions(rawProducts));
        }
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
     * reported in {@link #errors()}: one of the two versions would otherwise be dropped silently.
     */
    private Map<String, String> parseProductVersions(String raw) {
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
            errors.add("gatewaySubscribedProductVersions names a product more than once; nothing was saved");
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

    /** The words of a submitted field, each once; {@code null} if the field was not submitted. */
    private static List<String> wordsIfSubmitted(String value) {
        return value == null ? null : partsOf(value, "\\s+");
    }

    /** Stores the words of a submitted field, each once; a field submitted empty clears the list. */
    private static void setWordsIfSubmitted(String value, Consumer<List<String>> setter) {
        setPartsIfSubmitted(value, "\\s+", setter);
    }

    /** Stores the lines of a submitted field in the same way: a key alias can hold spaces. */
    private static void setLinesIfSubmitted(String value, Consumer<List<String>> setter) {
        setPartsIfSubmitted(value, "[\\r\\n]+", setter);
    }

    private static List<String> partsOf(String value, String separator) {
        return Arrays.stream(value.split(separator))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .distinct()
                .toList();
    }

    private static void setPartsIfSubmitted(
            String value, String separator, Consumer<List<String>> setter) {
        if (value != null) {
            setter.accept(partsOf(value, separator));
        }
    }

    /**
     * Stores the submitted numbers of seconds. A field that holds no whole number is named, by its label
     * on the page, in {@link #errors()}, in the order of the page; what was typed is not repeated.
     */
    private void bindSeconds(Map<String, IntConsumer> setters) {
        List<String> notANumber = new ArrayList<>();
        for (String field : SECONDS_FIELDS) {
            String typed = form.getParameter(field);
            if (typed == null || typed.isBlank()) {
                continue;
            }
            try {
                setters.get(field).accept(Integer.parseInt(typed.trim()));
            } catch (NumberFormatException _) {
                notANumber.add("oneid.admin.settings." + field);
            }
        }
        if (!notANumber.isEmpty()) {
            errors.add("oneid.admin.settings.error.notANumber");
            errors.addAll(notANumber);
        }
    }

    private static void setIfNonBlank(String value, Consumer<String> setter) {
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
        } catch (NumberFormatException _) {
            return -1L;
        }
    }

    private static <E extends Enum<E>> E parseEnum(String raw, Class<E> type, E fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, raw.trim());
        } catch (IllegalArgumentException _) {
            return fallback;
        }
    }
}
