/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.providers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

@Tag("unit")
@Tag("provider")
class ProviderNameResolverUnitTest extends CarlosUnitTestBase {
    private final List<String> asked = new ArrayList<>();
    private final ProviderNameResolver resolver = new ProviderNameResolver(number -> {
        asked.add(number);
        return switch (number) {
            case "101" -> provider(number, "FAKE-Active", "1");
            case "102" -> provider(number, "FAKE-Gone", "0");
            case "103" -> provider(number, "FAKE-Unknown", null);
            default -> null;
        };
    }, "Inactive");

    @ParameterizedTest
    @CsvSource({
            "101, 'FAKE-Active, Dana', '', true",
            "102, 'FAKE-Gone, Dana', ' (Inactive)', false",
            "103, 'FAKE-Unknown, Dana', ' (Inactive)', false",
            // An import can leave a number behind that no provider record holds.
            "999, '999', '', false"})
    void shouldNameTheProvider_whateverTheStatus(String number, String name, String mark, boolean active) {
        assertThat(resolver.name(number)).isEqualTo(name);
        assertThat(resolver.inactiveMark(number)).isEqualTo(mark);
        assertThat(resolver.label(number)).isEqualTo(name + mark);
        assertThat(resolver.isActive(number)).isEqualTo(active);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void shouldNameNobody_whenNoProviderIsRecorded(String number) {
        assertThat(resolver.label(number)).isEmpty();
        assertThat(resolver.isActive(number)).isFalse();
        assertThat(asked).isEmpty();
    }

    @Test
    void shouldAskOnce_forEachProvider() {
        for (int row = 0; row < 3; row++) {
            resolver.label("101");
            resolver.label("999");
        }
        assertThat(asked).containsExactly("101", "999");
    }

    @Test
    void shouldUseTheLanguageOfThePage_forTheMark() {
        ProviderDao providers = mock(ProviderDao.class);
        Provider gone = provider("102", "FAKE-Gone", "0");
        when(providers.getProvider("102")).thenReturn(gone);
        registerMock(ProviderDao.class, providers);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept-Language", "fr-CA");
        request.addPreferredLocale(java.util.Locale.CANADA_FRENCH);

        assertThat(ProviderNameResolver.forPage(request).label("102")).isEqualTo("FAKE-Gone, Dana (Inactif)");
    }

    private static Provider provider(String number, String lastName, String status) {
        Provider provider = new Provider(number);
        provider.setLastName(lastName);
        provider.setFirstName("Dana");
        provider.setStatus(status);
        return provider;
    }
}
