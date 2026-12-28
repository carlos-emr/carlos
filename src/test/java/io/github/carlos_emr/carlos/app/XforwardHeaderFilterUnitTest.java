/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("XforwardHeaderFilter")
@Tag("unit")
@Tag("security")
class XforwardHeaderFilterUnitTest {

    private static void forwarded(HttpServletRequest request, String... fields) {
        when(request.getHeaders("X-Forwarded-For"))
                .thenAnswer(call -> java.util.Collections.enumeration(java.util.List.of(fields)));
    }

    @Test
    void shouldUseTheEntireChain_withEquivalentIpv6Forms() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("2001:0db8:0000:0000:0000:0000:0000:0001");
        forwarded(request, "192.0.2.10", "2001:db8:1::20, 2001:DB8::2");
        var trusted = XforwardHeaderFilter.parseCsv("2001:db8::1, 2001:0DB8:0:0:0:0:0:2, invalid");
        assertThat(trusted).hasSize(2);
        var wrapped = new XforwardHeaderFilter.ModifyRemoteAddress(request, trusted, Set.of());
        assertThat(wrapped.getRemoteAddr()).isEqualTo("2001:db8:1::20");
        assertThat(wrapped.getRemoteAddr()).isEqualTo("2001:db8:1::20");
    }

    @Test
    void shouldUseDirectPeer_whenTheLastFieldIsMissingOrMalformed() {
        var peer = "192.0.2.1";
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn(peer);
        assertThat(new XforwardHeaderFilter.ModifyRemoteAddress(request, Set.of(peer), Set.of()).getRemoteAddr())
                .isEqualTo(peer);
        forwarded(request, "198.51.100.5", "192.0.2.1");
        assertThat(new XforwardHeaderFilter.ModifyRemoteAddress(request, Set.of(peer), Set.of()).getRemoteAddr())
                .isEqualTo("198.51.100.5");
        forwarded(request, "198.51.100.5", "invalid");
        assertThat(new XforwardHeaderFilter.ModifyRemoteAddress(request, Set.of(peer), Set.of()).getRemoteAddr())
                .isEqualTo(peer);
        forwarded(request, "198.51.100.5", "");
        assertThat(new XforwardHeaderFilter.ModifyRemoteAddress(request, Set.of(peer), Set.of()).getRemoteAddr())
                .isEqualTo(peer);
        forwarded(request, "198.51.100.5", "203.0.113.1, 192.0.2.1");
        assertThat(new XforwardHeaderFilter.ModifyRemoteAddress(request, Set.of(peer), Set.of()).getRemoteAddr())
                .isEqualTo("203.0.113.1");
    }

    @Test
    @DisplayName("should ignore X-Forwarded-For when peer is not trusted")
    void shouldIgnoreHeaderWhenPeerIsNotTrusted() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("203.0.113.10");
        forwarded(request, "198.51.100.20");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getRemoteAddr()).isEqualTo("203.0.113.10");
    }

    @Test
    @DisplayName("should strip trusted proxy hops from right side of X-Forwarded-For")
    void shouldStripTrustedProxyHopsFromRight_whenPeerIsTrustedExactly() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        forwarded(request, "198.51.100.20, 127.0.0.1");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getRemoteAddr()).isEqualTo("198.51.100.20");
    }

    @Test
    @DisplayName("should ignore spoofed leftmost X-Forwarded-For entries")
    void shouldIgnoreSpoofedLeftmostEntries_whenTrustedProxyAppendsClient() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        forwarded(request, "203.0.113.200, 198.51.100.20");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getRemoteAddr()).isEqualTo("198.51.100.20");
    }

    @Test
    @DisplayName("should honor header when peer is trusted by CIDR")
    void shouldHonorHeaderWhenPeerIsTrustedByCidr() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("10.0.0.42");
        forwarded(request, "198.51.100.20");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request,
                        Set.of(),
                        Set.of(XforwardHeaderFilter.CidrRange.parse("10.0.0.0/24")));

        assertThat(wrapper.getRemoteAddr()).isEqualTo("198.51.100.20");
    }

    @Test
    @DisplayName("should fall back to peer IP when forwarded header is malformed")
    void shouldFallbackWhenHeaderIsMalformed() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        forwarded(request, "not-an-ip");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getRemoteAddr()).isEqualTo("127.0.0.1");
    }

    @Test
    @DisplayName("should treat a resolvable host name in X-Forwarded-For as invalid without resolving it")
    void shouldRejectResolvableHostName_withoutNameServiceLookup() {
        // "localhost" resolves through the host's name service (no network needed), so a
        // getByName-based check accepted it. Only literals may be accepted: a lookup per
        // forwarded hop is a blocking DNS query an untrusted client can choose the name of.
        assertThat(XforwardHeaderFilter.isValidIpAddress("localhost")).isFalse();
        assertThat(XforwardHeaderFilter.extractClientIp("localhost", Set.of(), Set.of())).isNull();
        assertThat(XforwardHeaderFilter.isValidIpAddress("198.51.100.20")).isTrue();
        assertThat(XforwardHeaderFilter.isValidIpAddress("0:0:0:0:0:0:0:1")).isTrue();
    }

    @Test
    @DisplayName("should fall back to the trusted peer when the only forwarded hop is a host name")
    void shouldFallBackToPeer_whenForwardedHopIsHostName() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        forwarded(request, "localhost");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getRemoteAddr()).isEqualTo("127.0.0.1");
    }

    @Test
    @DisplayName("CIDR membership should not resolve a host name that would fall inside the range")
    void shouldNotMatchCidr_whenCandidateIsHostName() {
        XforwardHeaderFilter.CidrRange loopback = XforwardHeaderFilter.CidrRange.parse("127.0.0.0/8");

        assertThat(loopback.contains("localhost")).isFalse();
        assertThat(loopback.contains("127.0.0.9")).isTrue();
        assertThat(loopback.contains("0:0:0:0:0:0:0:1")).isFalse();
        assertThat(XforwardHeaderFilter.isTrustedProxy("localhost", Set.of(), Set.of(loopback))).isFalse();
    }

    @Test
    @DisplayName("CIDR configuration should accept only address literals")
    void shouldRejectCidrConfiguration_whenAddressIsHostName() {
        assertThatThrownBy(() -> XforwardHeaderFilter.CidrRange.parse("localhost/8"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(XforwardHeaderFilter.parseCidrs("localhost/8, 10.0.0.0/24")).hasSize(1);
    }

    @Test
    @DisplayName("literal parsing should treat missing or blank text as no address")
    void shouldReturnNoAddress_forMissingOrBlankText() {
        assertThat(XforwardHeaderFilter.parseLiteral(null)).isNull();
        assertThat(XforwardHeaderFilter.parseLiteral("")).isNull();
        assertThat(XforwardHeaderFilter.parseLiteral("   ")).isNull();
        assertThat(XforwardHeaderFilter.isValidIpAddress(null)).isFalse();
    }

    @Test
    @DisplayName("CIDR configuration should refuse a prefix outside the address width")
    void shouldRejectCidrConfiguration_whenPrefixIsOutOfRange() {
        assertThatThrownBy(() -> XforwardHeaderFilter.CidrRange.parse("10.0.0.0/33"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CIDR prefix out of range");
        assertThatThrownBy(() -> XforwardHeaderFilter.CidrRange.parse("10.0.0.0/-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CIDR prefix out of range");
        assertThatThrownBy(() -> XforwardHeaderFilter.CidrRange.parse("10.0.0.0/x"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid CIDR");
    }

    @Test
    @DisplayName("CIDR membership should compare the partial byte of a prefix that is not a multiple of 8")
    void shouldMatchPartialBytePrefix_forNonOctetCidr() {
        XforwardHeaderFilter.CidrRange range = XforwardHeaderFilter.CidrRange.parse("10.0.0.0/12");

        assertThat(range.contains("10.15.255.1")).isTrue();
        assertThat(range.contains("10.16.0.1")).isFalse();
        assertThat(range.contains("11.0.0.1")).isFalse();
    }

    @Test
    @DisplayName("should reflect forwarded scheme, host and port when peer is trusted")
    void shouldReflectForwardedSchemeHostAndPort_whenPeerIsTrusted() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getHeader("X-Forwarded-Proto")).thenReturn("https");
        when(request.getHeader("X-Forwarded-Host")).thenReturn("clinic.example.ca");
        when(request.getHeader("X-Forwarded-Port")).thenReturn("443");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getScheme()).isEqualTo("https");
        assertThat(wrapper.isSecure()).isTrue();
        assertThat(wrapper.getServerName()).isEqualTo("clinic.example.ca");
        assertThat(wrapper.getServerPort()).isEqualTo(443);
    }

    @Test
    @DisplayName("should ignore forwarded scheme, host and port when peer is not trusted")
    void shouldIgnoreForwardedSchemeHostAndPort_whenPeerIsNotTrusted() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("203.0.113.10");
        when(request.getScheme()).thenReturn("http");
        when(request.isSecure()).thenReturn(false);
        when(request.getServerName()).thenReturn("internal-host");
        when(request.getServerPort()).thenReturn(8080);

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getScheme()).isEqualTo("http");
        assertThat(wrapper.isSecure()).isFalse();
        assertThat(wrapper.getServerName()).isEqualTo("internal-host");
        assertThat(wrapper.getServerPort()).isEqualTo(8080);
    }

    @Test
    @DisplayName("should derive host and port from X-Forwarded-Host when port header is absent")
    void shouldDeriveHostAndPortFromForwardedHost_whenPortHeaderAbsent() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getHeader("X-Forwarded-Proto")).thenReturn("https");
        when(request.getHeader("X-Forwarded-Host")).thenReturn("clinic.example.ca:8443");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getServerName()).isEqualTo("clinic.example.ca");
        assertThat(wrapper.getServerPort()).isEqualTo(8443);
    }

    @Test
    @DisplayName("should infer default port from forwarded scheme when no port is supplied")
    void shouldInferDefaultPortFromScheme_whenNoPortSupplied() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getHeader("X-Forwarded-Proto")).thenReturn("https");
        when(request.getHeader("X-Forwarded-Host")).thenReturn("clinic.example.ca");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getServerPort()).isEqualTo(443);
    }

    @Test
    @DisplayName("should use first hop from comma-separated forwarded headers")
    void shouldUseFirstHop_whenForwardedHeadersAreCommaSeparated() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getHeader("X-Forwarded-Proto")).thenReturn("https, http");
        when(request.getHeader("X-Forwarded-Host")).thenReturn("clinic.example.ca, internal");
        when(request.getHeader("X-Forwarded-Port")).thenReturn("443, 8080");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getScheme()).isEqualTo("https");
        assertThat(wrapper.getServerName()).isEqualTo("clinic.example.ca");
        assertThat(wrapper.getServerPort()).isEqualTo(443);
    }

    @Test
    @DisplayName("should fall back to peer scheme and port when forwarded values are invalid")
    void shouldFallbackToPeerValues_whenForwardedValuesAreInvalid() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getScheme()).thenReturn("http");
        when(request.getServerPort()).thenReturn(8080);
        when(request.getHeader("X-Forwarded-Proto")).thenReturn("ftp");
        when(request.getHeader("X-Forwarded-Port")).thenReturn("not-a-port");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getScheme()).isEqualTo("http");
        assertThat(wrapper.getServerPort()).isEqualTo(8080);
    }

    @Test
    @DisplayName("should preserve brackets and extract port for a bracketed IPv6 forwarded host")
    void shouldPreserveBracketsAndExtractPort_forBracketedIpv6Host() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getHeader("X-Forwarded-Proto")).thenReturn("https");
        when(request.getHeader("X-Forwarded-Host")).thenReturn("[2001:db8::1]:8443");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getServerName()).isEqualTo("[2001:db8::1]");
        assertThat(wrapper.getServerPort()).isEqualTo(8443);
    }

    @Test
    @DisplayName("should keep a bare bracketed IPv6 host intact and infer the scheme default port")
    void shouldKeepBareBracketedIpv6HostIntact_whenItHasNoPort() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getHeader("X-Forwarded-Proto")).thenReturn("https");
        when(request.getHeader("X-Forwarded-Host")).thenReturn("[2001:db8::1]");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getServerName()).isEqualTo("[2001:db8::1]");
        assertThat(wrapper.getServerPort()).isEqualTo(443);
    }

    @Test
    @DisplayName("should not split an unbracketed IPv6 forwarded host on its colons")
    void shouldNotSplitUnbracketedIpv6Host_onItsColons() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getServerPort()).thenReturn(8080);
        when(request.getHeader("X-Forwarded-Host")).thenReturn("2001:db8::1");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getServerName()).isEqualTo("2001:db8::1");
        // No port in the header and no scheme to infer from, so the peer port stands.
        assertThat(wrapper.getServerPort()).isEqualTo(8080);
    }

    @Test
    @DisplayName("should ignore a malformed bracketed forwarded host that has no closing bracket")
    void shouldIgnoreMalformedBracketedHost_withNoClosingBracket() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getServerName()).thenReturn("internal-host");
        when(request.getServerPort()).thenReturn(8080);
        when(request.getHeader("X-Forwarded-Host")).thenReturn("[2001:db8::1");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getServerName()).isEqualTo("internal-host");
        assertThat(wrapper.getServerPort()).isEqualTo(8080);
    }

    @Test
    @DisplayName("should accept mixed-case forwarded proto without locale-sensitive lowercasing")
    void shouldAcceptMixedCaseForwardedProto_withoutLocaleLowercasing() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getHeader("X-Forwarded-Proto")).thenReturn("HTTPS");

        XforwardHeaderFilter.ModifyRemoteAddress wrapper =
                new XforwardHeaderFilter.ModifyRemoteAddress(
                        request, Set.of("127.0.0.1"), Set.of());

        assertThat(wrapper.getScheme()).isEqualTo("https");
        assertThat(wrapper.isSecure()).isTrue();
    }

    @Test
    @DisplayName("should build the request URL from the address the client used when peer is trusted")
    void shouldBuildRequestUrlFromForwardedAddress_whenPeerIsTrusted() {
        MockHttpServletRequest request = requestToTomcat("10.0.0.5");
        request.addHeader("X-Forwarded-Proto", "https");
        request.addHeader("X-Forwarded-Host", "clinic.example.ca");

        assertThat(behindProxy(request).getRequestURL())
                .hasToString("https://clinic.example.ca/carlos/ws/services/providers");
        request.removeHeader("X-Forwarded-Host");
        request.addHeader("X-Forwarded-Host", "clinic.example.ca:8443");
        assertThat(behindProxy(request).getRequestURL())
                .hasToString("https://clinic.example.ca:8443/carlos/ws/services/providers");
    }

    @Test
    @DisplayName("should keep what Tomcat says when a trusted proxy forwards only the client address")
    void shouldKeepTheConnectorsAddress_whenOnlyTheClientAddressIsForwarded() {
        MockHttpServletRequest request = requestToTomcat("10.0.0.5");
        request.addHeader("X-Forwarded-For", "192.0.2.20");

        HttpServletRequest seen = behindProxy(request);

        assertThat(seen.getRemoteAddr()).isEqualTo("192.0.2.20");
        assertThat(seen.getScheme()).isEqualTo("http");
        assertThat(seen.isSecure()).isFalse();
        assertThat(seen.getServerName()).isEqualTo("emr.internal");
        assertThat(seen.getServerPort()).isEqualTo(8080);
        assertThat(seen.getRequestURL()).hasToString("http://emr.internal:8080/carlos/ws/services/providers");
    }

    @Test
    @DisplayName("should change nothing in the packaged setup, where Tomcat has read the headers itself")
    void shouldChangeNothing_whenTomcatHasReadTheHeadersItself() {
        // What the RemoteIpValve of the packaged server.xml leaves: the client's own address as the peer, and
        // the address nginx was called with. The forged headers are the client's.
        MockHttpServletRequest request = requestToTomcat("192.0.2.20");
        request.setScheme("https");
        request.setSecure(true);
        request.setServerName("clinic.example.ca");
        request.setServerPort(8443);
        request.addHeader("X-Forwarded-Proto", "http");
        request.addHeader("X-Forwarded-Host", "forged.example");
        request.addHeader("X-Forwarded-Port", "1");

        for (HttpServletRequest seen : List.of(behindProxy(request),
                new XforwardHeaderFilter.ModifyRemoteAddress(request, Set.of(), Set.of()))) {
            assertThat(seen.getScheme()).isEqualTo("https");
            assertThat(seen.isSecure()).isTrue();
            assertThat(seen.getServerName()).isEqualTo("clinic.example.ca");
            assertThat(seen.getServerPort()).isEqualTo(8443);
            assertThat(seen.getRequestURL())
                    .hasToString("https://clinic.example.ca:8443/carlos/ws/services/providers");
        }
    }

    @Test
    @DisplayName("should ignore a forwarded host that is not a host name")
    void shouldIgnoreForwardedHost_whenItIsNotAHostName() {
        for (String notAHost : List.of("clinic.example.ca/path", "user@clinic.example.ca", "clinic example",
                "clinic.example.ca?x", "\"><b")) {
            MockHttpServletRequest request = requestToTomcat("10.0.0.5");
            request.addHeader("X-Forwarded-Host", notAHost);

            assertThat(behindProxy(request).getServerName()).as(notAHost).isEqualTo("emr.internal");
            assertThat(behindProxy(request).getServerPort()).as(notAHost).isEqualTo(8080);
        }
    }

    private static MockHttpServletRequest requestToTomcat(String peer) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/ws/services/providers");
        request.setRemoteAddr(peer);
        request.setScheme("http");
        request.setServerName("emr.internal");
        request.setServerPort(8080);
        return request;
    }

    private static HttpServletRequest behindProxy(HttpServletRequest request) {
        return new XforwardHeaderFilter.ModifyRemoteAddress(request, Set.of("10.0.0.5"), Set.of());
    }

    @Test
    @DisplayName("filter should pass HTTP requests through unwrapped when no trusted proxies are configured")
    void shouldSkipWrapping_whenNoTrustedProxiesConfigured() throws Exception {
        XforwardHeaderFilter filter = new XforwardHeaderFilter();
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        forwarded(request, "198.51.100.20");

        filter.doFilter(request, response, chain);

        ArgumentCaptor<HttpServletRequest> requestCaptor = ArgumentCaptor.forClass(HttpServletRequest.class);
        verify(chain).doFilter(requestCaptor.capture(), org.mockito.Mockito.eq(response));
        assertThat(requestCaptor.getValue()).isSameAs(request);
    }

    @Test
    @DisplayName("filter should wrap HTTP requests when trusted proxies are configured")
    void shouldWrapHttpRequests_whenTrustedProxiesConfigured() throws Exception {
        XforwardHeaderFilter filter = new XforwardHeaderFilter();
        String previous = io.github.carlos_emr.CarlosProperties.getInstance()
                .getProperty(XforwardHeaderFilter.TRUSTED_PROXY_IPS_PROPERTY);
        io.github.carlos_emr.CarlosProperties.getInstance()
                .setProperty(XforwardHeaderFilter.TRUSTED_PROXY_IPS_PROPERTY, "127.0.0.1");
        try {
            filter.init(null);
            HttpServletRequest request = mock(HttpServletRequest.class);
            HttpServletResponse response = mock(HttpServletResponse.class);
            FilterChain chain = mock(FilterChain.class);

            when(request.getRemoteAddr()).thenReturn("127.0.0.1");
            forwarded(request, "198.51.100.20");

            filter.doFilter(request, response, chain);

            ArgumentCaptor<HttpServletRequest> requestCaptor = ArgumentCaptor.forClass(HttpServletRequest.class);
            verify(chain).doFilter(requestCaptor.capture(), org.mockito.Mockito.eq(response));
            assertThat(requestCaptor.getValue()).isInstanceOf(HttpServletRequestWrapper.class);
            assertThat(requestCaptor.getValue().getRemoteAddr()).isEqualTo("198.51.100.20");
        } finally {
            if (previous == null) {
                io.github.carlos_emr.CarlosProperties.getInstance()
                        .remove(XforwardHeaderFilter.TRUSTED_PROXY_IPS_PROPERTY);
            } else {
                io.github.carlos_emr.CarlosProperties.getInstance()
                        .setProperty(XforwardHeaderFilter.TRUSTED_PROXY_IPS_PROPERTY, previous);
            }
        }
    }
}
