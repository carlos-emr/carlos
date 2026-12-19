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

import io.github.carlos_emr.carlos.form.FrmAdfV2Record;
import io.github.carlos_emr.carlos.form.FrmAlphaRecord;
import io.github.carlos_emr.carlos.form.FrmBCBirthSumMo2008Record;
import io.github.carlos_emr.carlos.form.FrmBCBrithSumMoRecord;
import io.github.carlos_emr.carlos.form.FrmBCClientChartChecklistRecord;
import io.github.carlos_emr.carlos.form.FrmBCARRecord;
import io.github.carlos_emr.carlos.form.FrmBCAR2007Record;
import io.github.carlos_emr.carlos.form.FrmBCAR2012Record;
import io.github.carlos_emr.carlos.form.FrmGrowthChartRecord;
import io.github.carlos_emr.carlos.form.Growth0To36Form;
import io.github.carlos_emr.carlos.form.FrmAnnualRecord;
import io.github.carlos_emr.carlos.form.FrmAnnualV2Record;
import io.github.carlos_emr.carlos.form.FrmBCHPRecord;
import io.github.carlos_emr.carlos.form.FrmBCINRRecord;
import io.github.carlos_emr.carlos.form.FrmMentalHealthRecord;
import io.github.carlos_emr.carlos.form.FrmBCNewBorn2008Record;
import io.github.carlos_emr.carlos.form.FrmBCNewBornRecord;
import io.github.carlos_emr.carlos.form.FrmConsultantRecord;
import io.github.carlos_emr.carlos.form.FrmCounselingRecord;
import io.github.carlos_emr.carlos.form.FrmchfRecord;
import io.github.carlos_emr.carlos.form.FrmImmunAllergyRecord;
import io.github.carlos_emr.carlos.form.FrmInvoiceRecord;
import io.github.carlos_emr.carlos.form.FrmLabReqRecord;
import io.github.carlos_emr.carlos.form.FrmLabReq07Record;
import io.github.carlos_emr.carlos.form.FrmLabReq10Record;
import io.github.carlos_emr.carlos.form.FrmMMSERecord;
import io.github.carlos_emr.carlos.form.FrmMentalHealthForm1Record;
import io.github.carlos_emr.carlos.form.FrmMentalHealthForm14Record;
import io.github.carlos_emr.carlos.form.FrmMentalHealthForm42Record;
import io.github.carlos_emr.carlos.form.FrmPalliativeCareRecord;
import io.github.carlos_emr.carlos.form.FrmPeriMenopausalRecord;
import io.github.carlos_emr.carlos.form.FrmPositionHazardRecord;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmSelfAssessmentRecord;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Approved ON and BC columns for append-only, single-table forms. Only this trusted
 * code supplies SQL identifiers. The installable inventory can confirm a contract,
 * but can never add a table, change a field type or make a hidden column editable.
 */
enum NativeRowForm {
    BCAR("bc-ar", "BCAR", FrmBCARRecord.class,
            NativeAntenatalColumns.datesBCAR(), NativeAntenatalColumns.columnsBCAR()),
    BCAR2007("bc-ar-2007", "BCAR2007", FrmBCAR2007Record.class,
            NativeAntenatalColumns.datesBCAR2007(), NativeAntenatalColumns.columnsBCAR2007()),
    BCAR2012("bc-ar-2012", "BCAR2012", FrmBCAR2012Record.class,
            NativeAntenatalColumns.datesBCAR2012(), NativeAntenatalColumns.columnsBCAR2012()),
    GROWTH("growth-charts", "GrowthChart", FrmGrowthChartRecord.class,
            NativeGrowthWorkflow.dates(false), NativeGrowthWorkflow.groups(false)),
    GROWTH_INFANT("growth-0-36m", "Growth0_36", Growth0To36Form.class,
            NativeGrowthWorkflow.dates(true), NativeGrowthWorkflow.groups(true)),
    ANNUAL("annual", "Annual", FrmAnnualRecord.class, NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.INT_10, true, null,
                        NativeRowForm.PATIENT_AND_PROVIDER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(102), true, Kind.TEXT,
                        NativeRowForm.PATIENT_NAME, 1, 2),
            group(Column.varchar(32), true, Kind.TEXT,
                        "age", 1, 2),
            group("date", true, Kind.TEXT,
                        NativeRowForm.FORM_DATE, 1, 2),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "currentConcerns physicalSigns assessment plan", 1, 2),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "currentConcernsNo currentConcernsYes headN headAbN respN respAbN cardioN cardioAbN giN"
                        + " giAbN guN guAbN skinN skinAbN mskN mskAbN endocrinN endocrinAbN otherN otherAbN drugs"
                        + " medSheet allergies frontSheet1 familyHistory frontSheet2 smokingNo smokingYes"
                        + " sexualityNo sexualityYes alcoholNo alcoholYes occupationalNo occupationalYes otcNo"
                        + " otcYes drivingNo drivingYes exerciseNo exerciseYes travelNo travelYes nutritionNo"
                        + " nutritionYes otherNo otherYes dentalNo dentalYes relationshipNo relationshipYes", 1, 2),
            group(Column.varchar(30), true, Kind.TEXT,
                        "head resp cardio gi gu skin msk endocrin smoking sexuality alcohol occupational otc"
                        + " driving exercise travel nutrition dental urine", 1, 2),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "noGtpalRevisions yesGtpalRevisions frontSheet papSmearsN papSmearsAbN"),
            group("date", true, Kind.TEXT,
                        "lmp"),
            group(Column.fixedChar(3), true, Kind.TEXT,
                        "menopause"),
            group(Column.varchar(30), true, Kind.TEXT,
                        "papSmears"),
            group(Column.varchar(255), true, Kind.TEXTAREA,
                        "other otherLifestyle", 1, 2),
            group(Column.varchar(150), true, Kind.TEXTAREA,
                        "relationship", 1, 2),
            group(Column.TINYINT_1, true, null,
                        "mammogram rectal breast maleCardiac pap maleImmunization femaleImmunization"
                        + " maleOther1c precontraceptive maleOther2c femaleCardiac osteoporosis femaleOther1c"
                        + " femaleOther2c"),
            group(Column.varchar(30), true, null,
                        "maleOther1 maleOther2 femaleOther1 femaleOther2"),
            group(Column.fixedChar(3), true, Kind.TEXT,
                        "bprTop bprBottom bplTop bplBottom", 1, 2),
            group(Column.varchar(10), true, Kind.TEXT,
                        "pulse rhythm", 1, 2),
            group(Column.varchar(4), true, Kind.TEXT,
                        "height weight", 1, 2),
            group(Column.varchar(60), true, Kind.TEXT,
                        "signature", 1, 2)),
    ANNUAL_V2("annual-v2", "AnnualV2", FrmAnnualV2Record.class, NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.INT_10, true, null,
                        NativeRowForm.PATIENT_AND_PROVIDER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(102), true, Kind.TEXT,
                        NativeRowForm.PATIENT_NAME, 1, 2),
            group(Column.varchar(32), true, Kind.TEXT,
                        "age", 1, 2),
            group("date", true, Kind.TEXT,
                        NativeRowForm.FORM_DATE, 1, 2),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "pmhxPshxUpdated famHxUpdated socHxUpdated allergiesUpdated medicationsUpdated"
                        + " smokingNo smokingYes etohNo etohYes caffineNo caffineYes otcNo otcYes exerciseNo"
                        + " exerciseYes nutritionNo nutritionYes dentalNo dentalYes occupationalNo occupationalYes"
                        + " travelNo travelYes sexualityNo sexualityYes generalN generalAbN headN headAbN chestN"
                        + " chestAbN cvsN cvsAbN giN giAbN guN guAbN cnsN cnsAbN mskN mskAbN skinN skinAbN moodN"
                        + " moodAbN otherN otherAbN eyesN eyesAbN earsN earsAbN oropharynxN oropharynxAbN thyroidN"
                        + " thyroidAbN lnodesN lnodesAbN clearN clearAbN bilatN bilatAbN wheezesN wheezesAbN"
                        + " cracklesN cracklesAbN s1s2N s1s2AbN murmurN murmurAbN periphPulseN periphPulseAbN"
                        + " edemaN edemaAbN jvpN jvpAbN rhythmN rhythmAbN chestbpN chestbpAbN breastLeftN"
                        + " breastLeftAbN breastRightN breastRightAbN softN softAbN tenderN tenderAbN bsN bsAbN"
                        + " hepatomegN hepatomegAbN splenomegN splenomegAbN massesN massesAbN rectalN rectalAbN"
                        + " exammskN exammskAbN examskinN examskinAbN examcnsN examcnsAbN immunizationtd"
                        + " immunizationPneumovax immunizationFlu immunizationMenjugate", 1, 2),
            group(Column.varchar(4), true, Kind.TEXT,
                        "weight height waist", 1, 2),
            group("date", true, Kind.TEXT,
                        "lmp"),
            group(Column.varchar(7), true, Kind.TEXT,
                        "BP", 1, 2),
            group(Column.varchar(100), true, Kind.TEXT,
                        "smoking etoh caffine otc exercise nutrition dental occupational travel sexuality"
                        + " general head chest cvs gi gu cns msk skin mood eyes ears oropharynx thyroid lnodes"
                        + " clear bilat wheezes crackles chestOther s1s2 murmur periphPulse edema jvp rhythm"
                        + " chestbp cvsOther breastLeft breastRight soft tender bs hepatomeg splenomeg masses"
                        + " rectal exammsk examskin", 1, 2),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "other impressionPlan toDoSexualHealth toDoObesity toDoCholesterol toDoOsteoporosis"
                        + " toDoColorectal toDoElderly toDoImmunization", 1, 2),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "cxN cxAbN bimanualN bimanualAbN adnexaN adnexaAbN papN papAbN"),
            group(Column.varchar(100), true, Kind.TEXT,
                        "cx bimanual adnexa pap"),
            group(Column.MEDIUMTEXT, true, Kind.TEXT,
                        "examcns", 1, 2),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "toDoPAPs toDoMammogram"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "signature", 1, 2),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "examGenitaliaN examGenitaliaAbN", 2),
            group(Column.varchar(100), true, Kind.TEXT,
                        "examGenitalia", 2),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "toDoProstateCancer", 2)),
    MENTAL_HEALTH("mental-health", "MentalHealth", FrmMentalHealthRecord.class, NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        NativeRowForm.PROVIDER_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(15), true, null,
                        "c_lastVisited"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "c_pName", 1, 2, 3),
            group(Column.varchar(80), true, Kind.TEXT,
                        "c_address", 1, 2, 3),
            group("date", true, Kind.TEXT,
                        "c_birthDate c_referralDate", 1, 2, 3),
            group(Column.varchar(6), true, Kind.TEXT,
                        "c_sex", 1, 2, 3),
            group(Column.varchar(40), true, Kind.TEXT,
                        "c_homePhone", 1, 2, 3),
            group(Column.varchar(30), true, Kind.TEXT,
                        "c_referredBy", 1, 2, 3),
            group(Column.fixedChar(2), true, Kind.TEXT,
                        "r_rps1 r_rps2 r_rps3 r_rpi1 r_rpi2 r_rpi3 r_rmpi1 r_rmpi2 r_rmpi3 r_ir1 r_ir2 r_ir3"
                        + " r_arm1 r_arm2 r_arm3"),
            group(Column.varchar(30), true, Kind.TEXT,
                        "r_rpsOther r_rpiOther r_rmpiOther r_irOther r_armOther"),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "r_refComments"),
            group(Column.varchar(30), true, Kind.TEXT,
                        "a_specialist a_apsOther a_apiOther a_tpOther", 2),
            group(Column.fixedChar(2), true, Kind.TEXT,
                        "a_aps1 a_aps2 a_aps3 a_api1 a_api2 a_api3 a_ampi1 a_ampi2 a_ampi3 a_tp1 a_tp2 a_tp3", 2),
            group(Column.varchar(50), true, Kind.TEXT,
                        "a_ampiOther", 2),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "a_assComments", 2),
            group(Column.varchar(30), true, Kind.TEXT,
                        "o_specialist o_spOther o_peOther o_dOther o_pnsOther", 3),
            group(Column.varchar(5), true, Kind.TEXT,
                        "o_numVisits", 3),
            group("date", true, Kind.TEXT,
                        "o_formDate", 3),
            group(Column.fixedChar(2), true, Kind.TEXT,
                        "o_sp1 o_sp2 o_sp3 o_pe1 o_pe2 o_pe3 o_d1 o_d2 o_d3 o_pns1 o_pns2 o_pns3", 3),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "o_outComments", 3),
            group("date", true, Kind.TEXT,
                        "a_formDate", 2)),
    HEALTH_PASSPORT("health-passport", "BCHP", FrmBCHPRecord.class, NativeRowForm.DAY_FIRST,
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.INT_10, true, null,
                        NativeRowForm.PATIENT_AND_PROVIDER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.fixedChar(3), true, null,
                        "c_lastVisited"),
            group("date", true, Kind.TEXT,
                        "pg1_formDate pg1_date1 pg1_date2 pg1_date3 pg1_date4 pg1_date5 pg1_date6 pg1_date7"
                        + " pg1_date8 pg1_date9 pg1_date10 pg1_date11 pg1_date12 pg1_date13 pg1_date14"
                        + " pg1_fluDate1 pg1_fluDate2 pg1_fluDate3 pg1_fluDate4 pg1_fluDate5 pg1_fluDate6"
                        + " pg1_fluDate7 pg1_pneumoVaccDate1 pg1_pneumoVaccDate2 pg1_pneumoVaccDate3"
                        + " pg1_pneumoVaccDate4 pg1_pneumoVaccDate5 pg1_pneumoVaccDate6 pg1_pneumoVaccDate7"
                        + " pg1_tdDate1 pg1_tdDate2 pg1_tdDate3 pg1_tdDate4 pg1_tdDate5 pg1_tdDate6 pg1_tdDate7"
                        + " pg1_hepaDate1 pg1_hepaDate2 pg1_hepaDate3 pg1_hepaDate4 pg1_hepaDate5 pg1_hepaDate6"
                        + " pg1_hepaDate7 pg1_hepbDate1 pg1_hepbDate2 pg1_hepbDate3 pg1_hepbDate4 pg1_hepbDate5"
                        + " pg1_hepbDate6 pg1_hepbDate7 pg1_otherDate1 pg1_otherDate2 pg1_otherDate3"
                        + " pg1_otherDate4 pg1_otherDate5 pg1_otherDate6 pg1_otherDate7"),
            group("text", true, Kind.TEXT,
                        "pg1_patientName pg1_phn pg1_phone pg1_emergContact pg1_emergContactPhone pg1_allergies"
                        + " pg1_md pg1_msp pg1_mdPhone pg1_lowGFR pg1_cancerSpec pg1_otherSpec pg1_majorSurgSpec"
                        + " pg1_medName1 pg1_dose1 pg1_howOften1 pg1_reason1 pg1_medName2 pg1_dose2 pg1_howOften2"
                        + " pg1_reason2 pg1_medName3 pg1_dose3 pg1_howOften3 pg1_reason3 pg1_medName4 pg1_dose4"
                        + " pg1_howOften4 pg1_reason4 pg1_medName5 pg1_dose5 pg1_howOften5 pg1_reason5"
                        + " pg1_medName6 pg1_dose6 pg1_howOften6 pg1_reason6 pg1_medName7 pg1_dose7 pg1_howOften7"
                        + " pg1_reason7 pg1_medName8 pg1_dose8 pg1_howOften8 pg1_reason8 pg1_medName9 pg1_dose9"
                        + " pg1_howOften9 pg1_reason9 pg1_medName10 pg1_dose10 pg1_howOften10 pg1_reason10"
                        + " pg1_medName11 pg1_dose11 pg1_howOften11 pg1_reason11 pg1_medName12 pg1_dose12"
                        + " pg1_howOften12 pg1_reason12 pg1_medName13 pg1_dose13 pg1_howOften13 pg1_reason13"
                        + " pg1_medName14 pg1_dose14 pg1_howOften14 pg1_reason14 pg1_otherVac"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "pg1_livingWillY pg1_livingWillN pg1_diabetes pg1_atrialFib pg1_coronary pg1_highBP"
                        + " pg1_chf pg1_stroke pg1_kidneyDisease pg1_asthma pg1_copd pg1_co2retainer pg1_cancer"
                        + " pg1_other pg1_majorSurg"),
            group("date", true, Kind.TEXT,
                        "pg2_date1 pg2_date2 pg2_date3 pg2_date4 pg2_date5 pg2_date6 pg2_date7 pg2_date8"
                        + " pg2_date9 pg2_date10 pg2_date11 pg2_date12 pg2_date13 pg2_date14 pg2_fluDate1"
                        + " pg2_fluDate2 pg2_fluDate3 pg2_fluDate4 pg2_fluDate5 pg2_fluDate6 pg2_fluDate7"
                        + " pg2_other1Date1 pg2_other1Date2 pg2_other1Date3 pg2_other1Date4 pg2_other1Date5"
                        + " pg2_other1Date6 pg2_other1Date7 pg2_other2Date1 pg2_other2Date2 pg2_other2Date3"
                        + " pg2_other2Date4 pg2_other2Date5 pg2_other2Date6 pg2_other2Date7 pg2_other3Date1"
                        + " pg2_other3Date2 pg2_other3Date3 pg2_other3Date4 pg2_other3Date5 pg2_other3Date6"
                        + " pg2_other3Date7 pg2_other4Date1 pg2_other4Date2 pg2_other4Date3 pg2_other4Date4"
                        + " pg2_other4Date5 pg2_other4Date6 pg2_other4Date7 pg2_other5Date1 pg2_other5Date2"
                        + " pg2_other5Date3 pg2_other5Date4 pg2_other5Date5 pg2_other5Date6 pg2_other5Date7", 2),
            group("text", true, Kind.TEXT,
                        "pg2_medName1 pg2_dose1 pg2_howOften1 pg2_reason1 pg2_medName2 pg2_dose2 pg2_howOften2"
                        + " pg2_reason2 pg2_medName3 pg2_dose3 pg2_howOften3 pg2_reason3 pg2_medName4 pg2_dose4"
                        + " pg2_howOften4 pg2_reason4 pg2_medName5 pg2_dose5 pg2_howOften5 pg2_reason5"
                        + " pg2_medName6 pg2_dose6 pg2_howOften6 pg2_reason6 pg2_medName7 pg2_dose7 pg2_howOften7"
                        + " pg2_reason7 pg2_medName8 pg2_dose8 pg2_howOften8 pg2_reason8 pg2_medName9 pg2_dose9"
                        + " pg2_howOften9 pg2_reason9 pg2_medName10 pg2_dose10 pg2_howOften10 pg2_reason10"
                        + " pg2_medName11 pg2_dose11 pg2_howOften11 pg2_reason11 pg2_medName12 pg2_dose12"
                        + " pg2_howOften12 pg2_reason12 pg2_medName13 pg2_dose13 pg2_howOften13 pg2_reason13"
                        + " pg2_medName14 pg2_dose14 pg2_howOften14 pg2_reason14 pg2_otherVac1 pg2_otherVac2"
                        + " pg2_otherVac3 pg2_otherVac4 pg2_otherVac5", 2)),
    BC_INR("bc-inr", "BCINR", FrmBCINRRecord.class, NativeRowForm.DAY_FIRST,
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        NativeRowForm.PROVIDER_NUMBER),
            group("date", true, null,
                        "formCreated c_dateOfBirth"),
            group(Column.TIMESTAMP, true, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(80), true, Kind.TEXT,
                        NativeRowForm.PATIENT_NAMES),
            group(Column.varchar(80), true, null,
                        "c_address c_city c_province"),
            group(Column.varchar(10), true, null,
                        "c_postal"),
            group(Column.varchar(40), true, Kind.TEXT,
                        "c_phone1 c_phone2"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "c_phone3 coumadin anticoagulant wason1 changeto1 bill1 wason2 changeto2 bill2 wason3"
                        + " changeto3 bill3 wason4 changeto4 bill4 wason5 changeto5 bill5 wason6 changeto6 bill6"
                        + " wason7 changeto7 bill7 wason8 changeto8 bill8 wason9 changeto9 bill9 wason10"
                        + " changeto10 bill10 wason11 changeto11 bill11 wason12 changeto12 bill12 wason13"
                        + " changeto13 bill13 wason14 changeto14 bill14 wason15 changeto15 bill15 wason16"
                        + " changeto16 bill16 wason17 changeto17 bill17 wason18 changeto18 bill18 wason19"
                        + " changeto19 bill19 wason20 changeto20 bill20"),
            group(Column.varchar(20), true, null,
                        "c_hin"),
            group(Column.varchar(30), true, Kind.TEXT,
                        "indication targetINROther durationOther"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "targetINR1 targetINR2 targetINR3 duration1 duration2 duration3 notified1 notified2"
                        + " notified3 notified4 notified5 notified6 notified7 notified8 notified9 notified10"
                        + " notified11 notified12 notified13 notified14 notified15 notified16 notified17"
                        + " notified18 notified19 notified20"),
            group("date", true, Kind.TEXT,
                        "dateStart date1 repeat1 date2 repeat2 date3 repeat3 date4 repeat4 date5 repeat5 date6"
                        + " repeat6 date7 repeat7 date8 repeat8 date9 repeat9 date10 repeat10 date11 repeat11"
                        + " date12 repeat12 date13 repeat13 date14 repeat14 date15 repeat15 date16 repeat16 date17"
                        + " repeat17 date18 repeat18 date19 repeat19 date20 repeat20"),
            group(Column.varchar(6), true, Kind.TEXT,
                        "inr1 inr2 inr3 inr4 inr5 inr6 inr7 inr8 inr9 inr10 inr11 inr12 inr13 inr14 inr15 inr16"
                        + " inr17 inr18 inr19 inr20")),
    NEWBORN("bc-newborn", "BCNewBorn", FrmBCNewBornRecord.class,
            NativeRowForm.DAY_FIRST, NativeNewbornColumns.original()),
    NEWBORN_2008("bc-newborn-2008", "BCNewBorn2008", FrmBCNewBorn2008Record.class,
            NativeNewbornWorkflow.revisedDates(), NativeNewbornColumns.revised()),

    INVOICE("invoice", "Invoice", FrmInvoiceRecord.class, NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null, NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null, NativeRowForm.PROVIDER_NUMBER),
            group("date", true, null, NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null, NativeRowForm.FORM_EDITED),
            group(Column.varchar(80), true, Kind.TEXT, "patientName c_address c_address2 invoiceTo invoiceRef serviceType"),
            group(Column.varchar(60), true, Kind.TEXT, "c_phone signature"),
            group(Column.varchar(10), true, Kind.TEXT, "dateOfBirth amountBilled"),
            group(Column.varchar(6), true, Kind.TEXT, "patientSex"),
            group(Column.varchar(20), true, Kind.TEXT, "c_phn"),
            group("date", true, Kind.TEXT, "date_invoice date_service date_signature"),
            group("text", true, Kind.TEXTAREA, NativeRowForm.COMMENTS)),

    CHF("chf", "chf", FrmchfRecord.class, NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.INT_10, true, null,
                        NativeRowForm.PATIENT_AND_PROVIDER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(60), true, null,
                        NativeRowForm.PATIENT_NAME),
            group(Column.varchar(1), true, null,
                        "sex"),
            group(Column.varchar(15), true, null,
                        "birthDate"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "SHFDx PSFDx CXRedema CXRcardiomegaly CXReffusion CBC lytes creat ua RBS lipids LFT TSH"
                        + " fatigue1 dizzy1 SOBOE1 SOBresting1 orthopnea1 PND1 fatigue2 dizzy2 SOBOE2 SOBresting2"
                        + " orthopnea2 PND2 fatigue3 dizzy3 SOBOE3 SOBresting3 orthopnea3 PND3 NYHAI1 NYHAII1"
                        + " NYHAIII1 NYHAIV1 NYHAI2 NYHAII2 NYHAIII2 NYHAIV2 NYHAI3 NYHAII3 NYHAIII3 NYHAIV3 JVPyes1"
                        + " JVPno1 JVPyes2 JVPno2 JVPyes3 JVPno3 edemayes1 edemano1 edemayes2 edemano2 edemayes3"
                        + " edemano3 cracklesyes1 cracklesno1 cracklesyes2 cracklesno2 cracklesyes3 cracklesno3"
                        + " compliance1 fluids1 weights1 exercise1 compliance2 fluids2 weights2 exercise2"
                        + " compliance3 fluids3 weights3 exercise3 discussbp1 discussdm1 discusslipids1"
                        + " discusssmoking1 discussweight1 discussbp2 discussdm2 discusslipids2 discusssmoking2"
                        + " discussweight2 discussbp3 discussdm3 discusslipids3 discusssmoking3 discussweight3"
                        + " ACEintolerant ACEcontraindicated ACEtargetY1 ACEtargetN1 ACEtargetY2 ACEtargetN2"
                        + " ACEtargetY3 ACEtargetN3 bbintolerant bbcontraindicated bbtargetY1 bbtargetN1 bbtargetY2"
                        + " bbtargetN2 bbtargetY3 bbtargetN3 ARBtargetY1 ARBtargetN1 ARBtargetY2 ARBtargetN2"
                        + " ARBtargetY3 ARBtargetN3"),
            group("date", true, Kind.TEXT,
                        "dateFlu datePneumo dateEcho dateCXR dateEKG date1 date2 date3"),
            group(Column.varchar(5), true, Kind.TEXT,
                        "weight1 weight2 weight3"),
            group(Column.varchar(8), true, Kind.TEXT,
                        "BP1 BP2 BP3"),
            group(Column.varchar(30), true, Kind.TEXT,
                        "edema1 edema2 edema3 crackles1 crackles2 crackles3"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "PI1 PI2 PI3 goal1 goal2 goal3 challange1 challange2 challange3"),
            group(Column.varchar(10), true, Kind.TEXT,
                        "Na1 Na2 Na3 spironolactone1 spironolactone2 spironolactone3 digoxin1 digoxin2 digoxin3"),
            group(Column.varchar(4), true, Kind.TEXT,
                        "K1 K2 K3 creat1 creat2 creat3 eGFR1 eGFR2 eGFR3"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "ervisits1 ervisits2 ervisits3 ASA1 ASA2 ASA3 sig1 sig2 sig3"),
            group(Column.varchar(40), true, Kind.TEXT,
                        "ACE1 ACE2 ACE3 bb1 bb2 bb3 ARB1 ARB2 ARB3 loop1 loop2 loop3 anticoagulant1"
                        + " anticoagulant2 anticoagulant3")),
    LAB("lab-req", "LabReq", FrmLabReqRecord.class, NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.INT_10, true, null,
                        NativeRowForm.PATIENT_AND_PROVIDER),
            group("date", true, null,
                        NativeRowForm.CREATION_AND_BIRTH_DATES),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(60), true, null,
                        "provName reqProvName signature"),
            group(Column.varchar(30), true, null,
                        NativeRowForm.CLINIC_ADDRESS),
            group(Column.varchar(20), true, null,
                        "clinicCity patientAddress patientCity"),
            group(Column.varchar(7), true, null,
                        "clinicPC patientPC"),
            group(Column.varchar(14), true, null,
                        "practitionerNo"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "ohip thirdParty wcb b_glucose b_creatine b_uricAcid b_sodium b_potassium b_chloride"
                        + " b_ast b_alkPhosphate b_bilirubin b_cholesterol b_triglyceride b_urinalysis"
                        + " v_acuteHepatitis v_chronicHepatitis v_immune h_bloodFilmExam h_hemoglobin h_wcbCount"
                        + " h_hematocrit h_prothrombTime h_otherC i_pregnancyTest i_heterophile i_rubella i_prenatal"
                        + " i_repeatPrenatal i_prenatalHepatitisB i_vdrl i_otherC m_cervicalVaginal m_sputum"
                        + " m_throat m_urine m_stoolCulture m_otherSwabs"),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "aci otherTest"),
            group(Column.varchar(10), true, null,
                        "healthNumber"),
            group(Column.fixedChar(2), true, null,
                        NativeRowForm.VERSION),
            group(Column.varchar(4), true, Kind.TEXT,
                        "paymentProgram"),
            group(Column.varchar(15), true, null,
                        "province"),
            group(Column.varchar(12), true, Kind.TEXT,
                        "orn"),
            group(Column.varchar(40), true, null,
                        "phoneNumber patientName"),
            group(Column.varchar(6), true, null,
                        "sex"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "v_hepA v_hepB h_other i_other m_other"),
            group("date", true, Kind.TEXT,
                        NativeRowForm.FORM_DATE)),
    LAB_2007("lab-req-2007", "LabReq07", FrmLabReq07Record.class, NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "b_glucose b_glucose_random b_glucose_fasting b_hba1c b_creatinine b_uricAcid b_sodium"
                        + " b_potassium b_chloride b_ck b_alt b_alkPhosphatase ohip m_vaginalRectal m_vaginal"
                        + " b_acRatioUrine b_tsh b_therapeuticDrugMonitoring i_rubella m_cervical b_vitaminB12"
                        + " m_blank v_chronicHepatitis b_albumin b_urinalysis h_cbc i_pregnancyTest v_acuteHepatitis"
                        + " m_otherSwabsPus m_throat m_sputum b_neonatalBilirubin m_urine m_stoolOvaParasites m_gc"
                        + " i_prenatal h_prothrombinTime i_repeatPrenatalAntibodies b_ferritin wcb v_immuneStatus"
                        + " m_stoolCulture i_mononucleosisScreen b_lipidAssessment m_wound thirdParty b_bilirubin"
                        + " m_chlamydia v_immune_HepatitisC v_immune_HepatitisB v_immune_HepatitisA copy2clinician"
                        + " psa_free psa_total psa_insured psa_uninsured fobt_nonCCC fobt_CCC"),
            group("date", true, null,
                        NativeRowForm.CREATION_AND_BIRTH_DATES),
            group(Column.varchar(40), true, null,
                        "patientFirstName clinicCity patientCity phoneNumber patientLastName patientName"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "b_timeNextDose2 b_timeNextDose1 b_timeLastDose2 b_timeLastDose1 b_childsAgeDays"
                        + " b_timeCollected2 b_timeCollected1 b_childsAgeHours"),
            group(Column.INT_11, true, null,
                        "provider_no demographic_no"),
            group(Column.varchar(20), true, null,
                        "healthNumber province practitionerNo patientChartNo"),
            group(Column.varchar(40), true, Kind.TEXT,
                        "b_patientsTelNo clinicianContactUrgent oprn b_cliniciansTelNo"),
            group(Column.varchar(60), true, null,
                        "patientAddress reqProvName provName clinicName"),
            group(Column.varchar(6), true, null,
                        NativeRowForm.VERSION),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "aci copyAddress"),
            group(Column.varchar(10), true, null,
                        "patientPC patientBirthYear clinicPC"),
            group(Column.TINYINT_1, true, null,
                        "form_class submit m_fecalOccultBlood"),
            group(Column.varchar(8), true, null,
                        "sex"),
            group(Column.varchar(25), true, null,
                        "patientBirthMth"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "m_otherSwabsSource m_gcSource m_chlamydiaSource m_woundSource"),
            group(Column.varchar(100), true, null,
                        NativeRowForm.CLINIC_ADDRESS),
            group(Column.varchar(100), true, Kind.TEXT,
                        "m_blankText b_nameDrug2 b_nameDrug1"),
            group(Column.varchar(30), true, null,
                        "patientBirthDay"),
            group(Column.varchar(15), true, Kind.TEXT,
                        "m_specimenCollectionTime"),
            group(Column.varchar(150), true, null,
                        "o_otherTests16 o_otherTests15 o_otherTests14 o_otherTests13 o_otherTests12"
                        + " o_otherTests11"),
            group(Column.varchar(150), true, Kind.TEXT,
                        "o_otherTests10 o_otherTests9 o_otherTests8 o_otherTests7 o_otherTests6 o_otherTests5"
                        + " o_otherTests4 o_otherTests3 o_otherTests2 o_otherTests1"),
            group("date", true, Kind.TEXT,
                        "o_specimenCollectionDate b_dateSigned"),
            group(Column.MEDIUMTEXT, true, Kind.TEXT,
                        "copyLname copyFname")),
    LAB_2010("lab-req-2010", "LabReq10", FrmLabReq10Record.class, NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "b_glucose b_glucose_random b_glucose_fasting b_hba1c b_creatinine b_uricAcid b_sodium"
                        + " b_potassium b_chloride b_ck b_alt b_alkPhosphatase ohip m_vaginalRectal m_vaginal"
                        + " b_acRatioUrine b_tsh b_therapeuticDrugMonitoring i_rubella m_cervical b_vitaminB12"
                        + " m_blank v_chronicHepatitis b_albumin b_urinalysis h_cbc i_pregnancyTest v_acuteHepatitis"
                        + " m_otherSwabsPus m_throat m_sputum b_neonatalBilirubin m_urine m_stoolOvaParasites m_gc"
                        + " i_prenatal h_prothrombinTime i_repeatPrenatalAntibodies b_ferritin wcb v_immuneStatus"
                        + " m_stoolCulture i_mononucleosisScreen b_lipidAssessment m_wound thirdParty b_bilirubin"
                        + " m_chlamydia v_immune_HepatitisC v_immune_HepatitisB v_immune_HepatitisA fobt_nonCCC"
                        + " fobt_CCC psa_total psa_free psa_insured psa_uninsured copy2clinician vitd_uninsured"
                        + " vitd_insured"),
            group("date", true, null,
                        NativeRowForm.CREATION_AND_BIRTH_DATES),
            group(Column.varchar(40), true, null,
                        "patientFirstName clinicCity patientCity phoneNumber patientLastName patientName"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "b_timeNextDose2 b_timeNextDose1 b_timeLastDose2 b_timeLastDose1 b_childsAgeDays"
                        + " b_timeCollected2 b_timeCollected1 b_childsAgeHours"),
            group(Column.INT_11, true, null,
                        "provider_no demographic_no"),
            group(Column.varchar(20), true, null,
                        "healthNumber province practitionerNo patientChartNo"),
            group(Column.varchar(40), true, Kind.TEXT,
                        "b_patientsTelNo clinicianContactUrgent oprn b_cliniciansTelNo"),
            group(Column.varchar(60), true, null,
                        "patientAddress reqProvName provName clinicName"),
            group(Column.varchar(6), true, null,
                        NativeRowForm.VERSION),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "aci"),
            group(Column.varchar(10), true, null,
                        "patientPC patientBirthYear clinicPC"),
            group(Column.TINYINT_1, true, null,
                        "form_class submit m_fecalOccultBlood male female"),
            group(Column.varchar(8), true, null,
                        "sex"),
            group(Column.varchar(25), true, null,
                        "patientBirthMth"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "m_otherSwabsSource m_gcSource m_chlamydiaSource m_woundSource"),
            group(Column.varchar(100), true, null,
                        NativeRowForm.CLINIC_ADDRESS),
            group(Column.varchar(100), true, Kind.TEXT,
                        "m_blankText b_nameDrug2 b_nameDrug1"),
            group(Column.varchar(30), true, null,
                        "patientBirthDay"),
            group(Column.varchar(15), true, Kind.TEXT,
                        "m_specimenCollectionTime"),
            group(Column.varchar(150), true, null,
                        "o_otherTests16 o_otherTests15 o_otherTests14 o_otherTests13 o_otherTests12"
                        + " o_otherTests11 o_otherTests10"),
            group(Column.varchar(150), true, Kind.TEXT,
                        "o_otherTests9 o_otherTests8 o_otherTests7 o_otherTests6 o_otherTests5 o_otherTests4"
                        + " o_otherTests3 o_otherTests2 o_otherTests1"),
            group("date", true, Kind.TEXT,
                        "o_specimenCollectionDate b_dateSigned"),
            group(Column.varchar(32), true, Kind.TEXT,
                        "copyLname copyFname"),
            group(Column.varchar(100), true, Kind.TEXTAREA,
                        "copyAddress"),
            group(Column.varchar(4), true, null,
                        "hcType"),
            group(Column.varchar(25), true, Kind.TEXT,
                        "letterhead")),
    BIRTH("bc-labourbirth", "BCBrithSumMo", FrmBCBrithSumMoRecord.class,
            NativeBirthWorkflow.dates(false),
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        NativeRowForm.PROVIDER_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(30), true, Kind.TEXT,
                        "c_newBornID c_surname c_givenName delEstBldOtherSpec conOtherTxt"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "singleton twinA twinB tripletA tripletB tripletC labSpontaneous1 labAugmented1"
                        + " labArm1 labOxytocin1 labOtherChk1 labInduced2 labArm2 labFoley2 labProstaglandin2"
                        + " labOxytocin2 labOtherChk2 labMemRupSpont labMemRupObv labMemRupQuer labMemRupConf"
                        + " labAmnFluClear labAmnFluBloody labAmnFluMeco labInterAusc labExtEfm labFetalEcg"
                        + " labIupc labIntAntibioN labIntAntibioY delSvd delAssiDel delVacuum delForceps"
                        + " delOutlet delLow delMid delEasy delModDiff delDiff delForcRot delVBACAttep"
                        + " delVBACDecl delNotCandi delCesSect delPrim delElect delRepeat delEmergy delLowTranInc"
                        + " delOther delBreech delFrank delComplete delIncomplete delFootling delSpont delAssit"
                        + " delForHead delExtracted delVersion delOtherPres delAnaNone delAnaNarcotics"
                        + " delAnaEpidu delAnaN2O2 delAnaLocal delAnaSpinal delAnaCSE delAnaPudendal delAnaGen"
                        + " delAnaOther delOxyIV delOxyIM delOxyOther delPlaSpont delPlaAssis delPlaCompN"
                        + " delPlaCompY delPlaManOper delPla2 delPla3 delPlaCGSN delPlaCGSY delPlaPSPN delPlaPSPY"
                        + " delPerIntact delPerLaceration delPer1 delPer2 delPer3 delPer4 delPerCerTear"
                        + " delPerOthTrau delPerEpisio delPerMidline delPerMedio delEstBld1 delEstBld2 delEstBld3"
                        + " delEstBldN delEstBldY delEstBldOther delEstSpoN1 delEstSpoY1 delEstSpoN2 delEstSpoY2"
                        + " birMale birFemale birAmbiguous birDelMD birDelRM birDelRN birDelOther comLabNormal"
                        + " comLabPlaHosp comLabPlaHome comLabPlaTran conObste conPedia conFamPhy conOther"),
            group(Column.varchar(5), true, Kind.TEXT,
                        "gestAge gestWks labFetalBldNo birTimeHour1 birTimeHour2 birTimeHour3 birTimeHour4"
                        + " birTimeHour5 birDurRupHour"),
            group(Column.varchar(4), true, Kind.TEXT,
                        "pg1_gravida pg1_term pg1_preterm"),
            group(Column.varchar(3), true, Kind.TEXT,
                        "pg1_abortion pg1_living conLos"),
            group("date", true, Kind.TEXT,
                        "pg1_formDate"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "pg1_motherID c_phn delCesSectNo birApgar10 comLabNormalSpec"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "c_address c_city c_phone c_phyMid labOther1 labOther2 labIntAntibio delFetalPosLab"
                        + " delFetalPosDel delOtherSpec delOtherPresSpec delAnaOtherSpec delOxyIMDose"
                        + " delOxyOtherSpec delOxySign delPlaAbnormal delPerOthTrauSpec delPerSutu conRmSignat"
                        + " conMdSignat"),
            group(Column.varchar(50), true, Kind.TEXT,
                        "c_province delEstSpoInit1 delEstSpoInit2"),
            group(Column.varchar(8), true, Kind.TEXT,
                        "c_postal delEstBldUnit"),
            group(Column.varchar(80), true, Kind.TEXT,
                        "labIndication1 labIndication2 delIndPrinc delIndOther birDelBy"),
            group(Column.varchar(10), true, Kind.TEXT,
                        "labAmnFluTimeMeco labFetalBldPh labFetalBldBe birTimeDate1 birTimeDate2 birTimeDate3"
                        + " birTimeDate4 birTimeDate5 birFHR birApgar1 birApgar5"),
            group(Column.varchar(2), true, Kind.TEXT,
                        "birDurHour1 birDurMin1 birDurHour2 birDurMin2 birDurHour3 birDurMin3"),
            group(Column.varchar(6), true, Kind.TEXT,
                        "birWeight"),
            group(Column.varchar(15), true, Kind.TEXT,
                        "birDelOtherSpec"),
            group(Column.varchar(255), true, Kind.TEXTAREA,
                        "birMDPres birNurPres birOtherPres"),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "comLabBirth"),
            group(Column.varchar(120), true, Kind.TEXT,
                        "consultTo"),
            group(Column.fixedChar(3), true, Kind.TEXT,
                        "ppLos"),
            group(Column.varchar(16), true, Kind.TEXT,
                        "admisDateTime dischargeDateTime")),
    BIRTH_2008("bc-birth-sum-2008", "BCBirthSumMo2008", FrmBCBirthSumMo2008Record.class,
            NativeBirthWorkflow.dates(true),
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        NativeRowForm.PROVIDER_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(30), true, Kind.TEXT,
                        "c_newBornID c_surname c_givenName delEstBldOtherSpec conOtherTxt"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "singleton twinA twinB tripletA tripletB tripletC labNoLabour1 labSpontaneous1"
                        + " labAugmented1 labArm1 labOxytocin1 labOtherChk1 labInduced2 labArm2 labFoley2"
                        + " labOxytocin2 labProstaglandin2 labOtherChk2 labAmnFluClear labAmnFluMeco"
                        + " labAmnFluBloody labInterAusc labExtEfm labIntEfm labIupc labFetalBld labCephalic"
                        + " labBreech labFrank labComplete labIncomplete labFootling AnalgesiaNone"
                        + " AnalgesiaOpioids AnalgesiaEntonox AnalgesiaLocal AnalgesiaPudendal AnalgesiaOther"
                        + " LabourEpidural LabourSpinal LabourCombined CSEpidural CSSpinal CSCombined CSGeneral"
                        + " ProphylacticNone ProphylacticIntrapartum ProphylacticIntraoperative ProphylacticOther"
                        + " delOA delOP delOther delSvd delVBACCandidateNo delVBACCandidateYes"
                        + " delVBACCandidateElective delVBACCandidateCS delAssiDel delVacuum delOutlet delLow"
                        + " delMid delRotation delEasy delModDiff delDiff delCesSect delPrim delRepeat"
                        + " delElective delUrgent delEmergent delOxyNone delOxyIM delOxyIV delPlaCompY"
                        + " delPlaCompN delPlaMaternalEffort delPlaControlledTraction delPlaManual"
                        + " delPlaOperative delPlaPSPY delPlaPSPN delCord2 delCord3 delCordGassesYes"
                        + " delCordGassesNo delCordClampedEarly delCordClampedLate delPerIntact delPerLaceration"
                        + " delPer1 delPer2 delPer3 delPer4 delPerEpisio delPerMidline delPerMedio delPerCerTear"
                        + " delPerOthTrau delEstSpoY1 delEstSpoN1 delEstSpoN2 delEstSpoY2 delEstBld1 delEstBld2"
                        + " delEstBld3 delEstBldY delEstBldN delEstBldMedication delEstBldBloodProducts"
                        + " delEstBldOther birMale birFemale birAmbiguous birDelMD birDelRM birDelRN birDelOther"
                        + " delStillbirthAntepartum delStillbirthIntrapartum comLabNormal comLabPlaHosp"
                        + " comLabPlaHome comLabPlaTran conObste conPedia conFamPhy conOther delOxyInfusion"),
            group(Column.varchar(5), true, Kind.TEXT,
                        "gestAge gestWks birTimeHour1 birTimeHour2 birTimeHour3 birTimeHour4 birTimeHour5"
                        + " birDurRupHour"),
            group(Column.varchar(4), true, Kind.TEXT,
                        "pg1_gravida pg1_term pg1_preterm"),
            group(Column.varchar(3), true, Kind.TEXT,
                        "pg1_abortion pg1_living"),
            group(Column.varchar(10), true, Kind.TEXT,
                        "pg1_EDD labFetalBldPh labFetalBldBe birTimeDate1 birTimeDate2 birTimeDate3"
                        + " birTimeDate4 birTimeDate5 birApgar1 birApgar5 ppLos"),
            group("date", true, Kind.TEXT,
                        "pg1_formDate"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "pg1_motherID c_phn delCesSectNo delDecisionDate delDecisionHrs delDecisionCM"
                        + " delDecisionMaternalPosition delCordAbormalitiesComplications birApgar10"
                        + " comLabNormalSpec"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "c_address c_city c_phone c_phyMid labOther1 labOther2 labOtherPresentation"
                        + " AnalgesiaOthertext ProphylacticIntrapartumDoses ProphylacticOtherText delFetalPosLab"
                        + " delOtherText delPrimaryIndication delPerOthTrauSpec delPerSutu conRmSignat"
                        + " conMdSignat"),
            group(Column.varchar(50), true, Kind.TEXT,
                        "c_province delEstSpoInit1 delEstSpoInit2"),
            group(Column.varchar(8), true, Kind.TEXT,
                        "c_postal"),
            group(Column.varchar(80), true, Kind.TEXT,
                        "labIndication1 labIndication2 labIndicationEFM birDelBy"),
            group(Column.varchar(255), true, Kind.TEXT,
                        "labNumInserted"),
            group(Column.varchar(2), true, Kind.TEXT,
                        "birDurHour1 birDurMin1 birDurHour2 birDurMin2 birDurHour3 birDurMin3"),
            group(Column.varchar(6), true, Kind.TEXT,
                        "birWeight"),
            group(Column.varchar(15), true, Kind.TEXT,
                        "birDelOtherSpec"),
            group(Column.varchar(255), true, Kind.TEXTAREA,
                        "birMDPres birNurPres birOtherPres"),
            group(Column.varchar(120), true, Kind.TEXT,
                        "comLabPlaTranText consultTo conLos admisDateTime dischargeDateTime"),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "comLabBirth")),
    LETTERHEAD("letterhead", "Consultant", FrmConsultantRecord.class,
            NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        NativeRowForm.PROVIDER_NUMBER),
            group(Column.varchar(60), true, null,
                        "doc_name cl_name t_name2"),
            group(Column.varchar(170), true, null,
                        "cl_address1 cl_address2 t_address2"),
            group(Column.varchar(40), true, null,
                        "cl_phone cl_fax"),
            group(Column.INT_10, true, Kind.TEXT,
                        "billingreferral_no"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "t_name p_name"),
            group(Column.varchar(170), true, Kind.TEXTAREA,
                        "t_address1"),
            group(Column.varchar(40), true, Kind.TEXT,
                        "t_phone t_fax p_phone"),
            group(Column.varchar(170), true, Kind.TEXT,
                        "p_address1 p_address2"),
            group(Column.varchar(30), true, Kind.TEXT,
                        NativeRowForm.PATIENT_BIRTH_DATE),
            group(Column.varchar(20), true, Kind.TEXT,
                        "p_healthcard"),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        NativeRowForm.COMMENTS),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group("date", true, Kind.TEXT,
                        "consultTime")),
    CHART_CHECKLIST("chart-checklist", "BCClientChartChecklist", FrmBCClientChartChecklistRecord.class,
            NativeRowForm.DAY_FIRST,
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        NativeRowForm.PROVIDER_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(70), true, null,
                        "patientName"),
            group(Column.varchar(30), true, Kind.TEXT,
                        NativeRowForm.PATIENT_NAMES),
            group(Column.varchar(100), true, null,
                        "c_address c_clinicName"),
            group(Column.varchar(70), true, Kind.SELECT,
                        "statusCon0 statusCon1 statusCon2 statusCon3 statusCon4 statusCon5 statusCon6"
                        + " statusCon7 statusCon8 statusCon9 statusCon10 statusCon11 statusCon12 statusCon13"
                        + " statusConA0 statusConA1 statusConA2 statusConA3 statusConA4 statusConA5 statusConA6"
                        + " statusConA7 statusConA8 statusConA9 statusConA10 status1st0 status1st1 status1st2"
                        + " status1st3 status1st4 status1st5 status1st6 status1st7 status1st8 status1st9"
                        + " status1st10 status1st11 status1st12 status1st13 status2nd0 status2nd1 status2nd2"
                        + " status2nd3 status2nd4 status2nd5 status2nd6 status2nd7 status2nd8 status2nd9"
                        + " status2nd10 status2nd11 status2nd12 status3rd10 status3rd11 status3rd12 status3rd13"
                        + " status3rd14 status3rd15 status3rd16 status3rd17 status3rd18 status3rd19 status3rd110"
                        + " status3rd111 status3rd112 status3rd113 status3rd20 status3rd21 status3rd22"
                        + " status3rd23 status3rd24 status3rd25 status3rd26 status3rd27 status3rd28 status3rd29"
                        + " status3rd2a0 status3rd2a1 status3rd2a2 status3rd2a3 status3rd30 status3rd31"
                        + " status3rd32 status3rd33 status3rd34 status3rd35 status3rd36 status3rd37 status3rd38"
                        + " status3rd39 status3rd40 status3rd41 status3rd42 status3rd50 status3rd51 status3rd52"
                        + " status3rd53 status3rd54 status3rd55 status3rd56 statusOther0 statusOther1"
                        + " statusOther2 statusOther3 statusOther4 statusOther5 statusOther6"),
            group("date", true, Kind.TEXT,
                        "dateCon0 dateCon1 dateCon2 dateCon3 dateCon4 dateCon5 dateCon6 dateCon7 dateCon8"
                        + " dateCon9 dateCon10 dateCon11 dateCon12 dateCon13 dateConA0 dateConA1 dateConA2"
                        + " dateConA3 dateConA4 dateConA5 dateConA6 dateConA7 dateConA8 dateConA9 dateConA10"
                        + " date1st0 date1st1 date1st2 date1st3 date1st4 date1st5 date1st6 date1st7 date1st8"
                        + " date1st9 date1st10 date1st11 date1st12 date1st13 date2nd0 date2nd1 date2nd2 date2nd3"
                        + " date2nd4 date2nd5 date2nd6 date2nd7 date2nd8 date2nd9 date2nd10 date2nd11 date2nd12"
                        + " date3rd10 date3rd11 date3rd12 date3rd13 date3rd14 date3rd15 date3rd16 date3rd17"
                        + " date3rd18 date3rd19 date3rd110 date3rd111 date3rd112 date3rd113 date3rd20 date3rd21"
                        + " date3rd22 date3rd23 date3rd24 date3rd25 date3rd26 date3rd27 date3rd28 date3rd29"
                        + " date3rd2a0 date3rd2a1 date3rd2a2 date3rd2a3 date3rd30 date3rd31 date3rd32 date3rd33"
                        + " date3rd34 date3rd35 date3rd36 date3rd37 date3rd38 date3rd39 date3rd40 date3rd41"
                        + " date3rd42 date3rd50 date3rd51 date3rd52 date3rd53 date3rd54 date3rd55 date3rd56"
                        + " dateOther0 dateOther1 dateOther2 dateOther3 dateOther4 dateOther5 dateOther6"),
            group(Column.varchar(70), true, Kind.TEXT,
                        "descOther0 descOther1 descOther2 descOther3 descOther4 descOther5 descOther6 descCon0"
                        + " descCon1 descCon2 desc1st0 desc1st1 desc2nd0 desc2nd1 desc3rd10 desc3rd11 desc3rd20"
                        + " desc3rd21 desc3rd30 desc3rd31 desc3rd40 desc3rd41 desc3rd50 desc3rd51"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "genderYes genderNo"),
            group(Column.varchar(40), true, Kind.TEXT,
                        "cCon0 cCon1 cCon2 cCon3 cCon4 cCon5 cCon6 cCon7 cCon8 cCon9 cCon10 cCon11 cCon12"
                        + " cCon13 cConA0 cConA1 cConA2 cConA3 cConA4 cConA5 cConA6 cConA7 c1st0 c1st1 c1st2"
                        + " c1st3 c1st4 c1st5 c1st6 c1st7 c1st8 c1st9 c1st10 c1st11 c2nd0 c2nd1 c2nd2 c2nd3 c2nd4"
                        + " c2nd5 c2nd6 c2nd7 c2nd8 c2nd9 c2nd10 c3rd10 c3rd11 c3rd12 c3rd13 c3rd14 c3rd15 c3rd16"
                        + " c3rd17 c3rd18 c3rd19 c3rd110 c3rd111 c3rd20 c3rd21 c3rd22 c3rd23 c3rd24 c3rd25 c3rd26"
                        + " c3rd27 c3rd2a0 c3rd2a1 c3rd2a2 c3rd2a3 c3rd30 c3rd31 c3rd32 c3rd33 c3rd34 c3rd35"
                        + " c3rd36 c3rd37 c3rd40 c3rd50 c3rd51 c3rd52 c3rd53 c3rd54")),
    ALPHA("alpha", "Alpha", FrmAlphaRecord.class,
            Map.of(),
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        NativeRowForm.PROVIDER_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(60), true, null,
                        NativeRowForm.PATIENT_NAME),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "socialSupport lifeEvents coupleRelationship prenatalCare prenatalEducation"
                        + " feelingsRePregnancy relationshipParents selfEsteem psychHistory depression"
                        + " alcoholDrugAbuse abuse womanAbuse childAbuse childDiscipline comments"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "provCounselling homecare assaultedWomen addAppts parentingClasses legalAdvice"
                        + " postpartumAppts addictPrograms cas babyVisits quitSmoking other1 publicHealth"
                        + " socialWorker other2 prenatalEdu psych other3 nutritionist therapist other4 resources"),
            group(Column.varchar(30), true, Kind.TEXT,
                        "other1Name other2Name other3Name other4Name")),
    IMMUN_ALLERGY("immunallergies", "ImmunAllergy", FrmImmunAllergyRecord.class,
            NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        NativeRowForm.PROVIDER_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(50), true, null,
                        NativeRowForm.PATIENT_NAMES),
            group("date", true, Kind.TEXT,
                        "dateAdmin expiDate"),
            group(Column.varchar(50), true, Kind.TEXT,
                        "tradeName manufacturer lot"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "doseAdminSC doseAdminIM doseAdminml locLtDel locRtDel locLtDelOUQ locRtDelOUQ"
                        + " locOther InstrStay20 InstrExpectLoc InstrFU disChNoComp"),
            group(Column.varchar(10), true, Kind.TEXT,
                        "doseAdminTxtml")),
    MMSE("mmse", "MMSE", FrmMMSERecord.class,
            Map.of(),
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.INT_10, true, null,
                        NativeRowForm.PATIENT_AND_PROVIDER),
            group("date", true, null,
                        "formCreated formDate"),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(102), true, null,
                        NativeRowForm.PATIENT_NAME),
            group(Column.varchar(32), true, null,
                        "age"),
            group(Column.fixedChar(1), true, null,
                        "sex"),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "diagnosis meds"),
            group(Column.fixedChar(1), true, Kind.TEXT,
                        "o_date o_place r_objects a_serial re_name l_name l_repeat l_follow l_read l_write"
                        + " l_copy"),
            group(Column.fixedChar(2), true, Kind.TEXT,
                        "total"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "lc_alert lc_drowsy lc_stupor lc_coma i_dementia i_depression i_normal")),
    PALLIATIVE_CARE("pall-care", "PalliativeCare", FrmPalliativeCareRecord.class,
            Map.of("date1", NativeRowForm.YEAR_FIRST, "date2", NativeRowForm.YEAR_FIRST, "date3", NativeRowForm.YEAR_FIRST, "date4", NativeRowForm.YEAR_FIRST),
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.INT_10, true, null,
                        NativeRowForm.PATIENT_AND_PROVIDER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group("text", true, null,
                        NativeRowForm.PATIENT_NAME),
            group("text", true, Kind.TEXT,
                        "diagnosis signature1 signature2 signature3 signature4"),
            group("date", true, Kind.TEXT,
                        "date1 date2 date3 date4"),
            group("text", true, Kind.TEXTAREA,
                        "pain1 pain2 pain3 pain4 giBowels1 giBowels2 giBowels3 giBowels4 giNausea1 giNausea2"
                        + " giNausea3 giNausea4 giDysphagia1 giDysphagia2 giDysphagia3 giDysphagia4 giHiccups1"
                        + " giHiccups2 giHiccups3 giHiccups4 giMouth1 giMouth2 giMouth3 giMouth4 gu1 gu2 gu3 gu4"
                        + " skinUlcers1 skinUlcers2 skinUlcers3 skinUlcers4 skinPruritis1 skinPruritis2"
                        + " skinPruritis3 skinPruritis4 psychAgitation1 psychAgitation2 psychAgitation3"
                        + " psychAgitation4 psychAnorexia1 psychAnorexia2 psychAnorexia3 psychAnorexia4"
                        + " psychAnxiety1 psychAnxiety2 psychAnxiety3 psychAnxiety4 psychDepression1"
                        + " psychDepression2 psychDepression3 psychDepression4 psychFatigue1 psychFatigue2"
                        + " psychFatigue3 psychFatigue4 psychSomnolence1 psychSomnolence2 psychSomnolence3"
                        + " psychSomnolence4 respCough1 respCough2 respCough3 respCough4 respDyspnea1"
                        + " respDyspnea2 respDyspnea3 respDyspnea4 respFever1 respFever2 respFever3 respFever4"
                        + " respCaregiver1 respCaregiver2 respCaregiver3 respCaregiver4 other1 other2 other3"
                        + " other4")),
    PERI_MENOPAUSAL("perimenopausal", "PeriMenopausal", FrmPeriMenopausalRecord.class,
            NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        NativeRowForm.PROVIDER_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.fixedChar(1), true, null,
                        "lastVisited"),
            group(Column.varchar(102), true, null,
                        NativeRowForm.PATIENT_NAME),
            group(Column.fixedChar(2), true, Kind.TEXT,
                        "ageMenopause ageHysterectomy"),
            group(Column.varchar(32), true, null,
                        "age"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "orf_emYes orf_emNo orf_fhoYes orf_fhoNo orf_fhofYes orf_fhofNo orf_lhYes orf_lhNo"
                        + " orf_phfYes orf_phfNo orf_warYes orf_warNo orf_tsbYes orf_tsbNo orf_hipYes orf_hipNo"
                        + " orf_ieYes orf_ieNo orf_llciYes orf_llciNo orf_csYes orf_csNo orf_cYes orf_cNo"
                        + " orf_aYes orf_aNo orf_cptdYes orf_cptdNo orf_dcYes orf_dcNo orf_adYes orf_adNo"
                        + " orf_tmYes orf_tmNo cs_mcYes cs_mcNo cs_mpYes cs_mpNo cs_hfYes cs_hfNo cs_vdYes"
                        + " cs_vdNo cs_dsiYes cs_dsiNo cs_lisaYes cs_lisaNo cs_lbcYes cs_lbcNo cs_hbiYes cs_hbiNo"
                        + " crf_fhhdYes crf_fhhdNo crf_haYes crf_haNo crf_hchfYes crf_hchfNo crf_hhaYes crf_hhaNo"
                        + " crf_hdYes crf_hdNo crf_csYes crf_csNo crf_hbpYes crf_hbpNo crf_lhcYes crf_lhcNo"
                        + " crf_htYes crf_htNo crf_hlcYes crf_hlcNo crf_oYes crf_oNo crf_slYes crf_slNo"
                        + " rh_fhbcYes rh_fhbcNo rh_phbcYes rh_phbcNo rh_phocYes rh_phocNo rh_hYes rh_hNo"
                        + " rh_hwroYes rh_hwroNo rh_hpcbYes rh_hpcbNo rh_fhadYes rh_fhadNo rh_fhccYes rh_fhccNo"
                        + " rh_oYes rh_oNo phrtYes phrtNo estrogenYes estrogenNo progesteroneYes progesteroneNo"
                        + " hrtYes hrtNo"),
            group(Column.varchar(255), true, Kind.TEXTAREA,
                        "orf_comments cs_comments crf_comments rh_comments cm_comments"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "rh_other"),
            group(Column.varchar(30), true, Kind.TEXT,
                        "cm_cs cm_vds cm_other1 cm_o1 cm_other2 cm_o2 other1 other2 other3"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "whenHrt"),
            group(Column.varchar(100), true, Kind.TEXTAREA,
                        "reasonDiscontinued etohUse1 etohUse2 etohUse3 etohUse4 smokingCessation1"
                        + " smokingCessation2 smokingCessation3 smokingCessation4 exercise1 exercise2 exercise3"
                        + " exercise4 vision1 vision2 vision3 vision4 lowFat1 lowFat2 lowFat3 lowFat4 tdLast1"
                        + " tdLast2 tdLast3 tdLast4 calcium1 calcium2 calcium3 calcium4 flu1 flu2 flu3 flu4"
                        + " vitaminD1 vitaminD2 vitaminD3 vitaminD4 pneumovax1 pneumovax2 pneumovax3 pneumovax4"
                        + " papSmear1 papSmear2 papSmear3 papSmear4 height1 height2 height3 height4"
                        + " bloodPressure1 bloodPressure2 bloodPressure3 bloodPressure4 weight1 weight2 weight3"
                        + " weight4 cbe1 cbe2 cbe3 cbe4 bmd1 bmd2 bmd3 bmd4 mammography1 mammography2"
                        + " mammography3 mammography4 other11 other12 other13 other14 other21 other22 other23"
                        + " other24 other31 other32 other33 other34"),
            group("date", true, Kind.TEXT,
                        "date1 date2 date3 date4 date5 date6 date7 date8 pneumovaxDate")),
    ADF_V2("adfv2", "AdfV2", FrmAdfV2Record.class,
            NativeRowForm.YEAR_FIRST,
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        NativeRowForm.PROVIDER_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(60), true, null,
                        "c_patientname"),
            group(Column.varchar(80), true, Kind.TEXT,
                        "sendFacility poaSdm phyComment phyAbdomen highRiskProb1 investPlanCare1 highRiskProb2"
                        + " investPlanCare2 highRiskProb3 investPlanCare3 highRiskProb4 investPlanCare4"),
            group(Column.TINYINT_1, true, Kind.RADIO,
                        "capTreatDecY capTreatDecN"),
            group(Column.varchar(100), true, Kind.TEXT,
                        "advDirective communication appetDysphWeight sleepEnergy depreSymptom problemBehav"
                        + " funcStatus fallFracture pain continence sysSkin socialSupp sysOther phyGenAppear"
                        + " phyRespiratory phySkin"),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "actProblem inactProblem courseOverYear medications pertLabInvest"),
            group(Column.varchar(255), true, Kind.TEXT,
                        "allergy diet"),
            group("date", true, Kind.TEXT,
                        "influDate pneuDate sigDate"),
            group(Column.varchar(50), true, Kind.TEXT,
                        "mantDateRes immuOthers phyEyes phyEars phyOralHygeine phyBreast"),
            group(Column.varchar(10), true, Kind.TEXT,
                        "phyWeight phyHeight"),
            group(Column.varchar(16), true, Kind.TEXT,
                        "phyBPlying phyBPStanding"),
            group(Column.varchar(30), true, Kind.TEXT,
                        "phyCardHeartSound phyPeriPulse phyOther phyNeurological phyReflexes phyBabinski"
                        + " phyPower phyTone phyPowerOther"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "phyMMSE"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "signature sigName")),
    COUNSELING("counseling", "Counseling", FrmCounselingRecord.class,
            Map.of("visitCreated", NativeRowForm.DAY_FIRST),
            group(Column.INT_10, false, null,
                        NativeRowForm.ID_AND_PATIENT),
            group(Column.INT_10, true, null,
                        "provider_no billingreferral_no"),
            group(Column.varchar(60), true, null,
                        "doc_name cl_name t_name t_name2"),
            group(Column.varchar(170), true, null,
                        "cl_address1 cl_address2 t_address1 t_address2"),
            group(Column.varchar(40), true, null,
                        "cl_phone cl_fax"),
            group(Column.varchar(16), true, null,
                        "t_phone t_fax"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "p_name"),
            group(Column.varchar(170), true, Kind.TEXT,
                        "p_address1 p_address2"),
            group(Column.varchar(40), true, Kind.TEXT,
                        "p_phone"),
            group(Column.varchar(30), true, Kind.TEXT,
                        NativeRowForm.PATIENT_BIRTH_DATE),
            group(Column.varchar(20), true, Kind.TEXT,
                        "p_healthcard"),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        NativeRowForm.COMMENTS),
            group("date", true, Kind.TEXT,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group("date", true, null,
                        "consultTime")),
    MENTAL_1("mental-health-form1", "MentalHealthForm1", FrmMentalHealthForm1Record.class,
            Map.of("onDate", NativeRowForm.YEAR_FIRST, "todayDate", NativeRowForm.YEAR_FIRST),
            group(Column.INT_11, false, null,
                        "id"),
            group(Column.BIGINT_11, false, null,
                        NativeRowForm.DEMOGRAPHIC_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(60), true, Kind.TEXT,
                        "physicianName signature signature1 signature2"),
            group(Column.varchar(255), true, Kind.TEXT,
                        "physicianAddress"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "telephoneNumber faxNumber todayDate datetimeOfDelivered"),
            group(Column.varchar(10), true, Kind.TEXT,
                        "onDate"),
            group(Column.varchar(60), true, null,
                        "clientName"),
            group(Column.varchar(250), true, null,
                        "clientAddress"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "threatened attempted behaved caused shown harmHimself harmOthers impairment"
                        + " harmHimselfB harmOthersB deteriorationB impairmentB harmHimselfB2 harmOthersB2"
                        + " deteriorationB2 impairmentB2"),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "observation facts observation2 facts2 observationB factsB"),
            group(Column.varchar(8), true, Kind.TEXT,
                        "todayTime"),
            group(Column.varchar(50), true, Kind.TEXT,
                        "datetimeOfDetention")),
    MENTAL_14("mental-health-form14", "MentalHealthForm14", FrmMentalHealthForm14Record.class,
            Map.of("signatureDate", NativeRowForm.EITHER_DATE_ORDER),
            group(Column.INT_11, false, null,
                        "id"),
            group(Column.BIGINT_11, false, null,
                        NativeRowForm.DEMOGRAPHIC_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(60), true, Kind.TEXT,
                        "name physicianName witness signature"),
            group(Column.varchar(255), true, Kind.TEXT,
                        "address"),
            group(Column.varchar(100), true, Kind.TEXT,
                        "nameOfFacility"),
            group(Column.varchar(60), true, null,
                        "clientName"),
            group(Column.varchar(10), true, null,
                        "clientDOB"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "relationship signatureDate")),
    MENTAL_42("mental-health-form42", "MentalHealthForm42", FrmMentalHealthForm42Record.class,
            Map.of("dateOfExamination", NativeRowForm.EITHER_DATE_ORDER, "dateOfSign", NativeRowForm.EITHER_DATE_ORDER, "dateOfOrder", NativeRowForm.EITHER_DATE_ORDER, "dateOfSign2", NativeRowForm.EITHER_DATE_ORDER),
            group(Column.INT_11, false, null,
                        "id"),
            group(Column.BIGINT_11, false, null,
                        NativeRowForm.DEMOGRAPHIC_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(60), true, Kind.TEXT,
                        "name physician signPhysician name2 signPhysician2"),
            group(Column.varchar(255), true, Kind.TEXT,
                        "homeAddress homeAddress2 nameOfMinisterHealth"),
            group(Column.varchar(10), true, Kind.TEXT,
                        "dateOfExamination dateOfSign dateOfOrder dateOfSign2"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "chkThreatenedA chkBehavedA chkCompetenceA chkHarmYourselfA chkHarmAnotherA"
                        + " chkImpairmentA chkHarmYourselfB chkHarmAnotherB chkDeteriorationB chkImpairmentB"
                        + " chkHarmYourselfB2 chkHarmAnotherB2 chkDeteriorationB2 chkImpairmentB2"
                        + " chkHarmYourself2 chkHarmAnother2")),
    POSITION_HAZARD("position-hazard", "PositionHazard", FrmPositionHazardRecord.class,
            Map.of(),
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.INT_11, true, null,
                        NativeRowForm.DEMOGRAPHIC_NUMBER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(100), true, null,
                        "supervisor"),
            group(Column.varchar(6), true, null,
                        "formCreatedBy"),
            group(Column.varchar(1), true, Kind.TEXT,
                        "Acrylonitrile Asbestos EthyleneOxide Lead Silica Arsenic Benzene Isocyanates Mercury"
                        + " VinylChloride CompressedGases MaterialsSeriousEffects ReactiveMaterials"
                        + " FlammableCombustible CorrosiveMaterials MaterialsOtherToxicEffects OxidizingMaterials"
                        + " AgricultureChemicals ContainmentLevel1 ContainmentLevel2 ContainmentLevel3"
                        + " AnimalCareFacility SheepContainmentUnit NonHumanPrimate ContainmentLevel3Area"
                        + " PrimaryCulture Cadavers BloodProducts PrimaryPatientCare Primates DogsCats Sheep"
                        + " WildMammals Rodents UltravioletEmitter InfraredEmitter Irradiators Vibration"
                        + " ExtremeHeat RadioactiveSubstance MicrowaveEmittingDevice XrayEmittingDevice"
                        + " RadioFrequency ExtremeCold Ultrasound Infrasound Gamma HighNoiseLevels Laser3B Laser4"
                        + " MagneticField Driving HighVoltage ConfinedSpaceEntry Heights ComputerWork"
                        + " RepetitiveWork AwkwardPositions"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "JobReclassify NewHire ProcedureChange WasteManagement RadiationSafety EmployeeSafety"
                        + " XrayTraining AnimalHandling BiosafetyTraining WHIMS"),
            group(Column.varchar(500), true, Kind.TEXT,
                        "staffName staffPosition staffPhone staffJobSite staffDept staffEmail supervisorName"
                        + " supervisorEmail supervisorCampusAddress supervisorPhone staffFaculty ChemicalNames"
                        + " ChemicalHowItsUsed OtherAnimalBiohazard OtherBiohazard PathogenicParasites"
                        + " FormCompletedBy OtherCode"),
            group(Column.MEDIUMTEXT, true, Kind.TEXT,
                        "OtherHumanBiohazard ProcedureName SubstanceForm"),
            group(Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                        "Nanotechnology AdditionalNotes")),
    SELF_ASSESSMENT("self-assessment", "SelfAssessment", FrmSelfAssessmentRecord.class,
            Map.of(),
            group(Column.INT_10, false, null,
                        "ID"),
            group(Column.INT_10, true, null,
                        NativeRowForm.PATIENT_AND_PROVIDER),
            group("date", true, null,
                        NativeRowForm.FORM_CREATED),
            group(Column.TIMESTAMP, false, null,
                        NativeRowForm.FORM_EDITED),
            group(Column.varchar(255), true, Kind.TEXT,
                        "name p_birthdate sex faculty AcademicYear PTFT Job Hours"),
            group("longtext", true, Kind.TEXT,
                        "Residence Campus Home Roommates LivingSituationOther Depression helplessness ADHD"
                        + " Obsessions Bipolar Anxiety Esteem Relationship Eating Sexual Suicidal Psychosis Mania"
                        + " Grief Substance TraumaEmotional TraumaPhysical TraumaSexual Academic ReasonsOther"
                        + " CurrentMedications psychiatricMedications PastSubstance PastAlcohol"
                        + " PastPrescribedDrugs PastCounterMedications PastStreetDrugs PastTobacco"
                        + " PastPSYCHIATRICTraumaEmotional PastPSYCHIATRICTraumaPhysical"
                        + " PastPSYCHIATRICTraumaSexual PastLegal PastGambling PastReactionsMedication"
                        + " PastSuicideAttempts PastCutting ptsd AgesMother AgesFather AgesSiblings AgesOthers"
                        + " Adopted FamilyDepression FamilyAnxiety FamilySubstance FamilyAlcohol FamilyEmotional"
                        + " FamilyPhysical FamilySexual FamilySuicide FamilyEating FamilyBipolar FamilyPsychosis"
                        + " FamilySchizophrenia FamilyADHD Smoker SmokeQty StreetDrugs DrinkAlcohol"
                        + " DrinkAlcoholMany DrinkAlcoholWeekly Exercise Meals InRelationship AcademicPerformance"
                        + " SexualOrientation ReligiousAffiliation"),
            group("longtext", true, Kind.TEXTAREA,
                        "Hospitalizations Surgery Medicalillnesses CurrentMedicationsList"
                        + " psychiatricMedicationsList HospitalizationsOther PastReactionsMedicationList"
                        + " PastSuicideMany PastSuicideWhen PastPASTPSYCHIATRICOther FamilyDrugs"
                        + " FamilyPsychiatricOther GeneralOther"));

    private static final String YEAR_FIRST = "year-first";
    private static final String FORM_CREATED = "formCreated";
    private static final String FORM_EDITED = "formEdited";
    private static final String PATIENT_NAME = "pName";
    private static final String FORM_DATE = "formDate";
    private static final String PROVIDER_NUMBER = "provider_no";
    private static final String DAY_FIRST = "day-first";
    private static final String COMMENTS = "comments";
    private static final String CLINIC_ADDRESS = "clinicAddress";
    private static final String VERSION = "version";
    private static final String PATIENT_BIRTH_DATE = "p_birthdate";
    private static final String DEMOGRAPHIC_NUMBER = "demographic_no";
    private static final String EITHER_DATE_ORDER = "either";
    private static final String DISCUSSED = "Discussed";
    private static final String DECLINED = "Declined";
    private static final String PATIENT_AND_PROVIDER = "demographic_no provider_no";
    private static final String ID_AND_PATIENT = "ID demographic_no";
    private static final String PATIENT_NAMES = "c_surname c_givenName";
    private static final String CREATION_AND_BIRTH_DATES = "formCreated birthDate";

    final String id;
    final String formClass;
    final Class<? extends FrmRecord> legacy;
    final String table;
    final String primary;
    final Map<String, String> dates;
    final Map<String, Column> columns;
    final Map<String, Column> controls;
    final Map<String, Integer> controlPages;
    final List<Column> insert;
    final NativeRowStore.Schema schema;

    NativeRowForm(String id, String formClass, Class<? extends FrmRecord> legacy, String order, Group... groups) {
        this(id, formClass, legacy, dateColumns(order, groups), groups);
    }

    private static Map<String, String> dateColumns(String order, Group[] groups) {
        var dates = new LinkedHashMap<String, String>();
        for (var group : groups) {
            if (group.kind != null && "date".equals(group.type)) {
                for (String name : group.names.split(" ")) {
                    for (int index = 0; index < group.pages.size(); index++) {
                        dates.put(controlKey(name, index), order);
                    }
                }
            }
        }
        return Map.copyOf(dates);
    }

    NativeRowForm(String id, String formClass, Class<? extends FrmRecord> legacy, Map<String, String> dates,
                  Group... groups) {
        this.id = id;
        this.formClass = formClass;
        this.legacy = legacy;
        this.table = switch (formClass) {
            case "Consultant" -> "formConsult";
            case "BCBrithSumMo" -> "formBCBirthSumMo"; // Preserve the established form_class spelling.
            default -> "form" + formClass;
        };
        this.dates = dates;
        var placements = new LinkedHashMap<String, Integer>();
        var all = new LinkedHashMap<String, Column>();
        var visible = new LinkedHashMap<String, Column>();
        for (var group : groups) {
            register(group, all, visible, placements);
        }
        primary = all.firstEntry().getKey();
        if (!"ID".equalsIgnoreCase(primary) || !visible.keySet().containsAll(this.dates.keySet())) {
            throw new IllegalStateException("Inconsistent native column contract");
        }
        columns = Collections.unmodifiableMap(all);
        controls = Collections.unmodifiableMap(visible);
        controlPages = Map.copyOf(placements);
        insert = all.values().stream().filter(c -> !c.name.equals(primary) && !NativeRowForm.FORM_EDITED.equals(c.name)).toList();
        schema = new NativeRowStore.Schema(table, primary, columns, insert);
    }

    private void register(Group group, Map<String, Column> all, Map<String, Column> visible,
                          Map<String, Integer> placements) {
        for (String name : group.names.split(" ")) {
            var column = new Column(name, group.type, group.nullable, group.kind);
            if (all.put(name, column) != null) throw new IllegalStateException("Repeated native column");
            if (group.kind == null) continue;
            for (int index = 0; index < group.pages.size(); index++) {
                String key = controlKey(name, index);
                if ("BCAR2007".equals(formClass) && name.startsWith("pg2_FM")) {
                    key = key.replace("pg2_FM", "pg2_fm");
                }
                if (visible.put(key, column) != null) throw new IllegalStateException("Repeated native binding");
                placements.put(key, group.pages.get(index));
            }
        }
    }

    /** The same physical answer can appear on more than one approved page. */
    record Group(String type, boolean nullable, Kind kind, String names, List<Integer> pages) {}

    static Group group(String type, boolean nullable, Kind kind, String names, Integer... pages) {
        return new Group(type, nullable, kind, names, pages.length == 0 ? List.of(1) : List.of(pages));
    }

    private static String controlKey(String name, int occurrence) {
        String key = switch (name) {
            case "pg1_disVBAC" -> "pg1_disVbac";
            case "ar2_topVBAC" -> "ar2_topVbac";
            case NativeRowForm.FORM_CREATED -> "visitCreated";
            case "Section8DATE" -> "Section8Date";
            case "Section8SIGNATURE" -> "Section8Signature";
            default -> name;
        };
        return occurrence == 0 ? key : key + "_" + (occurrence + 1);
    }

    record Column(String name, String type, boolean nullable, Kind kind) {
        // These are the physical SQL declarations. A display width is checked independently of value limits.
        static final String INT_10 = "int(10)";
        static final String INT_11 = "int(11)";
        static final String BIGINT_11 = "bigint(11)";
        static final String TINYINT_1 = "tinyint(1)";
        static final String TIMESTAMP = "timestamp";
        static final String MEDIUMTEXT = "mediumtext";

        static String varchar(int width) { return "varchar(" + width + ")"; }
        static String fixedChar(int width) { return "char(" + width + ")"; }
        String key() { return controlKey(name, 0); }
        boolean flag() { return kind != null && kind.flag(); }
        String quoted() { return "`" + name + "`"; }

        boolean fits(String value) {
            if (value == null) return nullable;
            if (type.startsWith("varchar(") || type.startsWith("char(")) {
                int limit = Integer.parseInt(type.substring(type.indexOf('(') + 1, type.length() - 1));
                return value.codePointCount(0, value.length()) <= limit;
            }
            return switch (type) {
                case "text" -> value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 65535;
                case Column.MEDIUMTEXT -> value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 16777215;
                default -> true;
            };
        }
    }

    List<Set<String>> groups() {
        if (screening()) return NativeAntenatalScreening.GROUPS;
        return this == ADF_V2 ? List.of(Set.of("capTreatDecY", "capTreatDecN")) : List.of();
    }

    String group(String key) {
        if (screening() && NativeAntenatalScreening.CODES.containsKey(key)) return "p2_" + controls.get(key).name();
        return this == ADF_V2 && groups().getFirst().contains(key) ? "p1_capTreatDec" : null;
    }

    /** Codes are specific to their row. Displaying a recognized old spelling never rewrites its stored value. */
    List<String> choices(String key) {
        if (antenatal() && controls.containsKey(key) && controls.get(key).kind == Kind.SELECT) return NativeAntenatalColumns.options(this, key);
        if (newborn()) return NativeNewbornWorkflow.options(key);
        if (this != CHART_CHECKLIST || !controls.containsKey(key) || controls.get(key).kind != Kind.SELECT) {
            return List.of();
        }
        return switch (key) {
            case "status3rd26" -> List.of("", "Low", "Medium", "High", "Unknown");
            case "status3rd2a0" -> List.of("", NativeRowForm.DISCUSSED, "IM", "PO", NativeRowForm.DECLINED);
            case "status3rd2a1" -> List.of("", NativeRowForm.DISCUSSED, "Yes", "Delayed", NativeRowForm.DECLINED);
            case "status3rd2a2", "status3rd2a3", "status3rd30" -> List.of("", NativeRowForm.DISCUSSED, "Yes", NativeRowForm.DECLINED);
            default -> List.of("", NativeRowForm.DISCUSSED, "Completed", "Not Applicable", "Late Into Care",
                    "At Physician's Office", NativeRowForm.DECLINED);
        };
    }

    boolean newborn() { return this == NEWBORN || this == NEWBORN_2008; }

    enum Navigation {
        SINGLE("native-row", "single", 1),
        PAGER("native-paged-row", "pager", 3),
        VARIANT("native-variant-row", "variant", 2);

        final String family;
        final String mode;
        final int screens;

        Navigation(String family, String mode, int screens) {
            this.family = family;
            this.mode = mode;
            this.screens = screens;
        }
    }

    boolean screening() { return this == BCAR2007 || this == BCAR2012; }

    boolean antenatal() { return this == BCAR || screening(); }

    boolean growth() { return this == GROWTH || this == GROWTH_INFANT; }

    boolean annual() { return this == ANNUAL || this == ANNUAL_V2; }

    boolean paged() { return antenatal() || newborn() || this == HEALTH_PASSPORT || this == MENTAL_HEALTH; }

    Navigation navigation() {
        if (annual()) return Navigation.VARIANT;
        return paged() ? Navigation.PAGER : Navigation.SINGLE;
    }

    List<String> markers() {
        if (this == HEALTH_PASSPORT) return List.of("pg1", "pg2");
        if (this == MENTAL_HEALTH) return List.of("referral", "assessment", "outcome");
        return antenatal() || newborn() ? List.of("pg1", "pg2", "pg3") : List.of();
    }

    List<String> pages() {
        if (annual()) {
            String suffix = this == ANNUAL_V2 ? "V2" : "";
            return List.of("formannualfemale" + suffix, "formannualmale" + suffix);
        }
        if (!paged()) return List.of(view());
        String prefix = this == MENTAL_HEALTH ? "formmh" : view();
        return markers().stream().map(prefix::concat).toList();
    }

    List<String> routes() {
        if (navigation() == Navigation.SINGLE) return pages();
        var routes = new java.util.ArrayList<String>();
        routes.add(view());
        routes.addAll(pages());
        return List.copyOf(routes);
    }

    boolean order() { return this == LAB || this == LAB_2007 || this == LAB_2010; }

    boolean birth() { return this == BIRTH || this == BIRTH_2008; }

    boolean dayFirst() {
        return antenatal() || this == BC_INR || this == HEALTH_PASSPORT || newborn() || birth() || this == CHART_CHECKLIST || this == COUNSELING || this == SELF_ASSESSMENT;
    }

    boolean browserPrint() {
        return switch (this) {
            case CHF, ANNUAL, ANNUAL_V2, ALPHA, IMMUN_ALLERGY, MMSE, PALLIATIVE_CARE, PERI_MENOPAUSAL, ADF_V2, BC_INR, CHART_CHECKLIST, LETTERHEAD, MENTAL_HEALTH -> true;
            default -> false;
        };
    }

    int maxYear() {
        return antenatal() || this == BC_INR || this == HEALTH_PASSPORT || newborn() || birth() || this == ADF_V2 || this == IMMUN_ALLERGY || this == CHART_CHECKLIST ? 9900 : 3100;
    }

    boolean readOnly(String key) {
        if (antenatal()) return screening() && NativeAntenatalScreening.OUTPUTS.contains(key)
                || this == BCAR2012 && NativeAntenatalWorkflow.chartKey(key);
        if (annual()) return Set.of(NativeRowForm.PATIENT_NAME, "age", "pName_2", "age_2").contains(key);
        if (this == MENTAL_HEALTH) {
            return key.startsWith("c_") && !Set.of("c_referralDate", "c_referredBy").contains(key);
        }
        return this == SELF_ASSESSMENT && Set.of("name", "sex", NativeRowForm.PATIENT_BIRTH_DATE).contains(key);
    }

    /** Native servlet paths are case sensitive, independent of table identifier casing. */
    String view() {
        return switch (this) {
            case BCAR, BCAR2007, BCAR2012, LAB, LAB_2007, LAB_2010, ADF_V2, ALPHA, IMMUN_ALLERGY, MMSE, PALLIATIVE_CARE, PERI_MENOPAUSAL, BC_INR, CHART_CHECKLIST, BIRTH, BIRTH_2008, NEWBORN, HEALTH_PASSPORT, MENTAL_HEALTH ->
                    table.toLowerCase(java.util.Locale.ROOT);
            case ANNUAL -> "formannual";
            case ANNUAL_V2 -> "formannualV2";
            case LETTERHEAD -> "formConsultant";
            default -> table;
        };
    }

    private static final Map<String, NativeRowForm> REGISTERED = java.util.Arrays.stream(values())
            .flatMap(form -> form.routes().stream().map(view -> Map.entry(view, form)))
            .collect(java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));

    static NativeRowForm find(String view) {
        return view == null ? null : REGISTERED.get(view);
    }
}
