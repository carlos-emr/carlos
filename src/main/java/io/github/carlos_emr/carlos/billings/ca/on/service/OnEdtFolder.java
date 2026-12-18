/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.Locale;
import java.util.Optional;

import io.github.carlos_emr.CarlosProperties;

/**
 * Closed enumeration of Ontario MOH Electronic Data Transfer (EDT) directory identifiers.
 *
 * <p>Directory paths are resolved dynamically from {@link CarlosProperties} on demand
 * rather than cached at startup.</p>
 *
 * @since 2026-12-18
 */
public enum OnEdtFolder {
    INBOX(true),
    OUTBOX(false),
    SENT(false),
    ARCHIVE(true);

    private final boolean providesAccessToFiles;

    OnEdtFolder(boolean providesAccessToFiles) {
        this.providesAccessToFiles = providesAccessToFiles;
    }

    /**
     * Indicates whether direct file viewing and downloading are permitted for this folder.
     *
     * @return boolean {@code true} for {@link #INBOX} and {@link #ARCHIVE}, {@code false} otherwise
     */
    public boolean providesAccessToFiles() {
        return providesAccessToFiles;
    }

    /**
     * Returns the {@link CarlosProperties} key naming this folder's filesystem root.
     *
     * @return String property key {@code ONEDT_<NAME>}
     */
    public String getPropertyKey() {
        return "ONEDT_" + name();
    }

    /**
     * Resolves the currently configured directory path for this EDT folder.
     *
     * @return String configured directory path, or {@code null} if unconfigured
     */
    public String resolveConfiguredPath() {
        return CarlosProperties.getInstance().getProperty(getPropertyKey());
    }

    /**
     * Parses a folder query/form parameter case-insensitively into a known {@link OnEdtFolder}.
     *
     * @param raw String candidate folder parameter
     * @return Optional&lt;OnEdtFolder&gt; matched folder, or empty if null, blank, or unrecognized
     */
    public static Optional<OnEdtFolder> fromFolderParam(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "INBOX" -> Optional.of(INBOX);
            case "OUTBOX" -> Optional.of(OUTBOX);
            case "SENT" -> Optional.of(SENT);
            case "ARCHIVE" -> Optional.of(ARCHIVE);
            default -> Optional.empty();
        };
    }
}
