/**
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
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.WorkFlow;

public interface WorkFlowDao extends AbstractDao<WorkFlow> {
    /**
     * Reads one workflow as it is in the database now and locks it until the transaction of the caller ends, so that what
     * the caller finds out about it is still true when its own entries are committed.
     *
     * @param id Integer workflow identifier
     * @return WorkFlow the locked workflow, or null when there is none
     */
    WorkFlow findFreshForUpdate(Integer id);

    /**
     * Finds the latest RH form bound to this patient and pregnancy, ordered by edit date then ID.
     * @param demographicNo int patient identifier
     * @param workflowId int pregnancy workflow identifier
     * @return Integer latest form ID, or null when none exists
     */
    Integer findLatestRhFormId(int demographicNo, int workflowId);

    /**
     * Reads the committed state and keeps it from changing until the transaction of the caller ends.
     *
     * @param workflowId int workflow identifier
     * @return WorkFlow the locked workflow, or null when it does not exist
     */
    WorkFlow findForUpdate(int workflowId);

    List<WorkFlow> findByWorkflowType(String type);

    List<WorkFlow> findActiveByWorkflowType(String type);

    List<WorkFlow> findActiveByWorkflowTypeAndDemographicNo(String type, String demographicNo);

    /**
     * Finds every workflow of a patient that is not closed. Unlike {@link #findActiveByWorkflowTypeAndDemographicNo}, it also
     * finds one without a state: the column can be empty, and nobody has closed such a workflow either.
     *
     * @param type String type of the workflow
     * @param demographicNo String patient identifier
     * @return List of the workflows, empty when there is none
     */
    List<WorkFlow> findOpen(String type, String demographicNo);
}
