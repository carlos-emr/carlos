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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.phone.adapter.CdsPhoneComposer;

import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsPhoneChangeDto;

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException;

import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportCommand;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsClinicalDiagnosticDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsDemographicNativeDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsDemographicNativeDto.Address;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsDemographicNativeDto.Phone;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsFieldDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsIdentityDecisionDto.Outcome;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsPatientIdentityDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsInputException;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsPaths;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** Native demographics use only unambiguous full scalar projections prepared outside the clinical transaction. */
@Service
public class CdsDemographicPersister {
    private PhoneOriginalDao originals;

    @org.springframework.beans.factory.annotation.Autowired
    void usePhoneOriginals(PhoneOriginalDao dao) {
        this.originals = dao;
    }

    private final CdsFieldParser fields;
    private final CdsPatientIdentityResolver identity;
    private final CdsProviderResolver providers;
    private final CdsNativePreparationService preparation;
    private final CdsDemographicDetailsService details;
    private final CdsDemographicRelationsService relations;

    private final DemographicDao demographics;
    private final DemographicCustDao custom;
    private final DemographicExtDao extensions;
    private final AdmissionDao admissions;

    public CdsDemographicPersister(
            CdsFieldParser fields,
            CdsPatientIdentityResolver identity,
            CdsProviderResolver providers,
            CdsNativePreparationService preparation,
            CdsDemographicDetailsService details,
            CdsDemographicRelationsService relations,
            DemographicDao demographics,
            DemographicCustDao custom,
            DemographicExtDao extensions,
            AdmissionDao admissions) {
        this.fields = fields;
        this.identity = identity;
        this.providers = providers;
        this.preparation = preparation;
        this.details = details;
        this.relations = relations;
        this.demographics = Objects.requireNonNull(demographics);
        this.custom = Objects.requireNonNull(custom);
        this.extensions = Objects.requireNonNull(extensions);
        this.admissions = Objects.requireNonNull(admissions);
    }

    public void validate(CdsRecordDto record, CdsImportCommand command) throws IOException {
        var source = identity.source(record, command);
        // A CARLOS sender writes a missing or blank name as an empty Part and carries the stored
        // name, which the import restores.
        var carried = new CdsDemographicCarriedValuesResolver(fields).identity(record);
        if (source.firstName() == null && !carried.containsKey("first_name")
                || source.lastName() == null && !carried.containsKey("last_name")
                || source.gender() == null
                || source.birthDate() == null)
            throw new CdsImportException("DEMOGRAPHIC_REQUIRED_VALUE_MISSING");
        details.validate(record, command);
        relations.prepare(record, command);
    }

    public void prepare(
            String run, long epoch, String unit, CdsRecordDto record, CdsImportCommand command)
            throws IOException {
        var source = identity.source(record, command);
        Map<String, CdsClinicalDiagnosticDto> warnings = new LinkedHashMap<>();
        Consumer<CdsClinicalDiagnosticDto> notice =
                n -> warnings.putIfAbsent(n.code() + "/" + n.field(), n);
        Map<String, String> scalars = new LinkedHashMap<>();
        Map<String, Integer> scalarLimits =
                Map.of(
                        "HealthCard/Version",
                        3,
                        "ChartNumber",
                        Demographic.CHART_NO_MAX_LENGTH,
                        "Email",
                        Demographic.EMAIL_MAX_LENGTH,
                        "Names/NamePrefix",
                        20,
                        "PreferredOfficialLanguage",
                        3,
                        "SIN",
                        Demographic.SIN_MAX_LENGTH,
                        "PrimaryPhysician/Name/FirstName",
                        250,
                        "PrimaryPhysician/Name/LastName",
                        250,
                        "PrimaryPhysician/OHIPPhysicianId",
                        20,
                        "PrimaryPhysician/PrimaryPhysicianCPSO",
                        20);
        java.util.Set<String> seenScalars = new java.util.HashSet<>();
        Candidate<Address> mailing = new Candidate<>(), residential = new Candidate<>();
        Candidate<Phone> home = new Candidate<>(),
                work = new Candidate<>(),
                cell = new Candidate<>();
        Projection[] current = {null};
        MiddleNames middleNames = new MiddleNames();
        try {
            fields.forEachField(
                    record,
                    field -> {
                        String path = field.path();
                        try {
                            middleNames.accept(record, field);
                        } catch (IOException failure) {
                            throw new UncheckedIOException(failure);
                        }
                        if (known(field)) {
                            String scalarPath = path.replaceAll("\\[[0-9]+\\]", "");
                            Integer maximum = scalarLimits.get(scalarPath);
                            if (maximum != null && seenScalars.add(scalarPath)) {
                                try {
                                    String value = fields.readLogicalText(record, field, maximum);
                                    if (value != null) scalars.put(scalarPath, value);
                                } catch (CdsInputException capacity) {
                                    if (!"CDS_TARGET_TEXT_CAPACITY_EXCEEDED"
                                            .equals(capacity.code()))
                                        throw new UncheckedIOException(capacity);
                                    notice.accept(
                                            new CdsClinicalDiagnosticDto(
                                                    "CDS_NATIVE_SCALAR_SOURCE_ONLY", scalarPath));
                                } catch (IOException failure) {
                                    throw new UncheckedIOException(failure);
                                }
                            }
                        }
                        boolean address = path.startsWith("Address[");
                        boolean phone = path.startsWith("PhoneNumber[");
                        if (!known(field) || (!address && !phone)) return;
                        String group = path.substring(0, path.indexOf(']') + 1);
                        try {
                            if (current[0] == null || !group.equals(current[0].group)) {
                                if (current[0] != null)
                                    finish(
                                            current[0],
                                            mailing,
                                            residential,
                                            home,
                                            work,
                                            cell,
                                            notice);
                                current[0] = new Projection(group, address);
                            }
                            current[0].accept(record, field, notice);
                        } catch (IOException failure) {
                            throw new UncheckedIOException(failure);
                        }
                    });
            if (current[0] != null)
                finish(current[0], mailing, residential, home, work, cell, notice);
            String middle = middleNames.value(notice);
            if (middle != null) scalars.put(CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR, middle);
        } catch (UncheckedIOException failure) {
            throw failure.getCause();
        }
        String first = scalars.get("PrimaryPhysician/Name/FirstName"),
                last = scalars.get("PrimaryPhysician/Name/LastName");
        var provider =
                providers.resolve(
                        scalars.get("PrimaryPhysician/OHIPPhysicianId"),
                        scalars.get("PrimaryPhysician/PrimaryPhysicianCPSO"),
                        first,
                        last,
                        command.matchProviderNames());
        if (!provider.matched()
                && provider.outcome()
                        != io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsProviderMatchDto
                                .Outcome.SOURCE_IDENTITY_ABSENT) {
            notice.accept(
                    new CdsClinicalDiagnosticDto(
                            "CDS_PRIMARY_PROVIDER_" + provider.outcome(), "PrimaryPhysician"));
        }
        var detail = details.prepare(record, command);
        var related = relations.prepare(record, command);
        detail.diagnostics().forEach(notice);
        related.diagnostics().forEach(notice);
        // The phone rows this chart gets from its elements; a carried row of the same key is not
        // restored (CARLOS keeps one row per key).
        var phoneKeys = new java.util.HashSet<String>();
        if (home.value() != null && present(home.value().extension())) phoneKeys.add("hPhoneExt");
        if (work.value() != null && present(work.value().extension())) phoneKeys.add("wPhoneExt");
        if (cell.value() != null && present(cell.value().number())) phoneKeys.add("demo_cell");
        var carrier = new CdsDemographicCarriedValuesResolver(fields);
        var restored =
                carrier.resolve(
                        record,
                        scalars.get(CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR),
                        phoneKeys,
                        detail.roster() != null && "RO".equals(detail.roster().status()),
                        notice);
        var columns = new java.util.TreeMap<>(restored.columns());
        // The enrolled provider of a restored roster state: the sender's number is its own, so
        // the provider is matched from the public columns carried with it, as EnrolledToPhysician
        // is, or none is stored.
        if (restored.enrolledProvider() != null) {
            String local = local(restored.enrolledProvider(), command);
            if (local != null) columns.put("roster_enrolled_to", local);
            else
                notice.accept(
                        new CdsClinicalDiagnosticDto(
                                CdsDemographicCarriedValuesResolver.NOT_RESTORED, "Enrolment"));
        }
        var careTeam = careTeam(record, command, notice);
        var dto =
                prepared(
                        source, scalars, mailing, residential, home, work, cell, provider, detail,
                        related, warnings, columns, restored.properties(), careTeam);
        try {
            preparation.store(run, epoch, unit, record.effectiveSha256(), command, dto);
        } catch (CdsImportException capacity) {
            if (!"NATIVE_PREPARATION_CAPACITY_EXCEEDED".equals(capacity.getCode())
                    || restored.properties().isEmpty()) throw capacity;
            // The sealed preparation holds what its MEDIUMTEXT column admits: rows that do not fit
            // with the chart stay in the import's retained source record, reported.
            notice.accept(
                    new CdsClinicalDiagnosticDto(
                            CdsDemographicCarriedValuesResolver.NOT_RESTORED, "NewCategory"));
            dto =
                    prepared(
                            source, scalars, mailing, residential, home, work, cell, provider,
                            detail, related, warnings, columns, List.of(), careTeam);
            preparation.store(run, epoch, unit, record.effectiveSha256(), command, dto);
        }
    }

    /**
     * The local provider the public columns of a sender's provider name, matched as the
     * importer matches a provider element (its OHIP number, its CPSO number, or with the run's
     * consent its exact name), or null when none is matched uniquely. The sender's own provider
     * number is never used: it is local to the sending installation.
     */
    private String local(Map<String, String> provider, CdsImportCommand command) {
        if (provider.isEmpty()) return null;
        String cpso =
                "CPSO".equals(provider.get("practitionerNoType"))
                        ? provider.get("practitionerNo")
                        : null;
        var match =
                providers.resolve(
                        provider.get("ohip_no"),
                        cpso,
                        provider.get("first_name"),
                        provider.get("last_name"),
                        command.matchProviderNames());
        String local = match.localProviderNo();
        return match.matched() && local.length() <= 6 ? local : null;
    }

    /**
     * The care team (nurse, resident, midwife) the sender's native demographic record names, by
     * {@code demographiccust} column, each matched to a local provider from the public columns
     * carried with it ({@link #local}). A member that is not matched, or a record whose care team
     * cannot be read, is reported and stays in the import's retained record.
     */
    private Map<String, String> careTeam(
            CdsRecordDto record, CdsImportCommand command, Consumer<CdsClinicalDiagnosticDto> notice)
            throws IOException {
        var members = new CdsDemographicResidualReader(fields).careTeam(record);
        if (members == null) {
            notice.accept(
                    new CdsClinicalDiagnosticDto(
                            CdsDemographicCarriedValuesResolver.NOT_RESTORED, "NewCategory"));
            return Map.of();
        }
        var result = new java.util.TreeMap<String, String>();
        for (var member : members) {
            String local =
                    member.provider() == null
                                    || !CdsDemographicNativeDto.CARE_TEAM.contains(member.column())
                                    || result.containsKey(member.column())
                            ? null
                            : local(member.provider(), command);
            if (local == null)
                notice.accept(
                        new CdsClinicalDiagnosticDto(
                                CdsDemographicCarriedValuesResolver.NOT_RESTORED, "NewCategory"));
            else result.put(member.column(), local);
        }
        if (!result.isEmpty())
            notice.accept(
                    new CdsClinicalDiagnosticDto(
                            CdsDemographicCarriedValuesResolver.RESTORED, "Demographics"));
        return result;
    }

    private static CdsDemographicNativeDto prepared(
            CdsPatientIdentityDto source,
            Map<String, String> scalars,
            Candidate<Address> mailing,
            Candidate<Address> residential,
            Candidate<Phone> home,
            Candidate<Phone> work,
            Candidate<Phone> cell,
            io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsProviderMatchDto provider,
            io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsDemographicDetailsDto detail,
            io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsDemographicRelationsDto related,
            Map<String, CdsClinicalDiagnosticDto> warnings,
            Map<String, String> carried,
            List<CdsDemographicNativeDto.Property> properties,
            Map<String, String> careTeam) {
        var changes = new java.util.ArrayList<CdsPhoneChangeDto>();
        var extras = new java.util.ArrayList<>(properties);
        Phone mobile = cell.value();
        if (mobile != null) {
            for (var property : properties) {
                if ("demo_cell".equals(property.key())) {
                    // The carrier resolver verified this row against the wire number.
                    mobile = new Phone(property.value(), null);
                    extras.remove(property);
                    break;
                }
            }
        }
        var slots = List.of(home, work, cell);
        int marks = (int) slots.stream().filter(slot -> !slot.conflict && slot.projection != null
                && slot.projection.marked()).count();
        String oldNote = extras.stream().filter(row -> "phoneComment".equals(row.key()))
                .map(CdsDemographicNativeDto.Property::value).filter(Objects::nonNull).findFirst().orElse(null);
        String note = oldNote;
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            var projected = slot.projection;
            if (slot.conflict || projected == null) continue;
            String label = List.of("Home", "Work", "Cell").get(i);
            String column = List.of("phone", "phone2", "demo_cell").get(i);
            projected.record(column, slot.path, marks > 1, changes,
                    diagnostic -> warnings.putIfAbsent(diagnostic.code() + "/" + diagnostic.field(), diagnostic));
            if (projected.moved() != null || projected.fix() != null)
                note = CdsPhoneProjection.append(note, label + " phone as received", projected.original());
            if (marks == 1 && projected.marked()) {
                extras.removeIf(row -> "phone_preference".equals(row.key()));
                extras.add(new CdsDemographicNativeDto.Property("phone_preference",
                        label.toLowerCase(java.util.Locale.ROOT), false));
            }
            if (slot == cell && projected.number() == null && projected.moved() != null) {
                extras.removeIf(row -> "demo_cell".equals(row.key()));
                extras.add(new CdsDemographicNativeDto.Property("demo_cell", "", false));
            }
        }
        if (marks > 1) extras.removeIf(row -> "phone_preference".equals(row.key()));
        if (!Objects.equals(oldNote, note)) {
            extras.removeIf(row -> "phoneComment".equals(row.key()));
            extras.add(new CdsDemographicNativeDto.Property("phoneComment", note, false));
            CdsPhoneProjection.noteChange(changes, "phoneComment", oldNote, note);
        }
        return new CdsDemographicNativeDto(
                source.sourceId(),
                // An empty name Part a CARLOS sender carries; the exact name is restored on write.
                source.firstName() == null && carried.containsKey("first_name")
                        ? ""
                        : source.firstName(),
                source.lastName() == null && carried.containsKey("last_name")
                        ? ""
                        : source.lastName(),
                source.birthDate().toString(),
                source.healthNumber(),
                source.issuer(),
                source.gender(),
                source.status(),
                scalars,
                mailing.value(),
                residential.value(),
                home.value(),
                work.value(),
                mobile,
                provider.localProviderNo(),
                detail,
                related,
                List.copyOf(warnings.values()),
                carried,
                extras,
                careTeam,
                changes);
    }

    private static boolean present(String value) {
        return value != null && !value.isEmpty();
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Map<String, String> write(
            String run,
            long epoch,
            String unit,
            CdsRecordDto record,
            CdsImportCommand command,
            Consumer<CdsClinicalDiagnosticDto> notices)
            throws IOException {
        var dto =
                preparation.load(
                        run,
                        epoch,
                        unit,
                        record.effectiveSha256(),
                        command,
                        CdsDemographicNativeDto.class);
        dto.diagnostics().forEach(notices);
        var source =
                new CdsPatientIdentityDto(
                        dto.sourceId(),
                        dto.firstName(),
                        dto.lastName(),
                        LocalDate.parse(dto.birthDate()),
                        dto.healthNumber(),
                        dto.issuer(),
                        dto.gender(),
                        dto.status());
        var decision = identity.resolve(source, command);
        if (decision.outcome() == Outcome.UNIQUE_ELIGIBLE) {
            notices.accept(
                    new CdsClinicalDiagnosticDto(
                            "CDS_EXISTING_DEMOGRAPHIC_RETAINED", "Demographics"));
            return Map.of("demographic", decision.targetDemographicNo().toString());
        }
        if (decision.outcome() != Outcome.NO_MATCH)
            throw new CdsImportException("IDENTITY_" + decision.outcome());
        Demographic patient = new Demographic();
        // Hibernate binds this field directly; the nullable getter fallback does not apply.
        // Empty represents an absent preference without inventing an alternate clinical name.
        patient.setPrefName("");
        patient.setFirstName(dto.firstName());
        patient.setLastName(dto.lastName());
        patient.setMiddleNames(dto.scalars().get(CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR));
        LocalDate birth = LocalDate.parse(dto.birthDate());
        patient.setYearOfBirth(String.format(java.util.Locale.ROOT, "%04d", birth.getYear()));
        patient.setMonthOfBirth(
                String.format(java.util.Locale.ROOT, "%02d", birth.getMonthValue()));
        patient.setDateOfBirth(String.format(java.util.Locale.ROOT, "%02d", birth.getDayOfMonth()));
        patient.setHin(dto.healthNumber() == null ? "" : dto.healthNumber());
        patient.setHcType(dto.issuer() == null ? "" : dto.issuer());
        patient.setSex(dto.gender());
        patient.setPatientStatus(dto.status() == null ? "" : dto.status());
        patient.setProviderNo(dto.primaryProvider() == null ? "" : dto.primaryProvider());
        patient.setDateJoined(new Date());
        patient.setLastUpdateDate(new Date());
        patient.setLastUpdateUser(command.providerNo());
        patient.setVer(dto.scalars().get("HealthCard/Version"));
        patient.setChartNo(dto.scalars().getOrDefault("ChartNumber", ""));
        patient.setEmail(dto.scalars().get("Email"));
        patient.setTitle(dto.scalars().get("Names/NamePrefix"));
        patient.setSin(dto.scalars().get("SIN"));
        String language = dto.scalars().get("PreferredOfficialLanguage");
        patient.setOfficialLanguage(
                "ENG".equals(language) ? "English" : "FRE".equals(language) ? "French" : language);
        patient.setSpokenLanguage(dto.details().spokenLanguage());
        patient.setPatientStatusDate(nativeDate(dto.details().statusDate()));
        patient.setHcRenewDate(nativeDate(dto.details().healthCardExpiry()));
        var roster = dto.details().roster();
        if (roster != null) {
            patient.setRosterStatus(roster.status());
            patient.setRosterDate(nativeDate(roster.date()));
            patient.setRosterTerminationDate(nativeDate(roster.terminationDate()));
            patient.setRosterTerminationReason(roster.terminationReason());
            patient.setRosterEnrolledTo(roster.enrolledProvider());
        }
        applyAddress(patient, dto.mailing(), false);
        applyAddress(patient, dto.residential(), true);
        if (dto.home() != null) patient.setPhone(dto.home().number());
        if (dto.work() != null) patient.setPhone2(dto.work().number());
        // The exact stored values a CARLOS sender carries for elements it could not write
        // exactly, proven when the preparation was made (CdsDemographicCarriedValuesResolver).
        dto.carried().forEach((column, value) -> restore(patient, column, value));
        demographics.persistImportedDemographic(patient);
        Map<String, String> result = new LinkedHashMap<>();
        result.put("demographic", patient.getDemographicNo().toString());
        if (dto.details().patientNote() != null || !dto.careTeam().isEmpty()) {
            var patientCustom = new DemographicCust();
            patientCustom.setId(patient.getDemographicNo());
            if (dto.details().patientNote() != null)
                patientCustom.setNotes(
                        DemographicCust.wrapPatientNotes(dto.details().patientNote()));
            // The care team a CARLOS sender carries, matched to local providers when prepared.
            patientCustom.setNurse(dto.careTeam().get("cust1"));
            patientCustom.setResident(dto.careTeam().get("cust2"));
            patientCustom.setMidwife(dto.careTeam().get("cust4"));
            custom.persist(patientCustom);
            custom.flush();
            result.put("demographiccust", patient.getDemographicNo().toString());
        }
        if (dto.relations().familyPhysician() != null
                || dto.relations().referringPhysician() != null
                || dto.relations().preferredPharmacy() != null)
            result.putAll(
                    relations.write(
                            patient.getDemographicNo(), command.providerNo(), dto.relations()));
        if (dto.home() != null && PhoneColumn.number(dto.carried().get("phone")).extension().isEmpty())
            extension(patient, command, "hPhoneExt", dto.home().extension(), result);
        if (dto.work() != null && PhoneColumn.number(dto.carried().get("phone2")).extension().isEmpty())
            extension(patient, command, "wPhoneExt", dto.work().extension(), result);
        Map<String, String> propertyIds = new LinkedHashMap<>();
        if (dto.cell() != null) {
            String cellId = extension(patient, command, "demo_cell", dto.cell().number(), result);
            if (cellId != null) propertyIds.put("demo_cell", cellId);
            if (dto.cell().extension() != null)
                notices.accept(
                        new CdsClinicalDiagnosticDto(
                                "CDS_CELL_EXTENSION_SOURCE_ONLY", "PhoneNumber"));
        }
        // The sender's demographicExt rows: properties, hidden rows and rows without a key.
        for (var property : dto.properties()) {
            DemographicExt row = new DemographicExt();
            row.setDemographicNo(patient.getDemographicNo());
            row.setProviderNo(command.providerNo());
            row.setKey(property.key());
            row.setValue(property.value());
            row.setHidden(property.hidden());
            extensions.persist(row);
            extensions.flush();
            Integer nativeId = row.getId();
            if (nativeId == null || nativeId < 1)
                throw new CdsImportException("DEMOGRAPHIC_EXTENSION_NATIVE_ID_MISSING");
            result.put("demographicExt#" + result.size(), Integer.toString(nativeId));
            propertyIds.put(row.getKey(), Integer.toString(nativeId));
        }
        CdsPhoneProjection.archive(originals, dto.phoneChanges(), "demographic", result.get("demographic"), propertyIds);
        if (command.programId() != null) {
            Admission admission = new Admission();
            admission.setClientId(patient.getDemographicNo());
            admission.setProgramId(command.programId());
            admission.setProviderNo(command.providerNo());
            admission.setAdmissionStatus(Admission.STATUS_CURRENT);
            admission.setAdmissionDate(new Date());
            admissions.persist(admission);
            admissions.flush();
            result.put("admission", admission.getId().toString());
        }
        return result;
    }

    /** Stores one carried column exactly (see {@link CdsDemographicCarriedValuesResolver#COLUMNS}). */
    static void restore(Demographic patient, String column, String value) {
        switch (column) {
            case "first_name" -> patient.setFirstName(value);
            case "last_name" -> patient.setLastName(value);
            case "middleNames" -> patient.setMiddleNames(value);
            case "title" -> patient.setTitle(value);
            case "year_of_birth" -> patient.setYearOfBirth(value);
            case "month_of_birth" -> patient.setMonthOfBirth(value);
            case "date_of_birth" -> patient.setDateOfBirth(value);
            case "sex" -> patient.setSex(value);
            case "patient_status" -> patient.setPatientStatus(value);
            case "patient_status_date" -> patient.setPatientStatusDate(nativeDate(value));
            case "hin" -> patient.setHin(value);
            case "ver" -> patient.setVer(value);
            case "hc_renew_date" -> patient.setHcRenewDate(nativeDate(value));
            case "hc_type" -> patient.setHcType(value);
            case "phone" -> patient.setPhone(value);
            case "phone2" -> patient.setPhone2(value);
            case "chart_no" -> patient.setChartNo(value);
            case "email" -> patient.setEmail(value);
            case "sin" -> patient.setSin(value);
            case "official_lang" -> patient.setOfficialLanguage(value);
            case "spoken_lang" -> patient.setSpokenLanguage(value);
            case "address" -> patient.setAddress(value);
            case "city" -> patient.setCity(value);
            case "province" -> patient.setProvince(value);
            case "postal" -> patient.setPostal(value);
            case "residentialAddress" -> patient.setResidentialAddress(value);
            case "residentialCity" -> patient.setResidentialCity(value);
            case "residentialProvince" -> patient.setResidentialProvince(value);
            case "residentialPostal" -> patient.setResidentialPostal(value);
            // Columns no Demographics element states (CdsDemographicCarriedValuesResolver
            // .NATIVE_ONLY): Date Joined is the sender's date (owner decision), not the import's.
            case "alias" -> patient.setAlias(value);
            case "pref_name" -> patient.setPrefName(value);
            case "pronoun" -> patient.setPronoun(value);
            case "gender" -> patient.setGender(value);
            case "anonymous" -> patient.setAnonymous(value);
            case "children" -> patient.setChildren(value);
            case "citizenship" -> patient.setCitizenship(value);
            case "consentToUseEmailForCare" ->
                    patient.setConsentToUseEmailForCare(value == null ? null : "1".equals(value));
            case "country_of_origin" -> patient.setCountryOfOrigin(value);
            case "date_joined" -> patient.setDateJoined(nativeDate(value));
            case "eff_date" -> patient.setEffDate(nativeDate(value));
            case "end_date" -> patient.setEndDate(nativeDate(value));
            case "family_doctor" -> patient.setFamilyDoctor(value);
            case "newsletter" -> patient.setNewsletter(value);
            case "pcn_indicator" -> patient.setPcnIndicator(value);
            case "previousAddress" -> patient.setPreviousAddress(value);
            case "sourceOfIncome" -> patient.setSourceOfIncome(value);
            // The sender's current roster state, restored whole over the EnrolmentHistory
            // projection; the enrolled provider is the local one matched when prepared.
            case "roster_status" -> patient.setRosterStatus(value);
            case "roster_date" -> patient.setRosterDate(nativeDate(value));
            case "roster_termination_date" -> patient.setRosterTerminationDate(nativeDate(value));
            case "roster_termination_reason" -> patient.setRosterTerminationReason(value);
            case "roster_enrolled_to" -> patient.setRosterEnrolledTo(value);
            default -> throw new CdsImportException("DEMOGRAPHIC_CARRIED_COLUMN_INVALID");
        }
    }

    private static java.sql.Date nativeDate(String value) {
        return value == null ? null : io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsTemporalDto.dateStorageAnchor(LocalDate.parse(value));
    }

    private String extension(
            Demographic patient,
            CdsImportCommand command,
            String key,
            String value,
            Map<String, String> references) {
        if (value == null || value.isEmpty()) return null;
        DemographicExt row = new DemographicExt();
        row.setDemographicNo(patient.getDemographicNo());
        row.setProviderNo(command.providerNo());
        row.setKey(key);
        row.setValue(value);
        row.setHidden(false);
        extensions.persist(row);
        extensions.flush();
        Integer nativeId=row.getId();
        if (nativeId==null || nativeId<1) throw new CdsImportException("DEMOGRAPHIC_EXTENSION_NATIVE_ID_MISSING");
        references.put("demographicExt#" + references.size(), Integer.toString(nativeId));
        return nativeId.toString();
    }

    private static void applyAddress(Demographic patient, Address address, boolean residential) {
        if (address == null) return;
        if (residential) {
            patient.setResidentialAddress(address.address());
            patient.setResidentialCity(address.city());
            patient.setResidentialProvince(address.province());
            patient.setResidentialPostal(address.postal());
        } else {
            patient.setAddress(address.address());
            patient.setCity(address.city());
            patient.setProvince(address.province());
            patient.setPostal(address.postal());
        }
    }

    private static boolean known(CdsFieldDto f) {
        return f.namespace().equals("cds")
                || f.namespace().equals("cds_dt")
                || f.kind().equals("ATTRIBUTE") && f.namespace().isEmpty();
    }

    /** One occurrence and at most 100 native code points; original parts remain in source fields. */
    private final class MiddleNames {
        private static final String PREFIX = "Names[1]/LegalName[1]/OtherName[";
        private String group;
        private String part;
        private String type;
        private boolean partSeen;
        private boolean typeSeen;
        private boolean occurrenceInvalid;
        private boolean sourceOnly;
        private boolean joined;
        private int codePoints;
        private final StringBuilder nativeValue = new StringBuilder();

        void accept(CdsRecordDto record, CdsFieldDto field) throws IOException {
            if (sourceOnly || !known(field) || !"TEXT".equals(field.kind())) return;
            String path = field.path();
            if (!path.startsWith(PREFIX)) return;
            int end = path.indexOf(']', PREFIX.length());
            if (end < 0) return;
            String nextGroup = path.substring(0, end + 1);
            String leaf = path.substring(end + 1);
            if (!"/Part[1]".equals(leaf) && !"/PartType[1]".equals(leaf)) return;
            if (!nextGroup.equals(group)) {
                finishOccurrence();
                if (sourceOnly) return;
                group = nextGroup;
                part = null;
                type = null;
                partSeen = false;
                typeSeen = false;
                occurrenceInvalid = false;
            }
            try {
                if ("/Part[1]".equals(leaf)) {
                    occurrenceInvalid |= partSeen;
                    partSeen = true;
                    // personNamePart derives from xs:token: use the actual schema whitespace facet.
                    part = fields.readLogicalText(record, field, 50);
                } else {
                    occurrenceInvalid |= typeSeen;
                    typeSeen = true;
                    type = fields.readLogicalText(record, field, 4);
                }
            } catch (CdsInputException capacity) {
                if (!"CDS_TARGET_TEXT_CAPACITY_EXCEEDED".equals(capacity.code())) throw capacity;
                occurrenceInvalid = true;
            }
        }

        private void finishOccurrence() {
            if (group == null || sourceOnly) return;
            if ("FAMC".equals(type)) return;
            if (occurrenceInvalid || !"GIV".equals(type) || part == null || part.isEmpty()) {
                sourceOnly = true;
                nativeValue.setLength(0);
                return;
            }
            int separator = nativeValue.isEmpty() ? 0 : 1;
            int count = part.codePointCount(0, part.length());
            if (codePoints + separator + count > Demographic.MIDDLE_NAMES_MAX_LENGTH) {
                sourceOnly = true;
                nativeValue.setLength(0);
                return;
            }
            if (separator != 0) {
                nativeValue.append(' ');
                joined = true;
            }
            nativeValue.append(part);
            codePoints += separator + count;
        }

        String value(Consumer<CdsClinicalDiagnosticDto> notice) {
            finishOccurrence();
            if (sourceOnly) {
                notice.accept(new CdsClinicalDiagnosticDto(
                        "CDS_MIDDLE_NAMES_SOURCE_ONLY", "Names/LegalName/OtherName"));
                return null;
            }
            if (joined) notice.accept(new CdsClinicalDiagnosticDto(
                    "CDS_MIDDLE_NAMES_JOINED_IN_SOURCE_ORDER", "Names/LegalName/OtherName"));
            return nativeValue.isEmpty() ? null : nativeValue.toString();
        }
    }

    private static <T> void offer(
            Candidate<T> target,
            T value,
            String digest,
            String path,
            Consumer<CdsClinicalDiagnosticDto> notice) {
        target.offer(value, digest);
        if (target.repeated)
            notice.accept(
                    new CdsClinicalDiagnosticDto(
                            target.conflict
                                    ? "CDS_REPEATED_NATIVE_VALUE_AMBIGUOUS"
                                    : "CDS_REPEATED_IDENTICAL_NATIVE_VALUE",
                            path));
    }

    /**
     * The number as the native phone column can hold it, or null with a source-only notice when it
     * is longer than {@link Demographic#PHONE_MAX_LENGTH}. The schema caps phoneNumber at 25
     * characters and combined components are shorter, so a valid document never reaches the
     * notice; the check keeps an overlong value out of the column if either limit changes.
     */
    static String nativePhoneNumber(String number, Consumer<CdsClinicalDiagnosticDto> notice) {
        if (number != null
                && number.codePointCount(0, number.length()) > Demographic.PHONE_MAX_LENGTH) {
            notice.accept(new CdsClinicalDiagnosticDto("CDS_PHONE_NUMBER_SOURCE_ONLY", "PhoneNumber"));
            return null;
        }
        return number;
    }

    private void finish(
            Projection p,
            Candidate<Address> mailing,
            Candidate<Address> residential,
            Candidate<Phone> home,
            Candidate<Phone> work,
            Candidate<Phone> cell,
            Consumer<CdsClinicalDiagnosticDto> notice) {
        String digest = CdsPaths.hex(p.digest.digest());
        if (p.address) {
            String street = p.values.get("Formatted");
            if (street == null)
                street =
                        java.util.stream.Stream.of(
                                        "Structured/Line1", "Structured/Line2", "Structured/Line3")
                                .map(p.values::get)
                                .filter(Objects::nonNull)
                                .collect(java.util.stream.Collectors.joining("\n"));
            if (street.isEmpty()) street = null;
            if (street != null
                    && street.codePointCount(0, street.length()) > Demographic.ADDRESS_MAX_LENGTH) {
                notice.accept(
                        new CdsClinicalDiagnosticDto("CDS_ADDRESS_STREET_SOURCE_ONLY", "Address"));
                street = null;
            }
            String sourceProvince = p.values.get("Structured/CountrySubdivisionCode");
            String normalizedProvince = CdsPatientIdentityResolver.normalizedIssuer(sourceProvince);
            if (!Objects.equals(sourceProvince, normalizedProvince))
                notice.accept(
                        new CdsClinicalDiagnosticDto(
                                "CDS_CANADIAN_PROVINCE_NORMALIZED", "Address"));
            String postal = p.values.get("Structured/PostalZipCode/PostalCode");
            if (postal == null) postal = p.values.get("Structured/PostalZipCode/ZipCode");
            Address value =
                    new Address(
                            street, p.values.get("Structured/City"), normalizedProvince, postal);
            if ("M".equals(p.kind)) offer(mailing, value, digest, "Address", notice);
            else if ("R".equals(p.kind)) offer(residential, value, digest, "Address", notice);
            else
                notice.accept(
                        new CdsClinicalDiagnosticDto("CDS_ADDRESS_TYPE_SOURCE_ONLY", "Address"));
        } else {
            var target = switch (p.kind == null ? "" : p.kind) {
                case "R" -> home;
                case "W" -> work;
                case "C" -> cell;
                default -> null;
            };
            if (target == null) {
                notice.accept(new CdsClinicalDiagnosticDto("CDS_PHONE_TYPE_SOURCE_ONLY", p.group));
                return;
            }
            Address address = residential.value() == null ? mailing.value() : residential.value();
            String region = address == null ? null : address.province();
            if (region == null || !region.matches("[A-Z]{2}-.+")) region = null;
            else region = region.substring(0, 2);
            var projection = p.numberComponentUnavailable ? null :
                    CdsPhoneProjection.read(p.values, PhoneFieldKind.PATIENT_PHONE, target != cell, region);
            if (!p.values.containsKey("phoneNumber")) {
                notice.accept(new CdsClinicalDiagnosticDto(
                        projection == null || projection.number() == null
                                ? "CDS_PHONE_COMPONENTS_SOURCE_ONLY" : "CDS_PHONE_COMPONENTS_COMBINED",
                        "PhoneNumber"));
            }
            Phone value = projection == null || projection.number() == null ? null
                    : new Phone(projection.number(), projection.extension());
            if (target.digest == null) {
                target.projection = projection;
                target.path = p.group;
            }
            // An equivalent text/parts representation does not compete for the same slot.
            if (value != null && value.equals(target.value)) digest = target.digest;
            offer(target, value, digest, "PhoneNumber", notice);
        }
    }

    private static final class Candidate<T> {
        T value;
        CdsPhoneProjection projection;
        String path;
        String digest;
        boolean repeated, conflict;

        void offer(T next, String hash) {
            if (digest == null) {
                value = next;
                digest = hash;
            } else {
                repeated = true;
                if (!MessageDigest.isEqual(
                        digest.getBytes(StandardCharsets.US_ASCII),
                        hash.getBytes(StandardCharsets.US_ASCII))) {
                    conflict = true;
                    value = null;
                }
            }
        }

        T value() {
            return conflict ? null : value;
        }
    }

    private final class Projection {
        final String group;
        final boolean address;
        final Map<String, String> values = new LinkedHashMap<>();
        // A projection belongs to one prepare call and is consumed only by its synchronous field scan.
        @SuppressWarnings("java:S9428")
        final MessageDigest digest = CdsPaths.sha256();
        String kind;
        boolean numberComponentUnavailable;

        Projection(String group, boolean address) {
            this.group = group;
            this.address = address;
        }

        void accept(
                CdsRecordDto record, CdsFieldDto field, Consumer<CdsClinicalDiagnosticDto> notice)
                throws IOException {
            String relative = CdsFieldParser.unindexed(field.path().substring(group.length() + 1));
            if (relative.startsWith("@")) {
                kind = fields.readToken(record, field, 1);
                fingerprint(relative, field.namespace(), kind);
                return;
            }
            int maximum =
                    switch (relative) {
                        case "Formatted" -> Demographic.ADDRESS_MAX_LENGTH;
                        case "Structured/Line1", "Structured/Line2", "Structured/Line3" -> 50;
                        case "Structured/City" -> Demographic.CITY_MAX_LENGTH;
                        case "Structured/CountrySubdivisionCode" -> Demographic.PROVINCE_MAX_LENGTH;
                        case "Structured/PostalZipCode/PostalCode",
                                "Structured/PostalZipCode/ZipCode" ->
                                Demographic.POSTAL_MAX_LENGTH;
                        case "extension" -> CdsPhoneComposer.MAX_EXTENSION;
                        case "phoneNumber" -> CdsPhoneComposer.MAX_TEXT;
                        case "areaCode", "number", "exchange" -> CdsPhoneProjection.MAX_COMPONENT;
                        default -> 0;
                    };
            if (maximum == 0) {
                fingerprint(relative, field.namespace(), field.sha256() + record.effectiveSha256());
                return;
            }
            try {
                String logical = fields.readLogicalText(record, field, maximum);
                values.put(relative, logical);
                fingerprint(relative, field.namespace(), logical);
            } catch (CdsInputException capacity) {
                if (!capacity.code().equals("CDS_TARGET_TEXT_CAPACITY_EXCEEDED")) throw capacity;
                fingerprint(relative, field.namespace(), field.sha256() + record.effectiveSha256());
                if (!address
                        && java.util.Set.of("phoneNumber", "areaCode", "number", "exchange")
                                .contains(relative)) numberComponentUnavailable = true;
                notice.accept(
                        new CdsClinicalDiagnosticDto(
                                "CDS_NATIVE_SCALAR_SOURCE_ONLY",
                                address ? "Address" : "PhoneNumber"));
            }
        }

        private void fingerprint(String relative, String namespace, String logical) {
            String valueHash =
                    CdsPaths.hex(
                            CdsPaths.sha256().digest(logical.getBytes(StandardCharsets.UTF_8)));
            digest.update(
                    (relative + "|" + namespace + "|" + valueHash + "\n")
                            .getBytes(StandardCharsets.UTF_8));
        }
    }
}
