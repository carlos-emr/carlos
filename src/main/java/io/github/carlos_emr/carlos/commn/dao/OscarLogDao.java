/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.OscarLog;

public interface OscarLogDao extends AbstractDao<OscarLog> {

    /**
     * A row failed inside the transactional method, before commit was attempted.
     * Other exceptions from the transaction proxy may follow a successful commit.
     */
    final class BatchInsertException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        BatchInsertException(RuntimeException cause) {
            super("Audit batch insert failed before commit", cause);
        }
    }

    /**
     * Inserts an audit entry in a transaction of its own, which commits before this method returns.
     *
     * <p>Unlike {@link #persist}, which joins a transaction the caller has open, the entry does not
     * depend on that transaction: it is kept when the caller's transaction rolls back, and it is not
     * written on the caller's connection, which may be read-only. A failure here rolls back only the
     * entry and leaves the caller's transaction usable. Use it for an audit record that must survive
     * the failure it reports; use {@link #persist} where the record and the audited change must
     * commit or roll back together.</p>
     *
     * @param oscarLog the entry to insert
     * @since 2026-11-12
     */
    void persistInNewTransaction(OscarLog oscarLog);

    /**
     * Persists a batch of audit entries in the caller's transaction, collapsing N DAO round-trips
     * into a single unit of work.
     *
     * @param oscarLogs List&lt;OscarLog&gt; the entries to persist
     * @since 2026-12-25
     */
    void persistBatch(List<OscarLog> oscarLogs);

    /**
     * Persists a batch of audit entries in a single {@code REQUIRES_NEW} transaction, collapsing N
     * independent connection checkouts and commit fsyncs into one (preserving #6995 read-only
     * transaction safety).
     *
     * @param oscarLogs List&lt;OscarLog&gt; the entries to persist
     * @since 2026-12-25
     */
    void persistBatchInNewTransaction(List<OscarLog> oscarLogs);

    public List<OscarLog> findByDemographicId(Integer demographicId);

    public List<OscarLog> findByProviderNo(String providerNo);

    public boolean hasRead(String providerNo, String content, String contentId);

    /**
     * {@link #hasRead} for many items at once: which of {@code contentIds} the provider has a read
     * entry for. One query per {@value OscarLogDaoImpl#READ_BATCH} ids, instead of one per item.
     *
     * @param providerNo the provider
     * @param content    the content type, such as {@code lab} or {@code hrm}
     * @param contentIds the items; {@code null} ids are ignored
     * @return the ids, of those given, that have a read entry; never {@code null}
     */
    public java.util.Set<String> findReadContentIds(String providerNo, String content, java.util.Collection<String> contentIds);

    public List<OscarLog> findByActionAndData(String action, String data);

    public List<OscarLog> findByAction(String action, int start, int length, String orderBy, String orderByDirection);

    public List<Integer> getDemographicIdsOpenedSinceTime(Date value);

    /**
     * Lists existing, unmerged patients accessed by the provider, newest access first.
     * Repeated accesses are grouped by patient; equal latest timestamps are ordered
     * by demographic ID. Missing patients, soft-deleted (DE) patients and active
     * merge-source records are excluded before pagination without changing their
     * retained audit history. Existing patients with a NULL status remain eligible.
     *
     * @param providerNo provider whose access history is selected
     * @param startPosition zero-based offset into the filtered patient list
     * @param itemsToReturn maximum number of patients to return
     * @return ordered patient identifiers after applying the offset and limit
     * @throws IllegalArgumentException if the offset/limit is negative or the limit exceeds the configured maximum
     */
    public List<Integer> getRecentDemographicsAccessedByProvider(String providerNo, int startPosition,
                                                                 int itemsToReturn);

    /** Request-scoped patient exclusions are applied before the recent-patient page limit. */
    List<Integer> getRecentDemographicsAccessedByProvider(String providerNo, int startPosition,
            int itemsToReturn, java.util.Set<Integer> deniedPatients);

    public List<Object[]> getRecentDemographicsViewedByProvider(String providerNo, int startPosition,
                                                                int itemsToReturn);

    public List<Object[]> getRecentDemographicsViewedByProviderAfterDateIncluded(String providerNo, Date date,
                                                                                 int startPosition, int itemsToReturn);

    /**
     * Finds audit log entries for the admin log report using the supplied filters.
     *
     * <p>The query is executed as native SQL with a {@code FORCE INDEX (datetime)} hint against
     * the {@code log} table's composite {@code datetime(dateTime, provider_no)} index. The hint
     * is preserved from the original JDBC implementation because, on large production audit
     * logs, the optimizer can otherwise choose {@code provider_noIndex} and sort, which is
     * significantly slower for narrow date ranges.</p>
     *
     * <p>When {@code providerNo} is non-null the caller is responsible for verifying it is
     * within {@code siteProviderNos}; in that case the site-allowed IN clause is omitted to
     * keep the plan simple.</p>
     *
     * @param startDate Date inclusive lower bound for the log timestamp
     * @param endDateExclusive Date exclusive upper bound, normally midnight after the selected end date
     * @param content String {@code %} or {@code null} for every entry, including the many that store no content;
     *                any other value is a SQL LIKE pattern, so {@code admin} and {@code login} are exact matches
     * @param providerNo String specific provider number to filter by, or {@code null} for all providers
     * @param siteProviderNos List<String> provider numbers allowed by site-access privacy, or {@code null} when unrestricted;
     *                        an empty list short-circuits to an empty result (fail-closed for site-restricted users)
     * @return List<OscarLog> matching log entries ordered by newest first
     */
    public List<OscarLog> findForReport(Date startDate, Date endDateExclusive, String content, String providerNo,
                                        List<String> siteProviderNos);

}
