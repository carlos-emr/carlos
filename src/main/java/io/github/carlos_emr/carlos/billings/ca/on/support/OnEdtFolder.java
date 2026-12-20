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
package io.github.carlos_emr.carlos.billings.ca.on.support;

import io.github.carlos_emr.CarlosProperties;
import java.util.Locale;
import java.util.Optional;

/**
 * Closed set of Ontario MOH Electronic Data Transfer (EDT) storage folders.
 *
 * <p>Directory paths are resolved dynamically from {@link CarlosProperties} on each call rather
 * than cached in enum fields.</p>
 *
 * @since 2026-12-19
 */
public enum OnEdtFolder {

    /** MOH EDT incoming return files folder ({@code ONEDT_INBOX}); direct viewing/download permitted. */
    INBOX("inbox", "ONEDT_INBOX", true),

    /** MOH EDT outgoing submission folder ({@code ONEDT_OUTBOX}); direct viewing/download prohibited. */
    OUTBOX("outbox", "ONEDT_OUTBOX", false),

    /** MOH EDT transmitted submissions folder ({@code ONEDT_SENT}); direct viewing/download prohibited. */
    SENT("sent", "ONEDT_SENT", false),

    /** MOH EDT archived return files folder ({@code ONEDT_ARCHIVE}); direct viewing/download permitted. */
    ARCHIVE("archive", "ONEDT_ARCHIVE", true);

    private final String folderCode;
    private final String propertyKey;
    private final boolean directAccessPermitted;

    OnEdtFolder(String folderCode, String propertyKey, boolean directAccessPermitted) {
        this.folderCode = folderCode;
        this.propertyKey = propertyKey;
        this.directAccessPermitted = directAccessPermitted;
    }

    /**
     * Returns the canonical lowercase folder parameter value (e.g. {@code "inbox"}).
     *
     * @return String lowercase folder identifier
     */
    public String folderCode() {
        return folderCode;
    }

    /**
     * Returns the {@link CarlosProperties} key storing the folder's filesystem path.
     *
     * @return String property key name
     */
    public String propertyKey() {
        return propertyKey;
    }

    /**
     * Indicates whether direct file viewing and download are permitted for this folder.
     *
     * @return boolean {@code true} for {@link #INBOX} and {@link #ARCHIVE}, {@code false} otherwise
     */
    public boolean directAccessPermitted() {
        return directAccessPermitted;
    }

    /**
     * Dynamically resolves the configured directory path from {@link CarlosProperties}.
     *
     * @return Optional&lt;String&gt; configured directory path, or empty when missing or blank
     */
    public Optional<String> resolveConfiguredPath() {
        String configured = CarlosProperties.getInstance().getProperty(propertyKey);
        if (configured == null || configured.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(configured.trim());
    }

    /**
     * Parses a folder identifier case-insensitively using {@link Locale#ROOT}.
     *
     * @param rawFolder String raw folder name from request input
     * @return Optional&lt;OnEdtFolder&gt; matched folder, or empty when blank or unrecognized
     */
    public static Optional<OnEdtFolder> parse(String rawFolder) {
        if (rawFolder == null || rawFolder.isBlank()) {
            return Optional.empty();
        }
        return switch (rawFolder.trim().toLowerCase(Locale.ROOT)) {
            case "inbox" -> Optional.of(INBOX);
            case "outbox" -> Optional.of(OUTBOX);
            case "sent" -> Optional.of(SENT);
            case "archive" -> Optional.of(ARCHIVE);
            default -> Optional.empty();
        };
    }
}
