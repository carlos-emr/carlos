/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * One key of the server as the administration page shows it. It carries nothing of the private key.
 *
 * @param kid       name of the key in the published key set
 * @param algorithm signature type, for example {@code RS256}
 * @param created   when the key was made, in the time zone of the server
 * @param until     for a replaced key, when CARLOS stops publishing it; null for the key in use
 * @since 2026-12-24
 */
public record SmartSigningKeyDto(String kid, String algorithm, String created, String until) {

    private static final DateTimeFormatter MINUTES = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    static SmartSigningKeyDto of(SmartAdminService.PublishedKey published) {
        SmartSigningKey key = published.key();
        return new SmartSigningKeyDto(key.getKid(), key.getAlgorithm(), local(key.getCreatedAt()),
                published.until() != null ? local(published.until()) : null);
    }

    private static String local(Instant time) {
        return MINUTES.withZone(ZoneId.systemDefault()).format(time);
    }
}
