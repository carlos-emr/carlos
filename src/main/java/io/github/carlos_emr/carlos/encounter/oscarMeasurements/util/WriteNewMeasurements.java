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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

//used by eforms for writing measurements

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import java.util.*;

public class WriteNewMeasurements {

    private final MeasurementDao dao;

    /**
     * Creates a measurement writer backed by the given DAO.
     *
     * @param dao MeasurementDao used to persist new measurements
     */
    public WriteNewMeasurements(MeasurementDao dao) {
        this.dao = Objects.requireNonNull(dao, "dao must not be null");
    }

    /**
     * Persists a batch of measurement maps using the provided DAO.
     *
     * @param dao MeasurementDao used to persist each measurement
     * @param measures Vector of measurement attribute maps
     * @param demographicNo String patient demographic number
     * @param providerNo String recording provider number
     */
    static public void write(MeasurementDao dao, Vector measures, String demographicNo, String providerNo) {

        for (int i = 0; i < measures.size(); i++) {
            Hashtable measure = (Hashtable) measures.get(i);

            String inputValue = (String) measure.get("value");
            String inputType = (String) measure.get("type");
            String mInstrc = (String) measure.get("measuringInstruction");
            String comments = (String) measure.get("comments");
            String dateObserved = (String) measure.get("dateObserved");
            String dateEntered = (String) measure.get("dateEntered");
            // write....
            Measurement m = new Measurement();
            m.setType(inputType);
            m.setDemographicId(Integer.parseInt(demographicNo));
            m.setProviderNo(providerNo);
            m.setDataField(inputValue);
            m.setMeasuringInstruction(mInstrc);
            m.setComments(comments);
            m.setDateObserved(ConversionUtils.fromTimestampString(dateObserved));
            dao.persist(m);

        }

    }

    /**
     * Persists a single measurement map using the provided DAO.
     *
     * @param dao MeasurementDao used to persist the measurement
     * @param measure Hashtable of measurement attributes
     * @param demographicNo String patient demographic number
     * @param providerNo String recording provider number
     */
    static public void write(MeasurementDao dao, Hashtable measure, String demographicNo, String providerNo) {
        String inputValue = (String) measure.get("value");
        String inputType = (String) measure.get("type");
        String mInstrc = (String) measure.get("measuringInstruction");
        String comments = (String) measure.get("comments");
        String dateObserved = (String) measure.get("dateObserved");
        String dateEntered = (String) measure.get("dateEntered");
        // write....
        Measurement m = new Measurement();
        m.setType(inputType);
        m.setDemographicId(Integer.parseInt(demographicNo));
        m.setProviderNo(providerNo);
        m.setDataField(inputValue);
        m.setMeasuringInstruction(mInstrc);
        m.setComments(comments);
        m.setDateObserved(ConversionUtils.fromTimestampString(dateObserved));
        dao.persist(m);
    }

    public void write(final String followUpType, final String followUpValue, final String demographicNo,
                      final String providerNo, final java.util.Date dateObserved, final String comment) {
        Hashtable measure = new Hashtable();
        measure.put("value", followUpValue);
        measure.put("type", followUpType);
        measure.put("measuringInstruction", "");
        measure.put("comments", comment == null ? "" : comment);
        measure.put("dateObserved", UtilDateUtilities.DateToString(dateObserved, "yyyy-MM-dd HH:mm:ss"));
        measure.put("dateEntered", UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd HH:mm:ss"));
        write(this.dao, measure, demographicNo, providerNo);
    }
}
