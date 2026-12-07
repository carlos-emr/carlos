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
package io.github.carlos_emr.carlos.webserv.rest.to.model;

import java.io.Serializable;
import java.util.Date;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.github.carlos_emr.carlos.commn.model.Tickler;

/**
 * Narrow allowlisted transfer object for {@code POST /ws/rs/tickler/add}.
 *
 * <p>Replaces direct JPA {@link Tickler} entity binding so REST callers cannot inject
 * server-owned metadata ({@code id}, {@code creator}, {@code status}, {@code programId},
 * {@code createDate}, {@code updateDate}) or cascaded audit/comment collections
 * ({@code updates}, {@code comments}).</p>
 *
 * @since 2026-12-06
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class NewTicklerTo1 implements Serializable {

    private static final long serialVersionUID = 1L;

    private Integer demographicNo;
    private String message;
    private String taskAssignedTo;
    private Date serviceDate;
    private Tickler.PRIORITY priority;
    private Integer categoryId;

    /**
     * Returns the target patient demographic number.
     *
     * @return Integer the patient demographic identifier
     */
    public Integer getDemographicNo() {
        return demographicNo;
    }

    /**
     * Sets the target patient demographic number.
     *
     * @param demographicNo Integer the patient demographic identifier
     */
    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    /**
     * Returns the tickler message text.
     *
     * @return String the tickler message
     */
    public String getMessage() {
        return message;
    }

    /**
     * Sets the tickler message text.
     *
     * @param message String the tickler message
     */
    public void setMessage(String message) {
        this.message = message;
    }

    /**
     * Returns the assigned provider number.
     *
     * @return String the task assignee provider identifier
     */
    public String getTaskAssignedTo() {
        return taskAssignedTo;
    }

    /**
     * Sets the assigned provider number.
     *
     * @param taskAssignedTo String the task assignee provider identifier
     */
    public void setTaskAssignedTo(String taskAssignedTo) {
        this.taskAssignedTo = taskAssignedTo;
    }

    /**
     * Returns the scheduled service date.
     *
     * @return Date the service date, or {@code null} to default to the current timestamp
     */
    public Date getServiceDate() {
        return serviceDate;
    }

    /**
     * Sets the scheduled service date.
     *
     * @param serviceDate Date the service date
     */
    public void setServiceDate(Date serviceDate) {
        this.serviceDate = serviceDate;
    }

    /**
     * Returns the requested priority level.
     *
     * @return Tickler.PRIORITY the priority, or {@code null} to default to {@link Tickler.PRIORITY#Normal}
     */
    public Tickler.PRIORITY getPriority() {
        return priority;
    }

    /**
     * Sets the requested priority level.
     *
     * @param priority Tickler.PRIORITY the priority level
     */
    public void setPriority(Tickler.PRIORITY priority) {
        this.priority = priority;
    }

    /**
     * Returns the optional tickler category identifier.
     *
     * @return Integer the category identifier, or {@code null} if uncategorized
     */
    public Integer getCategoryId() {
        return categoryId;
    }

    /**
     * Sets the optional tickler category identifier.
     *
     * @param categoryId Integer the category identifier
     */
    public void setCategoryId(Integer categoryId) {
        this.categoryId = categoryId;
    }
}
