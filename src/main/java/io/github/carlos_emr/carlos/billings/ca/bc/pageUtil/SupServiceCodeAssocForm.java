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

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

/**
 * The fields of a request to {@link SupServiceCodeAssocController}.
 *
 * @since 2026-12-29
 */
public class SupServiceCodeAssocForm {

    /** Action mode constant for edit/create operation */
    public static final String MODE_EDIT = "edit";

    /** Action mode constant for delete operation */
    public static final String MODE_DELETE = "delete";

    /** Action mode constant for view/list operation (default) */
    public static final String MODE_VIEW = "view";

    /** Current operation mode, defaults to view */
    private String actionMode = MODE_VIEW;

    /** Primary billing service code for the association */
    private String primaryCode;

    /** Secondary/supplementary billing service code for the association */
    private String secondaryCode;

    /** Association ID for delete operations */
    private String id;

    public String getActionMode() {
        return actionMode;
    }

    public void setActionMode(String actionMode) {
        this.actionMode = actionMode;
    }

    public void setSecondaryCode(String secondaryCode) {
        this.secondaryCode = secondaryCode;
    }

    public void setPrimaryCode(String primaryCode) {
        this.primaryCode = primaryCode;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getPrimaryCode() {
        return primaryCode;
    }

    public String getSecondaryCode() {
        return secondaryCode;
    }

    public String getId() {
        return id;
    }
}
