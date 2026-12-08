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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;
import java.util.Date;

import io.github.carlos_emr.carlos.commn.model.Dashboard;

public interface DashboardDao extends AbstractDao<Dashboard> {
    List<Dashboard> getActiveDashboards();

    List<Dashboard> getDashboardsByStatus(boolean status);

    List<Dashboard> getDashboards();

    /**
     * Updates metadata without a revision check while preserving concurrent status changes.
     *
     * @param id int identifier of the dashboard to update
     * @param name String dashboard display name
     * @param description String dashboard description
     * @param edited Date timestamp of the metadata edit
     * @return boolean true when the unlocked row already matches or was updated; false when locked or missing
     */
    boolean updateMetadata(int id, String name, String description, Date edited);

    /**
     * Updates metadata when the revision is current or the requested values already hold.
     *
     * @param id identifier of the dashboard to update
     * @param name dashboard display name
     * @param description dashboard description
     * @param edited timestamp of the metadata edit
     * @param revision the displayed administration revision, or null to skip the revision check
     * @return true if the unlocked row matches or was updated, false if missing, locked or stale
     */
    boolean updateMetadata(int id, String name, String description, Date edited, String revision);

    /**
     * Updates status and edit time without a revision check while preserving concurrent metadata edits.
     *
     * @param id int identifier of the dashboard to update
     * @param active boolean desired active state
     * @param edited Date timestamp of the status change
     * @return boolean true when the unlocked row already matches or was updated; false when locked or missing
     */
    boolean updateActive(int id, boolean active, Date edited);

    /**
     * Updates status when the revision is current or the requested status already holds.
     *
     * @param id identifier of the dashboard to update
     * @param active requested active state
     * @param edited timestamp of the status change
     * @param revision the displayed administration revision, or null to skip the revision check
     * @return true if the unlocked row matches or was updated, false if missing, locked or stale
     */
    boolean updateActive(int id, boolean active, Date edited, String revision);
}
