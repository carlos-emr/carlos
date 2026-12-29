/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

/**
 * The fields of a request to {@link SetSmartClientEnabledController}.
 *
 * @since 2026-12-29
 */
public class SetSmartClientEnabledForm {

    private String clientId;
    private boolean enabled;

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getClientId() {
        return clientId;
    }

    public boolean isEnabled() {
        return enabled;
    }
}
