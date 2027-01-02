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
package io.github.carlos_emr.carlos.programs.dto;

import java.io.Serializable;

import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;

/**
 * The fields that a clinical program administration form may fill in, and no others.
 *
 * @since 2026-12-13
 */
public class ClinicalProgramFormDto implements Serializable {

    private static final long serialVersionUID = 1L;

    private Integer id;
    private String name;
    private String description;
    private Integer siteId;
    private Integer capacity;
    private boolean waitlistEnabled = false;
    private boolean confidential = false;
    private boolean active = false;
    private String defaultLeadProviderNo;
    private Long version;

    /** The state of a stored program that a form shows: the second of its last change. */
    public static Long versionOf(ClinicalProgram program) {
        return program.getUpdatedAt() == null ? null : program.getUpdatedAt().getTime() / 1000;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getSiteId() {
        return siteId;
    }

    public void setSiteId(Integer siteId) {
        this.siteId = siteId;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public boolean isWaitlistEnabled() {
        return waitlistEnabled;
    }

    public void setWaitlistEnabled(boolean waitlistEnabled) {
        this.waitlistEnabled = waitlistEnabled;
    }

    public boolean isConfidential() {
        return confidential;
    }

    public void setConfidential(boolean confidential) {
        this.confidential = confidential;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getDefaultLeadProviderNo() {
        return defaultLeadProviderNo;
    }

    public void setDefaultLeadProviderNo(String defaultLeadProviderNo) {
        this.defaultLeadProviderNo = defaultLeadProviderNo;
    }

    /** @return the {@linkplain #versionOf state} that the form was filled with, or {@code null} if it does not say */
    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
