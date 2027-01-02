/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
@DisplayName("Registration of a REST client")
class OAuthClientRegistrationServiceUnitTest {
    private final ServiceClientDao clients = mock(ServiceClientDao.class);
    private final SecRoleDao administration = mock(SecRoleDao.class);
    private final OAuthClientRegistrationService registration = new OAuthClientRegistrationService(clients, administration);
    private final LoggedInInfo user = new LoggedInInfo();
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void watchTheAuditLog() {
        audit = mockStatic(LogAction.class);
    }

    @AfterEach
    void releaseTheAuditLog() {
        audit.close();
    }

    @Test
    void shouldStoreTheClient_withAKeyAndASecretOfItsOwn() {
        assertThat(registration.register(user, "FAKE client", "https://example.invalid/back", -1)).isTrue();

        ArgumentCaptor<ServiceClient> stored = ArgumentCaptor.forClass(ServiceClient.class);
        verify(clients).persist(stored.capture());
        ServiceClient client = stored.getValue();
        assertThat(client.getName()).isEqualTo("FAKE client");
        assertThat(client.getUri()).isEqualTo("https://example.invalid/back");
        assertThat(client.getLifetime()).isEqualTo(-1);
        assertThat(client.getKey()).matches("[0-9a-z]{16}").isNotEqualTo(client.getSecret());
        assertThat(client.getSecret()).matches("[0-9a-z]{16}");
        audit.verify(() -> LogAction.addLogStrict(user, LogConst.ADD, "OAuthClient.add", "clientId=null", null, "name=FAKE client"));
    }

    @Test
    void shouldStoreNothing_whenTheNameIsTaken() {
        when(clients.findByName("FAKE client")).thenReturn(new ServiceClient());

        assertThat(registration.register(user, "FAKE client", "https://example.invalid/back", 60)).isFalse();

        verify(clients, never()).persist(any());
        audit.verifyNoInteractions();
    }

    /** A name looked up before the lock could be stored by a colleague while this request waits for it. */
    @Test
    void shouldWaitForAColleague_beforeTheNameIsLookedUp() {
        registration.register(user, "FAKE client", "https://example.invalid/back", 60);

        InOrder steps = inOrder(administration, clients);
        steps.verify(administration).lockRoleAdministration();
        steps.verify(clients).findByName("FAKE client");
        steps.verify(clients).persist(any());
    }
}
