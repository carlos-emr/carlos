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

import io.github.carlos_emr.carlos.casemgmt.model.Issue;

import java.io.Serial;
import java.io.Serializable;

/**
 * Flat form-binding DTO for {@code IssueAdminController}, exposing only the editable
 * issue fields ({@code id}, {@code code}, {@code description}, {@code role}) instead
 * of binding directly to the {@link Issue} JPA entity.
 *
 * @since 2026-12-06
 */
public class IssueAdminFormDto implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String code;
    private String description;
    private String role;

    /**
     * Populates a DTO from an existing {@link Issue} entity for form display.
     *
     * @param entity Issue the source entity, or {@code null}
     * @return IssueAdminFormDto populated DTO (never {@code null})
     */
    public static IssueAdminFormDto from(Issue entity) {
        IssueAdminFormDto dto = new IssueAdminFormDto();
        if (entity != null) {
            dto.setId(entity.getId());
            dto.setCode(entity.getCode());
            dto.setDescription(entity.getDescription());
            dto.setRole(entity.getRole());
        }
        return dto;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }
}
