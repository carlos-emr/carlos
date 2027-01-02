/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormGroup;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * Links a laboratory report with the requisition that ordered it: one of the Ontario forms of 2007 and 2010, or an
 * eForm of the group that the clinic names in {@code lab_req_eform_group}.
 *
 * <p>A report that is filed under a patient is linked only with a requisition of that patient. A report without a
 * patient has nothing to compare with, so it can be linked with every requisition.</p>
 */
@Service
public class RequisitionLinkService {

    private static final String FORM_2007 = "formLabReq07";
    private static final String FORM_2010 = "formLabReq10";
    private static final String EFORMS = "eform_data";

    /** A requisition that somebody has filled in. */
    public record Requisition(String table, Integer number, String form, String created, String patient) {
        public String reference() {
            return table + ":" + number;
        }
    }

    private final FormsDao forms;
    private final EFormGroupDao eformGroups;
    private final EFormDao eforms;
    private final EFormDataDao filledEForms;
    private final DemographicDao demographics;
    private final PatientLabRoutingDao filings;

    public RequisitionLinkService(FormsDao forms, EFormGroupDao eformGroups, EFormDao eforms, EFormDataDao filledEForms,
            DemographicDao demographics, PatientLabRoutingDao filings) {
        this.forms = forms;
        this.eformGroups = eformGroups;
        this.eforms = eforms;
        this.filledEForms = filledEForms;
        this.demographics = demographics;
        this.filings = filings;
    }

    /**
     * The requisitions that a report can be linked with.
     *
     * @param named the patient that the request names. It counts for a report that has no patient yet, and it chooses
     *         among the patients of a report that is filed under several.
     */
    public List<Requisition> findRequisitionsFor(String reportTable, Integer report, String named) {
        List<Integer> patients = findPatients(reportTable, report);
        if (patients.isEmpty()) {
            return findRequisitions(named);
        }
        Integer chosen = ConversionUtils.fromIntString(named);
        return findRequisitions(String.valueOf(patients.contains(chosen) ? chosen : patients.getFirst()));
    }

    /** The patients that a report is filed under, none while nobody has matched it. */
    private List<Integer> findPatients(String reportTable, Integer report) {
        String type = typeOf(reportTable);
        if (type == null || report == null) {
            return List.of();
        }
        return filings.findByLabNoAndLabType(report, type).stream().map(PatientLabRouting::getDemographicNo)
                .filter(patient -> patient != null && patient > 0).distinct().toList();
    }

    /** The type under which the reports of a table are filed; {@code null} for a table without reports. */
    private static String typeOf(String reportTable) {
        return switch (reportTable) {
            case "hl7TextMessage" -> "HL7";
            case "labPatientPhysicianInfo" -> "CML";
            case null, default -> null;
        };
    }

    private static boolean isReport(String reportTable, int report) {
        return typeOf(reportTable) != null && report > 0;
    }

    /** @param patient the number of the patient, or {@code null} for the requisitions of everybody */
    public List<Requisition> findRequisitions(String patient) {
        List<Requisition> found = new ArrayList<>();
        if (hasOntarioForms()) {
            for (Object[] form : forms.findIdFormCreatedAndPatientNameFromFormLabReq07(patient)) {
                found.add(new Requisition(FORM_2007, (Integer) form[0], "Lab Req 2007", day((Date) form[1]),
                        (String) form[2]));
            }
            for (Object[] form : forms.findIdFormCreatedAndPatientNameFromFormLabReq10(patient)) {
                found.add(new Requisition(FORM_2010, (Integer) form[0], "Lab Req 2010", day((Date) form[1]),
                        (String) form[2]));
            }
        }
        String group = CarlosProperties.getInstance().getProperty("lab_req_eform_group", "");
        if (!group.isEmpty()) {
            for (EFormGroup member : eformGroups.getByGroupName(group)) {
                found.addAll(findFilled(member.getFormId(), patient));
            }
        }
        return found;
    }

    private List<Requisition> findFilled(int eform, String patient) {
        EForm template = eforms.find(eform);
        String name = template == null ? String.valueOf(eform) : template.getFormName();
        List<EFormData> filled = patient == null ? filledEForms.findByFormId(eform)
                : filledEForms.findByDemographicIdAndFormId(ConversionUtils.fromIntString(patient), eform);
        return filled.stream().map(requisition -> {
            Demographic owner = demographics.getDemographicById(requisition.getDemographicId());
            return new Requisition(EFORMS, requisition.getId(), name, day(requisition.getFormDate()),
                    owner == null ? "" : owner.getFormattedName());
        }).toList();
    }

    /**
     * @param reference {@link Requisition#reference()}
     * @return {@code false} if there is no such requisition any more, if it is one of another patient, or if there
     *         can be no such report. The report then keeps the link that it has.
     */
    @Transactional
    public boolean link(String reportTable, int report, String reference) {
        String table = StringUtils.substringBefore(reference, ":");
        Integer number = LabPatientAccess.positiveIdentity(StringUtils.substringAfter(reference, ":"));
        String created = number == null ? null : findDay(table, number);
        if (created == null || !isReport(reportTable, report)) {
            return false;
        }
        List<Integer> patients = findPatients(reportTable, report);
        if (!patients.isEmpty() && patients.stream().noneMatch(patient -> isRequisitionOf(patient, table, number))) {
            return false;
        }
        Long link = LabRequestReportLink.getIdByReport(reportTable, (long) report);
        if (link == null) {
            LabRequestReportLink.save(table, number.longValue(), created, reportTable, (long) report);
        } else {
            LabRequestReportLink.update(link, table, number.longValue(), created);
        }
        return true;
    }

    /** @return {@code false} if there can be no such report. Nothing is changed then. */
    @Transactional
    public boolean unlink(String reportTable, int report) {
        if (!isReport(reportTable, report)) {
            return false;
        }
        LabRequestReportLink.delete(reportTable, (long) report);
        return true;
    }

    private boolean isRequisitionOf(Integer patient, String table, Integer number) {
        if (EFORMS.equals(table)) {
            return patient.equals(filledEForms.find(number).getDemographicId());
        }
        List<Object[]> filled = FORM_2007.equals(table)
                ? forms.findIdFormCreatedAndPatientNameFromFormLabReq07(patient.toString())
                : forms.findIdFormCreatedAndPatientNameFromFormLabReq10(patient.toString());
        return filled.stream().anyMatch(form -> number.equals(form[0]));
    }

    /** The day of the requisition, empty if it bears none; {@code null} if there is no such requisition. */
    private String findDay(String table, Integer number) {
        if (EFORMS.equals(table)) {
            EFormData requisition = filledEForms.find(number);
            return requisition == null ? null : day(requisition.getFormDate());
        }
        List<Object> days = List.of();
        if (hasOntarioForms() && FORM_2007.equals(table)) {
            days = forms.findFormCreatedFromFormLabReq07ById(number);
        } else if (hasOntarioForms() && FORM_2010.equals(table)) {
            days = forms.findFormCreatedFromFormLabReq10ById(number);
        }
        return days.isEmpty() ? null : day((Date) days.getFirst());
    }

    /** The tables of the two forms exist only in Ontario. */
    private static boolean hasOntarioForms() {
        return CarlosProperties.getInstance().isOntarioBillingRegion();
    }

    private static String day(Date date) {
        return UtilDateUtilities.DateToString(date, "yyyy-MM-dd");
    }
}
