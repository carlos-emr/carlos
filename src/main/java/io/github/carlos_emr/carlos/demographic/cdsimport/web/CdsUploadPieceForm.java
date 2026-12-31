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
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

/**
 * What the query of a piece says about the body.
 *
 * @param operation String the word the firewall asks for, always {@code chunk}
 * @param uploadId String the upload the piece belongs to
 * @param offset Long the place of its first byte in the file
 * @param bytes Integer its length
 * @param sha256 String its digest
 * @since 2026-12-31
 */
public record CdsUploadPieceForm(String operation, String uploadId, Long offset, Integer bytes, String sha256) {
    public CdsUploadPieceForm {
        offset = offset == null ? 0L : offset;
        bytes = bytes == null ? 0 : bytes;
    }
}
