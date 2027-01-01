/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ReceptionistFindProviderViewModelAssembler}.
 */
@Tag("unit")
@Tag("provider")
@DisplayName("ReceptionistFindProviderViewModelAssembler")
class ReceptionistFindProviderViewModelAssemblerUnitTest {

    private final MyGroupDao myGroupDao = mock(MyGroupDao.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final MyGroupAccessRestrictionDao restrictionDao = mock(MyGroupAccessRestrictionDao.class);
    private final ReceptionistFindProviderViewModelAssembler assembler =
            new ReceptionistFindProviderViewModelAssembler(myGroupDao, providerDao, restrictionDao);

    @Test
    void shouldHandleGroupSearchWithoutNames_andHideRestrictedGroups() {
        MyGroup allowed = new MyGroup(new MyGroupPrimaryKey("TeamA", "101"), "FAKE-A", "Ann");
        MyGroup blocked = new MyGroup(new MyGroupPrimaryKey("TeamB", "102"), "FAKE-B", "Bob");
        MyGroupAccessRestriction restriction = new MyGroupAccessRestriction();
        restriction.setMyGroupNo("TeamB");
        when(myGroupDao.search_providersgroup("Team%", "%")).thenReturn(List.of(allowed, blocked));
        when(myGroupDao.search_mygroup("Team%")).thenReturn(List.of());
        when(restrictionDao.findByProviderNo("999998")).thenReturn(List.of(restriction));

        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, new ProviderPreference());

        ReceptionistFindProviderViewModel model = assembler.assemble(
                "/carlos", ".Team", false, false, null, null, null, signedIn("999998"), session, Locale.ENGLISH);

        assertThat(model.keywords()).isEqualTo(".Team");
        assertThat(model.rows()).hasSize(1);
        assertThat(model.rows().get(0).id()).isEqualTo("TeamA");
        assertThat(model.rows().get(0).lastName()).isEmpty();
        assertThat(model.rows().get(0).firstName()).isEmpty();
        assertThat(model.config().autoSelect()).isNotNull();
        assertThat(model.config().autoSelect().id()).isEqualTo("TeamA");
    }

    @Test
    void shouldSplitLastAndFirstName_andSuppressGroupResultsInCustomMode() {
        Provider p1 = provider("101", "FAKE-Smith", "Sam");
        when(providerDao.getActiveProviderLikeFirstLastName("S%", "FAKE%")).thenReturn(List.of(p1));
        when(restrictionDao.findByProviderNo("999998")).thenReturn(List.of());

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("default_servicetype", "MFP");

        ReceptionistFindProviderViewModel model = assembler.assemble(
                "/carlos", "FAKE, S", false, true, "contactForm", "contactName", "contactId",
                signedIn("999998"), session, Locale.ENGLISH);

        assertThat(model.rows()).hasSize(1);
        assertThat(model.rows().get(0).displayName()).isEqualTo("FAKE-Smith, Sam");
        assertThat(model.config().custom()).isTrue();
        assertThat(model.config().form()).isEqualTo("contactForm");
        assertThat(model.config().defaultServiceType()).isEqualTo("MFP");
        assertThat(model.config().autoSelect().displayName()).isEqualTo("FAKE-Smith, Sam");
    }

    private static LoggedInInfo signedIn(String providerNo) {
        Provider provider = provider(providerNo, "FAKE-Viewer", "Vi");
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        return user;
    }

    private static Provider provider(String number, String lastName, String firstName) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setLastName(lastName);
        provider.setFirstName(firstName);
        return provider;
    }
}
