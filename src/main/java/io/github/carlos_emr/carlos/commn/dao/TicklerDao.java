/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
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

import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.tickler.dto.TicklerListDTO;

public interface TicklerDao extends AbstractDao<Tickler> {

    /** Current stored identity under a row lock; must not auto-flush an edited incoming entity. */
    default List<Integer> lockPatientForUpdate(Integer id) {
        throw new UnsupportedOperationException("Tickler patient locking is not implemented");
    }

    /**
     * Locks the tickler row and returns the tickler as currently committed. The row is read with
     * a locking read, so the returned state is not the transaction's earlier snapshot, and it
     * cannot change again before the transaction ends. Call it before the transaction modifies
     * the tickler: an instance the persistence context already holds is read again and loses
     * unsaved changes.
     *
     * <p>The returned tickler has its comments and update history loaded. Do not follow this call
     * with {@link #find(Integer)} in the same transaction: its join fetch of the program fails for
     * a locked tickler stored with {@code program_id} 0, which names no program row.</p>
     *
     * @param id Integer tickler identifier
     * @return Tickler the locked row with comments and history loaded, or {@code null} when there is no such tickler
     * @since 2026-11-12
     */
    default Tickler findForUpdate(Integer id) {
        throw new UnsupportedOperationException("Tickler row locking is not implemented");
    }

    /**
     * Finds a Tickler by its ID.
     */
    public Tickler find(Integer id);

    /**
     * Reads only the tickler's patient identifier, without materializing demographic details.
     *
     * @param ticklerNo Integer tickler identifier
     * @return {@code List<Integer>} empty when absent, or one scalar patient identifier;
     *         an existing unassigned tickler has a single null element
     * @since 2026-10-24
     */
    public List<Integer> findDemographicNos(Integer ticklerNo);

    /**
     * Loads the tickler row under a pessimistic write lock, so that two requests changing the
     * same tickler's attachments run one after the other inside their transactions. Callers
     * must hold an active transaction. An instance the persistence context already holds is read
     * again and loses unsaved changes, as with {@link #findForUpdate(Integer)}.
     *
     * @param ticklerNo Integer tickler identifier
     * @return Tickler the locked row as currently committed, or {@code null} when there is no such tickler
     */
    public Tickler lockForAttachmentSync(Integer ticklerNo);

    /**
     * Finds active ticklers for patients based on demographic numbers and a message.
     */
    public List<Tickler> findActiveByMessageForPatients(List<Integer> demographicNos, String remString);

    /**
     * Finds active ticklers by demographic number and message.
     */
    public List<Tickler> findActiveByDemographicNoAndMessage(Integer demoNo, String message);

    public List<Tickler> findActiveByDemographicNo(Integer demoNo);

    public List<Tickler> findByTicklerNoDemo(Integer ticklerNo, Integer demoNo);

    /**
     * Finds non-deleted ticklers for the specified tickler IDs and demographic.
     * The assignee is loaded with each tickler, so callers may read it after the transaction ends.
     */
    public List<Tickler> findByTicklerNosDemo(List<Integer> ticklerNos, Integer demoNo);

    public List<Tickler> findByTicklerNoAssignedTo(Integer ticklerNo, String assignedTo, Integer demoNo);

    /**
     * Finds non-deleted ticklers for the specified tickler IDs, assignee, and demographic.
     * The assignee is loaded with each tickler, so callers may read it after the transaction ends.
     */
    public List<Tickler> findByTicklerNosAssignedTo(List<Integer> ticklerNos, String assignedTo, Integer demoNo);

    /**
     * Retrieves a list of Tickler objects based on demographic ID, assigned task, and message.
     */
    public List<Tickler> findByDemographicIdTaskAssignedToAndMessage(Integer demographicNo, String taskAssignedTo,
                                                                     String message);

    /**
     * Searches for ticklers based on demographic number and status within a date range.
     */
    public List<Tickler> search_tickler_bydemo(Integer demographicNo, String status, Date beginDate, Date endDate);

    /**
     * Searches for ticklers based on demographic number and end date.
     */
    public List<Tickler> search_tickler(Integer demographicNo, Date endDate);

    /**
     * Batch form of {@link #search_tickler} for the schedule workspace: the active ({@code status =
     * 'A'}) ticklers of several patients whose service date is on or before {@code serviceDate},
     * newest service date first within each patient (issue #7452).
     *
     * @param demographicNos patient numbers; {@code null} and non-positive entries are ignored, and
     *                       an empty collection returns an empty map without a query
     * @param serviceDate    the latest service date to include (the schedule day)
     * @return the ticklers keyed by patient number, each list in {@link #search_tickler}'s order;
     *         a patient without active ticklers is absent
     * @throws IllegalArgumentException if {@code serviceDate} is {@code null}
     */
    public java.util.Map<Integer, List<Tickler>> findActiveByDemographicNosAndDate(
            java.util.Collection<Integer> demographicNos, Date serviceDate);

    public List<Tickler> listTicklers(Integer demographicNo, Date beginDate, Date endDate);

    /**
     * Returns the count of active ticklers for the specified provider.
     */
    public int getActiveTicklerCount(String providerNo);

    /** Count due rows by patient before applying the viewer's clinic permissions. */
    List<Object[]> getDueTicklerCountsByPatient(String assignedTo);

    /**
     * Returns the count of active ticklers for a given demographic number.
     */
    public int getActiveTicklerByDemoCount(Integer demographicNo);

    public List<Tickler> getTicklers(CustomFilter filter, int offset, int limit);

    /**
     * Returns ticklers with optional relationship expansion for legacy detached callers.
     *
     * <p>{@code includeProvider} and {@code includeAssignee} add fetch joins to the list query.
     * {@code includeComments} and {@code includeUpdates} initialize those collections after the
     * paged query so list pagination does not fetch join Tickler collections.</p>
     */
    public List<Tickler> getTicklers(CustomFilter filter, int offset, int limit, boolean includeComments,
                                     boolean includeUpdates, boolean includeProvider, boolean includeAssignee);

    /**
     * Retrieves a list of tickler DTOs based on the specified filter criteria.
     */
    public List<Tickler> getTicklers(CustomFilter filter);

    /**
     * Returns the count of tickler DTOs matching the specified filter criteria.
     */
    public int getNumTicklers(CustomFilter filter);

    /**
     * Returns the count of tickler DTOs matching all filter criteria including
     * the searchTerm field. Used by the DataTables server-side endpoint to
     * return accurate {@code recordsFiltered} counts when the search box is used.
     *
     * @param filter CustomFilter the filter criteria, may include searchTerm
     * @return int count of ticklers matching all criteria
     * @since 2026-03-15
     */
    public int getNumFilteredTicklerDTOs(CustomFilter filter);

    /**
     * Returns paginated tickler data as lightweight DTOs using JPQL constructor
     * expression projection. Batch loads comments and links to avoid N+1 queries.
     *
     * @param filter CustomFilter the filter criteria
     * @param offset int the starting position for pagination
     * @param limit int the maximum number of results, or &lt;= 0 for no limit
     * @return List of TicklerListDTO matching the filter criteria
     * @since 2026-02-27
     */
    List<TicklerListDTO> getTicklerDTOs(CustomFilter filter, int offset, int limit);

    /**
     * Returns all tickler data as lightweight DTOs, limited to MAX_LIST_RETURN_SIZE.
     *
     * @param filter CustomFilter the filter criteria
     * @return List of TicklerListDTO matching the filter criteria
     * @since 2026-02-27
     */
    List<TicklerListDTO> getTicklerDTOs(CustomFilter filter);
}
