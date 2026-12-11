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
 */

package io.github.carlos_emr.carlos.billing.CA.dao;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.commn.dao.AbstractDao;

public interface BillActivityDao extends AbstractDao<BillActivity> {

    /** Ontario's shared output directory must retain original imported names. */
    boolean isImportedFilenameReserved(String filename);

    public List<BillActivity> findCurrentByMonthCodeAndGroupNo(String monthCode, String groupNo, Date updateDateTime);

    public List<BillActivity> findCurrentByDateRange(Date startDate, Date endDate);

    /**
     * The batches, other than deleted ones, whose claim file or HTML report has this exact name.
     *
     * @param filename a file name as the batch stored it (no path)
     * @return the matching batches; empty when none names the file
     */
    public List<BillActivity> findCurrentByFilename(String filename);

    /**
     * The other batches, not deleted, that the export which wrote {@code batch} wrote into the same claim file
     * (issue #7011). A BC group export writes one claim file for every provider in the group and a batch for each
     * provider, all naming that file; sending any of them uploads the whole file.
     *
     * <p>Claim file names omit the year, and an export numbers its files within the current year and skips a name
     * whose file is still on disk, so a name recurs only in a later year once the earlier file is gone. One export
     * writes all of its batches in one transaction. Batches naming the same claim file and written within
     * {@link #SAME_EXPORT_WINDOW_MILLIS} of each other are therefore one export's.</p>
     *
     * <p>A plain read, taking no lock: the caller locks each batch it returns.</p>
     *
     * @param batch a stored batch
     * @return the other batches' ids, lowest first; empty when there are none or {@code batch} names no claim file
     *         or has no time written
     */
    List<Integer> findSameExportClaimFileIds(BillActivity batch);

    /** How far apart in time two batches naming one claim file can be written and still be one export's: a day. */
    long SAME_EXPORT_WINDOW_MILLIS = 24L * 60 * 60 * 1000;
}
