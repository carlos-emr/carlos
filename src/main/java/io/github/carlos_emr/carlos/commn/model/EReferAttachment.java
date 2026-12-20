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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

/**
 * JPA entity representing a queued Ocean eReferral attachment batch for a patient.
 *
 * @since 2026-12-19
 */
@Entity
@Table(name = "erefer_attachment")
public class EReferAttachment extends AbstractModel<Integer> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "demographic_no")
    private Integer demographicNo;

    @Column(name = "created")
    private Date created;

    @Column(name = "archived")
    private boolean archived;

    @OneToMany(cascade = CascadeType.PERSIST)
    @JoinColumn(name = "erefer_attachment_id", referencedColumnName = "id")
    private List<EReferAttachmentData> attachments = new ArrayList<>();

    /**
     * Default no-argument constructor required by JPA.
     */
    public EReferAttachment() {
    }

    /**
     * Constructs a new unarchived eReferral attachment batch for the specified patient,
     * initialized with the current timestamp.
     *
     * @param demographicNo patient demographic number
     */
    public EReferAttachment(Integer demographicNo) {
        this.demographicNo = demographicNo;
        this.created = new Date();
        this.archived = false;
        this.attachments = new ArrayList<>();
    }

    @Override
    public Integer getId() {
        return id;
    }

    /**
     * Sets the surrogate primary key.
     *
     * @param id batch identifier
     */
    public void setId(Integer id) {
        this.id = id;
    }

    /**
     * Returns the owning patient demographic number.
     *
     * @return patient demographic number
     */
    public Integer getDemographicNo() {
        return demographicNo;
    }

    /**
     * Sets the owning patient demographic number.
     *
     * @param demographicNo patient demographic number
     */
    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    /**
     * Returns the batch creation timestamp.
     *
     * @return creation timestamp
     */
    public Date getCreated() {
        return created;
    }

    /**
     * Sets the batch creation timestamp.
     *
     * @param created creation timestamp
     */
    public void setCreated(Date created) {
        this.created = created;
    }

    /**
     * Returns whether this attachment batch has been archived/consumed.
     *
     * @return {@code true} if archived
     */
    public boolean isArchived() {
        return archived;
    }

    /**
     * Marks this attachment batch as archived or active.
     *
     * @param archived {@code true} to mark archived
     */
    public void setArchived(boolean archived) {
        this.archived = archived;
    }

    /**
     * Returns the queued attachment items associated with this batch.
     *
     * @return attachment data list
     */
    public List<EReferAttachmentData> getAttachments() {
        return attachments;
    }

    /**
     * Replaces the queued attachment items associated with this batch.
     *
     * @param attachments attachment data list
     */
    public void setAttachments(List<EReferAttachmentData> attachments) {
        this.attachments = attachments;
    }
}
