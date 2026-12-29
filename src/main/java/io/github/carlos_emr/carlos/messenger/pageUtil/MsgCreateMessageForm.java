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
 * The fields of a request to {@link MsgCreateMessageController}.
 *
 * @since 2026-12-29
 */
public class MsgCreateMessageForm {

    private String[] provider = new String[0];
    private String message;
    private String subject;
    private String demographic_no;
    private String attachmentKey;

    /** @return the key of the compose window this message was written in */
    public String getAttachmentKey() {
        return attachmentKey;
    }

    /** @param attachmentKey the key of the compose window this message was written in */
    public void setAttachmentKey(String attachmentKey) {
        this.attachmentKey = attachmentKey;
    }

    /** @return String[] array of recipient provider numbers */
    public String[] getProvider() {
        return provider;
    }

    /** @param provider String[] array of recipient provider numbers */
    public void setProvider(String[] provider) {
        this.provider = provider;
    }

    /** @return String the message body content (may contain HTML/Markdown) */
    public String getMessage() {
        return message;
    }

    /** @param message String the message body content */
    public void setMessage(String message) {
        this.message = message;
    }

    /** @return String the message subject line */
    public String getSubject() {
        return subject;
    }

    /** @param subject String the message subject line */
    public void setSubject(String subject) {
        this.subject = subject;
    }

    /** @return String the demographic number to associate with this message, or null */
    public String getDemographic_no() {
        return demographic_no;
    }

    /** @param demographic_no String the demographic number to associate with this message */
    public void setDemographic_no(String demographic_no) {
        this.demographic_no = demographic_no;
    }
}
