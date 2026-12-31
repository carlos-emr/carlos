/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Split off from ManageFaxesController.java.
 */
package io.github.carlos_emr.carlos.fax.admin;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.model.FaxJob;

/**
 * Changes the status of one queued fax. The fax is locked and read again first: the scheduler works on the same rows.
 *
 * @since 2026-12-31
 */
@Service
public class FaxJobPersister {

    /** What became of the wish to mark a fax as dealt with. */
    public enum Resolution { RESOLVED, NOT_FAILED, UNKNOWN_FAX }

    private final FaxJobDao faxes;

    public FaxJobPersister(FaxJobDao faxes) {
        this.faxes = faxes;
    }

    @Transactional
    public Resolution resolve(int id) {
        FaxJob fax = faxes.findForUpdate(id);
        if (fax == null) {
            return Resolution.UNKNOWN_FAX;
        }
        if (fax.getStatus() != FaxJob.STATUS.ERROR) {
            return Resolution.NOT_FAILED;
        }
        fax.setStatus(FaxJob.STATUS.RESOLVED);
        return Resolution.RESOLVED;
    }

    /**
     * Stores what the provider answered to a cancellation.
     *
     * @param text the words of the provider; {@code null} keeps those that are stored
     * @return the words that are stored now
     */
    @Transactional
    public String storeAnswer(int id, FaxJob.STATUS status, String text) {
        FaxJob fax = faxes.findForUpdate(id);
        fax.setStatus(status);
        if (text != null) {
            fax.setStatusString(text);
        }
        return fax.getStatusString();
    }
}
