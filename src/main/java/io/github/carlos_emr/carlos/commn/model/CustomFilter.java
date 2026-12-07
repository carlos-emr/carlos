/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;

import io.github.carlos_emr.carlos.model.OptionsBean;
import org.hibernate.annotations.NotFound;
import org.hibernate.annotations.NotFoundAction;
import io.github.carlos_emr.carlos.PMmodule.model.Program;

import io.github.carlos_emr.CarlosProperties;

/**
 * A tickler search filter. Most callers build one in memory as query criteria for
 * {@code TicklerDao}; a saved filter is a {@code custom_filter} row with its creator and
 * assignee provider sets in {@code custom_filter_providers} / {@code custom_filter_assignees}.
 *
 * <p><b>Fetch plan (issue #5307).</b> The provider and assignee sets are {@code LAZY}.
 * Every read {@link io.github.carlos_emr.carlos.commn.dao.CustomFilterDaoImpl} exposes
 * fetches both sets and the program in a single statement. Load saved filters through that
 * DAO; a filter loaded any other way and detached has uninitialized sets.</p>
 */
@Entity
@Table(name = "custom_filter")
public class CustomFilter extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "provider_no", length = 6)
    private String providerNo;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "start_date")
    private Date startDate;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "end_date")
    private Date endDate;

    @Column(length = 1)
    private String status;

    @Column(length = 20)
    private String priority;

    @Column(name = "demographic_no", length = 20)
    private String demographicNo;

    @Column(length = 10, nullable = true)
    private String programId;

    @Column(length = 255)
    private String name;

    @Column(nullable = true)
    private Boolean shortcut = false;

    @Column(length = 255)
    private String message;

    // LAZY (issue #5307): when these sets were EAGER, every filter row cost two more SELECTs.
    // CustomFilterDaoImpl join-fetches both sets in every read it exposes, so a filter handed to a
    // caller outside the DAO transaction is still fully initialized.
    @OneToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "custom_filter_providers",
            joinColumns =
            @JoinColumn(name = "filter_id", referencedColumnName = "id"),
            inverseJoinColumns =
            @JoinColumn(name = "provider_no", referencedColumnName = "provider_no")
    )
    private Set<Provider> providers = new HashSet<Provider>();


    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "custom_filter_assignees",
            joinColumns =
            @JoinColumn(name = "filter_id", referencedColumnName = "id"),
            inverseJoinColumns =
            @JoinColumn(name = "provider_no", referencedColumnName = "provider_no")
    )
    private Set<Provider> assignees = new HashSet<Provider>();


    // Deliberately left EAGER. programId is free text with no foreign key, so it can name a
    // program that no longer exists; @NotFound(IGNORE) turns that into a null program.
    // Hibernate always loads such an association eagerly, and as LAZY without @NotFound a
    // join fetch of a missing program throws FetchNotFoundException. CustomFilterDaoImpl
    // joins it in the same statement, so it no longer costs a separate SELECT.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "programId", referencedColumnName = "id", insertable = false, updatable = false)
    @NotFound(action = NotFoundAction.IGNORE)
    private Program program;


    @Transient
    private String client;
    @Transient
    private String mrp;
    @Transient
    private String sort_order = "asc";
    @Transient
    private String sortColumn = "serviceDate";
    @Transient
    private String searchTerm;

    @Transient
    private transient Set<Integer> excludedDemographicNos = Set.of();

    @Transient
    private transient ProgramAccessScope programAccessScope;

    /**
     * Request-scoped CAISI facility and program-role access predicate applied by
     * {@code TicklerManagerImpl} when {@code FILTER_ON_FACILITY} is enabled.
     *
     * <p>DAO list and count queries use this scope to restrict program-assigned ticklers
     * at SQL execution time so pagination offsets and total counts match the caller's
     * authorized set exactly.</p>
     *
     * @param callerProviderNo String authenticated provider identifier (always allowed as creator)
     * @param allowedAssigneesByProgram Map from permitted program ID (in current facility) to
     *        set of assignee provider numbers readable by the caller's role in that program
     * @param includeUnscopedPrograms boolean whether legacy/unscoped ticklers
     *        ({@code program_id IS NULL OR program_id <= 0}) remain visible
     * @param emptyResult boolean when true, the requested program filter is outside the caller's
     *        permitted programs and DAO queries must return an empty result / zero count
     * @since 2026-12-06
     */
    public record ProgramAccessScope(
            String callerProviderNo,
            Map<Integer, Set<String>> allowedAssigneesByProgram,
            boolean includeUnscopedPrograms,
            boolean emptyResult) {

        public ProgramAccessScope {
            Map<Integer, Set<String>> copy = new LinkedHashMap<>();
            if (allowedAssigneesByProgram != null) {
                for (Map.Entry<Integer, Set<String>> entry : allowedAssigneesByProgram.entrySet()) {
                    if (entry.getKey() != null && entry.getKey() > 0) {
                        copy.put(entry.getKey(), entry.getValue() == null ? Set.of() : Set.copyOf(entry.getValue()));
                    }
                }
            }
            allowedAssigneesByProgram = Collections.unmodifiableMap(copy);
        }
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    public Set<Integer> getExcludedDemographicNos() {
        return excludedDemographicNos == null ? Set.of() : excludedDemographicNos;
    }

    public void setExcludedDemographicNos(Set<Integer> patientIds) {
        Set<Integer> copy = Set.copyOf(patientIds);
        if (copy.stream().anyMatch(patientId -> patientId <= 0)) throw new IllegalArgumentException("Positive patient exclusions required");
        this.excludedDemographicNos = copy;
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    public ProgramAccessScope getProgramAccessScope() {
        return programAccessScope;
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    public void setProgramAccessScope(ProgramAccessScope programAccessScope) {
        this.programAccessScope = programAccessScope;
    }

    /**
     * Returns a shallow query copy carrying all filter criteria plus the supplied CAISI
     * facility/program access scope without mutating the caller's {@code CustomFilter}.
     *
     * @param scope ProgramAccessScope the resolved access scope to attach
     * @return CustomFilter a detached query copy with {@code scope} applied
     */
    public CustomFilter copyWithProgramAccessScope(ProgramAccessScope scope) {
        CustomFilter copy = new CustomFilter(true);
        copy.setProviderNo(this.providerNo);
        copy.setStartDate(this.startDate);
        copy.setEndDate(this.endDate);
        copy.setStatus(this.status);
        copy.setPriority(this.priority);
        copy.setDemographicNo(this.demographicNo);
        copy.setProgramId(this.programId);
        copy.setName(this.name);
        copy.setShortcut(this.shortcut);
        copy.setMessage(this.message);
        copy.setProviders(this.providers == null ? new HashSet<>() : new HashSet<>(this.providers));
        copy.setAssignees(this.assignees == null ? new HashSet<>() : new HashSet<>(this.assignees));
        copy.setProgram(this.program);
        copy.setClient(this.client);
        copy.setMrp(this.mrp);
        copy.setSort_order(this.sort_order);
        copy.setSortColumn(this.sortColumn);
        copy.setSearchTerm(this.searchTerm);
        copy.setDemographic_webName(this.demographic_webName);
        if (!this.getExcludedDemographicNos().isEmpty()) {
            copy.setExcludedDemographicNos(this.getExcludedDemographicNos());
        }
        copy.setProgramAccessScope(scope);
        return copy;
    }

    @Transient
    private String demographic_webName;

    public static List<OptionsBean> statusList;
    public static List<OptionsBean> priorityList;


    static {
        priorityList = new ArrayList<OptionsBean>();
        //priorityList.add(new OptionsBean(""));
        priorityList.add(new OptionsBean("Normal"));
        priorityList.add(new OptionsBean("High"));
        priorityList.add(new OptionsBean("Low"));

        statusList = new ArrayList<OptionsBean>();
        //statusList.add(new OptionsBean("",""));
        statusList.add(new OptionsBean("Active", "A"));
        statusList.add(new OptionsBean("Completed", "C"));
        statusList.add(new OptionsBean("Deleted", "D"));
    }


    public CustomFilter() {
        this(false);
    }

    public CustomFilter(boolean noEndDate) {
        setStatus("A");
        setPriority(null);
        if (!noEndDate) {
            setEndDate(new Date());
        }
        providers = new HashSet<Provider>();
        assignees = new HashSet<Provider>();
        setSort_order(CarlosProperties.getInstance().getProperty("tickler.default_sort_order", "asc"));
    }


    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public Date getStartDate() {
        return startDate;
    }

    public void setStartDate(Date startDate) {
        this.startDate = startDate;
    }

    public Date getEndDate() {
        return endDate;
    }

    public void setEndDate(Date endDate) {
        this.endDate = endDate;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getProgramId() {
        return programId;
    }

    public void setProgramId(String programId) {
        this.programId = programId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Boolean getShortcut() {
        return shortcut;
    }

    public Boolean isShortcut() {
        return shortcut;
    }

    public void setShortcut(Boolean shortcut) {
        this.shortcut = shortcut;
    }

    public Set<Provider> getProviders() {
        return providers;
    }

    public void setProviders(Set<Provider> providers) {
        this.providers = providers;
    }

    public Set<Provider> getAssignees() {
        return assignees;
    }

    public void setAssignees(Set<Provider> assignees) {
        this.assignees = assignees;
    }

    public Program getProgram() {
        return program;
    }

    public void setProgram(Program program) {
        this.program = program;
    }


    public String getMessage() {
        return message;
    }


    public void setMessage(String message) {
        this.message = message;
    }


    //ported over from the old object

    /* have to do this */
    public void setStartDateWeb(String data) {
        if (data == null || data.length() == 0) {
            data = "1900-01-01";
        }
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
        try {
            setStartDate(formatter.parse(data));
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid service date, use yyyy-MM-dd");
        }
    }

    public String getStartDateWeb() {
        if (getStartDate() != null) {
            SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
            return formatter.format(getStartDate());
        }
        return "";
    }

    public void setEndDateWeb(String data) {
        if (data == null || data.length() == 0) {
            data = "8888-12-31";
        }
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
        try {
            setEndDate(formatter.parse(data));
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid service date, use yyyy-MM-dd");
        }
    }

    public String getEndDateWeb() {
        if (getEndDate() != null) {
            SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
            return formatter.format(getEndDate());
        }
        return "";
    }

    public String getAssignee() {
        if (getAssignees().size() > 0) {
            Provider p = getAssignees().iterator().next();
            return p.getProviderNo();
        }
        return null;
    }

    public void setAssignee(String assignee) {
        Provider p = new Provider();
        p.setProviderNo(assignee);
        this.getAssignees().clear();
        this.getAssignees().add(p);
    }

    public String getProvider() {
        if (getProviders().size() > 0) {
            Provider p = getProviders().iterator().next();
            return p.getProviderNo();
        }
        return null;
    }

    public void setProvider(String provider) {
        Provider p = new Provider();
        p.setProviderNo(provider);
        this.getProviders().clear();
        this.getProviders().add(p);
    }

    public String getClient() {
        return client;
    }

    public void setClient(String client) {
        this.client = client;
    }

    public String getMrp() {
        return mrp;
    }

    public void setMrp(String providerNumber) {
        mrp = providerNumber;
    }

    public String getSort_order() {
        return sort_order;
    }

    public void setSort_order(String sort_order) {
        this.sort_order = sort_order;
    }

    /**
     * Returns the sort column.
     */
    public String getSortColumn() {
        return sortColumn;
    }

    /**
     * Sets the sort column.
     */
    public void setSortColumn(String sortColumn) {
        this.sortColumn = sortColumn;
    }

    /**
     * Returns the current search term.
     */
    public String getSearchTerm() {
        return searchTerm;
    }

    /**
     * Sets the search term.
     */
    public void setSearchTerm(String searchTerm) {
        this.searchTerm = searchTerm;
    }

    public String getDemographic_webName() {
        return demographic_webName;
    }


    public void setDemographic_webName(String demographic_webName) {
        this.demographic_webName = demographic_webName;
    }


    public void setShortcut(boolean shortcut) {
        this.shortcut = shortcut;
    }


}
