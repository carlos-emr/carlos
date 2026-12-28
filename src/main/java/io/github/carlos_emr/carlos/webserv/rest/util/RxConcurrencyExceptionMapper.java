/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

public final class RxConcurrencyExceptionMapper implements RestExceptionMapper<RxSourceVersionValidator.Conflict> {
    @Override
    public ResponseEntity<Map<String, String>> toResponse(RxSourceVersionValidator.Conflict conflict) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("error", "RX_SOURCE_CHANGED"));
    }
}
