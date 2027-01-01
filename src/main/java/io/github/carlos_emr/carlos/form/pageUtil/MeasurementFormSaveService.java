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
package io.github.carlos_emr.carlos.form.pageUtil;

import java.sql.SQLException;
import java.util.Date;
import java.util.List;
import java.util.Properties;

import org.apache.commons.validator.GenericValidator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDaoImpl.SearchCriteria;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.form.FrmRecordHelp;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * Persists XML-defined measurement form records and any Save &amp; Exit measurements inside a single
 * read-committed transaction so a failure in either step leaves neither persisted.
 *
 * @since 2026-12-31
 */
@Service
public class MeasurementFormSaveService {

    static final String DATE_FORMAT = "yyyy/MM/dd";

    private final PlatformTransactionManager platformTransactionManager;
    private final MeasurementDao measurementDao;

    /**
     * Creates the save service with the transaction manager and measurement DAO.
     *
     * @param platformTransactionManager PlatformTransactionManager transaction manager binding JDBC and JPA writes
     * @param measurementDao MeasurementDao DAO used to check for duplicates and persist measurements
     */
    public MeasurementFormSaveService(PlatformTransactionManager platformTransactionManager,
            MeasurementDao measurementDao) {
        this.platformTransactionManager = platformTransactionManager;
        this.measurementDao = measurementDao;
    }

    /**
     * One measurement that Save &amp; Exit records in the same transaction as the form row.
     *
     * @param type EctMeasurementTypesBean measurement definition metadata
     * @param value String validated measurement value
     * @param observationDate String observation date in {@code yyyy-MM-dd} format
     * @param comments String optional clinician comments
     */
    public record PendingMeasurement(EctMeasurementTypesBean type, String value, String observationDate,
            String comments) {
    }

    /** Carries a form-row {@link SQLException} out of the transaction callback, which may only throw unchecked. */
    private static final class FormRecordSaveFailure extends RuntimeException {
        FormRecordSaveFailure(SQLException cause) {
            super(cause);
        }

        @Override
        public synchronized SQLException getCause() {
            return (SQLException) super.getCause();
        }
    }

    /**
     * Inserts the form row and records the measurements in one transaction, so a failure of either
     * leaves neither (issue #4674). The legacy form insert runs through {@link FrmRecordHelp}, whose
     * JDBC connection comes from {@code DataSourceUtils} and so joins the transaction the JPA
     * transaction manager binds; the measurement DAO writes through the same transaction.
     *
     * @param trustedFormName String registry-validated form suffix
     * @param props Properties validated form properties to insert
     * @param demographicNo String canonical patient identifier
     * @param providerNo String signed-in provider identifier
     * @param measurements List&lt;PendingMeasurement&gt; measurements to append alongside the form insert
     * @return int the new form row's id
     * @throws SQLException when the form row cannot be inserted; nothing is written
     */
    public int saveFormAndMeasurements(String trustedFormName, Properties props, String demographicNo,
            String providerNo, List<PendingMeasurement> measurements) throws SQLException {
        TransactionTemplate transaction = new TransactionTemplate(platformTransactionManager);
        // The patient's row is locked after the rights were read. Without this level the checks for a newer revision and
        // for a measurement that exists already would still see the time before the lock, and miss what another save did.
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        // The callback's result is nullable in TransactionTemplate's signature; carrying the id out
        // of a void callback keeps the int contract without a null check that can never fire.
        int[] savedFormId = new int[1];
        try {
            transaction.executeWithoutResult(status ->
                    savedFormId[0] = appendMeasurements(trustedFormName, props, demographicNo, providerNo, measurements));
            return savedFormId[0];
        } catch (FormRecordSaveFailure failure) {
            throw failure.getCause();
        }
    }

    private int appendMeasurements(String trustedFormName, Properties props, String demographicNo,
            String providerNo, List<PendingMeasurement> measurements) {
        final int saved;
        try {
            FrmRecordHelp frh = new FrmRecordHelp();
            frh.setDateFormat(DATE_FORMAT);
            saved = frh.saveFormRecord(props, setupFormSaveSql(trustedFormName), demographicNo);
        } catch (SQLException e) {
            throw new FormRecordSaveFailure(e);
        }
        for (PendingMeasurement measurement : measurements) {
            write2MeasurementTable(demographicNo, providerNo, measurement.type(), measurement.value(),
                    measurement.observationDate(), measurement.comments());
        }
        return saved;
    }

    private boolean write2MeasurementTable(String demographicNo, String providerNo,
            EctMeasurementTypesBean mt, String inputValue, String dateObservedString, String comments) {
        boolean newDataAdded = false;
        if (!GenericValidator.isBlankOrNull(inputValue)) {
            SearchCriteria criteria = new SearchCriteria();
            criteria.setDemographicNo(demographicNo);
            criteria.setType(mt.getType());
            criteria.setDataField(inputValue);
            criteria.setMeasuringInstrc(mt.getMeasuringInstrc());
            criteria.setComments(comments);

            Date dateObserved = UtilDateUtilities.StringToDate(dateObservedString, "yyyy-MM-dd");
            criteria.setDateObserved(dateObserved);

            // Find if the same data has already been entered into the system
            List<Measurement> measurements = measurementDao.find(criteria);

            if (measurements.isEmpty()) {
                newDataAdded = true;

                Measurement measurement = new Measurement();
                measurement.setType(mt.getType());
                measurement.setDemographicId(Integer.parseInt(demographicNo));
                measurement.setProviderNo(providerNo);
                measurement.setDataField(inputValue);
                measurement.setMeasuringInstruction(mt.getMeasuringInstrc());
                measurement.setComments(comments);
                measurement.setDateObserved(dateObserved);

                measurementDao.persist(measurement);
            }
        }

        return newDataAdded;
    }

    private String setupFormSaveSql(String trustedFormName) {
        // Table identifiers cannot be JDBC-bound. trustedFormName is the bare
        // suffix for a registered SetupForm table; values remain JDBC bind parameters.
        // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
        return "SELECT * FROM form" + trustedFormName + " WHERE demographic_no=? AND ID=0"; // NOSONAR javasecurity:S2077 -- validated form table suffix; values are bound
    }
}
