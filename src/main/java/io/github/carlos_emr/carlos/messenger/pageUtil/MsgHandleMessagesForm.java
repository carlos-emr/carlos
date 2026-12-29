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
 * The fields of a request to {@link MsgHandleMessagesController}.
 *
 * @since 2026-12-29
 */
public class MsgHandleMessagesForm {

    /**
     * Reply action flag.
     */
    private String reply;

    /**
     * Reply all action flag.
     */
    private String replyAll;

    /**
     * Delete action flag.
     */
    private String delete;

    /**
     * Forward action flag.
     */
    private String forward;

    /**
     * Message ID to operate on.
     */
    private String messageNo;

    /**
     * Associated demographic number.
     */
    private String demographic_no;

    /**
     * Gets the forward action flag.
     * 
     * @return String the forward flag, empty string if null
     */
    public String getForward() {
        return forward;
    }

    /**
     * Sets the forward action flag.
     * 
     * @param str String the forward flag value
     */
    public void setForward(String str) {
        this.forward = str;
    }

    /**
     * Sets the message number to operate on.
     * 
     * @param messageNo String the message ID
     */
    public void setMessageNo(String messageNo) {
        this.messageNo = messageNo;
    }

    /**
     * Gets the message number.
     * 
     * @return String the message ID, empty string if null
     */
    public String getMessageNo() {
        return messageNo;
    }

    /**
     * Sets the reply action flag.
     * 
     * <p>Clears other action flags to ensure only one operation is performed.</p>
     * 
     * @param reply String the reply flag value
     */
    public void setReply(String reply) {
        this.reply = reply;
        this.replyAll = "";
        this.delete = "";
    }

    /**
     * Gets the reply action flag.
     * 
     * @return String the reply flag, empty string if null
     */
    public String getReply() {
        return reply;
    }

    /**
     * Sets the reply all action flag.
     * 
     * <p>Clears other action flags to ensure only one operation is performed.</p>
     * 
     * @param replyAll String the reply all flag value
     */
    public void setReplyAll(String replyAll) {
        this.replyAll = replyAll;
        this.reply = "";
        this.delete = "";
    }

    /**
     * Gets the reply all action flag.
     * 
     * @return String the reply all flag, empty string if null
     */
    public String getReplyAll() {
        return replyAll;
    }

    /**
     * Sets the delete action flag.
     * 
     * <p>Clears other action flags to ensure only one operation is performed.</p>
     * 
     * @param delete String the delete flag value
     */
    public void setDelete(String delete) {
        this.delete = delete;
        this.reply = "";
        this.replyAll = "";
    }

    /**
     * Gets the delete action flag.
     * 
     * @return String the delete flag, empty string if null
     */
    public String getDelete() {
        return delete;
    }

    /**
     * Gets the demographic number.
     * 
     * @return String the demographic number
     */
    public String getDemographic_no() {
        return demographic_no;
    }

    /**
     * Sets the demographic number.
     * 
     * @param demographic_no String the demographic number to set
     */
    public void setDemographic_no(String demographic_no) {
        this.demographic_no = demographic_no;
    }
}
