/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

package io.github.carlos_emr.carlos.casemgmt.model;

import java.util.Date;

import com.fasterxml.jackson.annotation.JsonFormat;

import io.github.carlos_emr.carlos.model.BaseObject;
import io.github.carlos_emr.carlos.utility.MiscUtils;

@jakarta.persistence.Entity
@jakarta.persistence.Table(name = "issue")
@jakarta.persistence.Access(jakarta.persistence.AccessType.PROPERTY)
@org.hibernate.annotations.BatchSize(size = 50)
public class Issue extends BaseObject {
    public static String CUSTOM_ISSUE = "userDefined";
    public static String SYSTEM = "system";
    public static String ICD_9 = "ICD9";
    public static String ICD_10 = "ICD10";
    public static String SNOMED = "SNOMED";
    public static String SNOMED_CORE = "SnomedCore";


    private java.text.DateFormat formatter = new java.text.SimpleDateFormat("yyyy-MM-dd");


    private Long id;
    private String code;
    private String description;
    private String role;
    @JsonFormat(shape = JsonFormat.Shape.NUMBER)
    private Date update_date;
    private String priority;
    private String type;
    private Integer sortOrderId;
    @jakarta.persistence.Column(name = "sortOrderId")

    public Integer getSortOrderId() {
        return sortOrderId;
    }

    public void setSortOrderId(Integer sortOrderId) {
        this.sortOrderId = sortOrderId;
    }

    public Issue() {
        update_date = new Date();
        sortOrderId = 0;
    }
    @jakarta.persistence.Id

    @jakarta.persistence.GeneratedValue(strategy = jakarta.persistence.GenerationType.IDENTITY)

    @jakarta.persistence.Column(name = "issue_id")

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }
    @jakarta.persistence.Column(name = "code")

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }
    @jakarta.persistence.Column(name = "description")

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
    @jakarta.persistence.Column(name = "role")

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }
    @jakarta.persistence.Temporal(jakarta.persistence.TemporalType.TIMESTAMP)
    @jakarta.persistence.Column(name = "update_date")

    public Date getUpdate_date() {
        return update_date;
    }

    public void setUpdate_date(Date update_date) {
        this.update_date = update_date;
    }
    @jakarta.persistence.Column(name = "priority")

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }
    @jakarta.persistence.Column(name = "type")

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }
    @jakarta.persistence.Transient

    public String getUpdate_date_web() {
        if (update_date == null)
            return null;
        else
            return formatter.format(update_date);
    }

    public void setUpdate_date_web(String update_date_s) {
        //SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy");
        //sdf.setLenient(false);
        //SimpleDateFormat sdf = new SimpleDateFormat();
        formatter.setLenient(false);
        try {
            if (update_date_s != null)
                this.update_date = formatter.parse(update_date_s);
            else
                this.update_date = new Date();
        } catch (Exception e) {
            MiscUtils.getLogger().error("Invalid issue update date", e);
        }
    }


    // Final forwarding methods prevent Hibernate from loading the entity before
    // BaseObject can read the proxy's persistent type/key. Keep other legacy
    // BaseObject subclasses' existing equality contracts unchanged.
    /** Compares persistent type and key without initializing a Hibernate proxy. */
    @Override
    @SuppressWarnings("java:S8947") // Hibernate Object-method exception; see BaseObjectProxyIntegrationTest.
    public final boolean equals(Object other) {
        return super.equals(other);
    }

    /** Keeps hashing stable across persistence without initializing a Hibernate proxy. */
    @Override
    @SuppressWarnings("java:S8947") // Hibernate Object-method exception; see BaseObjectProxyIntegrationTest.
    public final int hashCode() {
        return super.hashCode();
    }

    /** Returns a protected type marker without loading patient fields. */
    @Override
    @SuppressWarnings("java:S8947") // Hibernate Object-method exception; see BaseObjectProxyIntegrationTest.
    public final String toString() {
        return super.toString();
    }

    @Override
    protected Object equalityId() {
        return getId();
    }

    /**
     * Returns a detached copy of {@code source} with an independent {@code update_date} and its
     * own {@code DateFormat} instance, or {@code null} when {@code source} is {@code null}.
     *
     * @param source Issue entity to copy, may be {@code null}
     * @return Issue detached copy, or {@code null}
     */
    public static Issue copyOf(Issue source) {
        if (source == null) {
            return null;
        }
        // A previously loaded case issue can leave an initialized proxy in the
        // persistence context. Its inherited fields do not hold the target data.
        Issue target = org.hibernate.Hibernate.unproxy(source, Issue.class);
        Issue copy = new Issue();
        copy.id = target.id;
        copy.code = target.code;
        copy.description = target.description;
        copy.role = target.role;
        copy.update_date = target.update_date == null ? null : new Date(target.update_date.getTime());
        copy.priority = target.priority;
        copy.type = target.type;
        copy.sortOrderId = target.sortOrderId;
        return copy;
    }
}
