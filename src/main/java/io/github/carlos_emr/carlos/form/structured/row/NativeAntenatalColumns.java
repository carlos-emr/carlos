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

import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.row.NativeRowForm.Column;
import io.github.carlos_emr.carlos.form.structured.row.NativeRowForm.Group;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowForm.group;

/** Trusted BC antenatal row bindings. The installable questionnaire can select only these exact columns and aliases. */
final class NativeAntenatalColumns {
    private static final String CONTRACEPTION_METHOD = "pg1_contrMethod";
    private static final String HEPATITIS_B_ANTIGEN = "ar2_labHBsAg";
    private static final String ABORTION = "pg1_abortion";

    private NativeAntenatalColumns() {}

    static Map<String, String> datesBCAR() {
        return dates("pg1_dateOfBirth pg1_formDate pg1_signDate pg1_obHistDate1 pg1_obHistDate2 pg1_obHistDate3"
                + " pg1_obHistDate4 pg1_obHistDate5 pg1_lmp pg1_eddByDate pg1_stopDate pg1_eddByUs pg1_quitDate"
                + " pg1_examination ar2_labRATDate1 ar2_labRATDate2 ar2_labRATDate3 ar2_labRhIgG ar2_labRhIgG2"
                + " pg2_formDate ar2_labDiabDate ar2_lmpDate c_EDD pg2_date1 pg2_date2 pg2_date3 pg2_date4 pg2_date5"
                + " pg2_date6 pg2_date7 pg2_date8 pg2_date9 pg2_date10 pg2_date11 pg2_date12 pg2_date13 pg2_date14"
                + " pg2_date15 pg2_date16 pg2_date17 ar2_1USoundDate ar2_labRATDate1_2 ar2_labRATDate2_2"
                + " ar2_labRATDate3_2 ar2_labRhIgG_2 ar2_labRhIgG2_2 pg3_formDate ar2_labDiabDate_2 ar2_lmpDate_2"
                + " c_EDD_2 pg3_date1 pg3_date2 pg3_date3 pg3_date4 pg3_date5 pg3_date6 pg3_date7 pg3_date8 pg3_date9"
                + " pg3_date10 pg3_date11 pg3_date12 pg3_date13 pg3_date14 pg3_date15 pg3_date16 pg3_date17"
                + " ar2_1USoundDate_2");
    }

    static Map<String, String> datesBCAR2007() {
        return dates("pg1_dateOfBirth pg1_obHistDate1 pg1_obHistDate2 pg1_obHistDate3 pg1_obHistDate4 pg1_obHistDate5"
                + " pg1_lmp pg1_stopDate pg1_eddByDate pg1_eddByUs pg1_alcoQuitDate pg1_smokeQuitDate pg1_examination"
                + " ar2_labRATDate1 ar2_labRATDate2 ar2_labRhIgG ar2_labRhIgG2 ar2_labHBsAgDate ar2_labDiabDate"
                + " ar2_labGGTDate ar2_labGBSDate ar2_labEdinDate pg1_lmp_2 c_EDD pg2_date1 pg2_date2 pg2_date3"
                + " pg2_date4 pg2_date5 pg2_date6 pg2_date7 pg2_date8 pg2_date9 pg2_date10 pg2_date11 pg2_date12"
                + " pg2_date13 pg2_date14 pg2_date15 pg2_date16 ar2_1USoundDate ar2_labRATDate1_2 ar2_labRATDate2_2"
                + " ar2_labRhIgG_2 ar2_labRhIgG2_2 ar2_labHBsAgDate_2 ar2_labDiabDate_2 ar2_labGGTDate_2"
                + " ar2_labGBSDate_2 ar2_labEdinDate_2 pg1_lmp_3 c_EDD_2 pg3_date1 pg3_date2 pg3_date3 pg3_date4"
                + " pg3_date5 pg3_date6 pg3_date7 pg3_date8 pg3_date9 pg3_date10 pg3_date11 pg3_date12 pg3_date13"
                + " pg3_date14 pg3_date15 pg3_date16 ar2_1USoundDate_2");
    }

    static Map<String, String> datesBCAR2012() {
        return dates("pg1_dateOfBirth pg1_obHistDate1 pg1_obHistDate2 pg1_obHistDate3 pg1_obHistDate4 pg1_obHistDate5"
                + " pg1_lmp pg1_stopDate pg1_eddByDate pg1_eddByUs pg1_firstUsPerf pg1_alcoQuitDate pg1_smokeQuitDate"
                + " pg1_examination ar2_labRATDate1 ar2_labRATDate2 ar2_labRhIgG ar2_labRhIgG2 ar2_labHBsAgDate"
                + " ar2_labDiabDate ar2_labGGTDate ar2_labGBSDate ar2_labEdinDate pg1_lmp_2 c_EDD pg2_date1 pg2_date2"
                + " pg2_date3 pg2_date4 pg2_date5 pg2_date6 pg2_date7 pg2_date8 pg2_date9 pg2_date10 pg2_date11"
                + " pg2_date12 pg2_date13 pg2_date14 pg2_date15 pg2_date16 ar2_1USoundDate ar2_2USoundDate"
                + " ar2_3USoundDate ar2_4USoundDate ar2_labRATDate1_2 ar2_labRATDate2_2 ar2_labRhIgG_2 ar2_labRhIgG2_2"
                + " ar2_labHBsAgDate_2 ar2_labDiabDate_2 ar2_labGGTDate_2 ar2_labGBSDate_2 ar2_labEdinDate_2 pg1_lmp_3"
                + " c_EDD_2 pg3_date1 pg3_date2 pg3_date3 pg3_date4 pg3_date5 pg3_date6 pg3_date7 pg3_date8 pg3_date9"
                + " pg3_date10 pg3_date11 pg3_date12 pg3_date13 pg3_date14 pg3_date15 pg3_date16 ar2_1USoundDate_2"
                + " ar2_2USoundDate_2 ar2_3USoundDate_2 ar2_4USoundDate_2");
    }

    private static Map<String, String> dates(String names) {
        return Arrays.stream(names.split(" ")).collect(Collectors.toUnmodifiableMap(k -> k, _ -> "day-first"));
    }

    static List<String> options(NativeRowForm form, String key) {
        return switch (key) {
            case "ar2_labRh", "ar2_labRh_2", "ar2_urineCS", "ar2_urineCS_2" ->
                    form == NativeRowForm.BCAR2012 ? List.of("", "pos", "neg") : List.of("", "+ve", "-ve");
            case "ar2_labGGTRes", "ar2_labGGTRes_2" -> form == NativeRowForm.BCAR2012
                    ? List.of("", "pos", "neg", "one abn value") : List.of("", "+ve", "-ve", "one abn value");
            case "pg1_obHistSex1", "pg1_obHistSex2", "pg1_obHistSex3", "pg1_obHistSex4", "pg1_obHistSex5" ->
                    List.of("", "M", "F");
            case CONTRACEPTION_METHOD ->
                    List.of("nothing", "condom", "OCP", "diaphragm", "IUD");
            case "ar2_labBlood", "ar2_labBlood_2" ->
                    List.of("", "O", "A", "B", "AB");
            case HEPATITIS_B_ANTIGEN, "ar2_labSTS", "ar2_labHIV", "ar2_labHBsAg_2", "ar2_labSTS_2",
                    "ar2_labHIV_2", "ar2_labOtherHepC", "ar2_labOtherVar", "ar2_labOtherHepC_2",
                    "ar2_labOtherVar_2" ->
                    List.of("", "NR", "R");
            case "ar2_labAfpTS", "ar2_labAfpTS_2" ->
                    List.of("", "Neg", "Pos", "declined");
            case "pg1_birthWeitUnits1", "pg1_birthWeitUnits2", "pg1_birthWeitUnits3",
                    "pg1_birthWeitUnits4", "pg1_birthWeitUnits5" ->
                    List.of("kg", "lbs");
            case "ar2_labScreen", "ar2_labScreen_2" ->
                    List.of("", "TMS", "IPS", "SIPS", "declined");
            case "ar2_labGBSRes", "ar2_labGBSRes_2" ->
                    List.of("", "Pos", "Neg");
            case "ar2_tweakW", "ar2_tweakE", "ar2_tweakA", "ar2_tweakK" ->
                    List.of("", "Yes", "No");
            default -> List.of();
        };
    }

    static Group[] shared() {
        var columns = new ArrayList<Group>();
        columns.add(group(Column.INT_10, false, null,
                "ID demographic_no"));
        columns.add(group(Column.INT_10, true, null,
                "provider_no"));
        columns.add(group("date", true, null,
                "formCreated"));
        columns.add(group(Column.TIMESTAMP, false, null,
                "formEdited"));
        columns.add(group(Column.fixedChar(3), true, null,
                "c_lastVisited"));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "pg1_priCare pg1_famPhy pg1_moName pg1_maidenName pg1_ethOrig pg1_langPref pg1_partnerName"
                + " pg1_beliPract"));
        columns.add(group("date", true, Kind.TEXT,
                "pg1_dateOfBirth pg1_eddByDate pg1_eddByUs pg1_examination"));
        columns.add(group(Column.varchar(2), true, Kind.TEXT,
                "pg1_ageAtEDD pg1_partnerAge"));
        columns.add(group(Column.varchar(50), true, Kind.TEXT,
                "pg1_faEthOrig pg1_allergy"));
        columns.add(group(Column.varchar(30), true, Kind.TEXT,
                "c_surname c_givenName", 1, 2, 3));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "c_address c_city c_phone", 1, 2, 3));
        columns.add(group(Column.varchar(50), true, Kind.TEXT,
                "c_province", 1, 2, 3));
        columns.add(group(Column.varchar(8), true, Kind.TEXT,
                "c_postal", 1, 2, 3));
        columns.add(group(Column.varchar(20), true, Kind.TEXT,
                "c_phn", 1, 2, 3));
        columns.add(group(Column.varchar(4), true, Kind.TEXT,
                "pg1_gravida pg1_term pg1_preterm"));
        columns.add(group(Column.varchar(3), true, Kind.TEXT,
                "pg1_living pg1_schYear"));
        columns.add(group(Column.varchar(10), true, Kind.TEXT,
                "pg1_obHistDate1 pg1_obHistDate2 pg1_obHistDate3 pg1_obHistDate4 pg1_obHistDate5 pg1_stopDate"));
        columns.add(group(Column.varchar(20), true, Kind.TEXT,
                "pg1_birthOrAbort1 pg1_birthOrAbort2 pg1_birthOrAbort3 pg1_birthOrAbort4 pg1_birthOrAbort5"));
        columns.add(group(Column.varchar(8), true, Kind.TEXT,
                "pg1_deliWeek1 pg1_laboHr1 pg1_birthWeit1 pg1_presHealth1 pg1_deliWeek2 pg1_laboHr2 pg1_birthWeit2"
                + " pg1_presHealth2 pg1_deliWeek3 pg1_laboHr3 pg1_birthWeit3 pg1_presHealth3 pg1_deliWeek4 pg1_laboHr4"
                + " pg1_birthWeit4 pg1_presHealth4 pg1_deliWeek5 pg1_laboHr5 pg1_birthWeit5 pg1_presHealth5"
                + " pg1_mensCycle"));
        columns.add(group(Column.varchar(80), true, Kind.TEXT,
                "pg1_periComp1 pg1_periComp2 pg1_periComp3 pg1_periComp4 pg1_periComp5"));
        columns.add(group(Column.varchar(1), true, Kind.SELECT,
                "pg1_obHistSex1 pg1_obHistSex2 pg1_obHistSex3 pg1_obHistSex4 pg1_obHistSex5"));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg1_allergyN pg1_allergyY pg1_bleeding pg1_nausea pg1_infect pg1_prePregOther pg1_heartDise"
                + " pg1_hyperts pg1_diabete pg1_deprPsychiat pg1_alcohDrug pg1_thromCoag pg1_inherDisease pg1_ethnic"
                + " pg1_famHistOther pg1_operation pg1_anesthetic pg1_infectStd pg1_susChiPox pg1_thrCoag pg1_hyper"
                + " pg1_piGi pg1_piUrin pg1_dbEndoc pg1_seizNeur pg1_deprPsy pg1_piOther pg1_nutrition pg1_foliAcid"
                + " pg1_alco pg1_drug pg1_subUse pg1_ipv pg1_smokeCur pg1_secSmoke pg1_finaHouse pg1_supSys"
                + " pg1_disBestCh pg1_disPreEdu pg1_disSexu pg1_disBfY pg1_disBfN pg1_disGenCouns pg1_disHIV"));
        columns.add(group(Column.varchar(255), true, Kind.TEXTAREA,
                "pg1_curMedic pg1_operationSpec"));
        columns.add(group(Column.varchar(30), true, Kind.TEXT,
                "pg1_bleedingSpec pg1_nauseaSpec pg1_infectSpec pg1_prePregOtherSpec pg1_heartDiseSpec"
                + " pg1_hypertsSpec pg1_diabeteSpec pg1_deprPsychiatSpec pg1_alcohDrugSpec pg1_thromCoagSpec"
                + " pg1_inherDiseaseSpec pg1_ethnicSpec pg1_famHistOtherSpec pg1_drugSpec pg1_secSmokeSpec"
                + " pg1_finaHouseSpec pg1_supSysSpec"));
        columns.add(group(Column.varchar(40), true, Kind.TEXT,
                "pg1_anestheticSpec pg1_infectStdSpec pg1_susChiPoxSpec pg1_thrCoagSpec pg1_hyperSpec pg1_piGiSpec"
                + " pg1_piUrinSpec pg1_dbEndocSpec pg1_seizNeurSpec pg1_piOtherSpec pg1_nutritionSpec pg1_ipvSpec"
                + " pg1_headNeck pg1_muscSpine pg1_breaNipp pg1_variSkin pg1_heartLung pg1_pelvic pg1_abdomen"
                + " pg1_swabsCerv pg1_signature"));
        columns.add(group(Column.varchar(35), true, Kind.TEXT,
                "pg1_subUseSpec"));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "pg1_smokeBefSpec pg1_smokeCurSpec pg1_workHourDay"));
        columns.add(group(Column.varchar(12), true, Kind.TEXT,
                "pg1_bp"));
        columns.add(group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                "pg1_summary"));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "ar2_inBirthPlace", 2, 3));
        columns.add(group(Column.varchar(12), true, Kind.SELECT,
                "ar2_labBlood ar2_labRh", 2, 3));
        columns.add(group(Column.varchar(12), true, Kind.TEXT,
                "ar2_labRubella ar2_labHem1st ar2_labHem3rd", 2, 3));
        columns.add(group("date", true, Kind.TEXT,
                "ar2_labRATDate1 ar2_labRATDate2 ar2_labRhIgG ar2_labRhIgG2 ar2_labDiabDate c_EDD ar2_1USoundDate", 2, 3));
        columns.add(group(Column.varchar(10), true, Kind.TEXT,
                "ar2_labRATRes1 ar2_labRATRes2 ar2_labDiabRes ar2_gestAgeUs", 2, 3));
        columns.add(group(Column.varchar(10), true, Kind.SELECT,
                "ar2_labSTS ar2_labHIV", 2, 3));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "ar2_labHivTestN ar2_labHivTestY ar2_labGBSTestN ar2_labGBSTestY", 2, 3));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "ar2_labGWeek ar2_age", 2, 3));
        columns.add(group(Column.varchar(50), true, Kind.TEXT,
                "ar2_proPreg ar2_proLabour ar2_proPostPartum ar2_proNewBorn", 2, 3));
        columns.add(group("date", true, Kind.TEXT,
                "pg2_date1 pg2_date2 pg2_date3 pg2_date4 pg2_date5 pg2_date6 pg2_date7 pg2_date8 pg2_date9 pg2_date10"
                + " pg2_date11 pg2_date12 pg2_date13 pg2_date14 pg2_date15 pg2_date16", 2));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "pg2_wt1 pg2_wt2 pg2_wt3 pg2_wt4 pg2_wt5 pg2_wt6 pg2_wt7 pg2_wt8 pg2_wt9 pg2_wt10 pg2_wt11 pg2_wt12"
                + " pg2_wt13 pg2_wt14 pg2_wt15 pg2_wt16", 2));
        columns.add(group(Column.varchar(8), true, Kind.TEXT,
                "pg2_bp1 pg2_urine1 pg2_urineG1 pg2_gest1 pg2_ht1 pg2_fhrAct1 pg2_pos1 pg2_retIn1 pg2_bp2 pg2_urine2"
                + " pg2_urineG2 pg2_gest2 pg2_ht2 pg2_fhrAct2 pg2_pos2 pg2_retIn2 pg2_bp3 pg2_urine3 pg2_urineG3"
                + " pg2_gest3 pg2_ht3 pg2_fhrAct3 pg2_pos3 pg2_retIn3 pg2_bp4 pg2_urine4 pg2_urineG4 pg2_gest4 pg2_ht4"
                + " pg2_fhrAct4 pg2_pos4 pg2_retIn4 pg2_bp5 pg2_urine5 pg2_urineG5 pg2_gest5 pg2_ht5 pg2_fhrAct5"
                + " pg2_pos5 pg2_retIn5 pg2_bp6 pg2_urine6 pg2_urineG6 pg2_gest6 pg2_ht6 pg2_fhrAct6 pg2_pos6 pg2_retIn6"
                + " pg2_bp7 pg2_urine7 pg2_urineG7 pg2_gest7 pg2_ht7 pg2_fhrAct7 pg2_pos7 pg2_retIn7 pg2_bp8 pg2_urine8"
                + " pg2_urineG8 pg2_gest8 pg2_ht8 pg2_fhrAct8 pg2_pos8 pg2_retIn8 pg2_bp9 pg2_urine9 pg2_urineG9"
                + " pg2_gest9 pg2_ht9 pg2_fhrAct9 pg2_pos9 pg2_retIn9 pg2_bp10 pg2_urine10 pg2_urineG10 pg2_gest10"
                + " pg2_ht10 pg2_fhrAct10 pg2_pos10 pg2_retIn10 pg2_bp11 pg2_urine11 pg2_urineG11 pg2_gest11 pg2_ht11"
                + " pg2_fhrAct11 pg2_pos11 pg2_retIn11 pg2_bp12 pg2_urine12 pg2_urineG12 pg2_gest12 pg2_ht12"
                + " pg2_fhrAct12 pg2_pos12 pg2_retIn12 pg2_bp13 pg2_urine13 pg2_urineG13 pg2_gest13 pg2_ht13"
                + " pg2_fhrAct13 pg2_pos13 pg2_retIn13 pg2_bp14 pg2_urine14 pg2_urineG14 pg2_gest14 pg2_ht14"
                + " pg2_fhrAct14 pg2_pos14 pg2_retIn14 pg2_bp15 pg2_urine15 pg2_urineG15 pg2_gest15 pg2_ht15"
                + " pg2_fhrAct15 pg2_pos15 pg2_retIn15 pg2_bp16 pg2_urine16 pg2_urineG16 pg2_gest16 pg2_ht16"
                + " pg2_fhrAct16 pg2_pos16 pg2_retIn16", 2));
        columns.add(group(Column.varchar(80), true, Kind.TEXT,
                "pg2_comment1 pg2_comment2 pg2_comment3 pg2_comment4 pg2_comment5 pg2_comment6 pg2_comment7"
                + " pg2_comment8 pg2_comment9 pg2_comment10 pg2_comment11 pg2_comment12 pg2_comment13 pg2_comment14"
                + " pg2_comment15 pg2_comment16", 2));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "pg2_signature", 2));
        columns.add(group("date", true, Kind.TEXT,
                "pg3_date1 pg3_date2 pg3_date3 pg3_date4 pg3_date5 pg3_date6 pg3_date7 pg3_date8 pg3_date9 pg3_date10"
                + " pg3_date11 pg3_date12 pg3_date13 pg3_date14 pg3_date15 pg3_date16", 3));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "pg3_wt1 pg3_wt2 pg3_wt3 pg3_wt4 pg3_wt5 pg3_wt6 pg3_wt7 pg3_wt8 pg3_wt9 pg3_wt10 pg3_wt11 pg3_wt12"
                + " pg3_wt13 pg3_wt14 pg3_wt15 pg3_wt16", 3));
        columns.add(group(Column.varchar(8), true, Kind.TEXT,
                "pg3_bp1 pg3_urine1 pg3_urineG1 pg3_gest1 pg3_ht1 pg3_fhrAct1 pg3_pos1 pg3_retIn1 pg3_bp2 pg3_urine2"
                + " pg3_urineG2 pg3_gest2 pg3_ht2 pg3_fhrAct2 pg3_pos2 pg3_retIn2 pg3_bp3 pg3_urine3 pg3_urineG3"
                + " pg3_gest3 pg3_ht3 pg3_fhrAct3 pg3_pos3 pg3_retIn3 pg3_bp4 pg3_urine4 pg3_urineG4 pg3_gest4 pg3_ht4"
                + " pg3_fhrAct4 pg3_pos4 pg3_retIn4 pg3_bp5 pg3_urine5 pg3_urineG5 pg3_gest5 pg3_ht5 pg3_fhrAct5"
                + " pg3_pos5 pg3_retIn5 pg3_bp6 pg3_urine6 pg3_urineG6 pg3_gest6 pg3_ht6 pg3_fhrAct6 pg3_pos6 pg3_retIn6"
                + " pg3_bp7 pg3_urine7 pg3_urineG7 pg3_gest7 pg3_ht7 pg3_fhrAct7 pg3_pos7 pg3_retIn7 pg3_bp8 pg3_urine8"
                + " pg3_urineG8 pg3_gest8 pg3_ht8 pg3_fhrAct8 pg3_pos8 pg3_retIn8 pg3_bp9 pg3_urine9 pg3_urineG9"
                + " pg3_gest9 pg3_ht9 pg3_fhrAct9 pg3_pos9 pg3_retIn9 pg3_bp10 pg3_urine10 pg3_urineG10 pg3_gest10"
                + " pg3_ht10 pg3_fhrAct10 pg3_pos10 pg3_retIn10 pg3_bp11 pg3_urine11 pg3_urineG11 pg3_gest11 pg3_ht11"
                + " pg3_fhrAct11 pg3_pos11 pg3_retIn11 pg3_bp12 pg3_urine12 pg3_urineG12 pg3_gest12 pg3_ht12"
                + " pg3_fhrAct12 pg3_pos12 pg3_retIn12 pg3_bp13 pg3_urine13 pg3_urineG13 pg3_gest13 pg3_ht13"
                + " pg3_fhrAct13 pg3_pos13 pg3_retIn13 pg3_bp14 pg3_urine14 pg3_urineG14 pg3_gest14 pg3_ht14"
                + " pg3_fhrAct14 pg3_pos14 pg3_retIn14 pg3_bp15 pg3_urine15 pg3_urineG15 pg3_gest15 pg3_ht15"
                + " pg3_fhrAct15 pg3_pos15 pg3_retIn15 pg3_bp16 pg3_urine16 pg3_urineG16 pg3_gest16 pg3_ht16"
                + " pg3_fhrAct16 pg3_pos16 pg3_retIn16", 3));
        columns.add(group(Column.varchar(80), true, Kind.TEXT,
                "pg3_comment1 pg3_comment2 pg3_comment3 pg3_comment4 pg3_comment5 pg3_comment6 pg3_comment7"
                + " pg3_comment8 pg3_comment9 pg3_comment10 pg3_comment11 pg3_comment12 pg3_comment13 pg3_comment14"
                + " pg3_comment15 pg3_comment16", 3));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "pg3_signature", 3));
        return columns.toArray(Group[]::new);
    }

    static Group[] revised() {
        var columns = new ArrayList<Group>();
        columns.addAll(List.of(shared()));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "c_hospital"));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "c_phoneAlt1 c_phoneAlt2", 1, 2, 3));
        columns.add(group(Column.varchar(3), true, Kind.TEXT,
                "pg1_induced pg1_spontaneous"));
        columns.add(group(Column.varchar(30), true, Kind.TEXT,
                "pg1_deliType1 pg1_deliType2 pg1_deliType3 pg1_deliType4 pg1_deliType5 pg1_IVFpregnancySpec"
                + " pg1_stpWrkDateSpec pg1_foliAcidSpec"));
        columns.add(group(Column.varchar(3), true, Kind.SELECT,
                "pg1_birthWeitUnits1 pg1_birthWeitUnits2 pg1_birthWeitUnits3 pg1_birthWeitUnits4 pg1_birthWeitUnits5"));
        columns.add(group("date", true, Kind.TEXT,
                "pg1_lmp", 1, 2, 3));
        columns.add(group(Column.varchar(15), true, Kind.TEXT,
                CONTRACEPTION_METHOD));
        columns.add(group(Column.varchar(2), true, Kind.TEXT,
                "pg1_eddByUsGestWks pg1_eddByUsGestDays"));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg1_IVFpregnancy pg1_uterineCxProc pg1_hxAnxiety pg1_hxDepr pg1_hxBipolar pg1_hxPPDepr pg1_hxUnknown"
                + " pg1_hxOther pg1_nutritionRef pg1_foliAcidRef pg1_stpWrkDate pg1_stpWrkDateRef pg1_alcoNever"
                + " pg1_alcoQuit pg1_alcoBingeNo pg1_alcoBingeYes pg1_tweak pg1_drugRef pg1_subUseNo pg1_subUseYes"
                + " pg1_heroin pg1_cocaine pg1_marijuana pg1_methadone pg1_solvents pg1_subUseOther pg1_prescription"
                + " pg1_subUseUnknown pg1_ipvRef pg1_smokeNever pg1_smokeQuit pg1_secSmokeNo pg1_secSmokeYes"
                + " pg1_finaHouseRef pg1_supSysRef pg1_disFdSafety pg1_disMSS pg1_disMatPat pg1_disBeltUse pg1_disBfM"
                + " ar2_riskNeonDeath ar2_riskStillbirth ar2_riskAbortion ar2_riskHabitAbort ar2_riskPriPretBirth20"
                + " ar2_riskPriCesBirth ar2_riskPriIUGR ar2_riskPriMacr ar2_riskRhImmuY ar2_riskRhImmuN"
                + " ar2_riskMajCongAnom ar2_riskPPHemo ar2_riskConDiet ar2_riskInsDepend ar2_riskRetDoc ar2_riskAsymt"
                + " ar2_riskSymt ar2_risk14090 ar2_riskHyperDrug ar2_riskChroRenalDisease ar2_riskUnder18 ar2_riskOver35"
                + " ar2_riskUnderweight ar2_riskObesity ar2_riskH152 ar2_riskDepre ar2_riskAlcoDrug ar2_riskSmoking"
                + " ar2_riskOtherMedical ar2_riskAbnSerum ar2_riskAlcoDrugCur ar2_riskDiagLarge ar2_riskDiagSmall"
                + " ar2_riskPolyhyd ar2_riskMulPreg ar2_riskMalpres ar2_riskMemRupt37 ar2_riskBleeding ar2_riskFetalMov"
                + " ar2_riskDepreCur ar2_riskPregIndHypert ar2_riskProte1 ar2_riskGesDiabete ar2_riskBloodAnti"
                + " ar2_riskAnemia ar2_riskAdmPreterm ar2_riskPreg42W ar2_riskWtLoss ar2_riskSmokingCur"
                + " ar2_riskHypDisorder ar2_riskPlacAbruption"));
        columns.add(group(Column.TINYINT_1, true, null,
                "pg1_IFVpregnancy pg1_smokeBef"));
        columns.add(group(Column.varchar(30), true, null,
                "pg1_IFVpregnancySpec"));
        columns.add(group(Column.varchar(40), true, Kind.TEXT,
                "pg1_uterineCxProcSpec"));
        columns.add(group(Column.varchar(255), true, Kind.TEXTAREA,
                "pg1_deprPsySpec"));
        columns.add(group("date", true, Kind.TEXT,
                "pg1_alcoQuitDate pg1_smokeQuitDate"));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "pg1_alcoBef pg1_alcoCurr c_ppBMI"));
        columns.add(group(Column.varchar(15), true, Kind.TEXT,
                "pg1_tweakScore", 1, 2));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "ar2_inBirthPlaceAlt", 2, 3));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "ar2_labPPvac ar2_labHBsAgN ar2_labHBsAgY ar2_labHBsAgContact ar2_labHBsAgVac ar2_labGBScopy"
                + " ar2_labEdinN ar2_labEdinY ar2_amnioCutOffY ar2_amnioCutOffN ar2_topCall ar2_topPreterm ar2_topHosp"
                + " ar2_topDoula ar2_topRisks ar2_topPlan ar2_topVBAC ar2_topSeats ar2_topFeed ar2_topPain ar2_topCSec", 2, 3));
        columns.add(group("date", true, Kind.TEXT,
                "ar2_labHBsAgDate ar2_labGGTDate ar2_labGBSDate ar2_labEdinDate", 2, 3));
        columns.add(group(Column.varchar(3), true, Kind.SELECT,
                "ar2_urineCS ar2_labOtherHepC ar2_labOtherVar", 2, 3));
        columns.add(group(Column.varchar(200), true, Kind.TEXT,
                "ar2_labOtherTest", 2, 3));
        columns.add(group(Column.varchar(10), true, Kind.SELECT,
                "ar2_labScreen ar2_labGBSRes", 2, 3));
        columns.add(group(Column.varchar(255), true, Kind.TEXT,
                "ar2_labScreenSpec", 2, 3));
        columns.add(group(Column.varchar(60), true, Kind.SELECT,
                "ar2_labGGTRes", 2, 3));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "ar2_labEdinScore", 2, 3));
        columns.add(group(Column.varchar(50), true, Kind.TEXT,
                "ar2_proLife", 2, 3));
        columns.add(group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                "pg2_investigation", 2));
        columns.add(group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                "pg3_investigation", 3));
        columns.add(group(Column.varchar(100), true, Kind.TEXT,
                "pg2_doula", 2));
        columns.add(group(Column.varchar(30), true, Kind.TEXT,
                "pg2_doulaNo", 2));
        columns.add(group(Column.varchar(100), true, Kind.TEXT,
                "pg3_doula", 3));
        columns.add(group(Column.varchar(30), true, Kind.TEXT,
                "pg3_doulaNo", 3));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "c_ppWt", 1, 2, 3));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "pg2_bmi1 pg2_bmi2 pg2_bmi3 pg2_bmi4 pg2_bmi5 pg2_bmi6 pg2_bmi7 pg2_bmi8 pg2_bmi9 pg2_bmi10 pg2_bmi11"
                + " pg2_bmi12 pg2_bmi13 pg2_bmi14 pg2_bmi15 pg2_bmi16", 2));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg2_FM1 pg2_FM2 pg2_FM3 pg2_FM4 pg2_FM5 pg2_FM6 pg2_FM7 pg2_FM8 pg2_FM9 pg2_FM10 pg2_FM11 pg2_FM12"
                + " pg2_FM13 pg2_FM14 pg2_FM15 pg2_FM16", 2));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "pg3_bmi1 pg3_bmi2 pg3_bmi3 pg3_bmi4 pg3_bmi5 pg3_bmi6 pg3_bmi7 pg3_bmi8 pg3_bmi9 pg3_bmi10 pg3_bmi11"
                + " pg3_bmi12 pg3_bmi13 pg3_bmi14 pg3_bmi15 pg3_bmi16", 3));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg3_FM1 pg3_FM2 pg3_FM3 pg3_FM4 pg3_FM5 pg3_FM6 pg3_FM7 pg3_FM8 pg3_FM9 pg3_FM10 pg3_FM11 pg3_FM12"
                + " pg3_FM13 pg3_FM14 pg3_FM15 pg3_FM16", 3));
        columns.add(group("int(1)", true, Kind.RADIO,
                "ar2_EPDS1 ar2_EPDS2 ar2_EPDS3 ar2_EPDS4 ar2_EPDS5 ar2_EPDS6 ar2_EPDS7 ar2_EPDS8 ar2_EPDS9 ar2_EPDS10", 2, 2, 2, 2));
        columns.add(group("int(5)", true, Kind.TEXT,
                "ar2_EPDSscore", 2));
        columns.add(group("int(2)", true, Kind.TEXT,
                "ar2_tweakT", 2));
        columns.add(group(Column.varchar(3), true, Kind.SELECT,
                "ar2_tweakW ar2_tweakE ar2_tweakA ar2_tweakK", 2));
        return columns.toArray(Group[]::new);
    }

    static Group[] columnsBCAR() {
        var columns = new ArrayList<Group>();
        columns.addAll(List.of(shared()));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "c_hospital c_phyMid", 1, 2, 3));
        columns.add(group("date", true, Kind.TEXT,
                "pg1_formDate pg1_signDate pg1_lmp pg1_quitDate"));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "pg1_moSign pg1_witness pg1_compRx"));
        columns.add(group(Column.varchar(3), true, Kind.TEXT,
                ABORTION));
        columns.add(group(Column.varchar(15), true, Kind.TEXT,
                "pg1_deliType1 pg1_deliType2 pg1_deliType3 pg1_deliType4 pg1_deliType5 pg1_foliAcidSpec"
                + " pg1_foliAcidDate"));
        columns.add(group(Column.varchar(15), true, Kind.SELECT,
                CONTRACEPTION_METHOD));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg1_depres pg1_cvOrResp pg1_rxBlood pg1_speDiet pg1_smokeBef pg1_earComm pg1_otherRef"
                + " pg1_disRestPreLabour pg1_disCallSCh pg1_disLabStg pg1_disBreFeed pg1_disGBS pg1_disCSect pg1_disVBAC"
                + " pg1_disBabyCare pg1_disBreNip pg1_disHospAdm pg1_disSIDS pg1_disExer pg1_disCircum pg1_disBirthPlan"
                + " pg1_disOther pg1_disPain pg1_sumBloodTran pg1_sumSerumScr"));
        columns.add(group(Column.varchar(30), true, Kind.TEXT,
                "pg1_depresSpec pg1_earCommSpec"));
        columns.add(group(Column.varchar(255), true, Kind.TEXTAREA,
                "pg1_cvOrRespSpec"));
        columns.add(group(Column.varchar(40), true, Kind.TEXT,
                "pg1_rxBloodSpec pg1_deprPsySpec pg1_speDietSpec pg1_ptWork"));
        columns.add(group(Column.varchar(10), true, Kind.TEXT,
                "pg1_alcoSpec"));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "pg1_alcoTA"));
        columns.add(group(Column.varchar(25), true, Kind.TEXT,
                "pg1_work"));
        columns.add(group(Column.varchar(35), true, Kind.TEXT,
                "pg1_otherRefSpec"));
        columns.add(group(Column.varchar(30), true, Kind.TEXTAREA,
                "pg1_disOtherSpec"));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "ar2_riskNeonDeath ar2_riskStillbirth ar2_riskAbortion ar2_riskHabitAbort ar2_riskPriPretBirth33"
                + " ar2_riskPriPretBirth20 ar2_riskPriCesBirth ar2_riskPriIUGR ar2_riskPriMacr ar2_riskRhImmu"
                + " ar2_riskPriRhNB ar2_riskMajCongAnom ar2_riskPPHemo ar2_riskConDiet ar2_riskDietMacFetus"
                + " ar2_riskInsDepend ar2_riskRetDoc ar2_riskAsymt ar2_riskSymt ar2_risk14090 ar2_riskHyperDrug"
                + " ar2_riskChroRenalDisease ar2_riskUnder18 ar2_riskOver35 ar2_riskObesity ar2_riskH157 ar2_riskH152"
                + " ar2_riskDepre ar2_riskAlcoDrug ar2_riskSmoking ar2_riskOtherMedical ar2_riskDiagLarge"
                + " ar2_riskDiagSmall ar2_riskPolyhyd ar2_riskMulPreg ar2_riskMalpres ar2_riskMemRupt37 ar2_riskBleeding"
                + " ar2_riskPregIndHypert ar2_riskProte1 ar2_riskGesDiabete ar2_riskBloodAnti ar2_riskAnemia"
                + " ar2_riskAdmPreterm ar2_riskPreg42W ar2_riskWtLoss", 1, 2, 3));
        columns.add(group(Column.varchar(12), true, Kind.SELECT,
                HEPATITIS_B_ANTIGEN, 2, 3));
        columns.add(group("date", true, Kind.TEXT,
                "ar2_labRATDate3 ar2_lmpDate", 2, 3));
        columns.add(group(Column.varchar(10), true, Kind.TEXT,
                "ar2_labRATRes3 ar2_labGBSRes", 2, 3));
        columns.add(group(Column.varchar(10), true, Kind.SELECT,
                "ar2_labAfpTS", 2, 3));
        columns.add(group(Column.varchar(200), true, Kind.TEXTAREA,
                "ar2_labOtherTest", 2, 3));
        columns.add(group("date", true, Kind.TEXT,
                "pg2_formDate pg2_date17", 2));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "c_ppWt c_ppHt c_ppBMI", 2, 3));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg2_SentHosp20 pg2_toPatient20", 2));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "pg2_wt17", 2));
        columns.add(group(Column.varchar(8), true, Kind.TEXT,
                "pg2_bp17 pg2_urine17 pg2_urineG17 pg2_gest17 pg2_ht17 pg2_fhrAct17 pg2_pos17 pg2_retIn17", 2));
        columns.add(group(Column.varchar(80), true, Kind.TEXT,
                "pg2_comment17", 2));
        columns.add(group(Column.varchar(255), true, Kind.TEXTAREA,
                "ar2_probComment", 2, 3));
        columns.add(group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                "ar2_investigation", 2, 3));
        columns.add(group(Column.varchar(100), true, Kind.TEXT,
                "ar2_doula", 2, 3));
        columns.add(group(Column.varchar(30), true, Kind.TEXT,
                "ar2_doulaNo", 2, 3));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "pg2_consultName", 2));
        columns.add(group("date", true, Kind.TEXT,
                "pg3_formDate pg3_date17", 3));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg3_SentHosp20 pg3_toPatient20", 3));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "pg3_wt17", 3));
        columns.add(group(Column.varchar(8), true, Kind.TEXT,
                "pg3_bp17 pg3_urine17 pg3_urineG17 pg3_gest17 pg3_ht17 pg3_fhrAct17 pg3_pos17 pg3_retIn17", 3));
        columns.add(group(Column.varchar(80), true, Kind.TEXT,
                "pg3_comment17", 3));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "pg3_consultName", 3));
        return columns.toArray(Group[]::new);
    }

    static Group[] columnsBCAR2007() {
        var columns = new ArrayList<Group>();
        columns.addAll(List.of(revised()));
        columns.add(group(Column.varchar(3), true, Kind.TEXT,
                ABORTION));
        columns.add(group(Column.TINYINT_1, true, null,
                "pg1_eddByUsPerf"));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg1_cvOrResp"));
        columns.add(group(Column.varchar(255), true, Kind.TEXT,
                "pg1_cvOrRespSpec"));
        columns.add(group(Column.varchar(25), true, Kind.TEXT,
                "pg1_work"));
        columns.add(group(Column.varchar(40), true, Kind.TEXT,
                "pg1_ptWork"));
        columns.add(group(Column.varchar(12), true, Kind.SELECT,
                HEPATITIS_B_ANTIGEN, 2, 3));
        columns.add(group(Column.varchar(3), true, Kind.TEXT,
                "ar2_labOtherTSH", 2, 3));
        columns.add(group(Column.varchar(255), true, Kind.TEXTAREA,
                "pg2_probComment", 2));
        columns.add(group(Column.varchar(255), true, Kind.TEXTAREA,
                "pg3_probComment", 3));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "ar2_topSleep ar2_topMove", 2, 3));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "c_ppHt"));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg2_SentHosp20 pg2_toPatient20", 2));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg3_SentHosp20 pg3_toPatient20", 3));
        columns.add(group(Column.varchar(255), true, Kind.TEXT,
                "ar2_urineCStxt", 2, 3));
        return columns.toArray(Group[]::new);
    }

    static Group[] columnsBCAR2012() {
        var columns = new ArrayList<Group>();
        columns.addAll(List.of(revised()));
        columns.add(group(Column.varchar(3), true, null,
                ABORTION));
        columns.add(group("date", true, Kind.TEXT,
                "pg1_firstUsPerf"));
        columns.add(group(Column.TINYINT_1, true, null,
                "pg1_cvOrResp ar2_topMove pg2_SentHosp20 pg2_toPatient20 pg3_SentHosp20 pg3_toPatient20"));
        columns.add(group(Column.varchar(255), true, null,
                "pg1_cvOrRespSpec pg2_probComment pg3_probComment"));
        columns.add(group(Column.varchar(60), true, Kind.TEXT,
                "pg1_work pg1_ptWork"));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "pg1_phnFu pg1_phnRef pg1_alcoholRef pg1_substanceRef pg1_smokingRef"));
        columns.add(group(Column.varchar(10), true, Kind.TEXT,
                "pg1_breastfed1 pg1_breastfed2 pg1_breastfed3 pg1_breastfed4 pg1_breastfed5"));
        columns.add(group(Column.varchar(12), true, null,
                HEPATITIS_B_ANTIGEN));
        columns.add(group(Column.varchar(50), true, Kind.TEXT,
                "ar2_urineCStxt ar2_proBreast", 2, 3));
        columns.add(group(Column.varchar(10), true, Kind.TEXT,
                "ar2_labOtherTSH ar2_2gestAgeUs ar2_3gestAgeUs ar2_4gestAgeUs", 2, 3));
        columns.add(group(Column.TINYINT_1, true, Kind.CHECKBOX,
                "ar2_labHBsAgNR ar2_labHBsAgR ar2_topSafeSleep ar2_topNbScreen", 2, 3));
        columns.add(group("date", true, Kind.TEXT,
                "ar2_2USoundDate ar2_3USoundDate ar2_4USoundDate", 2, 3));
        columns.add(group(Column.varchar(30), true, Kind.TEXT,
                "ar2_1USComment ar2_2USComment ar2_3USComment ar2_4USComment", 2, 3));
        columns.add(group(Column.varchar(5), true, Kind.TEXT,
                "c_ppHt", 1, 2, 3));
        columns.add(group(Column.varchar(255), true, Kind.TEXTAREA,
                "pg2_followUpCmnt", 2));
        return columns.toArray(Group[]::new);
    }
}
