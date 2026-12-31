/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.commn.model;

import java.io.Serializable;

import java.util.Date;
import java.util.List;


import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;

@Entity
public class FlowSheetUserCreated extends AbstractModel<Integer> implements Serializable {

    public static final String SCOPE_CLINIC = "clinic";
    /** Provider scope, as stored before a namespace rename and as the Flowsheet Manager and Add pages send it. */
    public static final String SCOPE_PROVIDER = "provider";
    /** Provider scope as it was stored between that rename and its undo; such rows are still read. */
    public static final String SCOPE_PROVIDER_RENAMED = "providers";
    public static final String SCOPE_PATIENT = "patient";

    /** Both stored spellings of the provider scope, for lookups. */
    public static final List<String> PROVIDER_SCOPES = List.of(SCOPE_PROVIDER, SCOPE_PROVIDER_RENAMED);

    /**
     * Whether {@code scope} is the provider scope, in either stored spelling.
     *
     * @param scope a stored or requested scope value; may be null
     * @return true for {@link #SCOPE_PROVIDER} or {@link #SCOPE_PROVIDER_RENAMED}
     */
    public static boolean isProviderScope(String scope) {
        // List.of(...).contains(null) throws, and a request may carry no scope.
        return scope != null && PROVIDER_SCOPES.contains(scope);
    }

    /*
        create table FlowSheetUserCreated(
        id int(10) auto_increment primary key,
        name varchar(4),
        dxcodeTriggers varchar(255),
        displayName varchar(255),
        warningColour varchar(20),
        recommendationColour varchar(20),
        topHTML text,
        archived tinyint(1),
        createdDate date
        );



        <indicator key="HIGH 1" colour="#E00000" />
          <indicator key="HIGH" colour="orange" />
          <indicator key="LOW" colour="#9999FF" />
        */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Integer id;
    String name;
    String dxcodeTriggers;
    String displayName;
    String warningColour;
    String recommendationColour;
    String topHTML;
    Boolean archived;
    @Temporal(TemporalType.DATE)
    private Date createdDate;

    private String createdBy;
    private String scope;
    private String scopeProviderNo;
    private Integer scopeDemographicNo;
    private String template;

    @Column(columnDefinition = "TEXT")
    private String xmlContent;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDxcodeTriggers() {
        return dxcodeTriggers;
    }

    public void setDxcodeTriggers(String dxcodeTriggers) {
        this.dxcodeTriggers = dxcodeTriggers;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getWarningColour() {
        return warningColour;
    }

    public void setWarningColour(String warningColour) {
        this.warningColour = warningColour;
    }

    public String getRecommendationColour() {
        return recommendationColour;
    }

    public void setRecommendationColour(String recommendationColour) {
        this.recommendationColour = recommendationColour;
    }

    public String getTopHTML() {
        return topHTML;
    }

    public void setTopHTML(String topHTML) {
        this.topHTML = topHTML;
    }

    public Boolean getArchived() {
        return archived;
    }

    public void setArchived(Boolean archived) {
        this.archived = archived;
    }

    public Date getCreatedDate() {
        return createdDate;
    }

    public void setCreatedDate(Date createdDate) {
        this.createdDate = createdDate;
    }

    public Integer getId() {
        return id;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public String getScope() {
        return scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public String getScopeProviderNo() {
        return scopeProviderNo;
    }

    public void setScopeProviderNo(String scopeProviderNo) {
        this.scopeProviderNo = scopeProviderNo;
    }

    public Integer getScopeDemographicNo() {
        return scopeDemographicNo;
    }

    public void setScopeDemographicNo(Integer scopeDemographicNo) {
        this.scopeDemographicNo = scopeDemographicNo;
    }

    public String getTemplate() {
        return template;
    }

    public void setTemplate(String template) {
        this.template = template;
    }

    public String getXmlContent() {
        return xmlContent;
    }

    public void setXmlContent(String xmlContent) {
        this.xmlContent = xmlContent;
    }


}
