package io.github.carlos_emr.carlos.integration.fhir.builder;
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

import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.integration.fhir.model.Sender;
import io.github.carlos_emr.carlos.integration.fhir.resources.Settings;

import io.github.carlos_emr.CarlosProperties;


public final class SenderFactory {

    private static String buildName = CarlosProperties.getInstance().getProperty("buildtag", "UNKNOWN");
    private static String senderEndpoint = CarlosProperties.getInstance().getProperty("ws_endpoint_url_base", "UNKNOWN");
    private static String vendorName = "Oscar EMR";
    private static String softwareName = "Oscar";

    /**
     * Builds a default sender populated from the supplied clinic DAO.
     *
     * @param clinicDao ClinicDAO DAO used to load clinic metadata, or {@code null} to omit clinic data
     * @return Sender configured sender instance
     */
    public static final Sender getSender(ClinicDAO clinicDao) {
        return init(null, clinicDao);
    }

    /**
     * Builds a sender using the supplied settings and clinic DAO.
     *
     * @param settings Settings optional FHIR transport settings
     * @param clinicDao ClinicDAO DAO used to load clinic metadata, or {@code null} to omit clinic data
     * @return Sender configured sender instance
     */
    public static final Sender getSender(Settings settings, ClinicDAO clinicDao) {
        return init(settings, clinicDao);
    }

    private static Sender init(Settings settings, ClinicDAO clinicDao) {
        Sender sender = null;

        if (settings != null && !settings.isIncludeSenderEndpoint()) {
            sender = new Sender(vendorName, softwareName, buildName);
        } else {
            sender = new Sender(vendorName, softwareName, buildName, senderEndpoint);
        }

        if (clinicDao != null) {
            Clinic clinic = clinicDao.getClinic();
            sender.setClinic(clinic);
        }

        return sender;
    }
}
