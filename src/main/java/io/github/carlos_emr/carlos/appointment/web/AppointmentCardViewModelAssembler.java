/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2012- Centre de Medecine Integree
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * and for Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/appointmentviewrecordcard.jsp
 * and WEB-INF/jsp/appointment/printappointment.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.appointment.web;

import java.text.SimpleDateFormat;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.AppointmentCardContact;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.ClinicLogoUtility;

/**
 * Builds view models for the appointment card and receipt pages without exposing DAOs or utilities to JSPs.
 *
 * @since 2027-01-01
 */
@Service
public class AppointmentCardViewModelAssembler {

    private static final String CARD_DATE_PATTERN = "EEE, d MMM yyyy";
    private static final String CARD_TIME_PATTERN = "h:mm aaa";

    private final ProviderDao providerDao;
    private final ClinicDAO clinicDao;
    private final UserPropertyDAO userPropertyDao;

    /**
     * Creates the assembler with the DAOs needed to populate card and receipt view models.
     *
     * @param providerDao     ProviderDao used to look up the appointment provider
     * @param clinicDao       ClinicDAO used to look up clinic address and contact defaults
     * @param userPropertyDao UserPropertyDAO used to resolve card contact overrides and receipt printer settings
     */
    public AppointmentCardViewModelAssembler(ProviderDao providerDao, ClinicDAO clinicDao,
                                             UserPropertyDAO userPropertyDao) {
        this.providerDao = providerDao;
        this.clinicDao = clinicDao;
        this.userPropertyDao = userPropertyDao;
    }

    /**
     * Assembles the printable appointment card view model for the given appointment.
     *
     * @param appointment Appointment loaded for the card view
     * @return AppointmentCardViewModel immutable display model for {@code appointmentviewrecordcard.jsp}
     */
    public AppointmentCardViewModel assemble(Appointment appointment) {
        Clinic clinic = clinicDao.getClinic();
        Provider provider = providerDao.getProvider(appointment.getProviderNo());
        String salutation = provider != null && "doctor".equalsIgnoreCase(provider.getProviderType()) ? "Dr." : "";
        String defaultFirstLine = provider == null ? ""
                : salutation + " " + provider.getFirstName() + " " + provider.getLastName();
        String defaultPhone = clinic == null ? "" : clinic.getClinicPhone();
        String defaultFax = clinic == null ? "" : clinic.getClinicFax();

        // What Preferences saved for the provider, else the older keys, else the defaults above (issue #5134).
        AppointmentCardContact card = AppointmentCardContact.resolve(
                userPropertyDao, appointment.getProviderNo(), defaultFirstLine, defaultPhone, defaultFax);
        String firstLine = card.name();
        String phone = card.phone();
        String fax = card.fax();

        String appointmentDate = appointment.getAppointmentDate() == null ? ""
                : new SimpleDateFormat(CARD_DATE_PATTERN).format(appointment.getAppointmentDate());
        String appointmentTime = appointment.getStartTime() == null ? ""
                : new SimpleDateFormat(CARD_TIME_PATTERN).format(appointment.getStartTime());

        return new AppointmentCardViewModel(
                ClinicLogoUtility.resolveAppointmentCardLogo() != null,
                firstLine,
                provider == null ? "" : provider.getSpecialty(),
                clinic == null ? "" : clinic.getClinicAddress(),
                clinic == null ? "" : clinic.getClinicCity(),
                clinic == null ? "" : clinic.getClinicProvince(),
                clinic == null ? "" : clinic.getClinicPostal(),
                phone,
                fax,
                appointment.getName(),
                appointmentDate,
                appointmentTime);
    }

    /**
     * Assembles the appointment receipt wrapper view model for the signed-in provider.
     *
     * @param currentUserNo String provider number of the signed-in user
     * @param appointmentNo String appointment identifier query parameter, possibly {@code null}
     * @return AppointmentReceiptViewModel immutable display model for {@code printappointment.jsp}
     */
    public AppointmentReceiptViewModel assembleReceipt(String currentUserNo, String appointmentNo) {
        String defaultPrinterName = "";
        boolean silentPrint = false;
        UserProperty printerProp = userPropertyDao.getProp(currentUserNo, UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT);
        if (printerProp != null) {
            defaultPrinterName = StringUtils.noNull(printerProp.getValue());
        }
        UserProperty silentProp = userPropertyDao.getProp(currentUserNo,
                UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT_SILENT_PRINT);
        if (silentProp != null && "yes".equalsIgnoreCase(silentProp.getValue())) {
            silentPrint = true;
        }
        return new AppointmentReceiptViewModel(defaultPrinterName, silentPrint, StringUtils.noNull(appointmentNo));
    }
}
