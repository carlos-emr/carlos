/*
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.oscarWorkflow;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Set;

import jakarta.persistence.PersistenceException;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.TableSortValues;
import io.github.carlos_emr.carlos.workflow.WorkFlowDS;
import io.github.carlos_emr.carlos.workflow.WorkFlowFactory;
import io.github.carlos_emr.carlos.workflow.WorkFlowInfo;

/**
 * Assembles the immutable {@link WorkFlowListViewModel} for the active RH workflow queue.
 *
 * <p>Uses constructor-injected DAOs and managers so the view performs no bean lookups, rule
 * evaluations, or patient-access checks.</p>
 *
 * @since 2027-01-01
 */
@Service
public class WorkFlowListViewModelAssembler {

    private static final Logger LOG = LogManager.getLogger(WorkFlowListViewModelAssembler.class);
    private static final String WORKFLOW_TYPE = "RH";
    private static final Set<String> ALLOWED_COLOURS = Set.of("#ccccff", "green", "yellow", "orange", "red");

    private final WorkFlowDao workFlowDao;
    private final SecurityInfoManager securityInfoManager;
    private final DemographicManager demographicManager;
    private final AppointmentManager appointmentManager;

    /**
     * Creates the assembler with its required collaborators.
     *
     * @param workFlowDao         WorkFlowDao workflow repository
     * @param securityInfoManager SecurityInfoManager patient readability check
     * @param demographicManager  DemographicManager patient lookup
     * @param appointmentManager  AppointmentManager next appointment lookup
     */
    public WorkFlowListViewModelAssembler(
            WorkFlowDao workFlowDao,
            SecurityInfoManager securityInfoManager,
            DemographicManager demographicManager,
            AppointmentManager appointmentManager) {
        this.workFlowDao = workFlowDao;
        this.securityInfoManager = securityInfoManager;
        this.demographicManager = demographicManager;
        this.appointmentManager = appointmentManager;
    }

    /**
     * Builds the view model for the currently signed-in caller.
     *
     * @param user        LoggedInInfo current authenticated caller
     * @param contextPath String servlet context path
     * @param headerName  String optional request header label
     * @return WorkFlowListViewModel ready for rendering
     */
    public WorkFlowListViewModel assemble(LoggedInInfo user, String contextPath, String headerName) {
        String root = contextPath == null ? "" : contextPath;
        List<WorkFlow> activeList = workFlowDao.findActiveByWorkflowType(WORKFLOW_TYPE);
        if (activeList == null || activeList.isEmpty()) {
            return new WorkFlowListViewModel(headerName, false, false, List.of());
        }

        Set<Integer> patientIds = new HashSet<>();
        for (WorkFlow wf : activeList) {
            int patientId = ConversionUtils.fromIntString(wf.getDemographicNo());
            if (patientId > 0) {
                patientIds.add(patientId);
            }
        }
        Set<Integer> restrictedIds = new HashSet<>(patientIds);
        if (!patientIds.isEmpty()) {
            Collection<Integer> readableIds = securityInfoManager.getReadableDemographicIds(user, patientIds);
            if (readableIds != null) {
                restrictedIds.removeAll(readableIds);
            }
        }

        boolean restrictedPatientsOmitted = false;
        io.github.carlos_emr.carlos.workflow.WorkFlow flow = new WorkFlowFactory().getWorkFlow(WORKFLOW_TYPE);
        WorkFlowDS wfDS = flow.getWorkFlowDS();
        Date now = new Date();
        List<WorkFlowListViewModel.Row> rows = new ArrayList<>();

        for (WorkFlow wf : activeList) {
            int patientId = ConversionUtils.fromIntString(wf.getDemographicNo());
            if (patientId > 0 && restrictedIds.contains(patientId)) {
                restrictedPatientsOmitted = true;
                continue;
            }

            String lastName = "";
            String firstName = "";
            if (patientId > 0) {
                try {
                    Demographic demographic = demographicManager.getDemographic(user, patientId);
                    if (demographic != null) {
                        lastName = nonNull(demographic.getLastName());
                        firstName = nonNull(demographic.getFirstName());
                    }
                } catch (SecurityException _) {
                    restrictedPatientsOmitted = true;
                    continue;
                }
            }

            int workflowId = positiveIdOrZero(wf.getId());
            Hashtable<String, Object> ruleRow = toRuleRow(wf);
            WorkFlowInfo wfi = flow.executeRules(wfDS, ruleRow);
            String colour = allowlistedColour(wfi == null ? null : wfi.getColour());
            Date createDate = wf.getCreateDateTime();
            Date dueDate = wf.getCompletionDate();
            String gestAge = dueDate == null ? "" : String.valueOf(UtilDateUtilities.calculateGestationAge(now, dueDate));
            String nextAppointment = patientId > 0 ? nonNull(appointmentManager.getNextAppointmentDate(patientId)) : "";
            String workflowUrl = buildWorkflowUrl(root, patientId, workflowId);
            String masterFileUrl = patientId > 0
                    ? LocalAddress.of(root + "/demographic/DemographicEdit")
                            .with("demographic_no", patientId)
                            .toString()
                    : "";
            String stateName = flow.getState(nonNull(wf.getCurrentState()));

            rows.add(new WorkFlowListViewModel.Row(
                    nonNull(wf.getWorkflowType()),
                    workflowUrl,
                    createDate == null ? "" : String.valueOf(createDate),
                    TableSortValues.value(createDate),
                    lastName,
                    firstName,
                    masterFileUrl,
                    dueDate == null ? "" : String.valueOf(dueDate),
                    TableSortValues.value(dueDate),
                    stateName,
                    gestAge,
                    nextAppointment,
                    TableSortValues.dateValue(nextAppointment),
                    colour));
        }

        return new WorkFlowListViewModel(headerName, true, restrictedPatientsOmitted, rows);
    }

    private Hashtable<String, Object> toRuleRow(WorkFlow wf) {
        Hashtable<String, Object> row = new Hashtable<>();
        if (wf.getId() != null) {
            row.put("ID", wf.getId().toString());
        }
        if (wf.getWorkflowType() != null) {
            row.put("workflow_type", wf.getWorkflowType());
        }
        if (wf.getCreateDateTime() != null) {
            row.put("create_date_time", wf.getCreateDateTime());
        }
        if (wf.getDemographicNo() != null) {
            row.put("demographic_no", wf.getDemographicNo());
        }
        if (wf.getCompletionDate() != null) {
            row.put("completion_date", wf.getCompletionDate());
        }
        if (wf.getCurrentState() != null) {
            row.put("current_state", wf.getCurrentState());
        }
        return row;
    }

    private String buildWorkflowUrl(String contextPath, int patientId, int workflowId) {
        int formId = rhFormId(patientId, workflowId);
        LocalAddress address = LocalAddress.of(contextPath + "/form/formRhImmuneGlobulin")
                .with("demographic_no", Math.max(patientId, 0))
                .with("formId", formId);
        if (workflowId > 0) {
            address.with("workflowId", workflowId);
        }
        return address.toString();
    }

    private int rhFormId(int patientId, int workflowId) {
        if (patientId <= 0 || workflowId <= 0) {
            return 0;
        }
        try {
            Integer bound = workFlowDao.findLatestRhFormId(patientId, workflowId);
            return bound == null ? 0 : bound;
        } catch (DataAccessException | PersistenceException | TransactionException e) {
            LOG.warn("Could not find the RH form for a workflow queue row: {}", LogSafe.exceptionTrace(e));
            return 0;
        }
    }

    private static int positiveIdOrZero(Integer id) {
        return id != null && id > 0 ? id : 0;
    }

    private static String allowlistedColour(String colour) {
        if (colour == null) {
            return "";
        }
        return ALLOWED_COLOURS.contains(colour) ? colour : "";
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
