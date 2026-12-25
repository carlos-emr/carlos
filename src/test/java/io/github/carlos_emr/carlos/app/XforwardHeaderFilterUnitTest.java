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
