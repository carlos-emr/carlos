/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.stubbing.OngoingStubbing;

@Tag("unit")
@Tag("provider")
@DisplayName("Colleagues whom a provider can name in the preferences")
@Isolated("sets the property for several sites")
class SelectableProviderLoaderUnitTest {
    private final ProviderDao providers = mock(ProviderDao.class);
    private final ProviderSiteDao sites = mock(ProviderSiteDao.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final SelectableProviderLoader colleagues = new SelectableProviderLoader(providers, sites, rights);
    private final LoggedInInfo user = new LoggedInInfo();
    private String multisites;

    @BeforeEach
    void severalSites() {
        multisites = CarlosProperties.getInstance().getProperty("multisites");
        CarlosProperties.getInstance().setProperty("multisites", "on");
        user.setLoggedInProvider(provider("100"));
        when(providers.getActiveProviders()).thenReturn(List.of(provider("100"), provider("101"), provider("300")));
        when(sites.findActiveProvidersBySharedSites("100")).thenReturn(List.of(provider("100"), provider("101")));
    }

    @AfterEach
    void sitesAsBefore() {
        if (multisites == null) {
            CarlosProperties.getInstance().remove("multisites");
        } else {
            CarlosProperties.getInstance().setProperty("multisites", multisites);
        }
    }

    private static Provider provider(String number) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        return provider;
    }

    private OngoingStubbing<Boolean> restrictedToOwnSites() {
        return when(rights.hasPrivilegeOrThrow(eq(user), eq("_site_access_privacy"), eq("r"), any()));
    }

    @Test
    void shouldOfferOnlyColleaguesOfOwnSites_whenTheUserIsRestrictedToThem() {
        restrictedToOwnSites().thenReturn(true);

        assertThat(colleagues.load(user)).extracting(Provider::getProviderNo).containsExactly("100", "101");
        assertThat(colleagues.isSelectable(user, "101")).isTrue();
        assertThat(colleagues.isSelectable(user, "300")).isFalse();
        assertThat(colleagues.isSelectable(user, "")).isFalse();
    }

    @Test
    void shouldOfferEveryActiveProvider_whenTheUserIsNotRestricted() {
        assertThat(colleagues.load(user)).extracting(Provider::getProviderNo).containsExactly("100", "101", "300");
        assertThat(colleagues.isSelectable(user, "300")).isTrue();
    }

    @Test
    void shouldOfferNobody_whenItIsUnknownWhetherTheUserIsRestricted() {
        restrictedToOwnSites().thenThrow(new IllegalStateException("FAKE database unavailable"));

        assertThatThrownBy(() -> colleagues.load(user)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(providers);
    }
}
