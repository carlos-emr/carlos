/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import org.springframework.core.task.TaskDecorator;

/**
 * Gives the number of a request to the tasks that it hands to a Spring executor.
 *
 * @since 2026-12-31
 */
public final class RequestNumberTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable task) {
        return RequestNumber.carry(task);
    }
}
