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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
@DisplayName("Registration of a REST client")
class OAuthClientRegistrationServiceUnitTest {
    private final ServiceClientDao clients = mock(ServiceClientDao.class);
    private final OAuthClientRegistrationService registration = new OAuthClientRegistrationService(clients);

    @Test
    void shouldStoreTheClient_withAKeyAndASecretOfItsOwn() {
        assertThat(registration.register("FAKE client", "https://example.invalid/back", -1)).isTrue();

        ArgumentCaptor<ServiceClient> stored = ArgumentCaptor.forClass(ServiceClient.class);
        verify(clients).persist(stored.capture());
        ServiceClient client = stored.getValue();
        assertThat(client.getName()).isEqualTo("FAKE client");
        assertThat(client.getUri()).isEqualTo("https://example.invalid/back");
        assertThat(client.getLifetime()).isEqualTo(-1);
        assertThat(client.getKey()).matches("[0-9a-z]{16}").isNotEqualTo(client.getSecret());
        assertThat(client.getSecret()).matches("[0-9a-z]{16}");
    }

    @Test
    void shouldStoreNothing_whenTheNameIsTaken() {
        when(clients.findByName("FAKE client")).thenReturn(new ServiceClient());

        assertThat(registration.register("FAKE client", "https://example.invalid/back", 60)).isFalse();

        verify(clients, never()).persist(any());
    }
}
