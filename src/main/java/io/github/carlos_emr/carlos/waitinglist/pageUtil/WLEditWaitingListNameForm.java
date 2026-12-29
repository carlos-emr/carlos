/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.waitinglist.pageUtil;

/**
 * The fields of a request to {@link WLEditWaitingListNameController}.
 *
 * @since 2026-12-29
 */
public class WLEditWaitingListNameForm {

    private String message = "";
    private String wlNewName;
    private String wlChangedName;
    private String selectedWL;
    private String selectedWL2;

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getWlNewName() {
        return wlNewName;
    }

    public void setWlNewName(String wlNewName) {
        this.wlNewName = wlNewName;
    }

    public String getWlChangedName() {
        return wlChangedName;
    }

    public void setWlChangedName(String wlChangedName) {
        this.wlChangedName = wlChangedName;
    }

    public String getSelectedWL() {
        return selectedWL;
    }

    public void setSelectedWL(String selectedWL) {
        this.selectedWL = selectedWL;
    }

    public String getSelectedWL2() {
        return selectedWL2;
    }

    public void setSelectedWL2(String selectedWL2) {
        this.selectedWL2 = selectedWL2;
    }
}
