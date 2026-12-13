/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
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
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Favorite;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.RxStatus;

import java.util.Date;
import java.util.List;
import java.util.Set;


public interface RxManager {

    final class DrugNotFound extends UnsupportedOperationException {
        public DrugNotFound() { super("Prescription not found"); }
    }
    public List<Drug> getDrugs(LoggedInInfo info, int demographicNo, String status)
            throws UnsupportedOperationException;

    public List<Drug> getDrugs(LoggedInInfo info, int demographicNo, RxStatus status);

    public List<String> getCurrentSingleLineMedications(LoggedInInfo loggedInInfo, int demographicNo);

    public Drug getDrug(LoggedInInfo info, int drugId) throws UnsupportedOperationException;

    public Drug addDrug(LoggedInInfo info, Drug d);

    public Drug updateDrug(LoggedInInfo info, Drug d);

    public boolean discontinue(LoggedInInfo info, int drugId, int demographicId, String reason);

    /**
     * Commits a complete prescription or rolls back all its writes.
     * @throws PrescriptionWriteException when a write fails after creation starts
     */
    public RxManagerImpl.PrescriptionDrugs prescribe(LoggedInInfo info, List<Drug> drugs, Integer demoNo);

    public List<Drug> getHistory(Integer id, LoggedInInfo info, Integer demographicNo);

    public List<Favorite> getFavorites(String pid);

    public Boolean addFavorite(Favorite f);

    Set<String> getStoredInstructionsMatching(String str);

    /**
     * Archives a drug. This will remove the drug from the current list. The drug can still be found under the 'All' section.
     *
     * @param info          Logged-in user information.
     * @param drugId        The ID of the drug to archive.
     * @param demographicId The demographic ID.
     * @param reason        The reason for archiving the drug.
     * @return True if the drug was successfully archived, false otherwise.
     */
    boolean archiveDrug(LoggedInInfo info, int drugId, int demographicId, String reason);

    /**
     * Archives a drug that a newly written row replaces, recording the replacement's creation
     * time as the archive time. CDS renewal history links a replacement to its source only when
     * the two times fall in the same second (issue #6480), so a replacing write must not take a
     * second clock reading for the archive.
     *
     * @param replacedAt the replacement row's {@code create_date}; {@code null} archives at the
     *                   current time, as {@link #archiveDrug(LoggedInInfo, int, int, String)} does
     * @return True if the drug was successfully archived, false otherwise.
     */
    boolean archiveDrug(LoggedInInfo info, int drugId, int demographicId, String reason, Date replacedAt);

    public List<Drug> getLongTermDrugs(LoggedInInfo info, int demographicNo);


    /**
     * Utility class for returning a prescription and associated drugs.
     */
    public static class PrescriptionDrugs {
        public Prescription prescription;
        public List<Drug> drugs;

        public PrescriptionDrugs(Prescription p, List<Drug> d) {
            this.prescription = p;
            this.drugs = d;
        }

    }

    // statuses for drugs
    public static final String ALL = "all";
    public static final String CURRENT = "current";
    public static final String ARCHIVED = "archived";

}
