/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Split off from FaxController.java.
 */
package io.github.carlos_emr.carlos.fax.action;

import java.io.Serializable;

import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * What a staged file was made from, for which patient and by whom. The cover page sends all of this back, and only a
 * request that names exactly the same is served: nobody can fax the file of one patient in the name of another.
 *
 * @param cancelled the user dropped the fax, but its files are not all removed yet; it can only be dropped again
 * @since 2026-12-31
 */
record FaxPreviewClaim(TransactionType type, Integer number, Integer demographicNo, String providerNo,
                       boolean cancelled) implements Serializable {

    static FaxPreviewClaim of(LoggedInInfo user, TransactionType type, Integer number, Integer demographicNo) {
        return new FaxPreviewClaim(type, number, demographicNo, user.getLoggedInProviderNo(), false);
    }

    FaxPreviewClaim asCancelled() {
        return new FaxPreviewClaim(type, number, demographicNo, providerNo, true);
    }
}
