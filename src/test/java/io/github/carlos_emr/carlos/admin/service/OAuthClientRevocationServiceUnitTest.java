/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OAuthClientRevocationService}.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@DisplayName("OAuthClientRevocationService")
class OAuthClientRevocationServiceUnitTest {

    @Test
    @DisplayName("should remove client before cascading token deletions inside transaction")
    void shouldRemoveClientBeforeTokens_whenClientExists() {
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceAccessTokenDao accessDao = mock(ServiceAccessTokenDao.class);
        ServiceRequestTokenDao requestDao = mock(ServiceRequestTokenDao.class);
        ServiceClient existing = new ServiceClient();
        existing.setId(7);
        when(clientDao.find(7)).thenReturn(existing);
        when(accessDao.deleteByClientId(7)).thenReturn(2);
        when(requestDao.deleteByClientId(7)).thenReturn(1);

        OAuthClientRevocationService service =
                new OAuthClientRevocationService(clientDao, accessDao, requestDao);
        OAuthClientRevocationService.DeletionResult result = service.deleteClient(7);

        assertThat(result).isEqualTo(new OAuthClientRevocationService.DeletionResult(true, 2, 1));
        InOrder order = inOrder(clientDao, accessDao, requestDao);
        order.verify(clientDao).find(7);
        order.verify(clientDao).remove(existing);
        order.verify(accessDao).deleteByClientId(7);
        order.verify(requestDao).deleteByClientId(7);
    }

    @Test
    @DisplayName("should return notFound without touching token DAOs when client is missing or id non-positive")
    void shouldReturnNotFound_whenClientMissingOrIdNonPositive() {
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceAccessTokenDao accessDao = mock(ServiceAccessTokenDao.class);
        ServiceRequestTokenDao requestDao = mock(ServiceRequestTokenDao.class);
        when(clientDao.find(999)).thenReturn(null);

        OAuthClientRevocationService service =
                new OAuthClientRevocationService(clientDao, accessDao, requestDao);

        assertThat(service.deleteClient(0)).isEqualTo(OAuthClientRevocationService.DeletionResult.notFound());
        assertThat(service.deleteClient(999)).isEqualTo(OAuthClientRevocationService.DeletionResult.notFound());
        verifyNoInteractions(accessDao, requestDao);
    }

    @Test
    @DisplayName("should remove one access token and leave its client")
    void shouldRemoveTheToken_byItsRowNumber() {
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceAccessTokenDao accessDao = mock(ServiceAccessTokenDao.class);
        ServiceRequestTokenDao requestDao = mock(ServiceRequestTokenDao.class);
        ServiceAccessToken token = new ServiceAccessToken();
        token.setId(42);
        token.setClientId(1);
        token.setProviderNo("999999");
        when(accessDao.find(42)).thenReturn(token);

        OAuthClientRevocationService service =
                new OAuthClientRevocationService(clientDao, accessDao, requestDao);

        assertThat(service.revokeToken(42)).contains(new OAuthClientRevocationService.RevokedToken(1, "999999"));
        verify(accessDao).remove(token);
        verifyNoInteractions(clientDao, requestDao);
    }

    @Test
    @DisplayName("should remove nothing when there is no such access token")
    void shouldRemoveNothing_whenThereIsNoSuchToken() {
        ServiceAccessTokenDao accessDao = mock(ServiceAccessTokenDao.class);
        OAuthClientRevocationService service = new OAuthClientRevocationService(mock(ServiceClientDao.class), accessDao,
                mock(ServiceRequestTokenDao.class));

        assertThat(service.revokeToken(0)).isEmpty();
        assertThat(service.revokeToken(-3)).isEmpty();
        verifyNoInteractions(accessDao);
        assertThat(service.revokeToken(999)).isEmpty();
        verify(accessDao, never()).remove(any(ServiceAccessToken.class));
    }
}
