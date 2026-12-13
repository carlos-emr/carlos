/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsent;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.mobile.MobileSettings.CLIENT;

/** Public client provisioning. A changed issuer, audience or callback requires explicit re-enrolment. */
@Component
class MobileClients implements RegisteredClientRepository {
    private final MobileDao dao;
    private final MobileSettings settings;

    MobileClients(MobileDao dao, MobileSettings settings) {
        this.dao = dao;
        this.settings = settings;
    }

    static RegisteredClient registration(MobileSettings.Config config) {
        return RegisteredClient.withId(CLIENT).clientId(CLIENT)
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(config.redirect()).scopes(s -> s.addAll(MobileSettings.SCOPES))
                .clientSettings(ClientSettings.builder().requireProofKey(true).requireAuthorizationConsent(true).build())
                .tokenSettings(TokenSettings.builder().accessTokenFormat(OAuth2TokenFormat.REFERENCE)
                        .authorizationCodeTimeToLive(Duration.ofSeconds(60))
                        .accessTokenTimeToLive(Duration.ofMinutes(15)).build()).build();
    }

    /** Persists the single configured public registration after checking the complete client definition. */
    @Override
    public void save(RegisteredClient client) {
        save(client, "system");
    }

    void save(RegisteredClient client, String actor) {
        var config = settings.read();
        if (!registration(config).equals(client)) throw new IllegalArgumentException("Unexpected public client");
        dao.register(config, String.join(" ", MobileSettings.SCOPES), actor);
    }

    /** Resolves the registration by its fixed internal identifier. */
    @Override
    public RegisteredClient findById(String id) {
        return findByClientId(id);
    }

    /** Returns an enabled registration matching the clinic configuration or fails on configuration drift. */
    @Override
    public RegisteredClient findByClientId(String id) {
        if (!CLIENT.equals(id)) return null;
        var row = dao.client();
        if (row == null || !row.enabled()) return null;
        var config = settings.read();
        if (!matches(row, config)) throw new MobileError(503, "registration_mismatch");
        return registration(config);
    }

    static boolean matches(MobileDao.Client row, MobileSettings.Config config) {
        return config.issuer().equals(row.issuer()) && config.audience().equals(row.audience())
                && config.redirect().equals(row.redirect())
                && Arrays.asList(row.scopes().split(" ")).equals(MobileSettings.SCOPES);
    }
}

/** The consent principal is the one-time request ID, so consent can never skip a subsequent prompt. */
@Component
class MobileConsents implements OAuth2AuthorizationConsentService {
    private final MobileDao dao;

    MobileConsents(MobileDao dao) {
        this.dao = dao;
    }

    /** Records the approved subset against this attempt only, in the caller’s authorization transaction. */
    @Override
    public void save(OAuth2AuthorizationConsent consent) {
        var flow = dao.flow(consent.getPrincipalName());
        if (!CLIENT.equals(consent.getRegisteredClientId()) || flow == null || consent.getScopes().isEmpty()
                || !flow.scopes().containsAll(consent.getScopes())) throw new MobileError(400, "invalid_scope");
        dao.consent(flow.id(), String.join(" ", consent.getScopes()), Instant.now().getEpochSecond(), flow.device().login());
    }

    /** Withdraws the attempt and its associated consent for the registered client. */
    @Override
    public void remove(OAuth2AuthorizationConsent consent) {
        if (CLIENT.equals(consent.getRegisteredClientId())) dao.remove(consent.getPrincipalName());
    }

    /** Returns the approved scopes of a live attempt identified by the supplied principal handle. */
    @Override
    public OAuth2AuthorizationConsent findById(String client, String principal) {
        if (!CLIENT.equals(client)) return null;
        var flow = dao.flow(principal);
        if (flow == null || !flow.approved() || flow.expiry() <= Instant.now().getEpochSecond()) return null;
        var result = OAuth2AuthorizationConsent.withId(client, principal);
        flow.scopes().forEach(result::scope);
        return result.build();
    }
}

/** Only findByToken can reconstitute the presented secret. By-ID reads return grant metadata. */
@Component
public class MobileAuthorizations implements OAuth2AuthorizationService {
    private final MobileDao dao;
    private final MobileClients clients;
    private final MobileSettings settings;

    /** Reconstructs authorizations from stored lookup hashes and the active clinic registration. */
    public MobileAuthorizations(MobileDao dao, MobileClients clients, MobileSettings settings) {
        this.dao = dao;
        this.clients = clients;
        this.settings = settings;
    }

    /**
     * Stores a code or exchanges it for an expiring DPoP grant within the caller’s transaction.
     * A missing approval or a mismatched client, staff account or scope set aborts the update.
     */
    @Override
    public void save(OAuth2Authorization value) {
        var flow = dao.flow(value.getId());
        if (flow == null || !flow.approved() || !CLIENT.equals(value.getRegisteredClientId())
                || !flow.scopes().equals(value.getAuthorizedScopes())
                || !Integer.toString(flow.device().login()).equals(value.getPrincipalName())) {
            throw new MobileError(400, "invalid_grant");
        }
        long now = Instant.now().getEpochSecond();
        if (value.getAccessToken() != null) {
            OAuth2AccessToken token = value.getAccessToken().getToken();
            if (!OAuth2AccessToken.TokenType.DPOP.equals(token.getTokenType()) || token.getExpiresAt() == null
                    || token.getExpiresAt().getEpochSecond() <= now
                    || token.getExpiresAt().getEpochSecond() > Math.min(now + 900, flow.device().expiry())) {
                throw new MobileError(400, "invalid_grant");
            }
            dao.exchange(flow.id(), MobileProof.digest(token.getTokenValue()), now, token.getExpiresAt().getEpochSecond(),
                    flow.device().login());
        } else {
            var code = value.getToken(OAuth2AuthorizationCode.class);
            if (code == null) throw new MobileError(400, "invalid_grant");
            dao.approve(flow.id(), MobileProof.digest(code.getToken().getTokenValue()), now, flow.device().login());
        }
    }

    /** Removes one live client grant. The caller must enqueue the corresponding audit in the same transaction. */
    @Override
    public void remove(OAuth2Authorization value) {
        if (!CLIENT.equals(value.getRegisteredClientId()) || !dao.remove(value.getId())) {
            throw new MobileError(401, "invalid_token");
        }
    }

    /** Returns live grant metadata by handle, without any raw code or access token. */
    @Override
    public OAuth2Authorization findById(String id) {
        return restore(dao.flow(id), null);
    }

    /**
     * Looks up a presented secret by digest. With no type hint, checks access tokens and then codes.
     * The caller verifies the proof and live staff rights before allowing resource access.
     */
    @Override
    public OAuth2Authorization findByToken(String token, OAuth2TokenType type) {
        String hash = MobileProof.digest(token);
        if (type == null || OAuth2TokenType.ACCESS_TOKEN.equals(type)) {
            var access = restore(dao.token(hash), token);
            if (access != null || type != null) return access;
        }
        return type == null || "code".equals(type.getValue()) ? restore(dao.code(hash), token) : null;
    }

    private OAuth2Authorization restore(MobileDao.Flow flow, String secret) {
        long now = Instant.now().getEpochSecond();
        if (flow == null || !flow.approved() || flow.expiry() <= now || flow.device().expiry() <= now
                || flow.exchanged() && !flow.device().active()) return null;
        RegisteredClient client = clients.findById(CLIENT);
        if (client == null || !client.getScopes().containsAll(flow.scopes())) return null;
        var builder = authorization(client, flow);
        if (secret != null) {
            var issued = Instant.ofEpochSecond(flow.issued());
            var expires = Instant.ofEpochSecond(flow.expiry());
            if (flow.exchanged()) {
                builder.accessToken(new OAuth2AccessToken(OAuth2AccessToken.TokenType.DPOP,
                        secret, issued, expires, flow.scopes()));
            } else {
                builder.token(new OAuth2AuthorizationCode(secret, issued, expires));
            }
        }
        return builder.build();
    }

    OAuth2Authorization.Builder authorization(RegisteredClient client, MobileDao.Flow flow) {
        var config = settings.read();
        return OAuth2Authorization.withRegisteredClient(client).id(flow.id())
                .principalName(Integer.toString(flow.device().login()))
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizedScopes(flow.scopes()).attribute("device", flow.device())
                .attribute("iss", config.issuer()).attribute("aud", List.of(config.audience()))
                .attribute("cnf", Map.of("jkt", flow.device().key()));
    }
}
