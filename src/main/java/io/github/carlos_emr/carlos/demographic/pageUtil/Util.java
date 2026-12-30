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
 * Util.java
 *
 * Created on March 7, 2009, 7:51 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * Language and roster choices for the demographic pages and partial dates for clinical notes.
 *
 * @author Ronnie
 */
public class Util {
    static public SpokenLangProperties spokenLangProperties = SpokenLangProperties.getInstance();
    static public RosterTermReasonProperties rosterTermReasonProperties = RosterTermReasonProperties.getInstance();

    static public String readPartialDate(CaseManagementNoteExt cme) {
        String type = cme.getValue();
        String val = null;

        if (StringUtils.filled(type)) {
            if (type.equals(PartialDate.YEARONLY))
                val = UtilDateUtilities.DateToString(cme.getDateValue(), "yyyy");
            else if (type.equals(PartialDate.YEARMONTH))
                val = UtilDateUtilities.DateToString(cme.getDateValue(), "yyyy-MM");
            else val = UtilDateUtilities.DateToString(cme.getDateValue(), "yyyy-MM-dd");
        } else {
            val = UtilDateUtilities.DateToString(cme.getDateValue(), "yyyy-MM-dd");
        }
        return val;
    }
}
