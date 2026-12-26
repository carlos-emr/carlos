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

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;

public interface GroupNoteDao extends AbstractDao<GroupNoteLink> {

    /** Hold the exact source revision until its surrounding group transaction completes. */
    boolean lockNoteForGroupUpdate(Integer noteId);

    public List<GroupNoteLink> findLinksByDemographic(Integer demographicNo);

    public List<GroupNoteLink> findLinksByNoteId(Integer noteId);

    /**
     * Active links of a note on any of its revisions, for its author to see and withdraw. Every save of a note
     * stores a new revision and leaves the links on the revision that was open when the group was chosen, so a
     * lookup by the open revision alone misses them. A patient linked on two revisions is returned twice.
     *
     * <p>This never widens what a recipient reads: a link still shows its own revision only.</p>
     *
     * @param noteId any revision of the note
     * @return the links, oldest first
     */
    List<GroupNoteLink> findLinksOfEveryRevision(Integer noteId);

    /**
     * Withdraws one link if it is still active, inside the caller's transaction.
     *
     * @param linkId the link's id
     * @return {@code false} when another request withdrew it first
     */
    boolean retireLink(Integer linkId);

    public int getNumberOfLinksByNoteId(Integer noteId);
}
