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
package io.github.carlos_emr.carlos.documentManager.upload;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import java.io.File;
import java.util.Locale;

/**
 * Immutable input command representing a single multipart document upload request.
 *
 * @param uploadedFile temporary file bound via Struts {@code UploadedFilesAware}
 * @param originalFilename client-provided original filename
 * @param contentType client-provided MIME content type
 * @param destination upload destination ({@code "incomingDocs"} or standard pending upload)
 * @param destFolder incoming subfolder ({@code "Fax"}, {@code "Mail"}, {@code "File"}, {@code "Refile"})
 * @param providerNo optional provider number for inbox routing
 * @param queueId optional queue identifier string
 * @param source optional upload source label
 * @param remoteAddr client IP address for audit logging
 * @param locale request locale for localized messages
 * @param session optional HTTP session for {@code preferredQueue} tracking
 * @param loggedInInfo authenticated session context
 * @since 2026-12-19
 */
public record DocumentUploadCommand(
        File uploadedFile,
        String originalFilename,
        String contentType,
        String destination,
        String destFolder,
        String providerNo,
        String queueId,
        String source,
        String remoteAddr,
        Locale locale,
        HttpSession session,
        LoggedInInfo loggedInInfo) {
}
