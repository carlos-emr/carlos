/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.model;

import java.io.Serializable;
import java.util.Objects;

/**
 * Composite identifier class for {@link EReferAttachmentData}.
 *
 * @since 2026-12-19
 */
public class EReferAttachmentDataCompositeKey implements Serializable {

    private static final long serialVersionUID = 1L;

    private EReferAttachment eReferAttachment;
    private Integer labId;
    private String labType;

    /**
     * Default no-argument constructor required by JPA.
     */
    public EReferAttachmentDataCompositeKey() {
    }

    /**
     * Constructs a composite key matching the three {@code @Id} properties of {@link EReferAttachmentData}.
     *
     * @param eReferAttachment parent attachment batch
     * @param labId attachment record identifier
     * @param labType attachment type code
     */
    public EReferAttachmentDataCompositeKey(EReferAttachment eReferAttachment, Integer labId, String labType) {
        this.eReferAttachment = eReferAttachment;
        this.labId = labId;
        this.labType = labType;
    }

    /**
     * Returns the parent attachment batch.
     *
     * @return parent attachment batch
     */
    public EReferAttachment getEReferAttachment() {
        return eReferAttachment;
    }

    /**
     * Sets the parent attachment batch.
     *
     * @param eReferAttachment parent attachment batch
     */
    public void setEReferAttachment(EReferAttachment eReferAttachment) {
        this.eReferAttachment = eReferAttachment;
    }

    /**
     * Returns the attachment record identifier.
     *
     * @return record identifier
     */
    public Integer getLabId() {
        return labId;
    }

    /**
     * Sets the attachment record identifier.
     *
     * @param labId record identifier
     */
    public void setLabId(Integer labId) {
        this.labId = labId;
    }

    /**
     * Returns the attachment type code.
     *
     * @return type code
     */
    public String getLabType() {
        return labType;
    }

    /**
     * Sets the attachment type code.
     *
     * @param labType type code
     */
    public void setLabType(String labType) {
        this.labType = labType;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof EReferAttachmentDataCompositeKey other)) {
            return false;
        }
        return Objects.equals(eReferAttachment, other.eReferAttachment)
                && Objects.equals(labId, other.labId)
                && Objects.equals(labType, other.labType);
    }

    @Override
    public int hashCode() {
        return Objects.hash(eReferAttachment, labId, labType);
    }
}
