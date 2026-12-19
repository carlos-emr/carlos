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

import io.github.carlos_emr.carlos.form.FrmCounselingRecord;
import io.github.carlos_emr.carlos.form.FrmMentalHealthForm1Record;
import io.github.carlos_emr.carlos.form.FrmMentalHealthForm14Record;
import io.github.carlos_emr.carlos.form.FrmMentalHealthForm42Record;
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
    COUNSELING("counseling", "Counseling", FrmCounselingRecord.class,
            Map.of("visitCreated", "day-first"),
            group("int(10)", false, null,
                        "ID demographic_no"),
            group("int(10)", true, null,
                        "provider_no billingreferral_no"),
            group("varchar(60)", true, null,
                        "doc_name cl_name t_name t_name2"),
            group("varchar(170)", true, null,
                        "cl_address1 cl_address2 t_address1 t_address2"),
            group("varchar(40)", true, null,
                        "cl_phone cl_fax"),
            group("varchar(16)", true, null,
                        "t_phone t_fax"),
            group("varchar(60)", true, Kind.TEXT,
                        "p_name"),
            group("varchar(170)", true, Kind.TEXT,
                        "p_address1 p_address2"),
            group("varchar(40)", true, Kind.TEXT,
                        "p_phone"),
            group("varchar(30)", true, Kind.TEXT,
                        "p_birthdate"),
            group("varchar(20)", true, Kind.TEXT,
                        "p_healthcard"),
            group("mediumtext", true, Kind.TEXTAREA,
                        "comments"),
            group("date", true, Kind.TEXT,
                        "formCreated"),
            group("timestamp", false, null,
                        "formEdited"),
            group("date", true, null,
                        "consultTime")),
    MENTAL_1("mental-health-form1", "MentalHealthForm1", FrmMentalHealthForm1Record.class,
            Map.of("onDate", "year-first", "todayDate", "year-first"),
            group("int(11)", false, null,
                        "id"),
            group("bigint(11)", false, null,
                        "demographic_no"),
            group("date", true, null,
                        "formCreated"),
            group("timestamp", false, null,
                        "formEdited"),
            group("varchar(60)", true, Kind.TEXT,
                        "physicianName signature signature1 signature2"),
            group("varchar(255)", true, Kind.TEXT,
                        "physicianAddress"),
            group("varchar(20)", true, Kind.TEXT,
                        "telephoneNumber faxNumber todayDate datetimeOfDelivered"),
            group("varchar(10)", true, Kind.TEXT,
                        "onDate"),
            group("varchar(60)", true, null,
                        "clientName"),
            group("varchar(250)", true, null,
                        "clientAddress"),
            group("tinyint(1)", true, Kind.CHECKBOX,
                        "threatened attempted behaved caused shown harmHimself harmOthers impairment"
                        + " harmHimselfB harmOthersB deteriorationB impairmentB harmHimselfB2 harmOthersB2"
                        + " deteriorationB2 impairmentB2"),
            group("mediumtext", true, Kind.TEXTAREA,
                        "observation facts observation2 facts2 observationB factsB"),
            group("varchar(8)", true, Kind.TEXT,
                        "todayTime"),
            group("varchar(50)", true, Kind.TEXT,
                        "datetimeOfDetention")),
    MENTAL_14("mental-health-form14", "MentalHealthForm14", FrmMentalHealthForm14Record.class,
            Map.of("signatureDate", "either"),
            group("int(11)", false, null,
                        "id"),
            group("bigint(11)", false, null,
                        "demographic_no"),
            group("date", true, null,
                        "formCreated"),
            group("timestamp", false, null,
                        "formEdited"),
            group("varchar(60)", true, Kind.TEXT,
                        "name physicianName witness signature"),
            group("varchar(255)", true, Kind.TEXT,
                        "address"),
            group("varchar(100)", true, Kind.TEXT,
                        "nameOfFacility"),
            group("varchar(60)", true, null,
                        "clientName"),
            group("varchar(10)", true, null,
                        "clientDOB"),
            group("varchar(20)", true, Kind.TEXT,
                        "relationship signatureDate")),
    MENTAL_42("mental-health-form42", "MentalHealthForm42", FrmMentalHealthForm42Record.class,
            Map.of("dateOfExamination", "either", "dateOfSign", "either", "dateOfOrder", "either", "dateOfSign2", "either"),
            group("int(11)", false, null,
                        "id"),
            group("bigint(11)", false, null,
                        "demographic_no"),
            group("date", true, null,
                        "formCreated"),
            group("timestamp", false, null,
                        "formEdited"),
            group("varchar(60)", true, Kind.TEXT,
                        "name physician signPhysician name2 signPhysician2"),
            group("varchar(255)", true, Kind.TEXT,
                        "homeAddress homeAddress2 nameOfMinisterHealth"),
            group("varchar(10)", true, Kind.TEXT,
                        "dateOfExamination dateOfSign dateOfOrder dateOfSign2"),
            group("tinyint(1)", true, Kind.CHECKBOX,
                        "chkThreatenedA chkBehavedA chkCompetenceA chkHarmYourselfA chkHarmAnotherA"
                        + " chkImpairmentA chkHarmYourselfB chkHarmAnotherB chkDeteriorationB chkImpairmentB"
                        + " chkHarmYourselfB2 chkHarmAnotherB2 chkDeteriorationB2 chkImpairmentB2"
                        + " chkHarmYourself2 chkHarmAnother2")),
    POSITION_HAZARD("position-hazard", "PositionHazard", FrmPositionHazardRecord.class,
            Map.of(),
            group("int(10)", false, null,
                        "ID"),
            group("int(11)", true, null,
                        "demographic_no"),
            group("date", true, null,
                        "formCreated"),
            group("timestamp", false, null,
                        "formEdited"),
            group("varchar(100)", true, null,
                        "supervisor"),
            group("varchar(6)", true, null,
                        "formCreatedBy"),
            group("varchar(1)", true, Kind.TEXT,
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
            group("tinyint(1)", true, Kind.CHECKBOX,
                        "JobReclassify NewHire ProcedureChange WasteManagement RadiationSafety EmployeeSafety"
                        + " XrayTraining AnimalHandling BiosafetyTraining WHIMS"),
            group("varchar(500)", true, Kind.TEXT,
                        "staffName staffPosition staffPhone staffJobSite staffDept staffEmail supervisorName"
                        + " supervisorEmail supervisorCampusAddress supervisorPhone staffFaculty ChemicalNames"
                        + " ChemicalHowItsUsed OtherAnimalBiohazard OtherBiohazard PathogenicParasites"
                        + " FormCompletedBy OtherCode"),
            group("mediumtext", true, Kind.TEXT,
                        "OtherHumanBiohazard ProcedureName SubstanceForm"),
            group("mediumtext", true, Kind.TEXTAREA,
                        "Nanotechnology AdditionalNotes")),
    SELF_ASSESSMENT("self-assessment", "SelfAssessment", FrmSelfAssessmentRecord.class,
            Map.of(),
            group("int(10)", false, null,
                        "ID"),
            group("int(10)", true, null,
                        "demographic_no provider_no"),
            group("date", true, null,
                        "formCreated"),
            group("timestamp", false, null,
                        "formEdited"),
            group("varchar(255)", true, Kind.TEXT,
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

    final String id;
    final String formClass;
    final Class<? extends FrmRecord> legacy;
    final String table;
    final String primary;
    final Map<String, String> dates;
    final Map<String, Column> columns;
    final Map<String, Column> controls;
    final List<Column> insert;

    NativeRowForm(String id, String formClass, Class<? extends FrmRecord> legacy, Map<String, String> dates,
                  Group... groups) {
        this.id = id;
        this.formClass = formClass;
        this.legacy = legacy;
        this.table = "form" + formClass;
        this.dates = dates;
        var all = new LinkedHashMap<String, Column>();
        var visible = new LinkedHashMap<String, Column>();
        for (var group : groups) {
            for (String name : group.names.split(" ")) {
                var column = new Column(name, group.type, group.nullable, group.kind);
                if (all.put(name, column) != null) throw new IllegalStateException("Repeated native column");
                if (group.kind != null) visible.put(column.key(), column);
            }
        }
        primary = all.firstEntry().getKey();
        if (!"ID".equalsIgnoreCase(primary) || !visible.keySet().containsAll(dates.keySet())) {
            throw new IllegalStateException("Inconsistent native column contract");
        }
        columns = Collections.unmodifiableMap(all);
        controls = Collections.unmodifiableMap(visible);
        insert = all.values().stream().filter(c -> !c.name.equals(primary) && !"formEdited".equals(c.name)).toList();
    }

    private record Group(String type, boolean nullable, Kind kind, String names) {}

    private static Group group(String type, boolean nullable, Kind kind, String names) {
        return new Group(type, nullable, kind, names);
    }

    record Column(String name, String type, boolean nullable, Kind kind) {
        String key() { return "formCreated".equals(name) ? "visitCreated" : name; }
        boolean flag() { return kind == Kind.CHECKBOX; }
        String quoted() { return "`" + name + "`"; }
    }

    boolean readOnly(String key) {
        return this == SELF_ASSESSMENT && Set.of("name", "sex", "p_birthdate").contains(key);
    }

    static NativeRowForm find(String view) {
        for (var form : values()) if (form.table.equals(view)) return form;
        return null;
    }
}
