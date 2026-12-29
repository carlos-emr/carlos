/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.service;

import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCredentialVaultDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCredentialVaultEntry;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;

/**
 * The credential CARLOS presents to the messaging partner. It is kept encrypted, and no page or log ever shows it.
 *
 * @since 2026-12-24
 */
public class EReferralPartnerCredentialService {

    /** The vault entry the outbound delivery reads. */
    public static final String CREDENTIAL_KEY = "ereferral.partner.bearer";

    private final EReferralCredentialVaultDao vaultDao;
    private final SmartKeyEnvelopeService envelopeService;
    private final Clock clock;

    public EReferralPartnerCredentialService(
            EReferralCredentialVaultDao vaultDao, SmartKeyEnvelopeService envelopeService, Clock clock) {
        this.vaultDao = Objects.requireNonNull(vaultDao, "vaultDao");
        this.envelopeService = Objects.requireNonNull(envelopeService, "envelopeService");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Whether the delivery can use the stored credential. One this server can no longer decrypt has to be entered again. */
    public boolean isStored() {
        Optional<EReferralCredentialVaultEntry> entry =
                vaultDao.findByCredentialKey(CREDENTIAL_KEY).filter(EReferralCredentialVaultEntry::isActive);
        if (entry.isEmpty()) {
            return false;
        }
        try {
            String credential = envelopeService.decrypt(entry.get().getEncryptedValue());
            return credential != null && !credential.isBlank();
        } catch (IllegalArgumentException | IllegalStateException unreadable) {
            return false;
        }
    }

    /**
     * Encrypts a credential, before the caller opens the transaction that stores it.
     *
     * @throws IllegalStateException when this server has no usable encryption key
     */
    public String seal(String credential) {
        return envelopeService.encrypt(credential);
    }

    /** Puts a sealed credential in place of the stored one. The caller holds the transaction. */
    public void store(String sealedCredential, String actor) {
        Optional<EReferralCredentialVaultEntry> stored = vaultDao.findByCredentialKey(CREDENTIAL_KEY);
        EReferralCredentialVaultEntry entry = stored.orElseGet(EReferralCredentialVaultEntry::new);
        entry.setCredentialKey(CREDENTIAL_KEY);
        entry.setCredentialType("BEARER");
        entry.setEncryptedValue(sealedCredential);
        entry.setActive(true);
        entry.setRotatedAt(clock.instant());
        entry.setLastUpdateUser(actor);
        entry.setLastUpdateDate(clock.instant());
        if (stored.isPresent()) {
            vaultDao.merge(entry);
        } else {
            vaultDao.persist(entry);
        }
    }
}
