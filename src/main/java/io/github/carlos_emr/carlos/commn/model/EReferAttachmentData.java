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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * JPA entity representing a single document, lab, eForm, or HRM item queued within an
 * {@link EReferAttachment} batch.
 *
 * @since 2026-12-19
 */
@Entity
@Table(name = "erefer_attachment_data")
@IdClass(EReferAttachmentDataCompositeKey.class)
public class EReferAttachmentData extends AbstractModel<EReferAttachmentDataCompositeKey> {

    private static final long serialVersionUID = 1L;

    @Id
    @ManyToOne
    @JoinColumn(name = "erefer_attachment_id", referencedColumnName = "id")
    private EReferAttachment eReferAttachment;

    @Id
    @Column(name = "lab_id")
    private Integer labId;

    @Id
    @Column(name = "lab_type")
    private String labType;

    /**
     * Default no-argument constructor required by JPA.
     */
    public EReferAttachmentData() {
    }

    /**
     * Constructs a queued attachment item linking a clinical record to a parent batch.
     *
     * @param eReferAttachment parent attachment batch
     * @param labId document, lab, eForm, or HRM identifier
     * @param labType single-letter attachment type code ({@code D}, {@code L}, {@code E}, {@code H})
     */
    public EReferAttachmentData(EReferAttachment eReferAttachment, Integer labId, String labType) {
        this.eReferAttachment = eReferAttachment;
        this.labId = labId;
        this.labType = labType;
    }

    @Override
    public EReferAttachmentDataCompositeKey getId() {
        return new EReferAttachmentDataCompositeKey(eReferAttachment, labId, labType);
    }

    /**
     * Returns the parent {@link EReferAttachment} batch.
     *
     * @return parent attachment batch
     */
    public EReferAttachment getEReferAttachment() {
        return eReferAttachment;
    }

    /**
     * Sets the parent {@link EReferAttachment} batch.
     *
     * @param eReferAttachment parent attachment batch
     */
    public void setEReferAttachment(EReferAttachment eReferAttachment) {
        this.eReferAttachment = eReferAttachment;
    }

    /**
     * Returns the queued attachment record identifier.
     *
     * @return record identifier
     */
    public Integer getLabId() {
        return labId;
    }

    /**
     * Sets the queued attachment record identifier.
     *
     * @param labId record identifier
     */
    public void setLabId(Integer labId) {
        this.labId = labId;
    }

    /**
     * Returns the queued attachment type code.
     *
     * @return type code
     */
    public String getLabType() {
        return labType;
    }

    /**
     * Sets the queued attachment type code.
     *
     * @param labType type code
     */
    public void setLabType(String labType) {
        this.labType = labType;
    }
}
