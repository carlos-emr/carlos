/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.service;

import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;

/**
 * An entry on the application form that CARLOS does not accept. It never carries the entry itself, which
 * may be a secret.
 *
 * @since 2026-12-24
 */
public class SmartClientEntryException extends SmartProtocolException {

    private static final long serialVersionUID = 1L;

    private final String field;
    private final String messageKey;

    /**
     * @param field      String name of the form field
     * @param messageKey String text key of the reason, shown beside the field
     */
    public SmartClientEntryException(String field, String messageKey) {
        super(400, "invalid_request", "Refused entry: " + field);
        this.field = field;
        this.messageKey = messageKey;
    }

    public String getField() {
        return field;
    }

    public String getMessageKey() {
        return messageKey;
    }
}
