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


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

/**
 * The fields of a request to {@link EctEditMeasurementGroupController}.
 *
 * @since 2026-12-29
 */
public class EctEditMeasurementGroupForm {

    private String[] selectedAddTypes;
    private String[] selectedDeleteTypes;
    private String forward;
    private String groupName;

    public String[] getSelectedAddTypes() {
        return selectedAddTypes;
    }

    public void setSelectedAddTypes(String[] selectedAddTypes) {
        this.selectedAddTypes = selectedAddTypes;
    }

    public String[] getSelectedDeleteTypes() {
        return selectedDeleteTypes;
    }

    public void setSelectedDeleteTypes(String[] selectedDeleteTypes) {
        this.selectedDeleteTypes = selectedDeleteTypes;
    }

    public String getForward() {
        return forward;
    }

    public void setForward(String forward) {
        this.forward = forward;
    }

    public String getGroupName() {
        return groupName;
    }

    public void setGroupName(String groupName) {
        this.groupName = groupName;
    }
}
