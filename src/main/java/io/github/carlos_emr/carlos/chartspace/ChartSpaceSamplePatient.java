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

import io.github.carlos_emr.carlos.commn.model.Demographic;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The made-up patients of the ChartSpace template editor (#4349): a provider edits their layout on
 * one of these, never on a real chart, so changing a layout never opens anyone's health record.
 * Nothing here is read from or written to the database; every value is invented and marked FAKE.
 *
 * <p>Three samples show how a layout looks with no data, some and a lot. The boxes' rows come from
 * the page ({@code chartspace-samples.js}); the patient bar's details from here, a value for every
 * patient item the header can place, so any item added in the editor shows at once.</p>
 *
 * @since 2026-12-09
 */
public final class ChartSpaceSamplePatient {

    /** One of the template editor's patients. */
    public enum Sample {
        /** A new chart: name, date of birth and sex only, and no data in any box. */
        NONE("none"),
        /** A chart with a few rows in most boxes. */
        SOME("some"),
        /** A long-standing chart: every detail recorded, and more rows than most boxes show. */
        LOTS("lots");

        private final String id;

        Sample(String id) {
            this.id = id;
        }

        /** @return the id the page and its address use */
        public String id() {
            return id;
        }

        /**
         * @param id a requested sample
         * @return the sample, or empty for an unknown id
         */
        public static Optional<Sample> fromId(String id) {
            return Arrays.stream(values()).filter(sample -> sample.id.equals(id)).findFirst();
        }
    }

    private ChartSpaceSamplePatient() {
    }

    /**
     * The sample as a patient record that lives only in memory: never saved, never looked up.
     *
     * @param sample the sample
     * @return a new record
     */
    public static Demographic patient(Sample sample) {
        Demographic patient = switch (sample) {
            case NONE -> new Demographic(null, "FAKE-New", "FAKE-Chart");
            case SOME -> new Demographic(null, "FAKE-Sample", "FAKE-Patient");
            case LOTS -> new Demographic(null, "FAKE-Busy", "FAKE-Record");
        };
        patient.setYearOfBirth(sample == Sample.LOTS ? "1948" : "1979");
        patient.setMonthOfBirth("04");
        patient.setDateOfBirth("12");
        patient.setSex(sample == Sample.SOME ? "M" : "F");
        return patient;
    }

    /**
     * The patient bar's details for the sample: one for every patient item a header can place
     * ({@link ChartSpaceHeaderItem.Kind#PATIENT}), except those the sample leaves unrecorded (the
     * new chart records only its name, age, date of birth and sex). No value links anywhere.
     *
     * @param sample the sample
     * @param locale the display locale, for the age
     * @return item id to value, in the items' order
     */
    public static Map<String, ChartSpaceHeaderViewModelAssembler.Value> headerValues(Sample sample, Locale locale) {
        Demographic patient = patient(sample);
        Map<String, String> text = new LinkedHashMap<>();
        text.put(ChartSpaceHeaderItem.NAME.id(), patient.getFullName());
        text.put(ChartSpaceHeaderItem.AGE.id(), ChartSpaceHeaderViewModelAssembler.age(patient, locale));
        text.put(ChartSpaceHeaderItem.DATE_OF_BIRTH.id(), patient.getBirthDayAsString());
        text.put(ChartSpaceHeaderItem.SEX.id(), patient.getSex());
        if (sample != Sample.NONE) {
            boolean lots = sample == Sample.LOTS;
            text.put(ChartSpaceHeaderItem.HIN.id(), "0000000000 ZZ");
            text.put(ChartSpaceHeaderItem.PHONE.id(), lots ? "555-0100 · 555-0101" : "555-0100");
            text.put(ChartSpaceHeaderItem.HOME_PHONE.id(), "555-0100");
            text.put(ChartSpaceHeaderItem.CELL_PHONE.id(), "555-0101");
            text.put(ChartSpaceHeaderItem.CITY.id(), "FAKE-Town");
            text.put(ChartSpaceHeaderItem.PROVINCE.id(), "ON");
            text.put(ChartSpaceHeaderItem.MRP.id(), "FAKE-Doctor, FAKE-Family");
            text.put(ChartSpaceHeaderItem.ROSTER_STATUS.id(), "RO");
            text.put(ChartSpaceHeaderItem.PATIENT_STATUS.id(), "AC");
            text.put(ChartSpaceHeaderItem.LANGUAGE.id(), "English");
            if (lots) {
                text.put(ChartSpaceHeaderItem.GENDER.id(), "Woman");
                text.put(ChartSpaceHeaderItem.PRONOUN.id(), "she/her");
                text.put(ChartSpaceHeaderItem.WORK_PHONE.id(), "555-0102");
                text.put(ChartSpaceHeaderItem.EMAIL.id(), "fake.patient@example.invalid");
                text.put(ChartSpaceHeaderItem.ADDRESS.id(), "1 FAKE Street");
                text.put(ChartSpaceHeaderItem.POSTAL.id(), "Z0Z 0Z0");
                text.put(ChartSpaceHeaderItem.NEXT_APPOINTMENT.id(), "2099-01-01 09:00");
                text.put(ChartSpaceHeaderItem.CHART_NO.id(), "FAKE-0001");
            }
        }
        Map<String, ChartSpaceHeaderViewModelAssembler.Value> values = new LinkedHashMap<>();
        for (ChartSpaceHeaderItem item : ChartSpaceHeaderItem.values()) {
            String value = text.get(item.id());
            if (item.kind() == ChartSpaceHeaderItem.Kind.PATIENT && value != null && !value.isBlank()) {
                values.put(item.id(), new ChartSpaceHeaderViewModelAssembler.Value(value, ""));
            }
        }
        return values;
    }
}
