/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.utility.PDFGenerationException;

/**
 * An HRM attachment of a type that CARLOS does not print, such as rich text. Nothing failed: the
 * original can still be downloaded and printed from the program that opens it.
 *
 * @since 2026-12-25
 */
public class HrmAttachmentNotPrintableException extends PDFGenerationException {

    /** Creates the exception with a fixed message that names no patient and no file. */
    public HrmAttachmentNotPrintableException() {
        super("HRM attachment is of a type that cannot be printed");
    }
}
