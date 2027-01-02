/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObrDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Message;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obr;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obx;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Pid;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.lab.service.PathNetReportService;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Assembles {@link PathNetReportViewModel} for {@code lab/CA/BC/report.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class PathNetReportViewModelAssembler {

    private final Hl7PidDao pidDao;
    private final Hl7ObrDao obrDao;
    private final ProviderDao providerDao;

    /**
     * Creates the assembler.
     *
     * @param pidDao Hl7PidDao PathNet PID repository
     * @param obrDao Hl7ObrDao PathNet OBR/OBX repository
     * @param providerDao ProviderDao provider lookup repository
     */
    public PathNetReportViewModelAssembler(Hl7PidDao pidDao, Hl7ObrDao obrDao, ProviderDao providerDao) {
        this.pidDao = pidDao;
        this.obrDao = obrDao;
        this.providerDao = providerDao;
    }

    /**
     * Builds the single PathNet report view model.
     *
     * @param link Hl7Link link metadata record
     * @return PathNetReportViewModel immutable page model
     */
    public PathNetReportViewModel assemble(Hl7Link link) {
        int pid = link.getId();
        boolean signed = PathNetReportService.SIGNED.equals(link.getStatus());
        String signerName = "";
        String signedOn = "";
        if (signed) {
            Provider signer = link.getProviderNo() == null ? null : providerDao.getProvider(link.getProviderNo());
            signerName = signer == null ? Objects.toString(link.getProviderNo(), "") : signer.getFormattedName();
            if (link.getSignedOn() != null) {
                signedOn = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(link.getSignedOn());
            }
        }

        Hl7Pid hl7Pid = pidDao.find(pid);
        PathNetReportViewModel.Patient patient = null;
        if (hl7Pid != null) {
            String age = "";
            if (hl7Pid.getDateOfBirth() != null) {
                GregorianCalendar calendar = new GregorianCalendar();
                calendar.setTime(hl7Pid.getDateOfBirth());
                age = String.valueOf(MyDateFormat.getAge(
                        calendar.get(GregorianCalendar.YEAR),
                        calendar.get(GregorianCalendar.MONTH),
                        calendar.get(GregorianCalendar.DATE)));
            }
            patient = new PathNetReportViewModel.Patient(
                    Objects.toString(hl7Pid.getPatientName(), ""),
                    ConversionUtils.toDateString(hl7Pid.getDateOfBirth()),
                    Objects.toString(hl7Pid.getExternalId(), ""),
                    age,
                    Objects.toString(hl7Pid.getSex(), ""),
                    normalizeBreaks(hl7Pid.getPatientAddress()),
                    Objects.toString(hl7Pid.getHomeNumber(), ""));
        }

        List<PathNetReportViewModel.Order> orders = new ArrayList<>();
        for (Hl7Obr obr : obrDao.findByPid(pid)) {
            String fillerOrderNumber = Misc.check(obr.getFillerOrderNumber(), "");
            int labSeparator = fillerOrderNumber.indexOf('-', 3);
            String labLabel = labSeparator < 0 ? fillerOrderNumber : fillerOrderNumber.substring(0, labSeparator);
            orders.add(new PathNetReportViewModel.Order(
                    labLabel,
                    splitTilde(obr.getOrderingProvider()),
                    String.valueOf(obr.getRequestedDateTime()),
                    splitTilde(obr.getResultCopiesTo()),
                    String.valueOf(obr.getOberservationDateTime())));
        }

        List<PathNetReportViewModel.ResultItem> results = new ArrayList<>();
        boolean odd = true;
        String section = "";
        for (Object[] row : obrDao.findLabResultsByPid(pid)) {
            Hl7Obr obr = (Hl7Obr) row[0];
            Hl7Obx obx = (Hl7Obx) row[1];
            boolean showServiceHeader = obx.getSetId() == null || ConversionUtils.fromIntString(obx.getSetId()) == 1;
            boolean showSectionHeader = false;
            String sectionName = "";
            if (showServiceHeader && !section.equalsIgnoreCase(obr.getDiagnosticServiceSectId())) {
                section = Objects.toString(obr.getDiagnosticServiceSectId(), "");
                showSectionHeader = true;
                sectionName = obr.getDiagnosticServiceSectId() != null ? obr.getDiagnosticServiceSectId() : "Other";
            }
            boolean hasObxRow = obx.getSetId() != null;
            boolean showColumnHeader = "1".equals(obx.getSetId());
            if (showColumnHeader) {
                odd = true;
            }
            String rawFlag = Misc.check(obx.getAbnormalFlags(), "");
            boolean isNormal = "N".equalsIgnoreCase(rawFlag);
            String normalizedObxNote = normalizeBreaks(obx.getNote());
            String previewObxNote = normalizedObxNote.length() < 20
                    ? normalizedObxNote
                    : normalizedObxNote.substring(0, 20);
            results.add(new PathNetReportViewModel.ResultItem(
                    showSectionHeader,
                    sectionName,
                    showServiceHeader,
                    pathnetIdentifierLabel(obr.getUniversalServiceId()),
                    String.valueOf(obr.getResultsReportStatusChange()),
                    "f".equalsIgnoreCase(obr.getResultStatus()) ? "Final" : "Pending",
                    normalizedObxNote,
                    showColumnHeader,
                    hasObxRow,
                    pathnetIdentifierLabel(obx.getObservationIdentifier()),
                    isNormal ? "" : rawFlag,
                    !isNormal,
                    normalizeBreaks(obx.getObservationResults()),
                    Objects.toString(obx.getReferenceRange(), ""),
                    Objects.toString(obx.getUnits(), ""),
                    normalizedObxNote,
                    previewObxNote,
                    odd));
            odd = !odd;
        }

        List<String> notes = new ArrayList<>();
        for (Object[] row : pidDao.findDocNotes(pid)) {
            Hl7Message message = (Hl7Message) row[1];
            notes.add(message == null ? "" : Misc.check(message.getNotes(), ""));
        }

        return new PathNetReportViewModel(String.valueOf(pid), signed, signerName, signedOn, patient, orders, results, notes);
    }

    private static String pathnetIdentifierLabel(String value) {
        if (value == null) {
            return "";
        }
        int separator = value.indexOf(' ');
        return separator < 0 ? value : value.substring(separator + 1);
    }

    private static String normalizeBreaks(String value) {
        return value == null ? "" : value.replace("\\.br\\", " ");
    }

    private static List<String> splitTilde(String value) {
        if (value == null || value.isEmpty()) {
            return List.of();
        }
        return Arrays.asList(value.split("~", -1));
    }
}
