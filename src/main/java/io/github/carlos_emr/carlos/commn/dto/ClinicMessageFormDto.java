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
package io.github.carlos_emr.carlos.commn.dto;

import io.github.carlos_emr.carlos.commn.model.SystemMessage;

import java.io.Serial;
import java.io.Serializable;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

/**
 * Narrow form-binding DTO for {@code ClinicMessageController}, exposing only editable clinic message
 * fields instead of binding directly to the {@link SystemMessage} JPA entity.
 *
 * @since 2026-12-13
 */
public class ClinicMessageFormDto implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Integer id;
    private String message;
    private Integer siteId;
    private String expiryDate;
    private String expiryTime;

    /**
     * Creates a DTO initialized with sensible default expiry (7 days from now at 23:59).
     *
     * @return ClinicMessageFormDto new DTO with default expiry
     */
    public static ClinicMessageFormDto withDefaults() {
        ClinicMessageFormDto dto = new ClinicMessageFormDto();
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_MONTH, 7);
        dto.setExpiryDate(new SimpleDateFormat("yyyy-MM-dd").format(cal.getTime()));
        dto.setExpiryTime("23:59");
        return dto;
    }

    /**
     * Populates a DTO from an existing {@link SystemMessage} entity for form display.
     *
     * @param entity SystemMessage the source entity, or {@code null}
     * @return ClinicMessageFormDto populated DTO (never {@code null})
     */
    public static ClinicMessageFormDto from(SystemMessage entity) {
        if (entity == null) {
            return withDefaults();
        }
        ClinicMessageFormDto dto = new ClinicMessageFormDto();
        dto.setId(entity.getId());
        dto.setMessage(entity.getMessage());
        dto.setSiteId(entity.getSiteId());
        Date expiry = entity.getExpiryDate();
        if (expiry != null) {
            dto.setExpiryDate(new SimpleDateFormat("yyyy-MM-dd").format(expiry));
            dto.setExpiryTime(new SimpleDateFormat("HH:mm").format(expiry));
        } else {
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_MONTH, 7);
            dto.setExpiryDate(new SimpleDateFormat("yyyy-MM-dd").format(cal.getTime()));
            dto.setExpiryTime("23:59");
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

    public Integer getSiteId() {
        return siteId;
    }

    public void setSiteId(Integer siteId) {
        this.siteId = siteId;
    }

    public String getExpiryDate() {
        return expiryDate;
    }

    public void setExpiryDate(String expiryDate) {
        this.expiryDate = expiryDate;
    }

    public String getExpiryTime() {
        return expiryTime;
    }

    public void setExpiryTime(String expiryTime) {
        this.expiryTime = expiryTime;
    }
}
