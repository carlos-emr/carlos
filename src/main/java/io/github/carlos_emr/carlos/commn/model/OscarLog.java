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

package io.github.carlos_emr.carlos.commn.model;

import java.io.Serializable;
import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

import org.apache.commons.lang3.StringUtils;

@Entity
@Table(name = "log")
public class OscarLog extends AbstractModel<Long> implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dateTime")
    @Temporal(TemporalType.TIMESTAMP)
    private Date created = new Date();

    @Column(name = "provider_no")
    private String providerNo;

    private String action;
    private String content;
    private String contentId;
    private String ip;

    @Column(name = "demographic_no")
    private Integer demographicId;

    private String data;

    private Integer securityId;

    @PreRemove
    protected void jpaPreventDelete() {
        throw (new UnsupportedOperationException("Remove is not allowed for this type of item."));
    }

    @PreUpdate
    protected void jpaPreventUpdate() {
        throw (new UnsupportedOperationException("Update is not allowed for this type of item."));
    }

    @Override
    public Long getId() {
        return (id);
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = StringUtils.trimToNull(providerNo);
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = StringUtils.trimToNull(action);
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = StringUtils.trimToNull(content);
    }

    public String getContentId() {
        return contentId;
    }

    public void setContentId(String contentId) {
        this.contentId = StringUtils.trimToNull(contentId);
    }

    public String getIp() {
        return ip;
    }

    public void setIp(String ip) {
        this.ip = StringUtils.trimToNull(ip);
    }

    public Integer getDemographicId() {
        return demographicId;
    }

    public void setDemographicId(Integer demographicId) {
        this.demographicId = demographicId;
    }

    public String getData() {
        return data;
    }

    public void setData(String data) {
        this.data = StringUtils.trimToNull(data);
    }

    /** JPA and ordinary synchronous events use the creation time. */
    public OscarLog() {}

    /** A durable queued event must appear on the day the action occurred. */
    public OscarLog(java.time.Instant occurred) {
        created = Date.from(occurred);
    }

    public Date getCreated() {
        return created;
    }

    public Integer getSecurityId() {
        return (securityId);
    }

    public void setSecurityId(Integer securityId) {
        this.securityId = securityId;
    }

}
