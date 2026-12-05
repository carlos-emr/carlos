/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.oauth;

/**
 * The step of the OAuth 1.0a (RFC 5849) flow a signed request belongs to. It decides which token secret
 * signs the request, so every caller of {@link OAuth1SignatureVerifier} names it explicitly from the
 * endpoint it serves.
 *
 * <p>The verifier must never infer the leg from the request itself. It used to guess it from the request
 * URI ({@code /initiate}, {@code /token}) and from the presence of {@code oauth_verifier}; a resource call
 * whose path merely contained {@code /initiate} was then verified with an empty token secret and without
 * the consumer-ownership check, so any registered consumer could act with another consumer's access
 * token.
 *
 * @since 2026-12-04
 */
public enum OAuth1Leg {

    /**
     * Temporary-credential request ({@code /ws/oauth/initiate}). Signed with the consumer secret alone;
     * any {@code oauth_token} the request carries is ignored.
     */
    INITIATE,

    /**
     * Token exchange ({@code /ws/oauth/token}). Signed with the secret of an unexpired request token that
     * was issued to the signing consumer.
     */
    ACCESS_TOKEN,

    /**
     * Protected-resource call ({@code /ws/services/**}). Signed with the secret of an unexpired access
     * token that was issued to the signing consumer; a request without one is refused.
     */
    RESOURCE
}
