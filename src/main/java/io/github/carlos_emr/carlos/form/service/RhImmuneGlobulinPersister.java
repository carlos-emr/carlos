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
 * Modifications by CARLOS Contributors, 2026: from FrmFormRHPreventionController and FrmFormAddRHWorkFlowController.
 */
package io.github.carlos_emr.carlos.form.service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.form.FrmRhImmuneGlobulinRecord;
import io.github.carlos_emr.carlos.form.pageUtil.RhImmuneGlobulinForm;
import io.github.carlos_emr.carlos.form.pageUtil.RhWorkflowForm;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.workflow.WorkFlowState;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.Date;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

/** Writes the RH workflow of a pregnancy, and the form or the readings that belong to it. All is stored or nothing. */
@Service
public class RhImmuneGlobulinPersister {

    private static final String CLOSED = "C";
    private static final Set<String> STATES = Set.of("1", "2", "3", "4", "5", CLOSED);

    private final WorkFlowDao workflows;
    private final MeasurementDao measurements;

    public RhImmuneGlobulinPersister(WorkFlowDao workflows, MeasurementDao measurements) {
        this.workflows = workflows;
        this.measurements = measurements;
    }

    /**
     * @param id    the version of the form that was stored
     * @param state the state of its pregnancy
     */
    public record SavedForm(int id, String state) {
    }

    /**
     * Stores a new version of the form. A form that names no pregnancy belongs to the one that is open, or else to a new
     * one.
     *
     * @throws IllegalArgumentException if the named pregnancy is not an open one of the patient, or the state is unknown
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = SQLException.class)
    public SavedForm saveForm(String provider, String patient, RhImmuneGlobulinForm form) throws SQLException {
        requireKnown(form.state());
        Date due = UtilDateUtilities.StringToDate(form.edd());
        WorkFlow pregnancy = lockOpen(patient, form.workflowId()).orElse(null);
        if (pregnancy == null) {
            pregnancy = start(provider, patient, due);
        } else {
            pregnancy.setCurrentState(form.state() == null ? pregnancy.getCurrentState() : form.state());
            pregnancy.setCompletionDate(due);
        }
        Properties columns = form.columns();
        columns.setProperty("workflowId", String.valueOf(pregnancy.getId()));
        columns.setProperty("state", pregnancy.getCurrentState());
        columns.setProperty("provider_no", provider);
        columns.setProperty("demographic_no", patient);
        int id = new FrmRhImmuneGlobulinRecord().saveFormRecord(columns);
        if (id <= 0) {
            throw new IllegalStateException("RH form was not saved");
        }
        return new SavedForm(id, pregnancy.getCurrentState());
    }

    /**
     * Changes the state of a pregnancy, or starts one, and adds the blood group to the readings of the chart.
     *
     * @throws IllegalArgumentException if the named pregnancy is not an open one of the patient, or the state is unknown
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void saveWorkflow(String provider, String patient, RhWorkflowForm form) {
        if (form.workflowId() == null) {
            start(provider, patient, UtilDateUtilities.StringToDate(form.end_date()));
        } else {
            requireKnown(form.state() == null ? "" : form.state());
            lockOpen(patient, form.workflowId()).orElseThrow().setCurrentState(form.state());
        }
        addReading(provider, patient, "BLDT", form.motherABO());
        addReading(provider, patient, "RHT", form.motherRHtype());
    }

    private static void requireKnown(String state) {
        if (state != null && !STATES.contains(state)) {
            throw new IllegalArgumentException("Invalid RH state");
        }
    }

    /**
     * @param named the pregnancy, or nothing for the first that is open
     * @return empty only if none is named and none is open
     */
    private Optional<WorkFlow> lockOpen(String patient, String named) {
        Optional<WorkFlow> pregnancy = workflows
                .findActiveByWorkflowTypeAndDemographicNo(WorkFlowState.RHWORKFLOW, patient).stream()
                .filter(open -> named == null || named.equals(String.valueOf(open.getId()))).findFirst()
                .map(open -> workflows.findForUpdate(open.getId()));
        // Somebody else can have closed it before it was locked.
        if (pregnancy.isPresent() ? CLOSED.equals(pregnancy.get().getCurrentState()) : named != null) {
            throw new IllegalArgumentException("RH workflow does not belong to this patient's active pregnancy");
        }
        return pregnancy;
    }

    private WorkFlow start(String provider, String patient, Date due) {
        WorkFlow pregnancy = new WorkFlow();
        pregnancy.setWorkflowType(WorkFlowState.RHWORKFLOW);
        pregnancy.setProviderNo(provider);
        pregnancy.setDemographicNo(patient);
        pregnancy.setCompletionDate(due);
        pregnancy.setCurrentState(WorkFlowState.INIT_STATE);
        pregnancy.setCreateDateTime(new Date());
        workflows.persist(pregnancy);
        return pregnancy;
    }

    private void addReading(String provider, String patient, String type, String value) {
        if (value == null) {
            return;
        }
        Measurement reading = new Measurement();
        reading.setType(type);
        reading.setDemographicId(Integer.valueOf(patient));
        reading.setProviderNo(provider);
        reading.setDataField(value);
        reading.setDateObserved(new Date());
        measurements.persist(reading);
    }
}
