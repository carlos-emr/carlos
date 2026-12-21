#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Independent native-chart oracle and schema-valid mutation check for owned CI artifacts."""
from __future__ import annotations
import argparse
import base64
import copy
from decimal import Decimal
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import subprocess
import tempfile
import zipfile
from defusedxml import ElementTree as SAFE_XML
from xml.etree import ElementTree as XML

NS = {"c": "cds", "d": "cds_dt"}
NOTE = "Native café 😀 </unotes> literal patient note"
BASE = "./c:PatientRecord/c:Demographics/"


def expected(patient: int) -> dict[str, str]:
    # These constants describe the independently inserted ordinary native chart.
    # No exporter mapper, fingerprint, receipt or retained XML supplies expected values.
    return {
        "c:Names/d:LegalName/d:FirstName/d:Part": "Native",
        "c:Names/d:LegalName/d:LastName/d:Part": "SYNTHETIC Native Export",
        "c:DateOfBirth": "2000-01-02",
        "c:Gender": "F",
        "c:UniqueVendorIdSequence": "C" + str(patient),
        "c:Address[@addressType='M']/d:Structured/d:Line1": "17 Native Fixture Road",
        "c:Address[@addressType='M']/d:Structured/d:City": "Ottawa",
        "c:Address[@addressType='M']/d:Structured/d:CountrySubdivisionCode": "CA-ON",
        "c:Address[@addressType='M']/d:Structured/d:PostalZipCode/d:PostalCode": "K1A0B1",
        "c:PhoneNumber[@phoneNumberType='R']/d:phoneNumber": "613-555-0198",
        "c:PrimaryPhysician/c:Name/d:FirstName": "Synthetic",
        "c:PrimaryPhysician/c:Name/d:LastName": "Native Export",
        "c:PersonStatusCode/c:PersonStatusAsEnum": "A",
        "c:NoteAboutPatient": NOTE,
    }


PERSONAL_NARRATIVE = "c:PersonalHistory/c:ResidualInfo/d:DataElement[d:Name='CARLOS.History.Narrative.v1']/d:Content"
# The earlier raw carrier, whose xs:token content lost line breaks; the exporter no longer writes it.
RAW_PERSONAL_NARRATIVE = "c:PersonalHistory/c:ResidualInfo/d:DataElement[d:Name='CARLOS.History.PersonalNarrative.v1']/d:Content"


def narrative_matches(actual, expected_value: str) -> bool:
    # PersonalHistory allows only residual data, whose Content is xs:token. The documented
    # carrier (docs/cds-export-operator-guide.md, CARLOS.History.Narrative.v1) is one JSON
    # string literal with every XML whitespace character escaped, so token collapse cannot
    # alter it. Decode it as any receiver would; never accept the raw, collapsible text.
    if not isinstance(actual, str) or not actual or any(c in actual for c in " \t\r\n"):
        return False
    try:
        decoded = json.loads(actual)
    except ValueError:
        return False
    return isinstance(decoded, str) and decoded == expected_value


def history_value_matches(path: str, actual, expected_value: str) -> bool:
    if path == PERSONAL_NARRATIVE:
        return narrative_matches(actual, expected_value)
    return actual == expected_value


def history_expected() -> dict[str, str]:
    # Literal facts written by the independent fixture, without transfer mapper output.
    return {
        PERSONAL_NARRATIVE: "Native SocHistory narrative café 😀",
        "c:FamilyHistory/c:ProblemDiagnosisProcedureDescription": "Native FamHistory narrative café 😀",
        "c:FamilyHistory/c:Relationship": "Mother",
        "c:FamilyHistory/c:StartDate/d:YearMonth": "2020-02",
        "c:PastHealth/c:PastHealthProblemDescriptionOrProcedures": "Native MedHistory narrative café 😀",
        "c:ProblemList/c:ProblemDiagnosisDescription": "Native Concerns narrative café 😀",
        "c:RiskFactors/c:RiskFactor": "Native RiskFactors narrative café 😀",
        "c:AlertsAndSpecialNeeds/c:AlertDescription": "Native Reminders narrative café 😀",
        "c:ClinicalNotes/c:EventDateTime/d:FullDateTime": "2026-07-09T00:00:00-04:00",
    }


def history_equal(record) -> bool:
    if not all(len(record.findall(path, NS)) == 1
               and history_value_matches(path, record.find(path, NS).text, value)
               for path, value in history_expected().items()):
        return False
    if record.findall(RAW_PERSONAL_NARRATIVE, NS):
        return False
    for category in ("PersonalHistory", "FamilyHistory", "PastHealth", "ProblemList", "RiskFactors", "AlertsAndSpecialNeeds"):
        path = "c:" + category + "/c:ResidualInfo/d:DataElement[d:Name='CARLOS.History.Archived.v1']/d:Content"
        if len(record.findall(path, NS)) != 1 or record.find(path, NS).text != ("true" if category == "FamilyHistory" else "false"):
            return False
    note = record.find("c:ClinicalNotes", NS)
    content = note.find("c:MyClinicalNotesContent", NS).text
    body, separator, metadata = content.partition("\n\n[CARLOS source note details]\n")
    if not separator or body != "[Original note]\nOriginal native clinical note café 😀\n\n[Revision 2]\nEdited native clinical note café 😀":
        return False
    details = json.loads(metadata)
    if details.get("version") != 1 or len(details.get("revisions", [])) != 2:
        return False
    # The fixture's provider wrote both revisions; each revision keeps its author in the details.
    if [revision.get("revision") for revision in details["revisions"]] != [1, 2] or any(
            revision.get("author", {}).get("firstName") != "Synthetic"
            or revision.get("author", {}).get("lastName") != "Native Export"
            for revision in details["revisions"]):
        return False
    # One participant per distinct author, at that author's first revision: repeating one
    # author makes a receiving CARLOS treat the note as multi-author and drop its author.
    participants = note.findall("c:ParticipatingProviders", NS)
    if len(participants) != 1:
        return False
    for participant in participants:
        if (participant.find("c:Name/d:FirstName", NS).text != "Synthetic"
                or participant.find("c:Name/d:LastName", NS).text != "Native Export"
                or participant.find("c:DateTimeNoteCreated/d:FullDateTime", NS).text != "2026-07-10T12:30:00-04:00"):
            return False
    return True


def care_equal(record, patient: int) -> bool:
    expected_values = {
        "Weight": {"Weight": "70", "WeightUnit": "kg", "Date": "2026-07-09"},
        "Height": {"Height": "175", "HeightUnit": "cm", "Date": "2026-07-09"},
        "BloodPressure": {"SystolicBP": "120", "DiastolicBP": "80", "BPUnit": "mmHg", "Date": "2026-07-09"},
    }
    care = record.findall("c:CareElements", NS)
    if len(care) != 3:
        return False
    for name, expected_value in expected_values.items():
        values = record.findall("c:CareElements/c:" + name, NS)
        if len(values) != 1 or {child.tag.split("}")[-1]: child.text for child in values[0]} != expected_value:
            return False
    supporting = [entry for entry in record.findall("c:NewCategory", NS)
                  if entry.find("c:CategoryName", NS).text == "CARLOS.NativeObservation.v1"]
    # The fixture's deleted weight is a deleted version: accounted, never exported.
    if len(supporting) != 4:
        return False
    active = {}
    for entry in supporting:
        if entry.find("c:CategoryName", NS).text != "CARLOS.NativeObservation.v1":
            return False
        context = json.loads(entry.find("c:ResidualInfo/d:DataElement[d:Name='CARLOS.Observation.v1']/d:Content", NS).text)
        if context.get("version") != 1 or context.get("deleted") is not False:
            return False
        main = context["rows"][0]
        fields = main["fields"]
        if fields.get("demographicNo") != str(patient):
            return False
        if main["table"] != "measurements" or fields["type"] in active:
            return False
        active[fields["type"]] = fields
    if set(active) != {"WT", "HT", "BP", "TEMP"}:
        return False
    for code, value, unit in (("WT", "70.000", "kg"), ("HT", "175", "cm"), ("BP", "120/80", "mmHg"), ("TEMP", "37.1", "C")):
        if any(active[code].get(k) != v for k, v in {
            "dataField": value, "measuringInstruction": unit, "dateObserved": "2026-07-09 14:35:00",
            "dateEntered": "2026-07-10 12:30:00", "comments": "Native measurement comment café 😀"}.items()):
            return False
    # Every supporting record is one of the four current rows, so the deleted one is absent.
    return True


def laboratory_expected() -> list[dict[str, str]]:
    # AccessionNumber is the accession CARLOS stores for the report (hl7TextInfo.accessionNum,
    # "ACC-1" in the fixture) on every result; a second order's own number ("ACC-2", OBR-3)
    # is a laboratory fact in TestResultsInformationReportedByTheLab (docs/cds-export.md).
    return [
        {"c:LaboratoryName": "Native Lab", "c:TestNameReportedByLab": "Glucose",
         "c:LabTestCode": "2345-7", "c:AccessionNumber": "ACC-1", "c:Result/c:Value": "5.4",
         "c:Result/c:UnitOfMeasure": "mmol/L", "c:ReferenceRange/c:ReferenceRangeText": "3.5-7.8",
         "c:CollectionDateTime/d:FullDateTime": "2026-07-09T14:35:00-04:00",
         "c:LabRequisitionDateTime/d:FullDateTime": "2026-07-08T10:00:00-04:00",
         "c:ResultNormalAbnormalFlag/d:resultNormalAbnormalFlagAsEnum": "N",
         "c:TestResultsInformationReportedByTheLab": "Ordered test: Metabolic panel",
         "c:NotesFromLab": "Exact café | details 😀", "c:TestResultStatus": "F"},
        {"c:LaboratoryName": "Native Lab", "c:TestNameReportedByLab": "Narrative",
         "c:LabTestCode": "COMMENT", "c:AccessionNumber": "ACC-1", "c:Result/c:Value": "A&B",
         "c:CollectionDateTime/d:FullDateTime": "2026-07-09T14:35:00-04:00",
         "c:ResultNormalAbnormalFlag/d:resultNormalAbnormalFlagAsEnum": "A",
         "c:TestResultsInformationReportedByTheLab": "Ordered test: Metabolic panel",
         "c:TestResultStatus": "F"},
        # The fixture's OBX-8 is empty: the CDS data dictionary's Unknown, the schema enum's "U".
        *[{"c:LaboratoryName": "Native Lab", "c:TestNameReportedByLab": "Repeated native result",
           "c:LabTestCode": "NATIVE", "c:AccessionNumber": "ACC-1", "c:Result/c:Value": value,
           "c:Result/c:UnitOfMeasure": "mg/L", "c:CollectionDateTime/d:FullDate": "2026-07-09",
           "c:ResultNormalAbnormalFlag/d:resultNormalAbnormalFlagAsEnum": "U",
           "c:TestResultsInformationReportedByTheLab": "Ordered test: Other panel\nOrder number: ACC-2",
           "c:TestResultStatus": "P"}
          for value in ("10", "11")],
    ]


def laboratory_equal(record) -> bool:
    laboratories = record.findall("c:LaboratoryResults", NS)
    if len(laboratories) != 4:
        return False
    for result, expected_value in zip(laboratories, laboratory_expected(), strict=True):
        if any(len(result.findall(path, NS)) != 1 or (result.find(path, NS).text or "") != value
               for path, value in expected_value.items()):
            return False
    supporting = [entry for entry in record.findall("c:NewCategory", NS)
                  if entry.find("c:CategoryName", NS).text == "CARLOS.NativeLaboratory.v1"]
    if len(supporting) != 1:
        return False
    context = json.loads(supporting[0].find("c:ResidualInfo/d:DataElement[d:Name='CARLOS.Laboratory.v1']/d:Content", NS).text)
    if context.get("version") != 1 or len(context.get("rows", [])) != 3:
        return False
    rows = {row["table"]: row["fields"] for row in context["rows"]}
    expected_message = (
        "MSH|^~\\&|LABAPP|Native Lab|CARLOS|Clinic|20260710123000-0400||ORU^R01|native-1|P|2.5\r"
        "PID|1||EXTERNAL-27^^^LAB^MR||Synthetic^Native||20000102|F\r"
        "OBR|1||ACC-1|PANEL^Metabolic panel^L||20260708100000-0400|20260709143500-0400\r"
        "OBX|1|NM|2345-7^Glucose^LN||5.4|mmol/L|3.5-7.8|N|||F|||20260709143500-0400\r"
        "NTE|1||Exact café \\F\\ details 😀\r"
        "OBX|2|ST|COMMENT^Narrative^L||A\\T\\B|||A|||F|||20260709143500-0400\r"
        "OBR|2||ACC-2|OTHER^Other panel^L|||20260709\r"
        "OBX|1|NM|NATIVE^Repeated native result^L||10~11|mg/L|||||P\r"
    ).encode("utf-8")
    return (set(rows) == {"hl7TextMessage", "hl7TextInfo", "patientLabRouting"}
            and base64.b64decode(rows["hl7TextMessage"]["message"], validate=True) == expected_message
            and rows["hl7TextInfo"]["sending_facility"] == "Native Lab")


def report_expected() -> dict[str, str]:
    return {
        "c:Format": "Binary", "c:FileExtensionAndVersion": "txt",
        "c:Class": "Consultant Report", "c:SubClass": "consult",
        # The recorded observation date, not the upload instant (review R1).
        "c:EventDateTime/d:FullDate": "2026-07-09",
        "c:ReceivedDateTime/d:FullDate": "2026-07-10",
        "c:SourceAuthorPhysician/c:AuthorFreeText": "Dr. Native Source Author",
        "c:SourceFacility": "Native consultation clinic",
        "c:ReportReviewed/c:Name/d:FirstName": "Synthetic",
        "c:ReportReviewed/c:Name/d:LastName": "Native Export",
        "c:ReportReviewed/c:ReviewingOHIPPhysicianId": "999891",
        "c:ReportReviewed/c:DateTimeReportReviewed/d:FullDate": "2026-07-11",
    }


def report_equal(record) -> bool:
    reports = record.findall("c:Reports", NS)
    if len(reports) != 1:
        return False
    report = reports[0]
    if any(len(report.findall(path, NS)) != 1 or report.find(path, NS).text != value
           for path, value in report_expected().items()):
        return False
    # Nothing in the document records how it was received, so no Media is claimed (review R4).
    if report.findall("c:Media", NS):
        return False
    notes = report.find("c:Notes", NS).text
    prefix = "[CARLOS native report source context]\n"
    if not notes.startswith(prefix):
        return False
    context = json.loads(notes[len(prefix):])
    return (context.get("version") == 1
            and context["document"]["docdesc"] == "Native consultation description café 😀"
            and context["document"]["reviewdatetime"] == "2026-07-11 12:30:00"
            and context["publicReviewer"]["lastName"] == "Native Export")


def medication_expected() -> list[dict[str, str]]:
    # All three independently inserted native rows record tablet in unitName for dispensing.
    author = {"c:PrescribedBy/c:Name/d:FirstName": "Synthetic",
              "c:PrescribedBy/c:Name/d:LastName": "Native Export", "c:PrescribedBy/c:OHIPPhysicianId": "999891",
              "c:PrescriptionWrittenDate/d:FullDate": "2026-07-10", "c:DosageUnitOfMeasure": "tablet", "c:Route": "PO"}
    return [
        {**author, "c:DrugName": "Native archived treatment", "c:DrugDescription": "5 mg", "c:Dosage": "0.5-1",
         "c:Frequency": "QD", "c:Duration": "14", "c:Quantity": "30 tablet", "c:NumberOfRefills": "2",
         # Archived with a non-standard reason: stopped (Aborted) and past, not the stale "Active".
         "c:PrescriptionStatus": "Aborted", "c:PastMedications/d:ynIndicatorsimple": "Y",
         "c:StartDate/d:FullDate": "2026-07-11", "c:Notes": "Native medication provider note café 😀",
         "c:PrescriptionInstructions": "Authored native SIG café 😀\n[Native pharmacy instructions]\nTake after food"},
        # Fixture duration 1, unit M. A month is no exact number of days, so it keeps its unit
        # as Duration text, never the calculator's 30 days (weeks above are exact days).
        {**author, "c:DrugName": "Native status unknown treatment", "c:DrugDescription": "2 mg", "c:Frequency": "BID",
         "c:Duration": "1 month", "c:Quantity": "10 tablet", "c:NumberOfRefills": "0", "c:StartDate/d:FullDate": "2026-07-12",
         "c:Notes": "Native unknown-currentness source note"},
        {**author, "c:DrugName": "Authored generic medication", "c:DrugIdentificationNumber": "00999999",
         "c:Strength/d:Amount": "5", "c:Strength/d:UnitOfMeasure": "mg", "c:Dosage": "1",
         "c:DrugDescription": "5 mg / 125 mg", "c:Frequency": "QD", "c:Duration": "2", "c:Quantity": "20 tablet",
         "c:NumberOfRefills": "0", "c:PrescriptionStatus": "Active", "c:PastMedications/d:ynIndicatorsimple": "N",
         "c:StartDate/d:FullDate": "2026-07-12", "c:Notes": "Native verified catalogue prescription"},
    ]


def medication_value_matches(path: str, actual, expected_value: str) -> bool:
    if path != "c:Dosage":
        return actual == expected_value
    # Dosage is a clinical amount/range. Decimal scale does not change its value;
    # compare exact decimals, never float tolerances or rounded display values.
    pattern = r"[0-9]+(?:\.[0-9]+)?(?:-[0-9]+(?:\.[0-9]+)?)?"
    if (not isinstance(actual, str) or len(actual) > 128
            or not re.fullmatch(pattern, actual) or not re.fullmatch(pattern, expected_value)):
        return False
    return tuple(map(Decimal, actual.split("-"))) == tuple(map(Decimal, expected_value.split("-")))


def medication_equal(record, patient: int) -> bool:
    medications = record.findall("c:MedicationsAndTreatments", NS)
    if len(medications) != 3:
        return False
    contexts = []
    for index, (medication, expected_values) in enumerate(zip(medications, medication_expected(), strict=True)):
        if any(len(medication.findall(path, NS)) != 1 or not medication_value_matches(
                    path, medication.find(path, NS).text, value)
               for path, value in expected_values.items()):
            return False
        if index != 2 and (medication.find("c:DrugIdentificationNumber", NS) is not None or medication.find("c:Strength", NS) is not None):
            return False
        if index == 1 and any(medication.find("c:" + name, NS) is not None
                              for name in ("PrescriptionStatus", "PastMedications", "Dosage")):
            return False
        archive = medication.find("c:ResidualInfo/d:DataElement[d:Name='CARLOS.Medication.Archived.v1']/d:Content", NS)
        if archive is None or archive.text != ("true" if index == 0 else "false"):
            return False
        context = json.loads(medication.find("c:ResidualInfo/d:DataElement[d:Name='CARLOS.Medication.Source.v1']/d:Content", NS).text)
        fields = context["fields"]
        if (context.get("version") != 1 or context.get("regionalIdentifierAuthority") != ("HEALTH_CANADA_DIN_VIA_DRUGREF" if index == 2 else "UNQUALIFIED")
                or fields["demographic_no"] != str(patient)
                or fields["regional_identifier"] != ("00123456", "00012345", "00999999")[index]
                or fields["archived"] != ("1" if index == 0 else "0")
                or fields["cds_currentness"] is not None or fields["cds_dose_text"] is not None):
            return False
        contexts.append(context)
    if (contexts[0]["exactNumbers"]["takemin"]["bits"] != "3f000000"
            or contexts[0]["exactNumbers"]["takemax"]["bits"] != "3f800000"
            or contexts[1]["currentness"] != "UNESTABLISHED"):
        return False
    scripts = [entry for entry in record.findall("c:NewCategory", NS)
               if entry.find("c:CategoryName", NS).text == "CARLOS.NativePrescription.v1"]
    if len(scripts) != 2:
        return False
    actual = {}
    for script in scripts:
        context = json.loads(script.find("c:ResidualInfo/d:DataElement[d:Name='CARLOS.Prescription.v1']/d:Content", NS).text)
        fields, author = context["fields"], context["publicAuthor"]
        if (context.get("version") != 1 or fields["demographic_no"] != str(patient)
                or author["first_name"] != "Synthetic" or author["last_name"] != "Native Export"
                or author["ohip_no"] != "999891" or fields["provider_no"] != author["provider_no"]
                or fields["rx_comments"] in actual):
            return False
        actual[fields["rx_comments"]] = fields
    expected_scripts = {"Native script comment café 😀": "Native printed prescription SIG café 😀",
                        "Standalone native script comment": "Historical printed script without remaining drug rows"}
    if set(actual) != set(expected_scripts) or any(actual[k]["textView"] != v for k, v in expected_scripts.items()):
        return False
    parent = actual["Native script comment café 😀"]
    return (all(context["fields"]["script_no"] == parent["script_no"] for context in contexts)
            and parent["date_prescribed"] == "2026-07-10" and parent["date_printed"] == "2026-07-11"
            and parent["dates_reprinted"] == "2026-07-12")


def clinically_equal(root, patient: int) -> bool:
    try:
        return _clinically_equal(root, patient)
    except (ValueError, TypeError, KeyError, AttributeError):
        return False


def clinical_mismatches(root, patient: int) -> list[str]:
    """Publish trusted expected field paths only, never actual names, values or XML."""
    if root.tag != "{cds}OmdCds" or len(root.findall("./c:PatientRecord", NS)) != 1:
        return ["PATIENT_RECORD_SHAPE"]
    record = root.find("./c:PatientRecord", NS)
    issues = []

    def matches(prefix, path, actual, value):
        if prefix.startswith("MedicationsAndTreatments["):
            return medication_value_matches(path, actual, value)
        if prefix == "PatientRecord":
            return history_value_matches(path, actual, value)
        return (actual or "") == value

    def check_fields(node, prefix, fields):
        for path, value in fields.items():
            found = [] if node is None else node.findall(path, NS)
            if len(found) != 1 or not matches(prefix, path, found[0].text, value):
                issues.append(prefix + "/" + path)

    check_fields(record.find("c:Demographics", NS), "Demographics", expected(patient))
    check_fields(record, "PatientRecord", history_expected())
    reports = record.findall("c:Reports", NS)
    check_fields(reports[0] if len(reports) == 1 else None, "Reports", report_expected())
    for category, values in (("MedicationsAndTreatments", medication_expected()),
                             ("LaboratoryResults", laboratory_expected())):
        actual = record.findall("c:" + category, NS)
        if len(actual) != len(values):
            issues.append(category + "/OCCURRENCE_COUNT")
        for index, fields in enumerate(values):
            check_fields(actual[index] if index < len(actual) else None,
                         category + "[" + str(index + 1) + "]", fields)
    for label, check in (("HISTORY_CONTEXT", lambda: history_equal(record)),
                         ("CARE_CONTEXT", lambda: care_equal(record, patient)),
                         ("LABORATORY_CONTEXT", lambda: laboratory_equal(record)),
                         ("MEDICATION_CONTEXT", lambda: medication_equal(record, patient)),
                         ("REPORT_CONTEXT", lambda: report_equal(record))):
        try:
            matches = check()
        except (ValueError, TypeError, KeyError, AttributeError):
            matches = False
        if not matches:
            issues.append(label)
    return issues[:200] or ["PATIENT_CATEGORY_SEQUENCE"]


def _clinically_equal(root, patient: int) -> bool:
    if root.tag != "{cds}OmdCds" or len(root.findall("./c:PatientRecord", NS)) != 1:
        return False
    record = root.find("./c:PatientRecord", NS)
    categories = ["Demographics", "PersonalHistory", "FamilyHistory", "PastHealth", "ProblemList",
                  "RiskFactors"] + ["MedicationsAndTreatments"] * 3 + ["LaboratoryResults"] * 4 + ["ClinicalNotes", "Reports"] + ["CareElements"] * 3 + ["AlertsAndSpecialNeeds"] + ["NewCategory"] * 7
    if [item.tag for item in record] != ["{cds}" + name for name in categories]:
        return False
    return medication_equal(record, patient) and history_equal(record) and report_equal(record) and laboratory_equal(record) and care_equal(record, patient) and all(len(root.findall(BASE + path, NS)) == 1 and root.find(BASE + path, NS).text == value
               for path, value in expected(patient).items())


def schema_valid(path: Path, schema: Path) -> bool:
    result = subprocess.run(["xmllint", "--nonet", "--noout", "--schema", str(schema), str(path)],
                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=30)
    return result.returncode == 0


def read_native_archive(path: Path):
    """Resolve each report beside its patient XML, as the transfer package requires."""
    if path.is_symlink() or not path.is_file() or path.stat().st_size > (2 << 20):
        raise RuntimeError("Bounded owned archive required")
    with zipfile.ZipFile(path) as archive:
        members = archive.infolist()
        names = [member.filename for member in members]
        if len(names) != 4 or len(set(name.casefold() for name in names)) != len(names):
            raise RuntimeError("Exactly one patient, one report and two supporting members required")
        for member in members:
            name = PurePosixPath(member.filename)
            if name.is_absolute() or ".." in name.parts or "\\" in member.filename or member.is_dir() or member.file_size > (1 << 20):
                raise RuntimeError("Unsafe or oversized fixture member")
        if archive.testzip() is not None:
            raise RuntimeError("Archive CRC mismatch")
        xml_members = [name for name in names if name.endswith(".xml")]
        if len(xml_members) != 1:
            raise RuntimeError("Exactly one XML patient required")
        xml_bytes = archive.read(xml_members[0])
        root = SAFE_XML.fromstring(xml_bytes)
        references = root.findall("./c:PatientRecord/c:Reports/c:FilePath", NS)
        if (len(references) != 1 or not re.fullmatch(
                r"Reports/[0-9a-f]{64}\.txt", references[0].text or "")):
            raise RuntimeError("Native report relative path differs")
        report_member = (PurePosixPath(xml_members[0]).parent / references[0].text).as_posix()
        if set(names) != {"ReadMe.txt", "ExportEventLog.csv", xml_members[0], report_member}:
            raise RuntimeError("Native report attachment is not beside its patient XML")
        if archive.read(report_member) != "Native consultation report café 😀\nIndependent attachment bytes\n".encode("utf-8"):
            raise RuntimeError("Independent native report attachment bytes differ")
    return root, names, xml_bytes


def qualify(args) -> int:
    root, names, xml_bytes = read_native_archive(args.archive)
    fixture = json.loads(args.fixture.read_text())
    patient = fixture["patient"]
    if type(patient) is not int or patient < 1:
        raise RuntimeError("Expected patient identity required")
    args.proof.write_text(json.dumps({"protocol": 1, "status": "RUNNING", "stage": "CLINICAL_FACTS"}))
    if not clinically_equal(root, patient):
        args.proof.write_text(json.dumps({
            "protocol": 1, "status": "FAILED", "reason": "CLINICAL_EXPECTATIONS_DIFFER",
            "mismatchedFacts": clinical_mismatches(root, patient)
        }, sort_keys=True, indent=2))
        print("FAIL independent native clinical expectations; see value-free field-path proof")
        return 1
    with tempfile.TemporaryDirectory(prefix="cds-independent-oracle-", dir=args.proof.parent) as work:
        xml_path = Path(work) / "patient.xml"
        xml_path.write_bytes(xml_bytes)
        args.proof.write_text(json.dumps({"protocol": 1, "status": "RUNNING", "stage": "PINNED_SCHEMA"}))
        if not schema_valid(xml_path, args.schema):
            raise RuntimeError("Pinned OntarioMD schema validation failed")
        mutations = (
            ("c:Gender", "M"),
            ("c:DateOfBirth", "2000-01-03"),
            ("c:Names/d:LegalName/d:FirstName/d:Part", "Altered"),
            ("c:NoteAboutPatient", "Native café 😀 "),
            ("../c:FamilyHistory/c:Relationship", "Father"),
            ("../c:CareElements/c:Weight/d:Weight", "71"),
            ("../c:ClinicalNotes/c:MyClinicalNotesContent", "Edited native clinical note café 😀"),
            ("../c:FamilyHistory/c:ResidualInfo/d:DataElement[d:Name='CARLOS.History.Archived.v1']/d:Content", "false"),
            ("../c:Reports/c:SourceAuthorPhysician/c:AuthorFreeText", "Wrong author"),
            # The raw spelling of the narrative is schema valid but not the whitespace-safe carrier.
            ("../" + PERSONAL_NARRATIVE, "Native SocHistory narrative café 😀"),
            ("../c:LaboratoryResults[1]/c:Result/c:Value", "6.4"),
            ("../c:LaboratoryResults[3]/c:AccessionNumber", "ACC-2"),
            ("../c:LaboratoryResults[3]/c:TestResultsInformationReportedByTheLab", "Ordered test: Other panel"),
            ("../c:MedicationsAndTreatments[1]/c:Dosage", "0.5-2"),
            ("../c:MedicationsAndTreatments[1]/c:ResidualInfo/d:DataElement[d:Name='CARLOS.Medication.Archived.v1']/d:Content", "false"),
            # Numeric-only and wrong-unit quantities remain schema-valid. Both lose the
            # independently recorded dispensing fact and must fail the clinical check.
            ("../c:MedicationsAndTreatments[1]/c:Quantity", "30"),
            ("../c:MedicationsAndTreatments[2]/c:Quantity", "10 mL"),
            ("../c:MedicationsAndTreatments[1]/c:PrescriptionStatus", "Completed"),
            ("../c:MedicationsAndTreatments[3]/c:DrugIdentificationNumber", "00000001"),
            ("../c:MedicationsAndTreatments[3]/c:Strength/d:Amount", "10"),
            ("../c:NewCategory[c:CategoryName='CARLOS.NativePrescription.v1']/c:ResidualInfo/d:DataElement/d:Content", "{}"),
        )
        detected = 0
        for index, (path, replacement) in enumerate(mutations):
            args.proof.write_text(json.dumps({"protocol": 1, "status": "RUNNING",
                "stage": "SCHEMA_VALID_MUTATION", "mutationIndex": index + 1}))
            mutant = copy.deepcopy(root)
            target = (mutant.find("./c:PatientRecord/" + path[3:], NS) if path.startswith("../")
                      else mutant.find(BASE + path, NS))
            target.text = replacement
            mutant_path = Path(work) / ("mutant-" + str(index) + ".xml")
            XML.ElementTree(mutant).write(mutant_path, encoding="UTF-8", xml_declaration=True)
            if not schema_valid(mutant_path, args.schema):
                raise RuntimeError("Clinical mutant must remain schema valid")
            if clinically_equal(mutant, patient):
                raise RuntimeError("Independent oracle missed a schema-valid clinical mutation")
            detected += 1
    args.proof.write_text(json.dumps({
        "protocol": 1, "status": "PASSED", "independentExpectedFacts": len(expected(patient)) + len(history_expected()) + len(report_expected()) + sum(map(len, laboratory_expected())) + sum(map(len, medication_expected())),
        "schemaValidClinicalMutantsDetected": detected, "zipMembers": len(names), "patientXmlMembers": 1,
        "pinnedSchemaValid": True, "plaintextZipSha256": hashlib.sha256(args.archive.read_bytes()).hexdigest(),
        "patientXmlSha256": hashlib.sha256(xml_bytes).hexdigest()
    }, sort_keys=True, indent=2))
    print("PASS independent native clinical oracle:", len(expected(patient)) + len(history_expected()) + len(report_expected()) + sum(map(len, laboratory_expected())) + sum(map(len, medication_expected())), "facts and", detected, "schema-valid mutants")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", type=Path, required=True)
    parser.add_argument("--fixture", type=Path, required=True)
    parser.add_argument("--proof", type=Path, required=True)
    parser.add_argument("--schema", type=Path, required=True)
    args = parser.parse_args()
    args.proof.write_text(json.dumps({"protocol": 1, "status": "RUNNING", "stage": "ARCHIVE_CONTRACT"}))
    try:
        return qualify(args)
    except Exception:
        # The phase and fixed failure code are public. Exception messages, paths,
        # XML, patient values and source-provided names stay out of the receipt.
        proof = json.loads(args.proof.read_text())
        proof.update(status="FAILED", reason="ORACLE_EXECUTION_FAILED")
        args.proof.write_text(json.dumps(proof, sort_keys=True, indent=2))
        print("FAIL independent native oracle; see value-free phase proof")
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
