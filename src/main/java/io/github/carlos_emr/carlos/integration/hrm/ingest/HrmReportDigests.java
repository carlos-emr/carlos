/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.hrm.ingest;

/**
 * Immutable bundle of OSCAR 19-compatible deduplication MD5 digests and SHA-256 audit
 * digest computed for a validated OntarioMD HRM XML document.
 *
 * @param fullReportMd5      String 32-char lowercase hex MD5 of the full XML document without the
 *                           Message Unique ID value
 * @param transactionFreeMd5 String 32-char lowercase hex MD5 excluding {@code <TransactionInformation>}
 * @param demographicFreeMd5 String 32-char lowercase hex MD5 excluding {@code <Demographics>} and the
 *                           Message Unique ID value
 * @param payloadSha256      String 64-char lowercase hex SHA-256 of full XML document bytes
 *
 * @since 2026-12-20
 */
public record HrmReportDigests(
        String fullReportMd5,
        String transactionFreeMd5,
        String demographicFreeMd5,
        String payloadSha256) {
}
