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
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.File;

/**
 * Immutable capture of an incoming document upload submission.
 *
 * @param destination      upload destination ({@code "incomingDocs"} or standard pending upload)
 * @param queue            optional queue ID string
 * @param destFolder       optional incoming folder ({@code Fax}, {@code Mail}, {@code File}, {@code Refile})
 * @param provider         optional provider number for inbox routing
 * @param source           optional upload source label
 * @param uploadedFile     validated temporary upload file (may be {@code null})
 * @param originalFileName client-provided original filename
 * @param contentType      client-provided MIME type
 * @since 2026-12-18
 */
public record DocumentUploadCommand(
        String destination,
        String queue,
        String destFolder,
        String provider,
        String source,
        File uploadedFile,
        String originalFileName,
        String contentType) {
}
