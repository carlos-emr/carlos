/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * One key of the server as the administration page shows it. It carries nothing of the private key.
 *
 * @param kid       name of the key in the published key set
 * @param algorithm signature type, for example {@code RS256}
 * @param created   when the key was made, in the time zone of the server
 * @since 2026-12-24
 */
public record SmartSigningKeyDto(String kid, String algorithm, String created) {

    private static final DateTimeFormatter MINUTES = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    static SmartSigningKeyDto of(SmartSigningKey key) {
        return new SmartSigningKeyDto(
                key.getKid(), key.getAlgorithm(), MINUTES.withZone(ZoneId.systemDefault()).format(key.getCreatedAt()));
    }
}
