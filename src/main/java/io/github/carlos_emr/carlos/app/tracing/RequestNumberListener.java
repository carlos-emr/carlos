/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import jakarta.servlet.ServletRequestEvent;
import jakarta.servlet.ServletRequestListener;

/**
 * Gives each request its {@link RequestNumber}.
 *
 * <p>This is a listener and not a filter because the container calls it before the first filter and after its
 * own error page, also when a request fails.</p>
 *
 * @since 2026-12-31
 */
public final class RequestNumberListener implements ServletRequestListener {

    @Override
    public void requestInitialized(ServletRequestEvent event) {
        RequestNumber.begin();
    }

    @Override
    public void requestDestroyed(ServletRequestEvent event) {
        RequestNumber.end();
    }
}
