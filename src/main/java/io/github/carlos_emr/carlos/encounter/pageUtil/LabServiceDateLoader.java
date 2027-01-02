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


package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.Date;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Attempts to determine service date for any given lab.
 *
 * @since 2026-12-29
 */
public class LabServiceDateLoader {

    private static final Logger logger = MiscUtils.getLogger();

    private final LabResultData labData;
    private final Factory.MappingSnapshot mapping;

    public LabServiceDateLoader(LabResultData labData) {
        this(labData, null);
    }

    LabServiceDateLoader(LabResultData labData, Factory.MappingSnapshot mapping) {
        this.labData = labData;
        this.mapping = mapping;
    }

    /**
     * Attempts to determine service date for the aggregated
     * lab.
     *
     * @return Returns the service date or null if date can
     * not be determined
     */
    public Date determineResultDate(LoggedInInfo loggedInInfo) {
        return LabServiceDateCache.parseServiceDate(getServiceDate(loggedInInfo));
    }

    private String getServiceDate(LoggedInInfo loggedInInfo) {
        String segmentId = labData.getSegmentID();
        MessageHandler handler = null;

        try {
            handler = getLocalHandler(segmentId);
        } catch (Exception e) {
            logger.error("Unable to get handler for " + labData, e);
        }

        if (handler == null) {
            return null;
        }

        String serviceDate = handler.getServiceDate();
        return serviceDate;
    }

    private MessageHandler getLocalHandler(String segmentId) {
        // Numeric report IDs overlap between source tables. Only HL7 IDs belong to this factory.
        if (!LabResultData.HL7TEXT.equals(labData.labType)) return null;
        return mapping == null ? Factory.getHandler(segmentId) : mapping.getHandler(segmentId);
    }
}
