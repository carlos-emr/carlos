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

package io.github.carlos_emr.carlos.messenger.config.pageUtil;

/**
 * The fields of a request to {@link MsgMessengerAdminController}.
 *
 * @since 2026-12-29
 */
public class MsgMessengerAdminForm {

    /**
     * The group number/ID being operated on (for legacy methods).
     */
    private String grpNo;

    /**
     * Array of provider IDs selected for group membership (for legacy update method).
     */
    private String[] provider;

    /**
     * Button value for update operation (compared against resource bundle).
     */
    private String update;

    /**
     * Button value for delete operation (compared against resource bundle).
     */
    private String delete;

    /**
     * Gets the update button value for form submission comparison.
     * 
     * @return The update button value, or empty string if not set
     */
    public String getUpdate() {
        return update;
    }

    /**
     * Sets the update button value from form submission.
     * 
     * @param update The button value to set
     */
    public void setUpdate(String update) {
        this.update = update;
    }

    /**
     * Gets the delete button value for form submission comparison.
     * 
     * @return The delete button value, or empty string if not set
     */
    public String getDelete() {
        return delete;
    }

    /**
     * Sets the delete button value from form submission.
     * 
     * @param delete The button value to set
     */
    public void setDelete(String delete) {
        this.delete = delete;
    }

    /**
     * Gets the array of selected provider IDs.
     * 
     * @return The provider ID array
     */
    public String[] getProvider() {
        return provider;
    }

    /**
     * Sets the array of selected provider IDs.
     * 
     * @param provider The provider ID array to set
     */
    public void setProvider(String[] provider) {
        this.provider = provider;
    }

    /**
     * Gets the array of selected provider IDs with null safety.
     * 
     * @return The provider ID array, or empty array if not set
     */
    public String[] getProviders() {
        if (this.provider == null) {
            this.provider = new String[]{};
        }
        return this.provider;
    }

    /**
     * Sets the array of selected provider IDs (alternate setter).
     * 
     * @param prov The provider ID array to set
     */
    public void setProviders(String[] prov) {
        this.provider = prov;
    }

    /**
     * Gets the group number/ID being operated on.
     * 
     * @return The group number, or empty string if not set
     */
    public String getGrpNo() {
        return grpNo;
    }

    /**
     * Sets the group number/ID to operate on.
     * 
     * @param grpNo The group number to set
     */
    public void setGrpNo(String grpNo) {
        this.grpNo = grpNo;
    }
}
