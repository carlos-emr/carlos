/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.casemgmt.web;

/**
 * One issue of a patient, as a row of a list on the chart shows it.
 *
 * @since 2026-12-29
 */
public class IssueDisplay implements java.io.Serializable {
    private static final long serialVersionUID = 1L;

    public boolean writeAccess = true;
    public String codeType = null;
    public String code = null;
    public String description = null;
    public String location = null;
    public String acute = null;
    public String certain = null;
    public String major = null;
    public String resolved = null;
    public String role = null;
    public String priority = null;
    public Integer sortOrderId = null;

    public IssueDisplay() {
        // each value is set by the caller
    }

    public IssueDisplay(IssueDisplay other) {
        writeAccess = other.writeAccess;
        codeType = other.codeType;
        code = other.code;
        description = other.description;
        location = other.location;
        acute = other.acute;
        certain = other.certain;
        major = other.major;
        resolved = other.resolved;
        role = other.role;
        priority = other.priority;
        sortOrderId = other.sortOrderId;
    }

    public Integer getSortOrderId() {
        return sortOrderId;
    }

    public void setSortOrderId(Integer sortOrderId) {
        this.sortOrderId = sortOrderId;
    }

    public String getCodeType() {
        return codeType;
    }

    public String getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }

    public String getLocation() {
        return location;
    }

    public String getAcute() {
        return acute;
    }

    public String getCertain() {
        return certain;
    }

    public String getMajor() {
        return major;
    }

    public String getResolved() {
        return resolved;
    }

    public String getRole() {
        return role;
    }

    public String getPriority() {
        return priority;
    }

    public boolean isWriteAccess() {
        return writeAccess;
    }

    public void setWriteAccess(boolean writeAccess) {
        this.writeAccess = writeAccess;
    }

    public void setCodeType(String codeType) {
        this.codeType = codeType;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public void setAcute(String acute) {
        this.acute = acute;
    }

    public void setCertain(String certain) {
        this.certain = certain;
    }

    public void setMajor(String major) {
        this.major = major;
    }

    public void setResolved(String resolved) {
        this.resolved = resolved;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public String toString() {
        return getClass().getSimpleName() + "[protected]";
    }
}
