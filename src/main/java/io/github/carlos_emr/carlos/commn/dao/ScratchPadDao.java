/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version. 
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ScratchPad;

import java.util.Date;
import java.util.List;

/**
 * Data Access Object interface for managing ScratchPad entities.
 *
 * <p>ScratchPad provides a temporary note-taking area for healthcare providers
 * to jot down quick notes, reminders, or temporary information during clinical workflows.
 * This DAO supports operations for checking, retrieving, and managing scratch pad entries
 * with version history tracking.</p>
 *
 * @since 2022-12-16
 */
public interface ScratchPadDao extends AbstractDao<ScratchPad> {

    /** Default page size for scratchpad version history listings. */
    int DEFAULT_HISTORY_PAGE_SIZE = 50;

    /** Hard upper bound for one page of scratchpad version history listings. */
    int MAX_HISTORY_PAGE_SIZE = 200;

    /**
     * Lightweight projection of a scratchpad version carrying only its identifier and
     * timestamp without loading {@code scratch_text} LOB payloads (source #6805).
     *
     * @param id       Integer unique revision identifier
     * @param dateTime Date timestamp when the revision was created
     */
    record ScratchPadVersionSummary(Integer id, Date dateTime) { }

    /**
     * Bounded page of lightweight scratchpad version summaries with an exact {@code hasMore}
     * indicator even when requesting {@link #MAX_HISTORY_PAGE_SIZE} entries.
     *
     * @param versions List of lightweight version summaries for the requested page
     * @param hasMore  boolean true if additional older entries exist beyond this page
     */
    record ScratchPadHistoryPage(List<ScratchPadVersionSummary> versions, boolean hasMore, String historyDay) {
        public ScratchPadHistoryPage(List<ScratchPadVersionSummary> versions, boolean hasMore) {
            this(versions, hasMore, java.time.LocalDate.now().toString());
        }
    }

    /**
     * Result of an atomic save; conflicting text is never persisted.
     *
     * @param version saved or current version; null only for a conflict against empty history
     * @param conflict whether the revision differs and the requested text cannot be acknowledged
     */
    record SaveResult(ScratchPad version, boolean conflict) { }

    /**
     * Serializes saves for a provider and inserts only when expectedId still names
     * the current active version (zero for an empty history). Text is literal and
     * bounded to {@link ScratchPad#MAX_TEXT_UTF8_BYTES} UTF-8 bytes.
     *
     * @param providerNo provider that owns the scratchpad
     * @param expectedId expected current revision, or zero for empty history
     * @param text literal text to save, including an intentional empty value
     * @return saved/current version with the outcome of the revision check
     * @throws IllegalArgumentException if the revision is negative, text is null or exceeds
     *                                  {@link ScratchPad#MAX_TEXT_UTF8_BYTES} UTF-8 bytes, or provider does not exist
     */
    SaveResult saveIfCurrent(String providerNo, int expectedId, String text);

    /**
     * Checks if a provider has any non-empty scratch pad content.
     *
     * @param providerNo String the unique provider identifier
     * @return boolean true if the scratch pad contains non-empty text, false otherwise
     */
    boolean isScratchFilled(String providerNo);

    /**
     * Retrieves the most recent active scratch pad entry for a provider.
     *
     * @param providerNo String the unique provider identifier
     * @return ScratchPad the most recent active scratch pad entry, or null if none exists
     */
    ScratchPad findByProviderNo(String providerNo);

    /**
     * Retrieves a bounded, paginated page of lightweight version summaries ({@code id} and
     * {@code date_time} only, excluding {@code scratch_text}) for a provider: all active entries
     * from today plus the latest active entry per prior calendar day, ordered newest first.
     *
     * @param providerNo String the unique provider identifier
     * @param offset     int zero-based starting offset (negative values treated as 0)
     * @param limit      int maximum summaries to return (clamped to {@code [1, MAX_HISTORY_PAGE_SIZE]})
     * @return List&lt;ScratchPadVersionSummary&gt; lightweight id/date summaries ordered descending
     */
    List<ScratchPadVersionSummary> findDateSummariesByProviderNo(String providerNo, int offset, int limit);

    /**
     * Retrieves one bounded page of lightweight version summaries together with an exact
     * {@code hasMore} flag, including when {@code limit == MAX_HISTORY_PAGE_SIZE}.
     *
     * @param providerNo String the unique provider identifier
     * @param offset     int zero-based starting offset (negative values treated as 0)
     * @param limit      int requested page size (clamped to {@code [1, MAX_HISTORY_PAGE_SIZE]})
     * @return ScratchPadHistoryPage bounded summaries and continuation flag
     */
    ScratchPadHistoryPage findDateSummaryPageByProviderNo(String providerNo, int offset, int limit);

    /** Uses the offset only if the history still uses the same calendar day. */
    ScratchPadHistoryPage findDateSummaryPageByProviderNo(String providerNo, int offset, int limit, String historyDay);

    /**
     * Retrieves lightweight historical scratch pad version stubs ({@code id} and {@code dateTime}
     * populated, {@code text} not loaded) bounded to {@link #MAX_HISTORY_PAGE_SIZE}.
     *
     * @param providerNo String the unique provider identifier
     * @return List&lt;ScratchPad&gt; list of lightweight scratch pad stubs, ordered by date descending
     */
    List<ScratchPad> findAllDatesByProviderNo(String providerNo);
}
