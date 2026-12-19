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

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowForm.group;

/**
 * Host-approved BC legacy tables. Each column is declared once, with its allowed display
 * pages in occurrence order (page one if omitted). A null kind is carried forward only.
 */
final class NativeNewbornColumns {
    private NativeNewbornColumns() {}

    static Group[] original() {
        return new Group[] {
            group(Column.INT_10, false, null,
                        "ID demographic_no"),
            group(Column.INT_10, true, null,
                        "provider_no"),
            group("date", true, null,
                        "formCreated"),
            group(Column.TIMESTAMP, true, null,
                        "formEdited"),
            group(Column.fixedChar(3), true, null,
                        "c_lastVisited"),
            group(Column.varchar(80), true, Kind.TEXT,
                        "c_motherName c_partnerName pg1_Signature"),
            group(Column.varchar(4), true, Kind.TEXT,
                        "c_motherAge c_partnerAge c_g c_t c_p c_a c_l"),
            group(Column.varchar(30), true, Kind.TEXT,
                        "c_hospitalNo"),
            group(Column.varchar(60), true, Kind.TEXT,
                        "c_newBornSurname pg1_delRomBirthBy pg1_delRomBirthBySig pg1_delRomTranBy"
                        + " pg1_delRomTranBySig pg1_ResSig1 pg1_ResSig2 pg1_ResSig3"),
            group("date", true, Kind.TEXT,
                        "pg1_eddByDate pg1_formDate pg1_delRomBirthDay pg1_Date"),
            group(Column.varchar(20), true, Kind.SELECT,
                        "pg1_bloodGrpRh pg1_RhAntib pg1_HBsAg"),
            group(Column.varchar(6), true, Kind.SELECT,
                        "pg1_bloodRh"),
            group(Column.varchar(255), true, Kind.TEXTAREA,
                        "c_riskFactor pg1_ResComment pg1_phy1Comm pg1_phy2Comm pg1_phy3Comm pg1_phy4Comm"
                        + " pg1_phy5Comm pg1_phy6Comm pg1_phy7Comm pg1_phy8Comm pg1_phy9Comm pg1_phy10Comm"
                        + " pg1_phy11Comm pg1_phy12Other"),
            group(Column.varchar(80), true, Kind.TEXT,
                        "c_hospitalName", 1, 2, 3),
            group(Column.varchar(30), true, Kind.TEXT,
                        "c_surname c_givenName", 1, 2, 3),
            group(Column.varchar(60), true, Kind.TEXT,
                        "c_address c_city c_phone c_phyMid", 1, 2, 3),
            group(Column.varchar(50), true, Kind.TEXT,
                        "c_province", 1, 2, 3),
            group(Column.varchar(8), true, Kind.TEXT,
                        "c_postal", 1, 2, 3),
            group(Column.varchar(5), true, Kind.TEXT,
                        "pg1_apgarHeart1 pg1_apgarHeart5 pg1_apgarHeart10 pg1_apgarResp1 pg1_apgarResp5"
                        + " pg1_apgarResp10 pg1_apgarMuscle1 pg1_apgarMuscle5 pg1_apgarMuscle10 pg1_apgarStim1"
                        + " pg1_apgarStim5 pg1_apgarStim10 pg1_apgarColor1 pg1_apgarColor5 pg1_apgarColor10"
                        + " pg1_apgarTotal1 pg1_apgarTotal5 pg1_apgarTotal10"),
            group("time", true, Kind.TEXT,
                        "pg1_delRomBirthTime pg1_routProEyeTime pg1_routProVitTime pg1_Time"),
            group(Column.varchar(30), true, Kind.SELECT,
                        "pg1_delRomDelType"),
            group(Column.varchar(20), true, Kind.TEXT,
                        "pg1_delRomHospNo pg1_routProEyeOtherSpec"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "pg1_delRomVoidN pg1_delRomVoidY pg1_delRomPassN pg1_delRomPassY pg1_delRomBreast"
                        + " pg1_delRomFormula pg1_delRomDonorMilk pg1_routProBldRh pg1_routProBldOther"
                        + " pg1_routProEyeEryth pg1_routProEyeOther pg1_routProVitIM pg1_routProVitPO"
                        + " pg1_evaPret pg1_evaTerm pg1_evaPostTerm pg1_evaSga pg1_evaAga pg1_evaLga"
                        + " pg1_stillMaceN pg1_stillMaceY pg1_stillIugrN pg1_stillIugrY pg1_stillRetroN"
                        + " pg1_stillRetroY pg1_stillEvidN pg1_stillEvidY pg1_stillAutoN pg1_stillAutoY"
                        + " pg1_stillObviN pg1_stillObviY pg1_ResAmnClear pg1_ResAmnMeco pg1_ResSucPeri"
                        + " pg1_ResSucOrop pg1_ResSucTrac pg1_ResMegCord pg1_ResStoSuct pg1_ResDriedPosAsse"
                        + " pg1_ResO2Free pg1_ResIPPV pg1_ResFormComp pg1_ResCordNotDone pg1_ResCordUA"
                        + " pg1_ResCordUV pg1_phyMale pg1_phyFemale pg1_phyAmbiguous pg1_phy1Normal"
                        + " pg1_phy1Abnormal pg1_phy2Normal pg1_phy2Pallor pg1_phy2Bruis pg1_phy2Petec"
                        + " pg1_phy2Mec pg1_phy2Peel pg1_phy2Jaun pg1_phy3Normal pg1_phy3Abnormal pg1_phy4Eent"
                        + " pg1_phy4Cleft pg1_phy4Micro pg1_phy4Susp pg1_phy5Normal pg1_phy5Grunt pg1_phy5Nasal"
                        + " pg1_phy5Retract pg1_phy5Shallow pg1_phy5Tachy pg1_phy6Normal pg1_phy6Murmur"
                        + " pg1_phy6Central pg1_phy6Abn pg1_phy6AbnRate pg1_phy7Normal pg1_phy7Scaph"
                        + " pg1_phy7Distention pg1_phy7Hepato pg1_phy7Spleno pg1_phy7Abn pg1_phy8Umbilical"
                        + " pg1_phy8Mec pg1_phy8Vess pg1_phy8Thin pg1_phy9Genito pg1_phy9Hypos pg1_phy9Imper"
                        + " pg1_phy9UndesTest pg1_phy10Muscu pg1_phy10Spine pg1_phy10Hip pg1_phy10Extre"
                        + " pg1_phy11Neuro pg1_phy11Hypo pg1_phy11Cry pg1_phy11Jittery pg1_phy11Reflexes"),
            group(Column.varchar(50), true, Kind.TEXT,
                        "pg1_routProEyeSig pg1_routProVitSig"),
            group(Column.varchar(10), true, Kind.TEXT,
                        "pg1_evaBirG pg1_evaBirP pg1_evaLenCm pg1_evaLenP pg1_evaHeadCm pg1_evaHeadP"
                        + " pg1_stillUmbCordLen pg1_ResO2Start pg1_ResO2Stop pg1_ResIPPVStart pg1_ResIPPVStop"
                        + " pg1_ResIPPVTimeSpBrea pg1_ResIPPVTimeHR pg1_ResCordPh pg1_ResCordPco2 pg1_ResCordPo2"
                        + " pg1_ResCordBe pg1_ResCordUVPh pg1_ResCordUVPco2 pg1_ResCordUVPo2 pg1_ResCordUVBe"),
            group(Column.varchar(6), true, Kind.TEXT,
                        "pg1_phyHistWk pg1_phyAgeWk pg1_phy1Temp pg1_phy1RR pg1_phy1HR"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "ar2_9Test1 ar2_9Test1a ar2_9Test2 ar2_9Test3 ar2_9Test4 ar2_9Test5 ar2_9Test6"
                        + " ar2_12Done ar2_13Normal1 ar2_13Abnormal1 ar2_13Normal2 ar2_13Abnormal2 ar2_13Normal3"
                        + " ar2_13Abnormal3 ar2_13Normal4 ar2_13Abnormal4 ar2_13Normal5 ar2_13Abnormal5"
                        + " ar2_13Normal6 ar2_13Abnormal6 ar2_13Normal7 ar2_13Abnormal7 ar2_13Normal8"
                        + " ar2_13Abnormal8 ar2_13Normal9 ar2_13Abnormal9 ar2_13Normal10 ar2_13Abnormal10"
                        + " ar2_13Normal11 ar2_13Abnormal11 ar2_13Normal12 ar2_13Abnormal12 ar2_14Breast"
                        + " ar2_14VitD ar2_14Formula ar2_15Home ar2_15Adoption ar2_15Foster ar2_15OtherHosp"
                        + " ar2_16FamPhy ar2_16Midwife ar2_16Pediat ar2_16OtherConsul ar2_16ComNurse"
                        + " ar2_16Ministry ar2_NeoDeath ar2_Autopsy", 2, 3),
            group("time", true, Kind.TEXT,
                        "ar2_9Test1Time", 2, 3),
            group("date", true, Kind.TEXT,
                        "ar2_9Date1 ar2_9Date2 ar2_9Date3 ar2_9Date4 ar2_9Date5 ar2_9Date6 ar2_10Date1"
                        + " ar2_10DateRes1 ar2_10Date2 ar2_10DateRes2 ar2_10Date3 ar2_10DateRes3 ar2_12Date"
                        + " ar2_13ExamDate", 2, 3),
            group("date", true, Kind.TEXT,
                        "pg2_formDate pg2_11Date1 pg2_11Date2 pg2_11Date3 pg2_11Date4 pg2_11Date5 pg2_11Date6"
                        + " pg2_11Date7 pg2_11Date8 pg2_11Date9 pg2_11Date10 pg2_11Date11 pg2_11Date12"
                        + " pg2_11Date13", 2),
            group(Column.varchar(200), true, Kind.TEXT,
                        "ar2_10List1 ar2_10List2 ar2_10List3", 2, 3),
            group(Column.varchar(200), true, Kind.TEXT,
                        "pg2_11List1 pg2_11List2 pg2_11List3 pg2_11List4 pg2_11List5 pg2_11List6 pg2_11List7"
                        + " pg2_11List8 pg2_11List9 pg2_11List10 pg2_11List11 pg2_11List12 pg2_11List13", 2),
            group(Column.varchar(30), true, Kind.TEXT,
                        "ar2_12Method ar2_12Analg", 2, 3),
            group(Column.varchar(60), true, Kind.TEXT,
                        "ar2_12Signature ar2_13Comment1 ar2_13Comment2 ar2_13Comment3 ar2_13Comment4"
                        + " ar2_13Comment5 ar2_13Comment6 ar2_13Comment7 ar2_13Comment8 ar2_13Comment9"
                        + " ar2_13Comment10 ar2_13Comment11 ar2_13Comment12", 2, 3),
            group(Column.varchar(6), true, Kind.TEXT,
                        "ar2_13Weight ar2_13HeadLen", 2, 3),
            group(Column.varchar(255), true, Kind.TEXTAREA,
                        "ar2_14 ar2_14Problem", 2, 3),
            group(Column.varchar(200), true, Kind.TEXTAREA,
                        "ar2_15OtherHospSpec", 2, 3),
            group(Column.varchar(20), true, Kind.TEXT,
                        "ar2_16FamPhyWhen ar2_16MidwifeWhen ar2_16PediatWhen ar2_16OtherConsulWhen"
                        + " ar2_16ComNurseWhen ar2_16MinistryWhen", 2, 3),
            group(Column.varchar(80), true, Kind.TEXT,
                        "pg2_Signature", 2),
            group("date", true, Kind.TEXT,
                        "pg3_formDate pg3_11Date1 pg3_11Date2 pg3_11Date3 pg3_11Date4 pg3_11Date5 pg3_11Date6"
                        + " pg3_11Date7 pg3_11Date8 pg3_11Date9 pg3_11Date10 pg3_11Date11 pg3_11Date12"
                        + " pg3_11Date13", 3),
            group(Column.varchar(200), true, Kind.TEXT,
                        "pg3_11List1 pg3_11List2 pg3_11List3 pg3_11List4 pg3_11List5 pg3_11List6 pg3_11List7"
                        + " pg3_11List8 pg3_11List9 pg3_11List10 pg3_11List11 pg3_11List12 pg3_11List13", 3),
            group(Column.varchar(80), true, Kind.TEXT,
                        "pg3_Signature", 3)
        };
    }

    static Group[] revised() {
        return new Group[] {
            group(Column.INT_10, false, null,
                        "ID demographic_no"),
            group(Column.INT_10, true, null,
                        "provider_no"),
            group("date", true, null,
                        "formCreated Section13Note1DatePg2 Section13Note2DatePg2 Section13Note3DatePg2"
                        + " Section13Note1DateResolvedPg2 Section13Note2DateResolvedPg2"
                        + " Section13Note3DateResolvedPg2"),
            group(Column.TIMESTAMP, false, null,
                        "formEdited"),
            group(Column.fixedChar(3), true, null,
                        "c_lastVisited"),
            group(Column.varchar(70), true, Kind.TEXT,
                        "MothersName MothersAge MothersHospitalID SurNewBorn FathersName FathersAge G T P A L"
                        + " EDD ExposuretoSubstancesOtherRisk HeartRate1min HeartRate5min HeartRate10min"
                        + " Resp1min Resp5min Resp10min MuscleTone1min MuscleTone5min MuscleTone10min"
                        + " ResptoStim1min ResptoStim5min ResptoStim10min Colour1min Colour5min Colour10min"
                        + " Total1min Total5min Total10min OxygenStart OxygenStop OxygenIPPVStart OxygenIPPVStop"
                        + " Section3Tempeature Section3HeartRate Section3HeartRateMin Section3HeartRateSec"
                        + " Section3SigRMRN1 Section3SigRMRN2 Section3SigMD Section3Respirations"
                        + " Section3MinTimetoSpontaneousBrathingMin Section3MinTimetoSpontaneousBrathingSec"
                        + " Section4Birthdate Section4time Section4NewBornHospital Section4Sig1 Section4Sig2"
                        + " Section5EyeProphylaxisTime Section5sig1 Section5VitaminKDosage Section5VitaminKSite"
                        + " Section5VitaminKTime Section5VitaminKSig2 Section6BirthweightG"
                        + " Section6BirthweightPercent Section6LengthCM Section6LengthPercent"
                        + " Section6HeadCircumferenceCM Section6HeadCircumferencePercent Section7umbilicalCM"
                        + " Section8GestationalAgeAntenatalHistory Section8GestationalAgeByExam Section12Other"
                        + " Section8DATE Section8TIME Section8SIGNATURE"),
            group(Column.varchar(70), true, null,
                        "LastName Section9DatePg2 Section9PrintNamePg2 Section9SignaturePg2 Section10DatePg2"
                        + " Section10MetabolicScreeningAgePg2"
                        + " Section10MetabolicScreeningBilirubinScreeningAgePg2 Section11DatePg2"
                        + " Section12DatePg2 Section12SupplementationPg2 Section14Date1Pg2 Section14Date2Pg2"
                        + " Section14Date3Pg2 Section14Date4Pg2 Section14Date5Pg2 Section14Date6Pg2"
                        + " Section14Date7Pg2 Section14Date8Pg2 Section15HCPg2 Section15WeightPg2"
                        + " Section15WeightLossPg2 DatePg2 SIGNATUREPg2 Section17OtherHospitalSpecifyPg2"
                        + " Section18FamilyPhsicianDatePg2 Section18MidwifeDatePg2 Section18PediatricianDatePg2"
                        + " Section18OtherConsultantDatePg2 Section18PublicHealthNurseDatePg2"
                        + " Section18MinistryforChildernDatePg2 Pg2_formDate"),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "LMP US ExposuretoSubstancesTobacco ExposuretoSubstancesAlcohol"
                        + " ExposuretoSubstancesMedication ExposuretoSubstancesOther SkinToSkin RadiantWarmer"
                        + " PositionedOther AmnioticFluidClear AmnioticFluidMeconium AmnioticFluidBloody"
                        + " SuctionOropharyngeal SuctionTrachea SuctionMecBelowCords SuctionStomachAspirated"
                        + " OxygenNone OxygenFreeFlow OxygenIPPV OxygenSeeExpanded OxygenCordGases OxygenNotDone"
                        + " Section3PulseOximetryYes Section3PulseOximetryNo Section4VoidedYes Section4VoidedNo"
                        + " Section4MeconiumYes Section4MeconiumNo Section4BreastfeedingYes"
                        + " Section4BreastfeedingNo Section5CordbloodYes Section5CordbloodNo"
                        + " Section5EyeProphylaxisErthromycin Section5EyeProphylaxisOther"
                        + " Section5EyeProphylaxisInformedRefusal Section5VitaminKPO Section5VitaminKIM"
                        + " Section5VitaminKInformedRefusal Section6Preterm Section6Term Section6Postterm"
                        + " Section6SGA Section6AGA Section6LGA Section7MaceratedYes Section7MaceratedNo"
                        + " Section7IUGRYes Section7IUGRNo Section7RetroplacentalClotYes"
                        + " Section7RetroplacentalClotNo Section7EvidenceofAnemiaYes Section7EvidenceofAnemiaNo"
                        + " Section7AutopsyConsentedYes Section7AutopsyConsentedNo Section7ObviousAnomalyYes"
                        + " Section7ObviousAnomalyNo Section8Male Section8Female Section8Undifferentiated"
                        + " Section8GeneralApperanceNormal Section8GeneralApperanceAbnormal Section8SkinNormal"
                        + " Section8SkinPallor Section8SkinBruising Section8SkinPetechiae"
                        + " Section8SkinMecStaining Section8SkinPeeling Section8SkinJaundice Section8HeadNormal"
                        + " Section8HeadAbnormal Section8EENTNormal Section8EENTCleftLipPalate"
                        + " Section8EENTMicrognathia Section8EENTSuspectedChoanalAtresia"
                        + " Section8RespiratoryNormal Section8RespiratoryGrunting"
                        + " Section8RespiratoryNasalFlaring Section8RespiratoryRetracting"
                        + " Section8RespiratoryShallowBreathing Section8RespiratoryTachypnea Section8CVSNormal"
                        + " Section8CVSMurmur Section8CVSCentralCyanosis Section8CVSAbnDelayedFemoralPulses"
                        + " Section8CVSAbnormalRateRhythm Section8AbdomenNormal Section8AbdomenScaphoid"
                        + " Section8AbdomenDistended Section8AbdomenHepatomegaly Section8AbdomenSpienomegaly"
                        + " Section8AbdomenAbnormalMass Section8UmbilicalCordNormal"
                        + " Section8UmbilicalCordMecStained Section8UmbilicalCord2Vessels"
                        + " Section8UmbilicalCordThin Section8GenitorectalNormal Section8GenitorectalHypospadias"
                        + " Section8GenitorectalImperforateAnus Section8GenitorectalUndescendedTestes"
                        + " Section8MusculoSkeletalNormal Section8MusculoSkeletalSpine"
                        + " Section8MusculoSkeletalHipAbnormality Section8MusculoSkeletalExtremityAbnormality"
                        + " Section8NeurologicalNormal Section8NeurologicalHypotonia Section8NeurologicalCry"
                        + " Section8NeurologicalJittery Section8NeurologicalReflexes"),
            group(Column.varchar(70), true, Kind.SELECT,
                        "BloodGroup Rh Antibodies Section4DeliveryType"),
            group("text", true, Kind.TEXT,
                        "ExposuretoSubstancesOtherText PositionedOtherText Section5EyeProphylaxisOtherText"
                        + " Section7ObviousAnomalyText Section8GeneralApperanceComments Section8SkinText"
                        + " Section8HeadText Section8EENTText Section8RespiratoryText Section8CVSText"
                        + " Section8AbdomenText Section8UmbilicalCordText Section8GenitorectalText"
                        + " Section8MusculoSkeletaltext Section8NeurologicalText"),
            group(Column.varchar(70), true, Kind.TEXT,
                        "Section9Date Section9PrintName Section9Signature Section10Date"
                        + " Section10MetabolicScreeningAge Section10MetabolicScreeningBilirubinScreeningAge"
                        + " Section11Date Section12Date Section12Supplementation Section14Date1 Section14Date2"
                        + " Section14Date3 Section14Date4 Section14Date5 Section14Date6 Section14Date7"
                        + " Section14Date8 Section15HC Section15Weight Section15WeightLoss Date SIGNATURE"
                        + " Section17OtherHospitalSpecify Section18FamilyPhsicianDate Section18MidwifeDate"
                        + " Section18PediatricianDate Section18OtherConsultantDate"
                        + " Section18PublicHealthNurseDate Section18MinistryforChildernDate", 2),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "Section9Yes Section9Passed Section9PassedWithRiskFactor Section9No Section9Declined"
                        + " Section9NA Section9AdditionalScreening Section9DiagnosticAssessment Section9Other"
                        + " Section10MetabolicScreeningYes Section10MetabolicScreeningNo"
                        + " Section10MetabolicScreeningBilirubinScreeningYes"
                        + " Section10MetabolicScreeningBilirubinScreeningNo Section11HBsAgYes Section11HBsAgNo"
                        + " Section11HBsAgVaccine Section11HepatitisB Section11HIVYes Section11HIVNo"
                        + " Section11HIVInitiated Section11StrepYes Section11StrepNo Section121h Section12_1_2h"
                        + " Section12_2_24h Section12_g24h Section12NA Section12ExclusiveBreastmilk"
                        + " Section12PartialBreastmilk Section12BreasmilkSubstitute ProblemListYes ProblemListNo"
                        + " ProblemListSeeNotes Section1512h Section151314h Section152548h Section154972h"
                        + " Section15GT72 Section15GeneralNormal Section15GeneralAbnormal Section15SkinNormal"
                        + " Section15SkinAbnormal Section15HeadNormal Section15HeadAbnormal Section15EENTNormal"
                        + " Section15EENTAbnormal Section15RespiratoryNormal Section15RespiratoryAbnormal"
                        + " Section15CVSNormal Section15CVSAbnormal Section15AbdomenNormal"
                        + " Section15AbdomenAbnormal Section15UnbilicalCordNormal Section15UnbilicalCordAbnormal"
                        + " Section15GenitorectalNormal Section15GenitorectalAbnormal"
                        + " Section15MusculoskeletalNormal Section15MusculoskeletalAbnormal"
                        + " Section15NeurologicalNormal Section15NeurologicalAbnormal Section15OtherNormal"
                        + " Section15OtherAbnormal Section16Exclusive Section16Partial Section16Substitute"
                        + " Section17Home Section17Adoption Section17Foster Section17OtherHospital"
                        + " Section17Other Section18FamilyPhsician Section18Midwife Section18Pediatrician"
                        + " Section18OtherConsultant Section18PublicHealthNurse Section18MinistryforChildern"
                        + " NeonatalDeath AutopsyConsented", 2),
            group("text", true, Kind.TEXT,
                        "Section9Comment Section9OtherComment Section10MetabolicScreeningComment"
                        + " Section10MetabolicScreeningBilirubinScreeningComment Section11Comment"
                        + " Section12Comment Section13Note Section13Note2 Section13Note3 Section14ProgressNotes1"
                        + " Section14ProgressNotes2 Section14ProgressNotes3 Section14ProgressNotes4"
                        + " Section14ProgressNotes5 Section14ProgressNotes6 Section14ProgressNotes7"
                        + " Section14ProgressNotes8 Section15GeneralComment Section15SkinComment"
                        + " Section15HeadComment Section15EENTComment Section15RespiratoryComment"
                        + " Section15CVSComment Section15AbdomenComment Section15UnbilicalCordComment"
                        + " Section15GenitorectalComment Section15MusculoskeletalComment"
                        + " Section15NeurologicalComment Section15OtherComment Section16Comment", 2),
            group("date", true, Kind.TEXT,
                        "Section13Note1Date Section13Note2Date Section13Note3Date Section13Note1DateResolved"
                        + " Section13Note2DateResolved Section13Note3DateResolved", 2),
            group("text", true, Kind.TEXTAREA,
                        "Section16Text ProblemsrequiringFollowup", 2),
            group(Column.varchar(70), true, Kind.TEXT,
                        "c_hospitalName c_surname c_givenName c_address c_city c_province c_postal c_phone"
                        + " c_phyMid", 1, 2, 3),
            group(Column.TINYINT_1, true, null,
                        "Section9YesPg2 Section9PassedPg2 Section9PassedWithRiskFactorPg2 Section9NoPg2"
                        + " Section9DeclinedPg2 Section9NAPg2 Section9AdditionalScreeningPg2"
                        + " Section9DiagnosticAssessmentPg2 Section9OtherPg2 Section10MetabolicScreeningYesPg2"
                        + " Section10MetabolicScreeningNoPg2 Section10MetabolicScreeningBilirubinScreeningYesPg2"
                        + " Section10MetabolicScreeningBilirubinScreeningNoPg2 Section11HBsAgYesPg2"
                        + " Section11HBsAgNoPg2 Section11HBsAgVaccinePg2 Section11HepatitisBPg2"
                        + " Section11HIVYesPg2 Section11HIVNoPg2 Section11HIVInitiatedPg2 Section11StrepYesPg2"
                        + " Section11StrepNoPg2 Section121hPg2 Section12_1_2hPg2 Section12_2_24hPg2"
                        + " Section12_g24hPg2 Section12NAPg2 Section12ExclusiveBreastmilkPg2"
                        + " Section12PartialBreastmilkPg2 Section12BreasmilkSubstitutePg2 ProblemListYesPg2"
                        + " ProblemListNoPg2 ProblemListSeeNotesPg2 Section1512hPg2 Section151314hPg2"
                        + " Section152548hPg2 Section154972hPg2 Section15GT72Pg2 Section15GeneralNormalPg2"
                        + " Section15GeneralAbnormalPg2 Section15SkinNormalPg2 Section15SkinAbnormalPg2"
                        + " Section15HeadNormalPg2 Section15HeadAbnormalPg2 Section15EENTNormalPg2"
                        + " Section15EENTAbnormalPg2 Section15RespiratoryNormalPg2"
                        + " Section15RespiratoryAbnormalPg2 Section15CVSNormalPg2 Section15CVSAbnormalPg2"
                        + " Section15AbdomenNormalPg2 Section15AbdomenAbnormalPg2"
                        + " Section15UnbilicalCordNormalPg2 Section15UnbilicalCordAbnormalPg2"
                        + " Section15GenitorectalNormalPg2 Section15GenitorectalAbnormalPg2"
                        + " Section15MusculoskeletalNormalPg2 Section15MusculoskeletalAbnormalPg2"
                        + " Section15NeurologicalNormalPg2 Section15NeurologicalAbnormalPg2"
                        + " Section15OtherNormalPg2 Section15OtherAbnormalPg2 Section16ExclusivePg2"
                        + " Section16PartialPg2 Section16SubstitutePg2 Section17HomePg2 Section17AdoptionPg2"
                        + " Section17FosterPg2 Section17OtherHospitalPg2 Section17OtherPg2"
                        + " Section18FamilyPhsicianPg2 Section18MidwifePg2 Section18PediatricianPg2"
                        + " Section18OtherConsultantPg2 Section18PublicHealthNursePg2"
                        + " Section18MinistryforChildernPg2 NeonatalDeathPg2 AutopsyConsentedPg2"),
            group("text", true, null,
                        "Section9CommentPg2 Section9OtherCommentPg2 Section10MetabolicScreeningCommentPg2"
                        + " Section10MetabolicScreeningBilirubinScreeningCommentPg2 Section11CommentPg2"
                        + " Section12CommentPg2 Section13NotePg2 Section13Note2Pg2 Section13Note3Pg2"
                        + " Section14ProgressNotes1Pg2 Section14ProgressNotes2Pg2 Section14ProgressNotes3Pg2"
                        + " Section14ProgressNotes4Pg2 Section14ProgressNotes5Pg2 Section14ProgressNotes6Pg2"
                        + " Section14ProgressNotes7Pg2 Section14ProgressNotes8Pg2 Section15GeneralCommentPg2"
                        + " Section15SkinCommentPg2 Section15HeadCommentPg2 Section15EENTCommentPg2"
                        + " Section15RespiratoryCommentPg2 Section15CVSCommentPg2 Section15AbdomenCommentPg2"
                        + " Section15UnbilicalCordCommentPg2 Section15GenitorectalCommentPg2"
                        + " Section15MusculoskeletalCommentPg2 Section15NeurologicalCommentPg2"
                        + " Section15OtherCommentPg2 Section16TextPg2 Section16CommentPg2"
                        + " ProblemsrequiringFollowupPg2"),
            group(Column.varchar(70), true, Kind.TEXT,
                        "Section9DatePg3 Section9PrintNamePg3 Section9SignaturePg3 Section10DatePg3"
                        + " Section10MetabolicScreeningAgePg3"
                        + " Section10MetabolicScreeningBilirubinScreeningAgePg3 Section11DatePg3"
                        + " Section12DatePg3 Section12SupplementationPg3 Section14Date1Pg3 Section14Date2Pg3"
                        + " Section14Date3Pg3 Section14Date4Pg3 Section14Date5Pg3 Section14Date6Pg3"
                        + " Section14Date7Pg3 Section14Date8Pg3 Section15HCPg3 Section15WeightPg3"
                        + " Section15WeightLossPg3 DatePg3 SIGNATUREPg3 Section17OtherHospitalSpecifyPg3"
                        + " Section18FamilyPhsicianDatePg3 Section18MidwifeDatePg3 Section18PediatricianDatePg3"
                        + " Section18OtherConsultantDatePg3 Section18PublicHealthNurseDatePg3"
                        + " Section18MinistryforChildernDatePg3", 3),
            group(Column.TINYINT_1, true, Kind.CHECKBOX,
                        "Section9YesPg3 Section9PassedPg3 Section9PassedWithRiskFactorPg3 Section9NoPg3"
                        + " Section9DeclinedPg3 Section9NAPg3 Section9AdditionalScreeningPg3"
                        + " Section9DiagnosticAssessmentPg3 Section9OtherPg3 Section10MetabolicScreeningYesPg3"
                        + " Section10MetabolicScreeningNoPg3 Section10MetabolicScreeningBilirubinScreeningYesPg3"
                        + " Section10MetabolicScreeningBilirubinScreeningNoPg3 Section11HBsAgYesPg3"
                        + " Section11HBsAgNoPg3 Section11HBsAgVaccinePg3 Section11HepatitisBPg3"
                        + " Section11HIVYesPg3 Section11HIVNoPg3 Section11HIVInitiatedPg3 Section11StrepYesPg3"
                        + " Section11StrepNoPg3 Section121hPg3 Section12_1_2hPg3 Section12_2_24hPg3"
                        + " Section12_g24hPg3 Section12NAPg3 Section12ExclusiveBreastmilkPg3"
                        + " Section12PartialBreastmilkPg3 Section12BreasmilkSubstitutePg3 ProblemListYesPg3"
                        + " ProblemListNoPg3 ProblemListSeeNotesPg3 Section1512hPg3 Section151314hPg3"
                        + " Section152548hPg3 Section154972hPg3 Section15GT72Pg3 Section15GeneralNormalPg3"
                        + " Section15GeneralAbnormalPg3 Section15SkinNormalPg3 Section15SkinAbnormalPg3"
                        + " Section15HeadNormalPg3 Section15HeadAbnormalPg3 Section15EENTNormalPg3"
                        + " Section15EENTAbnormalPg3 Section15RespiratoryNormalPg3"
                        + " Section15RespiratoryAbnormalPg3 Section15CVSNormalPg3 Section15CVSAbnormalPg3"
                        + " Section15AbdomenNormalPg3 Section15AbdomenAbnormalPg3"
                        + " Section15UnbilicalCordNormalPg3 Section15UnbilicalCordAbnormalPg3"
                        + " Section15GenitorectalNormalPg3 Section15GenitorectalAbnormalPg3"
                        + " Section15MusculoskeletalNormalPg3 Section15MusculoskeletalAbnormalPg3"
                        + " Section15NeurologicalNormalPg3 Section15NeurologicalAbnormalPg3"
                        + " Section15OtherNormalPg3 Section15OtherAbnormalPg3 Section16ExclusivePg3"
                        + " Section16PartialPg3 Section16SubstitutePg3 Section17HomePg3 Section17AdoptionPg3"
                        + " Section17FosterPg3 Section17OtherHospitalPg3 Section17OtherPg3"
                        + " Section18FamilyPhsicianPg3 Section18MidwifePg3 Section18PediatricianPg3"
                        + " Section18OtherConsultantPg3 Section18PublicHealthNursePg3"
                        + " Section18MinistryforChildernPg3 NeonatalDeathPg3 AutopsyConsentedPg3", 3),
            group("text", true, Kind.TEXT,
                        "Section9CommentPg3 Section9OtherCommentPg3 Section10MetabolicScreeningCommentPg3"
                        + " Section10MetabolicScreeningBilirubinScreeningCommentPg3 Section11CommentPg3"
                        + " Section12CommentPg3 Section13NotePg3 Section13Note2Pg3 Section13Note3Pg3"
                        + " Section14ProgressNotes1Pg3 Section14ProgressNotes2Pg3 Section14ProgressNotes3Pg3"
                        + " Section14ProgressNotes4Pg3 Section14ProgressNotes5Pg3 Section14ProgressNotes6Pg3"
                        + " Section14ProgressNotes7Pg3 Section14ProgressNotes8Pg3 Section15GeneralCommentPg3"
                        + " Section15SkinCommentPg3 Section15HeadCommentPg3 Section15EENTCommentPg3"
                        + " Section15RespiratoryCommentPg3 Section15CVSCommentPg3 Section15AbdomenCommentPg3"
                        + " Section15UnbilicalCordCommentPg3 Section15GenitorectalCommentPg3"
                        + " Section15MusculoskeletalCommentPg3 Section15NeurologicalCommentPg3"
                        + " Section15OtherCommentPg3 Section16CommentPg3", 3),
            group("date", true, Kind.TEXT,
                        "Section13Note1DatePg3 Section13Note2DatePg3 Section13Note3DatePg3"
                        + " Section13Note1DateResolvedPg3 Section13Note2DateResolvedPg3"
                        + " Section13Note3DateResolvedPg3", 3),
            group("text", true, Kind.TEXTAREA,
                        "Section16TextPg3 ProblemsrequiringFollowupPg3", 3),
            group(Column.varchar(12), true, Kind.TEXT,
                        "pg1_formDate", 1, 2, 3)
        };
    }
}
