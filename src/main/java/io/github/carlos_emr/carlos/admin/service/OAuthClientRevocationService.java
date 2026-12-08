/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * Atomically deletes an OAuth 1.0a {@link ServiceClient} together with all of its issued access
 * and request tokens inside a single database transaction.
 *
 * <p>Removing the {@link ServiceClient} row first inside the transaction prevents concurrent
 * {@code /ws/oauth/initiate} or {@code /ws/oauth/token} requests from minting orphaned tokens
 * after the token sweep while ensuring non-existent client IDs are reported accurately rather
 * than producing misleading success and audit entries.</p>
 *
 * @since 2026-12-06
 */
@Service
public class OAuthClientRevocationService {

    /**
     * Outcome of an atomic OAuth client deletion.
     *
     * @param deleted boolean {@code true} when the client row existed and was deleted
     * @param accessTokensDeleted int count of deleted {@code ServiceAccessToken} rows
     * @param requestTokensDeleted int count of deleted {@code ServiceRequestToken} rows
     */
    public record DeletionResult(boolean deleted, int accessTokensDeleted, int requestTokensDeleted) {
        public static DeletionResult notFound() {
            return new DeletionResult(false, 0, 0);
        }
    }

    private final ServiceClientDao serviceClientDao;
    private final ServiceAccessTokenDao serviceAccessTokenDao;
    private final ServiceRequestTokenDao serviceRequestTokenDao;

    /**
     * Constructs the service with all required OAuth DAOs.
     *
     * @param serviceClientDao ServiceClientDao client DAO
     * @param serviceAccessTokenDao ServiceAccessTokenDao access token DAO
     * @param serviceRequestTokenDao ServiceRequestTokenDao request token DAO
     */
    @Autowired
    public OAuthClientRevocationService(ServiceClientDao serviceClientDao,
                                        ServiceAccessTokenDao serviceAccessTokenDao,
                                        ServiceRequestTokenDao serviceRequestTokenDao) {
        this.serviceClientDao = Objects.requireNonNull(serviceClientDao, "serviceClientDao must not be null");
        this.serviceAccessTokenDao = Objects.requireNonNull(serviceAccessTokenDao, "serviceAccessTokenDao must not be null");
        this.serviceRequestTokenDao = Objects.requireNonNull(serviceRequestTokenDao, "serviceRequestTokenDao must not be null");
    }

    /**
     * Verifies the target client exists, removes the client record first to prevent concurrent
     * token issuance, and cascades deletion of its access and request tokens in one transaction.
     *
     * @param clientId int the {@code ServiceClient} primary key
     * @return DeletionResult indicating whether the client existed and how many tokens were removed
     */
    @Transactional
    public DeletionResult deleteClient(int clientId) {
        if (clientId <= 0) {
            return DeletionResult.notFound();
        }
        ServiceClient existing = serviceClientDao.find(clientId);
        if (existing == null) {
            return DeletionResult.notFound();
        }
        serviceClientDao.remove(existing);
        int removedAccessTokens = serviceAccessTokenDao.deleteByClientId(clientId);
        int removedRequestTokens = serviceRequestTokenDao.deleteByClientId(clientId);
        return new DeletionResult(true, removedAccessTokens, removedRequestTokens);
    }
}
