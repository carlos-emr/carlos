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
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Who may start a rebuild of the drug database.
 *
 * <p>A rebuild runs for half an hour, degrades drug lookups clinic-wide while it does, and can end with the dataset
 * replaced, so it needs the right to write on one of the two administration objects. The right to read opens the page of
 * the administration, which asks here whether it offers the button: a button that is then refused would be worse than
 * none.</p>
 *
 * @since 2026-12-29
 */
public final class DrugRefUpdateAccess {

    private DrugRefUpdateAccess() {
    }

    /**
     * @param rights the check of security objects
     * @param user   the signed-in user
     * @return whether the user may start a rebuild
     */
    public static boolean canStart(SecurityInfoManager rights, LoggedInInfo user) {
        return rights.hasPrivilege(user, "_admin", "w", null)
                || rights.hasPrivilege(user, "_admin.misc", "w", null);
    }
}
