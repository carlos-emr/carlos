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
 */
package io.github.carlos_emr.carlos.commn.dto;

import io.github.carlos_emr.carlos.commn.model.FacilityMessage;
import java.io.Serial;
import java.io.Serializable;

/**
 * Flat form-binding DTO for {@code OrganizationMessage2Action}, exposing only
 * allowlisted request fields instead of binding directly to the {@link FacilityMessage}
 * JPA entity.
 *
 * @since 2026-12-06
 */
public class FacilityMessageFormDto implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Integer id;
    private String message;
    private String expiry_day;
    private String expiry_hour;
    private String expiry_minute;
    private Integer facilityId;
    private Integer programId;

    /**
     * Populates a DTO from an existing {@link FacilityMessage} entity for form display.
     *
     * @param entity FacilityMessage the source entity, or {@code null}
     * @return FacilityMessageFormDto populated DTO (never {@code null})
     */
    public static FacilityMessageFormDto from(FacilityMessage entity) {
        FacilityMessageFormDto dto = new FacilityMessageFormDto();
        if (entity != null) {
            dto.setId(entity.getId());
            dto.setMessage(entity.getMessage());
            if (entity.getExpiryDate() != null) {
                dto.setExpiry_day(entity.getExpiry_day());
                dto.setExpiry_hour(entity.getExpiry_hour());
                dto.setExpiry_minute(entity.getExpiry_minute());
            }
            dto.setFacilityId(entity.getFacilityId());
            dto.setProgramId(entity.getProgramId());
        }
        return dto;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getExpiry_day() {
        return expiry_day;
    }

    public void setExpiry_day(String expiry_day) {
        this.expiry_day = expiry_day;
    }

    public String getExpiry_hour() {
        return expiry_hour;
    }

    public void setExpiry_hour(String expiry_hour) {
        this.expiry_hour = expiry_hour;
    }

    public String getExpiry_minute() {
        return expiry_minute;
    }

    public void setExpiry_minute(String expiry_minute) {
        this.expiry_minute = expiry_minute;
    }

    public Integer getFacilityId() {
        return facilityId;
    }

    public void setFacilityId(Integer facilityId) {
        this.facilityId = facilityId;
    }

    public Integer getProgramId() {
        return programId;
    }

    public void setProgramId(Integer programId) {
        this.programId = programId;
    }
}
