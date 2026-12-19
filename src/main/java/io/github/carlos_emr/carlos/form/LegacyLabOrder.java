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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.service.LabOrderPresets;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/** Temporary bridge for the three original lab JSPs. A stored order always wins over launch parameters. */
public final class LegacyLabOrder {
    private final Properties values;
    private final List<String> warnings = new ArrayList<>();

    /**
     * Take a detached view of the session draft before interpreting checkbox values. A preset may
     * initialize a fresh requisition only, never a pregnancy handoff or a previously saved order.
     */
    public LegacyLabOrder(String formClass, int source, Properties original, boolean handoff, boolean draftFound,
                          String preset, FrmLabReqPreSetDao dao) {
        values = (Properties) original.clone();
        if (source != 0) return;
        var controls = controls(formClass);
        if (handoff) {
            if (!draftFound) warnings.add("The prenatal order could not be loaded. Select the required tests manually.");
            if (preset != null) warnings.add("A preset cannot replace tests from a prenatal order.");
            for (var field : controls.entrySet()) {
                String key = field.getKey();
                String value = values.getProperty(key);
                if (field.getValue() != Kind.CHECKBOX || value == null) continue;
                Boolean flag = LabOrderPresets.flag(value);
                if (flag == null) {
                    warnings.add("The prenatal selection for " + key + " could not be read. Review it manually.");
                } else {
                    setFlag(key, flag);
                }
            }
        } else {
            var projection = LabOrderPresets.resolve(dao, source, preset, controls);
            warnings.addAll(projection.warnings());
            values.putAll(projection.defaults().columns());
            projection.defaults().flags().forEach(this::setFlag);
        }
    }

    public Properties values() { return values; }
    public List<String> warnings() { return List.copyOf(warnings); }

    private void setFlag(String key, boolean value) {
        values.setProperty(key, value ? "checked='checked'" : "");
    }

    /** Limit the legacy bridge to editable clinical order controls. No patient or practitioner data. */
    public static Map<String, Kind> controls(String formClass) {
        var fields = new HashMap<String, Kind>();
        fields.put("aci", Kind.TEXTAREA);
        switch (formClass) {
            case "LabReq" -> {
                fields.put("otherTest", Kind.TEXTAREA);
                add(fields, Kind.TEXT, "v_hepA v_hepB h_other i_other m_other");
                add(fields, Kind.CHECKBOX, """
                        b_glucose b_creatine b_uricAcid b_sodium b_potassium b_chloride b_ast b_alkPhosphate
                        b_bilirubin b_cholesterol b_triglyceride b_urinalysis v_acuteHepatitis v_chronicHepatitis
                        v_immune h_bloodFilmExam h_hemoglobin h_wcbCount h_hematocrit h_prothrombTime h_otherC
                        i_pregnancyTest i_heterophile i_rubella i_prenatal i_repeatPrenatal i_prenatalHepatitisB
                        i_vdrl i_otherC m_cervicalVaginal m_sputum m_throat m_urine m_stoolCulture m_otherSwabs
                        """);
            }
            case "LabReq07", "LabReq10" -> {
                add(fields, Kind.CHECKBOX, """
                        b_glucose b_glucose_random b_glucose_fasting b_hba1c b_tsh b_creatinine b_uricAcid
                        b_sodium b_potassium b_chloride b_ck b_alt b_alkPhosphatase b_bilirubin b_albumin
                        b_lipidAssessment b_vitaminB12 b_ferritin b_acRatioUrine b_urinalysis b_neonatalBilirubin
                        b_therapeuticDrugMonitoring h_cbc h_prothrombinTime i_pregnancyTest i_mononucleosisScreen
                        i_rubella i_prenatal i_repeatPrenatalAntibodies m_cervical m_vaginal m_vaginalRectal
                        m_chlamydia m_gc m_sputum m_throat m_wound m_urine m_stoolCulture m_stoolOvaParasites
                        m_otherSwabsPus m_blank v_acuteHepatitis v_chronicHepatitis v_immuneStatus
                        v_immune_HepatitisA v_immune_HepatitisB v_immune_HepatitisC psa_free psa_total
                        fobt_nonCCC fobt_CCC
                        """);
                add(fields, Kind.TEXT, """
                        b_nameDrug1 b_nameDrug2 m_chlamydiaSource m_gcSource m_woundSource
                        m_otherSwabsSource m_blankText o_otherTests1 o_otherTests2 o_otherTests3
                        o_otherTests4 o_otherTests5 o_otherTests6 o_otherTests7 o_otherTests8 o_otherTests9
                        """);
                if ("LabReq07".equals(formClass)) fields.put("o_otherTests10", Kind.TEXT);
            }
            default -> throw new IllegalArgumentException("Unknown lab edition");
        }
        return Map.copyOf(fields);
    }

    private static void add(Map<String, Kind> fields, Kind kind, String names) {
        for (String name : names.split("\\s+")) fields.put(name, kind);
    }
}
