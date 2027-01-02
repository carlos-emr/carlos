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

/*
 * EctWindowSizes.java
 *
 * Created on April 2, 2004, 2:47 PM
 */

package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.Properties;

import io.github.carlos_emr.carlos.commn.dao.EncounterWindowDao;
import io.github.carlos_emr.carlos.commn.model.EncounterWindow;

/**
 * Resolves saved encounter window layout dimensions for a provider.
 */
public class EctWindowSizes {

    /**
     * Creates a new instance of EctWindowSizes
     */
    public EctWindowSizes() {
    }

    /**
     * Returns the saved encounter window sizes for the provider, or legacy defaults if none exist.
     *
     * @param dao EncounterWindowDao used to look up the provider's saved window sizes
     * @param provNo String the provider number
     * @return Properties containing rowOneSize, rowTwoSize, rowThreeSize, and presBoxSize
     */
    public static Properties getWindowSizes(EncounterWindowDao dao, String provNo) {
        Properties props = new Properties();

        EncounterWindow ectWindow = dao.findByProvider(provNo);

        if (ectWindow == null) {
            props.setProperty("rowOneSize", "60");
            props.setProperty("rowTwoSize", "60");
            props.setProperty("rowThreeSize", "378");
            props.setProperty("presBoxSize", "30");
        } else {
            props.setProperty("rowOneSize", "" + ectWindow.getRowOneSize());
            props.setProperty("rowTwoSize", "" + ectWindow.getRowTwoSize());
            props.setProperty("rowThreeSize", "" + ectWindow.getRowThreeSize());
            props.setProperty("presBoxSize", "" + ectWindow.getPresBoxSize());
        }

        return props;
    }
}
