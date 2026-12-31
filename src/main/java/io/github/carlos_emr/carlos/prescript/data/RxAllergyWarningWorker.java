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


package io.github.carlos_emr.carlos.prescript.data;

import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.utility.DbConnectionFilter;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;

/**
 * @author Jay Gallagher
 */
public class RxAllergyWarningWorker extends java.util.concurrent.FutureTask<Void> {
    private final RxSessionBean sessionBean;
    private final String atcCode;

    public RxAllergyWarningWorker(RxSessionBean sessionBean, String atcCode, Allergy[] allergies) {
        super(() -> lookup(sessionBean, atcCode, allergies), null);
        this.sessionBean = sessionBean;
        this.atcCode = atcCode;
    }

    @Override
    protected void done() {
        sessionBean.removeFromWorkingAllergyWarnings(atcCode, this);
    }

    private static void lookup(RxSessionBean sessionBean, String atcCode, Allergy[] allergies) {
        try {
            if (atcCode == null || allergies == null) return;
            List<Allergy> missing = new ArrayList<>();
            Allergy[] warnings = new RxDrugData().getAllergyWarnings(atcCode, allergies, missing);
            if (warnings != null) {
                sessionBean.addMissingAllergyWarnings(atcCode, missing.toArray(Allergy[]::new));
                sessionBean.addAllergyWarnings(atcCode, warnings);
            }
        } catch (Exception e) {
            MiscUtils.getLogger().warn("Allergy warning check failed ({})", e.getClass().getSimpleName());
        } finally {
            DbConnectionFilter.releaseAllThreadDbResources();
        }
    }
}
