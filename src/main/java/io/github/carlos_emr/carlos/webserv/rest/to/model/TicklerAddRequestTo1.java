/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest.to.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.webserv.rest.util.SmartDateDeserializer;
import java.io.Serializable;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Request transfer object for {@code POST /tickler/add}.
 *
 * <p>Decouples the REST JSON payload from the JPA {@link Tickler} entity so clients cannot
 * mass-assign database identifiers, audit timestamps, or cascaded entity associations while
 * preserving the exact writable JSON fields, defaults, and date-only parsing semantics of
 * the published endpoint.</p>
 *
 * @since 2026-12-28
 */
@JsonIgnoreProperties({
    "id",
    "creator",
    "createDate",
    "updateDate",
    "demographic_webName",
    "taskAssignedToName"
})
public class TicklerAddRequestTo1 implements Serializable {

    private static final long serialVersionUID = 1L;

    private Integer demographicNo;

    private Integer programId;

    private String message;

    private Tickler.STATUS status = Tickler.STATUS.A;

    @JsonFormat(shape = JsonFormat.Shape.NUMBER)
    private Date serviceDate = new Date();

    private Tickler.PRIORITY priority = Tickler.PRIORITY.Normal;

    private String taskAssignedTo;

    private Integer categoryId;

    /**
     * Converts this validated request DTO into a fresh transient {@link Tickler} entity
     * containing only client-writable fields.
     *
     * @return Tickler a new transient tickler populated from this request
     */
    public Tickler toTickler() {
        Tickler tickler = new Tickler();
        tickler.setDemographicNo(demographicNo);
        tickler.setProgramId(programId);
        tickler.setMessage(message);
        tickler.setStatus(status);
        tickler.setServiceDate(serviceDate != null ? new Date(serviceDate.getTime()) : null);
        tickler.setPriority(priority);
        tickler.setTaskAssignedTo(taskAssignedTo);
        tickler.setCategoryId(categoryId);
        return tickler;
    }

    /**
     * Returns the patient demographic number.
     *
     * @return Integer the patient demographic number
     */
    public Integer getDemographicNo() {
        return demographicNo;
    }

    /**
     * Sets the patient demographic number.
     *
     * @param demographicNo Integer the patient demographic number
     */
    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    /**
     * Returns the optional program identifier.
     *
     * @return Integer the program identifier
     */
    public Integer getProgramId() {
        return programId;
    }

    /**
     * Sets the optional program identifier.
     *
     * @param programId Integer the program identifier
     */
    public void setProgramId(Integer programId) {
        this.programId = programId;
    }

    /**
     * Returns the tickler message body.
     *
     * @return String the tickler message
     */
    public String getMessage() {
        return message;
    }

    /**
     * Sets the tickler message body.
     *
     * @param message String the tickler message
     */
    public void setMessage(String message) {
        this.message = message;
    }

    /**
     * Returns the tickler status (defaults to {@link Tickler.STATUS#A}).
     *
     * @return Tickler.STATUS the tickler status
     */
    public Tickler.STATUS getStatus() {
        return status;
    }

    /**
     * Sets the tickler status.
     *
     * @param status Tickler.STATUS the tickler status
     */
    public void setStatus(Tickler.STATUS status) {
        this.status = status;
    }

    /**
     * Legacy web setter alias for tickler status ({@code "A"}, {@code "C"}, {@code "D"}).
     *
     * @param s String single-letter status code
     */
    public void setStatusWeb(String s) {
        if ("C".equals(s)) {
            setStatus(Tickler.STATUS.C);
        } else if ("D".equals(s)) {
            setStatus(Tickler.STATUS.D);
        } else if ("A".equals(s)) {
            setStatus(Tickler.STATUS.A);
        }
    }

    /**
     * Legacy character setter alias for tickler status.
     *
     * @param s char status character ({@code 'A'}, {@code 'C'}, or {@code 'D'}, case-insensitive)
     * @throws IllegalArgumentException if {@code s} is not a recognized status code
     */
    public void setStatusAsChar(char s) {
        if (s == 'A' || s == 'a') {
            setStatus(Tickler.STATUS.A);
        } else if (s == 'C' || s == 'c') {
            setStatus(Tickler.STATUS.C);
        } else if (s == 'D' || s == 'd') {
            setStatus(Tickler.STATUS.D);
        } else {
            throw new IllegalArgumentException("Invalid status");
        }
    }

    /**
     * Returns the tickler service/due date.
     *
     * @return Date copy of the service date, or {@code null}
     */
    public Date getServiceDate() {
        return serviceDate != null ? new Date(serviceDate.getTime()) : null;
    }

    /**
     * Sets the tickler service/due date. A due date sent without a time is parsed as a local
     * calendar day on both REST surfaces, not midnight UTC.
     *
     * @param serviceDate Date the tickler service date
     */
    @JsonDeserialize(using = SmartDateDeserializer.class)
    public void setServiceDate(Date serviceDate) {
        this.serviceDate = serviceDate != null ? new Date(serviceDate.getTime()) : null;
    }

    /**
     * Legacy time setter combining the current service date with a {@code hh:mm aa} time string.
     *
     * @param time String time of day in {@code hh:mm aa} format
     * @throws ParseException if the combined date/time string cannot be parsed
     */
    public void setServiceTime(String time) throws ParseException {
        String datePart = "";
        if (serviceDate != null) {
            datePart = new SimpleDateFormat("yyyy-MM-dd").format(serviceDate);
        }
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd hh:mm aa");
        setServiceDate(formatter.parse(datePart + " " + time));
    }

    /**
     * Returns the tickler priority (defaults to {@link Tickler.PRIORITY#Normal}).
     *
     * @return Tickler.PRIORITY the tickler priority
     */
    public Tickler.PRIORITY getPriority() {
        return priority;
    }

    /**
     * Sets the tickler priority.
     *
     * @param priority Tickler.PRIORITY the tickler priority
     */
    public void setPriority(Tickler.PRIORITY priority) {
        this.priority = priority;
    }

    /**
     * Legacy web setter alias for tickler priority.
     *
     * @param s String exact priority name ({@code "Normal"}, {@code "High"}, or {@code "Low"})
     */
    public void setPriorityWeb(String s) {
        if ("Normal".equals(s)) {
            setPriority(Tickler.PRIORITY.Normal);
        } else if ("High".equals(s)) {
            setPriority(Tickler.PRIORITY.High);
        } else if ("Low".equals(s)) {
            setPriority(Tickler.PRIORITY.Low);
        }
    }

    /**
     * Legacy case-insensitive setter alias for tickler priority.
     *
     * @param p String priority name ({@code Normal}, {@code High}, or {@code Low})
     * @throws IllegalArgumentException if {@code p} is not a recognized priority
     */
    public void setPriorityAsString(String p) {
        if (AsciiStrings.equalsIgnoreCase("Normal", p)) {
            setPriority(Tickler.PRIORITY.Normal);
        } else if (AsciiStrings.equalsIgnoreCase("High", p)) {
            setPriority(Tickler.PRIORITY.High);
        } else if (AsciiStrings.equalsIgnoreCase("Low", p)) {
            setPriority(Tickler.PRIORITY.Low);
        } else {
            throw new IllegalArgumentException("Invalid priority");
        }
    }

    /**
     * Returns the assignee provider number.
     *
     * @return String the assignee provider number
     */
    public String getTaskAssignedTo() {
        return taskAssignedTo;
    }

    /**
     * Sets the assignee provider number.
     *
     * @param taskAssignedTo String the assignee provider number
     */
    public void setTaskAssignedTo(String taskAssignedTo) {
        this.taskAssignedTo = taskAssignedTo;
    }

    /**
     * Returns the optional tickler category identifier.
     *
     * @return Integer the category identifier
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
