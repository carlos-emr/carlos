/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 */
package io.github.carlos_emr.carlos.webserv.oauth.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * File: OAuthRequestParser.java
 *
 * Purpose:
 *   Utility class for extracting OAuth 1.0a parameters from HttpServletRequest
 *   objects in a consistent way.
 *
 * Responsibilities:
 *   • Detect whether a request carries OAuth1 credentials.
 *   • Parse Authorization headers, query strings, and form parameters for
 *     oauth_* values.
 *   • Normalize/URL-decode values and return them in a simple map.
 *   • Provide shortcuts for common fields like consumer key and signature.
 *
 * Context / Why Added:
 *   Consolidates OAuth parameter parsing logic so that signature verification
 *   and interceptors don’t duplicate fragile string handling.
 *
 * Notes:
 *   • This is the single source of OAuth protocol values: the signature
 *     verifier, the /ws/services interceptor and OAuth1ParamParser (the
 *     /ws/oauth endpoints) all read them here, so an endpoint can never look up
 *     a different consumer, token or verifier than the signature covered.
 *   • Precedence: only the first Authorization header with the OAuth scheme
 *     (case-insensitive, RFC 7235) is read; within it the first occurrence of
 *     a name wins. Query/form oauth_* parameters fill in only names the header
 *     did not supply (first value wins).
 *   • Header values are percent-decoded once with UTF-8; a malformed escape is
 *     kept as sent, which can only make the signature fail.
 *   • Utility class only; cannot be instantiated.
 */


public final class OAuthRequestParser {
    private OAuthRequestParser() {
        // utility class - prevents instantiation
    }

    /** Returns true if this request appears to carry any OAuth1 info. */
    public static boolean isOAuth1Request(HttpServletRequest req) {
        return req.getHeader("Authorization") != null
            || req.getParameter("oauth_consumer_key") != null;
    }

    /** Shortcut to pull the consumer key out of the OAuth params. */
    public static String getConsumerKey(HttpServletRequest req) {
        return extractOAuthParameters(req).get("oauth_consumer_key");
    }

    /**
     * Extracts the OAuth1 protocol parameters: every parameter of the first Authorization header that uses
     * the OAuth scheme, then {@code oauth_*} query/form parameters for names the header did not supply.
     *
     * @return the decoded values in encounter order; a name maps to the first value seen
     */
    public static Map<String, String> extractOAuthParameters(HttpServletRequest req) {
        Map<String, String> params = new LinkedHashMap<>();

        // 1) The first Authorization header carrying the OAuth scheme. A request may only carry one set of
        //    credentials; later headers are ignored rather than merged, and within the header the first
        //    occurrence of a name wins, so no reader can be steered to a different value than another.
        Enumeration<String> authHeaders = req.getHeaders("Authorization");
        while (authHeaders != null && authHeaders.hasMoreElements()) {
            String header = authHeaders.nextElement();
            if (!isOAuthScheme(header)) {
                continue;
            }
            String raw = header.substring(OAUTH_SCHEME.length());
            // Values are percent-encoded (RFC 5849 s3.5.1), so a literal comma never appears inside one.
            for (String pair : raw.split(",")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2) {
                    String key = kv[0].trim();
                    String val = kv[1].trim();
                    // remove surrounding quotes if present
                    if (val.length() >= 2 && val.startsWith("\"") && val.endsWith("\"")) {
                        val = val.substring(1, val.length() - 1);
                    }
                    try {
                        val = URLDecoder.decode(val, StandardCharsets.UTF_8);
                    } catch (IllegalArgumentException malformedEscape) {
                        // Keep the value as sent; it then fails signature verification.
                    }
                    params.putIfAbsent(key, val);
                }
            }
            break;
        }

        // 2) Pull from query/form parameters as fallback (do not override header entries)
        req.getParameterMap().forEach((k, vals) -> {
            if (k.startsWith("oauth_") && vals.length > 0) {
                params.putIfAbsent(k, vals[0]);
            }
        });

        return params;
    }

    /**
     * Whether a request's content type makes its body parameters part of the signature base string:
     * exactly {@code application/x-www-form-urlencoded}, parameters such as charset allowed (RFC 5849
     * s3.4.1.3.1).
     */
    public static boolean isFormUrlEncoded(String contentType) {
        if (contentType == null) {
            return false;
        }
        try {
            return MediaType.APPLICATION_FORM_URLENCODED.equalsTypeAndSubtype(MediaType.parseMediaType(contentType));
        } catch (IllegalArgumentException invalidContentType) {
            return false;
        }
    }

    private static final String OAUTH_SCHEME = "OAuth ";

    /** The auth-scheme token is case-insensitive (RFC 7235 s2.1). */
    // FindSecBugs IMPROPER_UNICODE: ASCII auth-scheme token compared case-insensitively; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "ASCII auth-scheme token compared case-insensitively; locale-safe hardening tracked in #2496")
    private static boolean isOAuthScheme(String header) {
        return header != null && header.regionMatches(true, 0, OAUTH_SCHEME, 0, OAUTH_SCHEME.length());
    }
}
