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
 * The fields of a request to {@link MsgViewPDFController}.
 *
 * @since 2026-12-29
 */
public class MsgViewPDFForm {

    /**
     * Attachment parameter, currently not used in implementation.
     */
    private String attachment = null;

    /**
     * Index of the PDF file to retrieve from the XML structure.
     */
    private String file_id = null;

    /**
     * The message whose PDF attachments the file index refers to.
     */
    private String attId = null;

    /**
     * Sets the message the attachment belongs to.
     *
     * @param attId String the message id posted by the attachment list
     */
    public void setAttId(String attId) {
        this.attId = attId;
    }

    /**
     * Gets the message the attachment belongs to.
     *
     * @return String the message id
     */
    public String getAttId() {
        return attId;
    }

    /**
     * Sets the attachment parameter.
     * 
     * <p>Note: This parameter is not currently used in the execute method.
     * The attachment is read from the message named by {@code attId}.</p>
     * 
     * @param attachment String the attachment parameter
     */
    public void setAttachment(String attachment) {
        this.attachment = attachment;
    }

    /**
     * Gets the attachment parameter.
     * 
     * @return String the attachment parameter
     */
    public String getAttachment() {
        return attachment;
    }

    /**
     * Sets the file ID index for PDF retrieval.
     * 
     * @param file_id String the 0-based index of the PDF to retrieve
     */
    public void setFile_id(String file_id) {
        this.file_id = file_id;
    }

    /**
     * Gets the file ID index.
     * 
     * @return String the file ID index
     */
    public String getFile_id() {
        return file_id;
    }
}
