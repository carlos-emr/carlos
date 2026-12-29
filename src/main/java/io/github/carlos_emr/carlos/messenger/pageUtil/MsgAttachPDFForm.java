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

import io.github.carlos_emr.carlos.messenger.pageUtil.MsgPdfAttachmentResolver.Item;

/**
 * The fields of a request to {@link MsgAttachPDFController}.
 *
 * @since 2026-12-29
 */
public class MsgAttachPDFForm {

    private String demographicNoParam;
    private String attachmentKey;
    private String[] items;
    private String previewItem;
    private boolean isPreview = false;

    public String getDemographic_no() {
        return demographicNoParam;
    }

    /** @param demographicNo the patient whose chart items are rendered */
    public void setDemographic_no(String demographicNo) {
        this.demographicNoParam = demographicNo;
    }

    public String getAttachmentKey() {
        return attachmentKey;
    }

    /** @param attachmentKey the key of the compose window the PDFs are attached to */
    public void setAttachmentKey(String attachmentKey) {
        this.attachmentKey = attachmentKey;
    }

    public String[] getItem() {
        return items == null ? null : items.clone();
    }

    /** @param items keys of the ticked items ({@link Item#key()}) to attach */
    public void setItem(String[] items) {
        this.items = items == null ? null : items.clone();
    }

    public String getPreviewItem() {
        return previewItem;
    }

    /** @param previewItem key of the single item to preview */
    public void setPreviewItem(String previewItem) {
        this.previewItem = previewItem;
    }

    public boolean isPreview() {
        return isPreview;
    }

    /** @param preview {@code true} to stream one item back instead of attaching */
    public void setIsPreview(boolean preview) {
        isPreview = preview;
    }

    public String[] getItems() {
        return items;
    }
}
