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


package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The fields of a request to {@link EctConEditSpecialistsController}.
 *
 * @since 2026-12-29
 */
public class EctConEditSpecialistsForm {

    private String specId;
    private String delete;
    String specialists[];

    public String getSpecId() {
        MiscUtils.getLogger().debug("getter Specid");
        if (specId == null)
            specId = new String();
        return specId;
    }

    public void setSpecId(String str) {
        MiscUtils.getLogger().debug("setter specId");
        specId = str;
    }

    public String getDelete() {
        MiscUtils.getLogger().debug("getter delete");
        if (delete == null)
            delete = new String();
        return delete;
    }

    public void setDelete(String str) {
        MiscUtils.getLogger().debug("setter delete");
        delete = str;
    }

    public String[] getSpecialists() {
        MiscUtils.getLogger().debug("getter specialists");
        if (specialists == null)
            specialists = new String[0];
        return specialists;
    }

    public void setSpecialists(String str[]) {
        MiscUtils.getLogger().debug("setter specialists");
        specialists = str;
    }
}
