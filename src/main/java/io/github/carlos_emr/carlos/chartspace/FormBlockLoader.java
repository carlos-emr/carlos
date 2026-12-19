/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayForm2Action;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Data logic of the ChartSpace Forms block (#4349).
 *
 * <p>Lists the started forms of the legacy eChart's Forms box ({@link EctDisplayForm2Action}): one
 * row per form type the patient has, dated and opened by the row the legacy "latest" shortcut opens
 * (last edited, then highest id), undated first and then most recently edited first. A lab
 * requisition with no report linked yet is flagged {@link RowFlag#NO_REPORT} (the legacy
 * {@code *name*}). The legacy box's menu of new forms is not reproduced yet.</p>
 *
 * @since 2026-11-30
 */
@Service
public class FormBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "forms";

    static final String LAB_REQUISITION_TABLE = "formLabReq07";

    private final SecurityInfoManager securityInfoManager;
    private final FormReads reads;

    @Autowired
    public FormBlockLoader(SecurityInfoManager securityInfoManager, EncounterFormDao encounterFormDao) {
        this(securityInfoManager, new LegacyFormReads(encounterFormDao));
    }

    /** Test seam: {@code reads} replaces the form reads. */
    FormBlockLoader(SecurityInfoManager securityInfoManager, FormReads reads) {
        this.securityInfoManager = securityInfoManager;
        this.reads = reads;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_form", "r", String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<Dated> dated = new ArrayList<>();
        for (EncounterForm form : reads.encounterForms()) {
            String table = form.getFormTable();
            if (EctFormData.isRemovedCaisiForm(form.getFormName()) || table == null || table.isEmpty()) {
                continue;
            }
            EctFormData.PatientForm latest = reads.latestPatientForm(String.valueOf(demographicNo), table, form.getFormName());
            if (latest == null) {
                continue;
            }
            Date edited = editedDate(latest.edited != null ? latest.getEdited() : "");
            List<RowFlag> flags = LAB_REQUISITION_TABLE.equals(table) && !reads.hasLabReport(latest.getFormId())
                    ? List.of(RowFlag.NO_REPORT) : List.of();
            String path = "/form/forwardshortcutname?formname="
                    + URLEncoder.encode(form.getFormName(), StandardCharsets.UTF_8)
                    + "&demographic_no=" + demographicNo + "&formId=latest";
            dated.add(new Dated(new RowBlockDto.Row(form.getFormName(), "", RowBlockDto.isoDay(edited), "", path,
                    flags), edited));
        }
        // The legacy order (NavBarDisplayDAO.DATESORT_ASC): undated first, then most recent first.
        dated.sort(Comparator.comparing(Dated::date, Comparator.nullsFirst(Comparator.<Date>reverseOrder())));
        return RowBlockDto.of(dated.stream().map(Dated::row).toList());
    }

    private static Date editedDate(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return new SimpleDateFormat(EctFormData.DATETIME_FORMAT).parse(value);
        } catch (ParseException unparseable) {
            return null;
        }
    }

    private record Dated(RowBlockDto.Row row, Date date) {
    }

    /** The reads the block makes, so a unit test can supply them. */
    interface FormReads {

        /** Every encounter form, in the legacy box's order. */
        List<EncounterForm> encounterForms();

        EctFormData.PatientForm latestPatientForm(String demographicNo, String table, String formName);

        /** Whether a lab report is linked to the lab requisition with this form id. */
        boolean hasLabReport(String requisitionFormId);
    }

    /** The legacy box's reads. Stateless: the loader is a shared bean. */
    static final class LegacyFormReads implements FormReads {

        /** The records FrmData.getShortcutFormValue opens instead of an XML form, in its order. */
        private static final Map<String, List<String>> SHORTCUT_REPLACEMENTS = Map.of(
                "AR1", List.of("AR2005", "AR"),
                "AR2", List.of("AR"));

        private final EncounterFormDao encounterFormDao;

        LegacyFormReads(EncounterFormDao encounterFormDao) {
            this.encounterFormDao = encounterFormDao;
        }

        @Override
        public List<EncounterForm> encounterForms() {
            List<EncounterForm> forms = new ArrayList<>(encounterFormDao.findAll());
            forms.sort(EncounterForm.BC_FIRST_COMPARATOR);
            return forms;
        }

        @Override
        public EctFormData.PatientForm latestPatientForm(String demographicNo, String table, String formName) {
            if (!"form".equals(table)) {
                return EctFormData.getShortcutLatestPatientForm(demographicNo, table);
            }
            EctFormData.PatientForm own = latestXmlRow(demographicNo, formName);
            if (own == null) {
                return null;
            }
            // FrmData.getShortcutFormValue opens the old XML antenatal pages in the records that
            // replaced them when the patient has one: AR1 the latest AR2005 row, else the latest AR
            // row; AR2 the latest AR row. Only when those have none does it open the XML row. The
            // block dates the row by the record the link opens, so the date is that record's.
            for (String replacement : SHORTCUT_REPLACEMENTS.getOrDefault(formName, List.of())) {
                EctFormData.PatientForm opened = latestRegisteredRow(demographicNo, replacement);
                if (opened != null) {
                    return opened;
                }
            }
            return own;
        }

        /**
         * The latest row of a form named by the shortcut, read from the table it is registered with
         * (the last registration, as FrmData does); {@code null} when it is not registered, has no
         * table or has no row for the patient.
         */
        private EctFormData.PatientForm latestRegisteredRow(String demographicNo, String formName) {
            List<EncounterForm> registered = encounterFormDao.findByFormName(formName);
            String table = registered.isEmpty() ? null : registered.get(registered.size() - 1).getFormTable();
            if (table == null || table.isEmpty()) {
                return null;
            }
            return "form".equals(table) ? latestXmlRow(demographicNo, formName)
                    : EctFormData.getShortcutLatestPatientForm(demographicNo, table);
        }

        /**
         * The shared XML table's latest row for one form, matched as FrmData.getShortcutFormValue
         * matches it: by name (with the two names used before the antenatal forms were migrated)
         * and highest row ID.
         */
        private EctFormData.PatientForm latestXmlRow(String demographicNo, String formName) {
            String legacyName = switch (formName) {
                case "AR1" -> "ar1_99_12";
                case "AR2" -> "ar2_99_08";
                default -> formName;
            };
            String id = encounterFormDao.findLatestPatientFormId("form", demographicNo, legacyName, false);
            if ("0".equals(id)) {
                return null;
            }
            return encounterFormDao.findPatientHistory("form", demographicNo, false).stream()
                    .filter(row -> Integer.toString(row.id()).equals(id))
                    .map(row -> new EctFormData.PatientForm(formName, row.id(), row.demographicNo(),
                            row.created(), row.edited()))
                    .findFirst().orElse(null);
        }

        @Override
        public boolean hasLabReport(String requisitionFormId) {
            Map<String, Object> link = LabRequestReportLink.getLinkByRequestId(LAB_REQUISITION_TABLE,
                    Long.valueOf(requisitionFormId));
            return link != null && link.get("report_id") != null;
        }
    }
}
