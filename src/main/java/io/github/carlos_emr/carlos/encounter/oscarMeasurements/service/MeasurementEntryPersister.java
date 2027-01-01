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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import java.util.Date;
import java.util.List;
import java.util.function.Predicate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * Stores entered measurement readings and their companion encounter note text in a dedicated transaction.
 *
 * @since 2027-01-01
 */
@Service
public class MeasurementEntryPersister {

    private final PlatformTransactionManager transactionManager;
    private final MeasurementDao measurementDao;
    private final CaseManagementManager caseManagementManager;

    public record Reading(String type, String value, String instruction, String comment, Date observed) {
    }

    /**
     * What one form brings into a chart.
     *
     * @param text     the readings as the chart notes them
     * @param openNote the note that is being written in the chart and gets the text, or null
     * @param ownNote  the note that holds nothing but the text, or null
     */
    public record Entry(String patient, String provider, List<Reading> readings, String text, String openNote,
                        CaseManagementNote ownNote) {
    }

    public MeasurementEntryPersister(PlatformTransactionManager transactionManager, MeasurementDao measurementDao,
                                     CaseManagementManager caseManagementManager) {
        this.transactionManager = transactionManager;
        this.measurementDao = measurementDao;
        this.caseManagementManager = caseManagementManager;
    }

    /** Stores all readings and any encounter note change in a single new transaction. */
    public void store(Entry entry, Predicate<String> draftWriter, FormSubmissionGuard.Claim claim, String ip) {
        var transaction = new TransactionTemplate(transactionManager);
        // The form counts as saved only when this transaction has committed.
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.executeWithoutResult(status -> {
            if (claim != null) {
                claim.storageStarted();
            }
            if (draftWriter != null && !draftWriter.test(entry.openNote() + entry.text())) {
                throw new NoteLockLostException();
            }
            entry.readings().forEach(reading -> store(reading, entry, ip));
            if (entry.ownNote() != null) {
                caseManagementManager.saveNoteSimple(entry.ownNote());
            }
        });
    }

    private void store(Reading reading, Entry entry, String ip) {
        Measurement measurement = new Measurement();
        measurement.setType(reading.type());
        measurement.setDemographicId(Integer.valueOf(entry.patient()));
        measurement.setProviderNo(entry.provider());
        measurement.setDataField(reading.value());
        measurement.setMeasuringInstruction(reading.instruction());
        measurement.setComments(reading.comment());
        measurement.setDateObserved(reading.observed());
        measurement.setAppointmentNo(0);
        measurementDao.persist(measurement);
        LogAction.addLogStrict(entry.provider(), LogConst.ADD, LogConst.CON_MEASUREMENT,
                String.valueOf(measurement.getId()), ip, entry.patient(), null);
    }
}
