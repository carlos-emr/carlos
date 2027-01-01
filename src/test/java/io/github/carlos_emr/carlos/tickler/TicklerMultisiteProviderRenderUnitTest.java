/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.tickler;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerMainViewModel.ProviderOption;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerMainViewModel.SiteOption;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerMainViewModelAssembler;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies structured multisite provider options produced by {@link TicklerMainViewModelAssembler}. */
@Tag("unit")
@Tag("fast")
@Tag("tickler")
class TicklerMultisiteProviderRenderUnitTest {

    static Provider provider(String number, String first, String last, String status) {
        Provider provider = new Provider(number);
        provider.setFirstName(first);
        provider.setLastName(last);
        provider.setStatus(status);
        return provider;
    }

    static Site site(int number, Provider... providers) {
        Site site = new Site();
        site.setSiteId(number);
        site.setName("Site " + number);
        site.setProviders(new LinkedHashSet<>(List.of(providers)));
        return site;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<ProviderOption>> build(Site... sites) throws Exception {
        Map<String, List<ProviderOption>> bySite = new LinkedHashMap<>();
        Method method = TicklerMainViewModelAssembler.class.getDeclaredMethod("buildSiteOptions", List.class, Map.class);
        method.setAccessible(true);
        List<SiteOption> options = (List<SiteOption>) method.invoke(null, List.of(sites), bySite);
        assertThat(options).hasSize(sites.length);
        return bySite;
    }

    @Test
    void shouldProduceEmptySelectableSite_whenZeroProvidersAssigned() throws Exception {
        assertThat(build(site(1))).containsExactly(Map.entry("1", List.of()));
    }

    @Test
    void shouldPreserveProviderValueAndLabel_whenOneActiveProviderAssigned() throws Exception {
        assertThat(build(site(1, provider("1", "One", "First", "1"))).get("1"))
                .containsExactly(new ProviderOption("1", "First", "One"));
    }

    @Test
    void shouldKeepBothActiveProviders_whenTwoActiveProvidersAssigned() throws Exception {
        assertThat(build(site(1, provider("1", "One", "First", "1"), provider("2", "Two", "Second", "1"))).get("1"))
                .containsExactly(new ProviderOption("1", "First", "One"), new ProviderOption("2", "Second", "Two"));
    }

    @Test
    void shouldKeepSiteEmpty_whenOnlyInactiveProvidersAssigned() throws Exception {
        assertThat(build(site(1, provider("1", "Inactive", "First", "0"))).get("1")).isEmpty();
    }

    @Test
    void shouldIncludeOnlyActiveProviders_whenMixedStatusesPresent() throws Exception {
        assertThat(build(site(1, provider("1", "Inactive", "First", "0"),
                provider("2", "Active", "Second", "1"), provider("3", "Unknown", "Third", null))).get("1"))
                .containsExactly(new ProviderOption("2", "Second", "Active"));
    }

    @Test
    void shouldKeepSitesIndependent_whenEmptyAndPopulatedSitesExist() throws Exception {
        Map<String, List<ProviderOption>> result = build(site(10),
                site(20, provider("1", "One", "First", "1"), provider("2", "Two", "Second", "1")), site(30));
        assertThat(result).containsKeys("10", "20", "30");
        assertThat(result.get("10")).isEmpty();
        assertThat(result.get("30")).isEmpty();
        assertThat(result.get("20")).hasSize(2);
    }

    @Test
    void shouldPreserveLiteralQuotesUnicodeAndMarkup_asStructuredProviderData() throws Exception {
        String first = "O'Neil \"雪\" &\nsecond line";
        String last = "</option><script id=\"ticklerInjected\">x</script><img onerror=\"x\">";
        Map<String, List<ProviderOption>> result = build(site(1, provider("1'\"", first, last, "1"),
                provider("2", "Safe", "Second", "1")));
        assertThat(result.get("1")).containsExactly(
                new ProviderOption("1'\"", last, first),
                new ProviderOption("2", "Second", "Safe"));
    }
}
