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
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import java.text.ParseException;
import java.text.SimpleDateFormat;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormReportTool;
import io.github.carlos_emr.carlos.managers.EFormReportToolManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.EFormReportToolTo1;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.beans.BeanUtils;

public class EFormReportToolConverter extends AbstractConverter<EFormReportTool, EFormReportToolTo1> {

    private boolean eFormName = false;
    private boolean numRecordsInTable = false;

    private final EFormDao eformDao;
    private final EFormReportToolManager eformReportToolManager;

    private SimpleDateFormat dateFormatter = new SimpleDateFormat("yyyy-MM-dd");

    public EFormReportToolConverter() {
        this(false, false, null, null);
    }

    /**
     * Creates a converter with explicit dependencies for optional name and record-count lookups.
     *
     * @param eFormName boolean whether to load eForm display names
     * @param numRecordsInTable boolean whether to count rows in each report table
     * @param eformDao EFormDao eForm DAO used when {@code eFormName} is true
     * @param eformReportToolManager EFormReportToolManager manager used when {@code numRecordsInTable} is true
     */
    public EFormReportToolConverter(boolean eFormName, boolean numRecordsInTable,
                                    EFormDao eformDao, EFormReportToolManager eformReportToolManager) {
        this.eFormName = eFormName;
        this.numRecordsInTable = numRecordsInTable;
        this.eformDao = eformDao;
        this.eformReportToolManager = eformReportToolManager;
    }

    @Override
    // FindSecBugs BEAN_PROPERTY_INJECTION: Spring BeanUtils.copyProperties copies fixed JavaBean
    // descriptors between known CARLOS types; no user-controlled property name reaches the sink.
    @SuppressFBWarnings(value = "BEAN_PROPERTY_INJECTION",
            justification = "Spring BeanUtils.copyProperties copies fixed JavaBean descriptors between " +
                    "known CARLOS types; no user-controlled property name reaches the sink")
    public EFormReportTool getAsDomainObject(LoggedInInfo loggedInInfo, EFormReportToolTo1 t) throws ConversionException {
        EFormReportTool d = new EFormReportTool();
        BeanUtils.copyProperties(t, d);

        if (t.getExpiryDateString() != null && t.getExpiryDateString().length() > 0) {
            try {
                d.setExpiryDate(dateFormatter.parse(t.getExpiryDateString()));
            } catch (ParseException e) {
                MiscUtils.getLogger().error("Error", e);
            }
        }
        return d;
    }

    @Override
    // FindSecBugs BEAN_PROPERTY_INJECTION: Spring BeanUtils.copyProperties copies fixed JavaBean
    // descriptors between known CARLOS types; no user-controlled property name reaches the sink.
    @SuppressFBWarnings(value = "BEAN_PROPERTY_INJECTION",
            justification = "Spring BeanUtils.copyProperties copies fixed JavaBean descriptors between " +
                    "known CARLOS types; no user-controlled property name reaches the sink")
    public EFormReportToolTo1 getAsTransferObject(LoggedInInfo loggedInInfo, EFormReportTool d) throws ConversionException {
        EFormReportToolTo1 t = new EFormReportToolTo1();
        BeanUtils.copyProperties(d, t);

        if (eFormName) {
            EForm eform = eformDao.find(d.getEformId());
            if (eform != null) {
                t.setEformName(eform.getFormName());
            }
        }
        if (numRecordsInTable) {
            Integer i = eformReportToolManager.getNumRecords(loggedInInfo, d);
            if (i != null) {
                t.setNumRecordsInTable(i);
            }
        }

        return t;
    }


}
