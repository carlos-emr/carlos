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
package io.github.carlos_emr.carlos.webserv.oauth.util;

import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Request;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
class OAuth1ParamParserUnitTest {

    @ParameterizedTest
    @CsvSource({
            "application/x-www-form-urlencoded, true",
            "'Application/X-Www-Form-Urlencoded; charset=UTF-8', true",
            "application/x-www-form-urlencoded-json, false",
            "application/json, false",
            "'application/x-www-form-urlencoded invalid', false"
    })
    void shouldHonorExactFormMediaType_whenIncludingBodyParameters(
            String contentType, boolean includeBody) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oauth");
        request.addHeader("Authorization", "OAuth oauth_consumer_key=consumer,oauth_signature=signature,"
                + "oauth_signature_method=HMAC-SHA1,oauth_timestamp=1,oauth_nonce=nonce");
        request.setContentType(contentType);
        request.addParameter("body", "value");

        OAuth1Request parsed = new OAuth1ParamParser().parseFromRequest(request);

        assertThat(parsed.params.containsKey("body")).isEqualTo(includeBody);
    }

    /**
     * The endpoints read the protocol fields through this parser while the signature verifier and the
     * /ws/services interceptor read them through {@link OAuthRequestParser}. Both must see the same
     * request, or an endpoint could look up one consumer or token while the signature covers another.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("requestsTheParsersOnceReadDifferently")
    void shouldReadSameProtocolFields_asSignatureParser(String label, MockHttpServletRequest request) {
        OAuth1Request parsed = new OAuth1ParamParser().parseFromRequest(request);
        Map<String, String> oauth = OAuthRequestParser.extractOAuthParameters(request);

        assertThat(parsed.consumerKey).as("%s: consumer key", label).isEqualTo(oauth.get("oauth_consumer_key"));
        assertThat(parsed.token).as("%s: token", label).isEqualTo(oauth.get("oauth_token"));
        assertThat(parsed.verifier).as("%s: verifier", label).isEqualTo(oauth.get("oauth_verifier"));
        assertThat(parsed.signature).as("%s: signature", label).isEqualTo(oauth.get("oauth_signature"));
        assertThat(parsed.signatureMethod).as("%s: signature method", label)
                .isEqualTo(oauth.get("oauth_signature_method"));
        assertThat(parsed.timestamp).as("%s: timestamp", label).isEqualTo(oauth.get("oauth_timestamp"));
        assertThat(parsed.nonce).as("%s: nonce", label).isEqualTo(oauth.get("oauth_nonce"));
        assertThat(parsed.callback).as("%s: callback", label).isEqualTo(oauth.get("oauth_callback"));
    }

    static Stream<Arguments> requestsTheParsersOnceReadDifferently() {
        MockHttpServletRequest lowerCaseScheme = new MockHttpServletRequest("POST", "/ws/oauth/token");
        lowerCaseScheme.addHeader("Authorization", "oauth " + REQUIRED + ",oauth_token=\"request-token\"");

        MockHttpServletRequest encodedHeaderValue = new MockHttpServletRequest("POST", "/ws/oauth/token");
        encodedHeaderValue.addHeader("Authorization", "OAuth " + REQUIRED
                + ",oauth_token=\"token%2Fwith%20escapes\",oauth_verifier=\"v%2B1\"");

        MockHttpServletRequest twoHeaders = new MockHttpServletRequest("POST", "/ws/oauth/token");
        twoHeaders.addHeader("Authorization", "OAuth " + REQUIRED + ",oauth_token=\"first-token\"");
        twoHeaders.addHeader("Authorization", "OAuth oauth_consumer_key=\"second-consumer\","
                + "oauth_token=\"second-token\"");

        MockHttpServletRequest headerAndQuery = new MockHttpServletRequest("POST", "/ws/oauth/token");
        headerAndQuery.addHeader("Authorization", "OAuth " + REQUIRED + ",oauth_token=\"header-token\"");
        headerAndQuery.setQueryString("oauth_token=query-token&oauth_verifier=q%2Bverifier");
        headerAndQuery.addParameter("oauth_token", "query-token");
        headerAndQuery.addParameter("oauth_verifier", "q+verifier");

        MockHttpServletRequest queryOnly = new MockHttpServletRequest("POST", "/ws/oauth/initiate");
        String query = "oauth_consumer_key=consumer&oauth_signature=sig%2Bnature&oauth_signature_method=HMAC-SHA1"
                + "&oauth_timestamp=1&oauth_nonce=n%20once&oauth_callback=https%3A%2F%2Fapp.example%2Fcb";
        queryOnly.setQueryString(query);
        queryOnly.addParameter("oauth_consumer_key", "consumer");
        queryOnly.addParameter("oauth_signature", "sig+nature");
        queryOnly.addParameter("oauth_signature_method", "HMAC-SHA1");
        queryOnly.addParameter("oauth_timestamp", "1");
        queryOnly.addParameter("oauth_nonce", "n once");
        queryOnly.addParameter("oauth_callback", "https://app.example/cb");

        return Stream.of(
                Arguments.of("case-insensitive OAuth scheme", lowerCaseScheme),
                Arguments.of("percent-encoded header values", encodedHeaderValue),
                Arguments.of("two Authorization headers", twoHeaders),
                Arguments.of("header beats query", headerAndQuery),
                Arguments.of("query parameters only", queryOnly));
    }

    @Test
    void shouldReadFirstOAuthHeaderOnly_whenSeveralAuthorizationHeadersArrive() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/services/oauth/info");
        request.addHeader("Authorization", BASIC_SCHEME_HEADER);
        request.addHeader("Authorization", "OAuth oauth_token=\"first-token\",oauth_token=\"repeated-token\"");
        request.addHeader("Authorization", "OAuth oauth_token=\"second-token\",oauth_nonce=\"second-nonce\"");

        Map<String, String> oauth = OAuthRequestParser.extractOAuthParameters(request);

        assertThat(oauth).containsEntry("oauth_token", "first-token").doesNotContainKey("oauth_nonce");
    }

    @Test
    void shouldSplitHeaderInLinearTime_whenAValueHoldsALongRunOfSpaces() {
        // A run of spaces that no comma follows made a "\\s*,\\s*" split retry the run from every
        // position in it, so parsing took time quadratic in the header's length.
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/services/oauth/info");
        request.addHeader("Authorization",
                "OAuth oauth_token=\"t\"" + " ".repeat(200_000) + "x, oauth_nonce=\"n\" ,oauth_version=1.0");

        Map<String, String> oauth = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> OAuthRequestParser.extractOAuthParameters(request));

        assertThat(oauth).containsEntry("oauth_nonce", "n").containsEntry("oauth_version", "1.0");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(value = {
            "'oauth_token=\"bad%zz\"', bad%zz",
            "'oauth_token=\"', '\"'",
            "'oauth_token=plain%2Fvalue', plain/value"
    })
    void shouldKeepHeaderValueAsSent_whenItCannotBeDecodedOrUnquoted(String header, String expected) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/services/oauth/info");
        request.addHeader("Authorization", "OAuth " + header);

        assertThat(OAuthRequestParser.extractOAuthParameters(request)).containsEntry("oauth_token", expected);
    }

    @Test
    void shouldTrimParameterWhitespace_whenParsingTheOAuthHeader() {
        var request = new MockHttpServletRequest("GET", "/oauth");
        request.addHeader("Authorization", "OAuth  oauth_token = \"FAKE-token\" , \t oauth_nonce = FAKE-nonce ");

        assertThat(OAuthRequestParser.extractOAuthParameters(request)).containsExactly(
                Map.entry("oauth_token", "FAKE-token"),
                Map.entry("oauth_nonce", "FAKE-nonce"));
    }

    @Test
    void shouldReadParameters_whenContainerHidesHeaders() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeaders("Authorization")).thenReturn(null);
        when(request.getParameterMap())
                .thenReturn(Map.of("oauth_token", new String[] {"query-token"}, "other", new String[] {"x"}));

        assertThat(OAuthRequestParser.extractOAuthParameters(request)).containsExactly(
                Map.entry("oauth_token", "query-token"));
    }

    /**
     * A non-OAuth Authorization header. Built at run time from obviously fake parts, so no Basic
     * credential, encoded or plain, is written in the source.
     */
    private static final String BASIC_SCHEME_HEADER = "Basic " + Base64.getEncoder()
            .encodeToString(String.join(":", "FAKE-user", "FAKE-pass").getBytes(StandardCharsets.UTF_8));

    private static final String REQUIRED = "oauth_consumer_key=\"consumer\",oauth_signature=\"signature\","
            + "oauth_signature_method=\"HMAC-SHA1\",oauth_timestamp=\"1\",oauth_nonce=\"nonce\"";
}
