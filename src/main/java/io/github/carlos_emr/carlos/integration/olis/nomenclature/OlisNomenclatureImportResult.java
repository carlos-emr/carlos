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
package io.github.carlos_emr.carlos.integration.olis.nomenclature;

/**
 * Immutable summary returned after importing an operator-uploaded Ontario Health OLIS nomenclature
 * TSV/CSV file.
 *
 * @param tableType           String {@code REQUEST} or {@code RESULT}
 * @param nomenclatureVersion String operator-supplied or detected nomenclature version tag
 * @param contentSha256       String 64-character lowercase SHA-256 digest of uploaded bytes
 * @param rowsProcessed       int total non-header data rows read
 * @param rowsUpserted        int rows inserted or updated idempotently
 * @param rowsSkipped         int blank or malformed rows skipped
 * @since 2026-12-20
 */
public record OlisNomenclatureImportResult(
        String tableType,
        String nomenclatureVersion,
        String contentSha256,
        int rowsProcessed,
        int rowsUpserted,
        int rowsSkipped) {
}
