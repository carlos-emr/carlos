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
package io.github.carlos_emr.carlos.prescript.web;

import java.util.Date;
import java.util.Objects;

import io.github.carlos_emr.carlos.commn.model.DrugReason;

/**
 * A new reason for a drug, as the window sends it.
 *
 * @param jsonDxSearch the code, in the field in which the user also searches for it
 */
public record DrugReasonForm(String codingSystem, String jsonDxSearch, String comments, boolean primaryReasonFlag) {

    String code() {
        return Objects.toString(jsonDxSearch, "").trim();
    }

    DrugReason toReason(int demographicNo, int drugId, String providerNo) {
        DrugReason reason = new DrugReason();
        reason.setDrugId(drugId);
        reason.setProviderNo(providerNo);
        reason.setDemographicNo(demographicNo);
        reason.setCodingSystem(codingSystem);
        reason.setCode(code());
        reason.setComments(comments);
        reason.setPrimaryReasonFlag(primaryReasonFlag);
        reason.setArchivedFlag(false);
        reason.setDateCoded(new Date());
        return reason;
    }
}
