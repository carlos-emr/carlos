/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

/**
 * The fields of a request to {@link NoteBrowserDocumentRefileController}.
 *
 * @since 2026-12-29
 */
public class NoteBrowserDocumentRefileForm extends AbstractNoteBrowserDocumentMutationForm {

    private String refileDocumentNo;
    private String queueId;

    public String getRefileDocumentNo() { return refileDocumentNo; }

    public void setRefileDocumentNo(String v) { this.refileDocumentNo = v; }

    public String getQueueId() { return queueId; }

    public void setQueueId(String v) { this.queueId = v; }
}
