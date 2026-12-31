/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */

package io.github.carlos_emr.carlos.tickler.service;

import java.util.Date;

import io.github.carlos_emr.carlos.commn.model.Tickler;

/**
 * What a user wants a new tickler to be.
 *
 * @param assignedTo the number of the provider who has to do it
 */
public record TicklerCreationCommand(String message, Tickler.STATUS status, Tickler.PRIORITY priority, String assignedTo,
                                     Date serviceDate) {
}
