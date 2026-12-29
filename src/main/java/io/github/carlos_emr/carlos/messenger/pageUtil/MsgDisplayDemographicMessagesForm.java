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


package io.github.carlos_emr.carlos.messenger.pageUtil;

/**
 * The fields of a request to {@link MsgDisplayDemographicMessagesController}.
 *
 * @since 2026-12-29
 */
public class MsgDisplayDemographicMessagesForm {

    /**
     * Array of message IDs to be unlinked from the demographic.
     * Populated from form submission when user selects messages to unlink.
     */
    private String[] messageNo;

    /**
     * Gets the array of message IDs selected for unlinking.
     * 
     * <p>This method ensures that a non-null array is always returned,
     * initializing an empty array if messageNo is null to prevent
     * NullPointerExceptions in calling code.</p>
     *
     * @return String[] array of message IDs to unlink, never null
     */
    public String[] getMessageNo() {
        return messageNo;
    }

    /**
     * Sets the array of message IDs to be unlinked from the demographic.
     * 
     * <p>This method is called by the Struts framework when processing
     * form submissions containing selected messages for unlinking.</p>
     *
     * @param mess String[] array of message IDs selected for unlinking
     */
    public void setMessageNo(String[] mess) {
        this.messageNo = mess;
    }
}
