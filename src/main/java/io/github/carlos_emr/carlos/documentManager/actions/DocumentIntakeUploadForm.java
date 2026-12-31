/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

/**
 * What the document uploader sends with a file.
 *
 * @param destination where the document goes: {@code incomingDocs}, or the inboxes with every other value
 * @param queue number of the document queue
 * @param destFolder folder of the incoming documents
 * @param provider number of the provider whose inbox gets the document
 * @param source label of the source of the document
 * @since 2026-12-29
 */
public record DocumentIntakeUploadForm(String destination, String queue, String destFolder, String provider,
        String source) {
}
