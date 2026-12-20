/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.sql.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Chart defaults are evaluated only for new rows. A historical form always owns its original values. */
final class NativeRowPrefill {
    private static final String P_NAME = "pName";
    private static final String PATIENT_NAME = "patientName";
    private static final String FORM_DATE = "formDate";
    private static final String FIRST_PAGE_DATE = "pg1_formDate";
    private static final String SURNAME = "c_surname";
    private static final String GIVEN_NAME = "c_givenName";
    private static final String CLINIC_NAME = "cl_name";
    private static final String CLINIC_ADDRESS_LINE_1 = "cl_address1";
    private static final String CLINIC_ADDRESS_LINE_2 = "cl_address2";
    private static final String CLINIC_PHONE = "cl_phone";
    private static final String CLINIC_FAX = "cl_fax";
    private static final String CLIENT_NAME = "clientName";
    private static final String CLIENT_ADDRESS = "clientAddress";
    private static final String CLIENT_BIRTH_DATE = "clientDOB";
    private static final String CLINIC_NAME_DETAIL = "clinicName";

    private NativeRowPrefill() {}

    record Initial(Map<String, String> values, boolean referralUnavailable) {
        @Override public String toString() { return "Initial[redacted]"; }
    }

    static Demographic chart(LoggedInInfo actor, int patient) {
        var chart = SpringUtils.getBean(DemographicManager.class).getDemographic(actor, patient);
        if (chart == null || !Integer.valueOf(patient).equals(chart.getDemographicNo())) {
            throw new SecurityException("Chart not available");
        }
        return chart;
    }

    static Initial load(NativeRowForm form, LoggedInInfo actor, int patient, boolean referralAccess, LocalDate today) {
        var chart = chart(actor, patient);
        var clinic = form == NativeRowForm.COUNSELING || form == NativeRowForm.CHART_CHECKLIST
                || form == NativeRowForm.LETTERHEAD
                ? SpringUtils.getBean(ClinicDAO.class).getClinic() : null;
        var values = fresh(form, chart, clinic, today);
        if (form.screening()) values.put("c_phoneAlt2", NativeAntenatalWorkflow.cell(patient));
        if (form == NativeRowForm.HEALTH_PASSPORT) NativePassportWorkflow.physician(values, chart);
        if (form == NativeRowForm.INVOICE) {
            var provider = Objects.requireNonNull(actor.getLoggedInProvider(), "Signatory unavailable");
            values.put("signature", " " + text(provider.getFirstName()) + " " + text(provider.getLastName()));
        }
        if (form == NativeRowForm.MENTAL_HEALTH) {
            var provider = Objects.requireNonNull(actor.getLoggedInProvider(), "Referrer unavailable");
            values.put("c_referredBy", text(provider.getLastName()) + ", " + text(provider.getFirstName()));
        }
        if (form == NativeRowForm.LETTERHEAD) {
            var provider = Objects.requireNonNull(actor.getLoggedInProvider(), "Letter author unavailable");
            values.put("doc_name", "Dr. " + text(provider.getFirstName()) + " " + text(provider.getLastName()));
            boolean filled = NativeRowReferral.prefill(values, chart.getFamilyDoctorNumber(), referralAccess,
                    NativeRowReferral::matches);
            return new Initial(values, !filled);
        }
        return new Initial(values, false);
    }

    static Map<String, String> fresh(NativeRowForm form, Demographic chart, Clinic clinic, LocalDate today) {
        var values = new HashMap<String, String>();
        for (var column : form.columns.values()) {
            // Sparse saves do not post untouched inputs. Empty strings are invalid SQL dates and times.
            boolean nullableValue = column.kind() == null || "date".equals(column.type()) || "time".equals(column.type());
            String blank = nullableValue ? null : "";
            values.put(column.name(), column.flag() ? "0" : blank);
        }
        values.put("demographic_no", chart.getDemographicNo().toString());
        values.put("formCreated", today.toString());
        switch (form) {
            case CHF -> {
                values.put(P_NAME, patientName(chart));
                values.put("birthDate", birth(chart, "/"));
                values.put("sex", text(chart.getSex()));
            }
            case LAB, LAB_2007, LAB_2010 -> order(form, values, chart, today);
            case ALPHA, MMSE, PALLIATIVE_CARE, PERI_MENOPAUSAL -> examination(form, values, chart, today);
            case BCAR, BCAR2007, BCAR2012 -> NativeAntenatalWorkflow.fresh(form, values, chart, today);
            case GROWTH, GROWTH_INFANT -> values.put(PATIENT_NAME,
                    text(chart.getFirstName()).trim() + " " + text(chart.getLastName()).trim());
            case ANNUAL, ANNUAL_V2 -> {
                values.put(P_NAME, patientName(chart));
                values.put("age", age(chart, today));
                values.put(FORM_DATE, today.toString());
            }
            case INVOICE -> invoice(values, chart, today);
            case MENTAL_HEALTH -> mentalHealth(values, chart, today);
            case HEALTH_PASSPORT -> {
                values.put("pg1_patientName", patientName(chart));
                values.put("pg1_phn", text(chart.getHin()));
                // Demographic getters already apply the canonical PhoneColumn presentation.
                values.put("pg1_phone", text(chart.getPhone()) + "  " + text(chart.getPhone2()));
                values.put(FIRST_PAGE_DATE, today.toString());
            }
            case BC_INR -> {
                values.put(SURNAME, text(chart.getLastName()));
                values.put(GIVEN_NAME, text(chart.getFirstName()));
                values.put("c_phone1", text(chart.getPhone()));
                values.put("c_phone2", text(chart.getPhone2()));
                // The remaining demographics were never posted by the native INR editor.
                // They stay null on new records, and historical snapshots carry them intact.
            }
            case NEWBORN, NEWBORN_2008 -> newborn(form, values, chart, today);
            case BIRTH, BIRTH_2008 -> {
                values.putAll(NativeBirthWorkflow.demographic(chart));
                values.put(FIRST_PAGE_DATE, today.toString());
            }
            case LETTERHEAD -> letterhead(values, chart, clinic, today);
            case CHART_CHECKLIST -> checklist(values, chart, clinic);
            case IMMUN_ALLERGY -> {
                values.put(SURNAME, text(chart.getLastName()));
                values.put(GIVEN_NAME, text(chart.getFirstName()));
            }
            case ADF_V2 -> {
                values.put("c_patientname", patientName(chart));
                values.put("sigDate", today.toString());
            }
            case MENTAL_1, MENTAL_14 -> client(form, values, chart);
            case COUNSELING -> counseling(values, chart, clinic);
            case MENTAL_42, SELF_ASSESSMENT, POSITION_HAZARD -> {
                // The originals show blank editable prompts, including the signature controls.
            }
            default -> throw new IllegalArgumentException("Unknown native prefill policy");
        }
        return values;
    }

    private static void order(NativeRowForm form, Map<String, String> values, Demographic chart, LocalDate today) {
        values.put(PATIENT_NAME, patientName(chart));
        values.put("sex", text(chart.getSex()));
        values.put("patientAddress", text(chart.getAddress()));
        values.put("patientCity", text(chart.getCity()));
        values.put("patientPC", text(chart.getPostal()));
        values.put("phoneNumber", text(chart.getPhone()));
        if (form == NativeRowForm.LAB_2010) values.put(NativeLetterheads.FIELD, "-1");
        if (form != NativeRowForm.LAB) {
            values.put("patientLastName", text(chart.getLastName()));
            values.put("patientFirstName", text(chart.getFirstName()));
            values.put("patientChartNo", text(chart.getChartNo()));
            values.put("b_dateSigned", today.toString());
        }
    }

    private static void examination(NativeRowForm form, Map<String, String> values, Demographic chart, LocalDate today) {
        values.put(P_NAME, patientName(chart));
        if (form == NativeRowForm.MMSE || form == NativeRowForm.PERI_MENOPAUSAL) {
            values.put("age", age(chart, today));
        }
        if (form == NativeRowForm.MMSE) {
            values.put(FORM_DATE, today.toString());
            values.put("sex", text(chart.getSex()));
        }
    }

    private static void invoice(Map<String, String> values, Demographic chart, LocalDate today) {
        values.put(PATIENT_NAME, text(chart.getFirstName()) + " " + text(chart.getLastName()));
        values.put("patientSex", text(chart.getSex()));
        values.put("c_address", text(chart.getAddress()));
        values.put("c_address2", text(chart.getCity()) + "," + text(chart.getProvince()) + "   " + text(chart.getPostal()));
        values.put("c_phone", text(chart.getPhone()) + "  " + text(chart.getPhone2()));
        values.put("c_phn", text(chart.getHin()) + text(chart.getVer()) + "(" + text(chart.getHcType()) + ")");
        values.put("dateOfBirth", birth(chart, "/"));
        values.put("date_signature", today.toString());
        values.put("date_invoice", today.toString());
    }

    private static void mentalHealth(Map<String, String> values, Demographic chart, LocalDate today) {
        values.put("c_pName", patientName(chart));
        values.put("c_sex", text(chart.getSex()));
        values.put("c_homePhone", text(chart.getPhone()));
        values.put("c_address", text(chart.getAddress()) + ", " + text(chart.getCity()) + ", "
                + text(chart.getProvince()) + " " + text(chart.getPostal()));
        values.put("c_referralDate", today.toString());
        try {
            LocalDate dob = LocalDate.parse(birth(chart, "-"));
            if (dob.getYear() >= 1000 && !dob.isAfter(today)) values.put("c_birthDate", dob.toString());
        } catch (DateTimeException _) {
            // Leave an incomplete chart DOB unset instead of inventing a date.
        }
    }

    private static void newborn(NativeRowForm form, Map<String, String> values, Demographic chart, LocalDate today) {
        values.putAll(NativeNewbornWorkflow.demographic(chart));
        if (form == NativeRowForm.NEWBORN) {
            values.put("c_motherName", text(chart.getFirstName()) + " " + text(chart.getLastName()));
            for (int page = 1; page <= 3; page++) values.put("pg" + page + "_formDate", today.toString());
        } else {
            values.put("MothersName", patientName(chart));
            values.put("MothersAge", age(chart, today));
            values.put(FIRST_PAGE_DATE, java.time.format.DateTimeFormatter
                    .ofPattern("dd/MM/uuuu", java.util.Locale.ROOT).format(today));
        }
    }

    private static void letterhead(Map<String, String> values, Demographic chart, Clinic clinic, LocalDate today) {
        if (clinic == null) throw new IllegalStateException("Clinic data unavailable");
        values.put(CLINIC_NAME, text(clinic.getClinicName()));
        values.put(CLINIC_ADDRESS_LINE_1, text(clinic.getClinicAddress()));
        values.put(CLINIC_ADDRESS_LINE_2, text(clinic.getClinicCity()) + ", " + text(clinic.getClinicProvince())
                + ", " + text(clinic.getClinicPostal()));
        values.put(CLINIC_PHONE, text(clinic.getClinicPhone()));
        values.put(CLINIC_FAX, text(clinic.getClinicFax()));
        values.put("consultTime", today.toString());
        values.put("p_name", patientName(chart));
        values.put("p_address1", text(chart.getAddress()));
        values.put("p_address2", text(chart.getCity()) + ", " + text(chart.getProvince()) + " " + text(chart.getPostal()));
        values.put("p_phone", text(chart.getPhone()));
        values.put("p_birthdate", birth(chart, "/"));
        values.put("p_healthcard", (text(chart.getHin()) + " " + text(chart.getVer())).strip());
        values.put(NativeRowReferral.KEY, null);
    }

    private static void checklist(Map<String, String> values, Demographic chart, Clinic clinic) {
        if (clinic == null) throw new IllegalStateException("Clinic data unavailable");
        values.put("c_clinicName", text(clinic.getClinicName()));
        values.put(SURNAME, text(chart.getLastName()));
        values.put(GIVEN_NAME, text(chart.getFirstName()));
    }

    private static void client(NativeRowForm form, Map<String, String> values, Demographic chart) {
        values.put(CLIENT_NAME, patientName(chart));
        if (form == NativeRowForm.MENTAL_1) {
            values.put(CLIENT_ADDRESS, String.join(" ", text(chart.getAddress()),
                    text(chart.getCity()), text(chart.getProvince()), text(chart.getPostal())));
        } else {
            values.put(CLIENT_BIRTH_DATE, birth(chart, "/"));
        }
    }

    private static void counseling(Map<String, String> values, Demographic chart, Clinic clinic) {
        if (clinic == null) throw new IllegalStateException("Clinic data unavailable");
        values.put(CLINIC_NAME, text(clinic.getClinicName()));
        values.put(CLINIC_ADDRESS_LINE_1, text(clinic.getClinicAddress()));
        values.put(CLINIC_ADDRESS_LINE_2, text(clinic.getClinicCity()));
        values.put(CLINIC_PHONE, text(clinic.getClinicPhone()));
        values.put(CLINIC_FAX, text(clinic.getClinicFax()));
        values.put("p_name", text(chart.getFormattedName()));
        values.put("p_address1", text(chart.getAddress()) + ", " + text(chart.getCity()));
        values.put("p_address2", text(chart.getProvince()) + ", " + text(chart.getPostal()));
        values.put("p_phone", text(chart.getPhone()));
        values.put("p_birthdate", birth(chart, "-"));
        values.put("p_healthcard", text(chart.getHin()));
    }

    private static String patientName(Demographic chart) {
        return text(chart.getLastName()) + ", " + text(chart.getFirstName());
    }

    private static String age(Demographic chart, LocalDate today) {
        try {
            LocalDate born = LocalDate.parse(birth(chart, "-"));
            if (born.getYear() < 1 || born.isAfter(today)) return "";
            // The historical column contains a localized age snapshot, including days, weeks and months.
            return io.github.carlos_emr.carlos.util.UtilDateUtilities.calcAgeAtDate(Date.valueOf(born), Date.valueOf(today));
        } catch (DateTimeException _) {
            // A partial or invalid chart DOB cannot supply a reliable age.
            return "";
        }
    }

    static String birth(Demographic chart, String separator) {
        String year = text(chart.getYearOfBirth());
        String month = text(chart.getMonthOfBirth());
        String day = text(chart.getDateOfBirth());
        if (year.isBlank() && month.isBlank() && day.isBlank()) return "";
        return String.join(separator, year, two(month), two(day));
    }

    private static String two(String value) {
        return value.matches("\\d") ? "0" + value : value;
    }

    private static String text(String value) {
        return Objects.requireNonNullElse(value, "");
    }

    static Map<String, String> details(NativeRowForm form, Map<String, String> row) {
        return switch (form) {
            case CHF -> Map.of(CLIENT_NAME, text(row.get(P_NAME)), CLIENT_BIRTH_DATE, text(row.get("birthDate")),
                    "clientSex", text(row.get("sex")));
            case ADF_V2 -> Map.of(CLIENT_NAME, text(row.get("c_patientname")));
            case LETTERHEAD -> Map.of("providerName", text(row.get("doc_name")),
                    CLINIC_NAME_DETAIL, text(row.get(CLINIC_NAME)), "clinicAddress", text(row.get(CLINIC_ADDRESS_LINE_1)),
                    "clinicCity", text(row.get(CLINIC_ADDRESS_LINE_2)), "clinicPhone", text(row.get(CLINIC_PHONE)),
                    "clinicFax", text(row.get(CLINIC_FAX)));
            case CHART_CHECKLIST -> Map.of(CLINIC_NAME_DETAIL, text(row.get("c_clinicName")));
            case IMMUN_ALLERGY -> Map.of(CLIENT_NAME, text(row.get(SURNAME)) + ", " + text(row.get(GIVEN_NAME)));
            case MMSE -> Map.of(CLIENT_NAME, text(row.get(P_NAME)), "clientAge", text(row.get("age")),
                    "clientSex", text(row.get("sex")), FORM_DATE, text(row.get(FORM_DATE)).replace('-', '/'));
            case PALLIATIVE_CARE -> Map.of(CLIENT_NAME, text(row.get(P_NAME)));
            case PERI_MENOPAUSAL -> Map.of(CLIENT_NAME, text(row.get(P_NAME)), "clientAge", text(row.get("age")));
            case MENTAL_1 -> Map.of(CLIENT_NAME, text(row.get(CLIENT_NAME)),
                    CLIENT_ADDRESS, text(row.get(CLIENT_ADDRESS)));
            case MENTAL_14 -> Map.of(CLIENT_NAME, text(row.get(CLIENT_NAME)),
                    CLIENT_BIRTH_DATE, text(row.get(CLIENT_BIRTH_DATE)));
            case COUNSELING -> Map.of(CLINIC_NAME_DETAIL, text(row.get(CLINIC_NAME)),
                    "clinicAddress", text(row.get(CLINIC_ADDRESS_LINE_1)), "clinicCity", text(row.get(CLINIC_ADDRESS_LINE_2)),
                    "clinicPhone", text(row.get(CLINIC_PHONE)), "clinicFax", text(row.get(CLINIC_FAX)));
            default -> Map.of();
        };
    }
}
