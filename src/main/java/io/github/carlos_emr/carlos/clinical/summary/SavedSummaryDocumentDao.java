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
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.util.Optional;

/**
 * What a saved summary needs to know about its document: that it is still a live patient document, which patient it
 * belongs to now, the SHA-256 of its original bytes now, and that patient's notice language. A system read with no
 * user: callers authorize the summary themselves.
 *
 * @since 2026-12-03
 */
public interface SavedSummaryDocumentDao {
    /**
     * The document as it is now.
     *
     * @param noticeLanguage the patient's notice language
     *     ({@link DocumentSummaryReviewBinding#noticeLanguage(String, String)} of the official and spoken languages)
     */
    record Current(int demographicNo, String originalSha256, String noticeLanguage) { }

    /**
     * Reads the document without a lock, to build the key a summary will be saved under.
     *
     * @return empty when the document is gone, deleted, not one patient's document, or its bytes cannot be read
     */
    Optional<Current> read(int documentNo);

    /** {@link #read}, holding the document's row until the transaction ends (inside the saving transaction). */
    Optional<Current> lockAndRead(int documentNo);

    /** @return the patient the live document belongs to now, without reading the file; empty as for {@link #read} */
    Optional<Integer> currentOwner(int documentNo);
}
