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
 */


package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;

import java.util.Map;

/**
 * The cards of a save with the fields that the page has sent, checked and not applied yet.
 *
 * @param draftInstructions the directions of each staged card as the prescriber edits them, without the text that the
 *                          printed prescription adds
 * @param checkedCards      for each staged card the copy with the submitted fields
 * @since 2026-12-31
 */
record RxSubmittedCards(Map<Prescription, String> draftInstructions, Map<Prescription, Prescription> checkedCards) {

    /** Gives the staged cards the submitted fields. */
    void apply() {
        checkedCards.forEach((staged, checked) -> checked.copyDraftFieldsTo(staged));
    }

    /**
     * After a save that failed. A rollback does not restore the objects of the session. The directions stay as the
     * prescriber edits them, so that quantity and repeats are not written into them a second time.
     */
    void restoreDirections() {
        draftInstructions.forEach(Prescription::setSpecial);
    }
}
