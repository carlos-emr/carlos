/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The user in the session of the messenger")
@Tag("unit")
@Tag("messenger")
class MsgSessionBeanResolverUnitTest {

    private final ProviderManager2 providers = mock(ProviderManager2.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpSession session = new MockHttpSession();
    private final MsgSessionBeanResolver resolver = new MsgSessionBeanResolver(providers);

    @BeforeEach
    void setUp() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
    }

    private void giveTheUserARecord() {
        Provider provider = new Provider();
        provider.setFirstName("FAKE-Unit");
        provider.setLastName("FAKE-Test");
        when(providers.getProvider(user, "999998")).thenReturn(provider);
    }

    private MsgSessionBean stored() {
        return (MsgSessionBean) session.getAttribute("msgSessionBean");
    }

    @Test
    void shouldNameTheSignedInUser_whenTheSessionHasNobody() {
        giveTheUserARecord();

        assertThat(resolver.resolve(session, user)).isSameAs(stored());

        assertThat(stored().getProviderNo()).isEqualTo("999998");
        assertThat(stored().getUserName()).isEqualTo("FAKE-Unit FAKE-Test");
    }

    @Test
    void shouldKeepTheUnsentText_whenItIsTheUsersOwn() {
        MsgSessionBean draft = new MsgSessionBean();
        draft.setProviderNo("999998");
        draft.setMessage("FAKE unsent text");
        session.setAttribute("msgSessionBean", draft);

        assertThat(resolver.resolve(session, user)).isSameAs(draft);

        assertThat(draft.getMessage()).isEqualTo("FAKE unsent text");
        verifyNoInteractions(providers);
    }

    @Test
    void shouldNotShowTheUnsentText_ofSomebodyElse() {
        giveTheUserARecord();
        MsgSessionBean draft = new MsgSessionBean();
        draft.setProviderNo("111111");
        draft.setMessage("FAKE text of another provider");
        session.setAttribute("msgSessionBean", draft);

        assertThat(resolver.resolve(session, user)).isNotSameAs(draft);

        assertThat(stored().getProviderNo()).isEqualTo("999998");
        assertThat(stored().getMessage()).isNotEqualTo("FAKE text of another provider");
    }

    @Test
    void shouldRefuseTheUser_whenThereIsNoProviderRecord() {
        assertThatThrownBy(() -> resolver.resolve(session, user)).isInstanceOf(SecurityException.class);

        assertThat(stored()).isNull();
    }
}
