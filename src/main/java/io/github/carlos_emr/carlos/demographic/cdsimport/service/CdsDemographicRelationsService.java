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

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.adapter.CdsPhoneComposer;

import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsPhoneChangeDto;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException;

import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.DemographicPharmacy;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportCommand;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsClinicalDiagnosticDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsDemographicRelationsDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsDemographicRelationsDto.Person;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsDemographicRelationsDto.Pharmacy;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsInputException;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsHealthCardAuthority;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Set;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Prepares fixed source relations outside the unit and writes only new patient-scoped associations. */
@Service
public class CdsDemographicRelationsService {
    private PhoneOriginalDao originals;

    @org.springframework.beans.factory.annotation.Autowired
    void usePhoneOriginals(PhoneOriginalDao dao) {
        this.originals = dao;
    }

    private static final Map<String, Integer> SCALARS =
            Map.ofEntries(
                    Map.entry("FamilyPhysician/FirstName", 50),
                    Map.entry("FamilyPhysician/LastName", 50),
                    Map.entry("ReferredPhysician/FirstName", 50),
                    Map.entry("ReferredPhysician/LastName", 50),
                    Map.entry("PreferredPharmacy/Name", 255),
                    Map.entry("PreferredPharmacy/Address/Formatted", 255),
                    Map.entry("PreferredPharmacy/Address/Structured/Line1", 50),
                    Map.entry("PreferredPharmacy/Address/Structured/Line2", 50),
                    Map.entry("PreferredPharmacy/Address/Structured/Line3", 50),
                    Map.entry("PreferredPharmacy/Address/Structured/City", 60),
                    Map.entry("PreferredPharmacy/Address/Structured/CountrySubdivisionCode", 255),
                    Map.entry("PreferredPharmacy/Address/Structured/PostalZipCode/PostalCode", 20),
                    Map.entry("PreferredPharmacy/Address/Structured/PostalZipCode/ZipCode", 20),
                    Map.entry("PreferredPharmacy/PhoneNumber/phoneNumber", CdsPhoneComposer.MAX_TEXT),
                    Map.entry("PreferredPharmacy/PhoneNumber/areaCode", CdsPhoneProjection.MAX_COMPONENT),
                    Map.entry("PreferredPharmacy/PhoneNumber/exchange", CdsPhoneProjection.MAX_COMPONENT),
                    Map.entry("PreferredPharmacy/PhoneNumber/number", CdsPhoneProjection.MAX_COMPONENT),
                    Map.entry("PreferredPharmacy/PhoneNumber/extension", CdsPhoneComposer.MAX_EXTENSION),
                    Map.entry("PreferredPharmacy/FaxNumber/phoneNumber", CdsPhoneComposer.MAX_TEXT),
                    Map.entry("PreferredPharmacy/FaxNumber/areaCode", CdsPhoneProjection.MAX_COMPONENT),
                    Map.entry("PreferredPharmacy/FaxNumber/exchange", CdsPhoneProjection.MAX_COMPONENT),
                    Map.entry("PreferredPharmacy/FaxNumber/number", CdsPhoneProjection.MAX_COMPONENT),
                    Map.entry("PreferredPharmacy/FaxNumber/extension", CdsPhoneComposer.MAX_EXTENSION),
                    Map.entry("PreferredPharmacy/EmailAddress", 100));

    private record Projection(Map<String, String> values, Set<String> unavailable) {}

    private final CdsFieldParser fields;
    private final ProfessionalContactDao contacts;
    private final DemographicContactDao relations;
    private final PharmacyInfoDao pharmacies;
    private final DemographicPharmacyDao preferences;

    public CdsDemographicRelationsService(
            CdsFieldParser fields,
            ProfessionalContactDao contacts,
            DemographicContactDao relations,
            PharmacyInfoDao pharmacies,
            DemographicPharmacyDao preferences) {
        this.fields = fields;
        this.contacts = java.util.Objects.requireNonNull(contacts);
        this.relations = java.util.Objects.requireNonNull(relations);
        this.pharmacies = java.util.Objects.requireNonNull(pharmacies);
        this.preferences = java.util.Objects.requireNonNull(preferences);
    }

    public CdsDemographicRelationsDto prepare(CdsRecordDto record, CdsImportCommand command)
            throws IOException {
        if (!"Demographics".equals(record.section()))
            throw new IllegalArgumentException("Wrong demographic relation section");
        Map<String, CdsClinicalDiagnosticDto> notices = new LinkedHashMap<>();
        Projection projection = project(record, notices);
        Map<String, String> values = projection.values();
        Person family = person(values, "FamilyPhysician", notices),
                referring = person(values, "ReferredPhysician", notices);
        String scope = "PreferredPharmacy";
        String name = values.get(scope + "/Name");
        Pharmacy pharmacy = null;
        var changes = new ArrayList<CdsPhoneChangeDto>();
        var linesToAppend = new ArrayList<CdsPhoneProjection.Note>();
        if (name != null && !name.isBlank()) {
            String formatted = values.get(scope + "/Address/Formatted");
            List<String> lines = new ArrayList<>();
            for (String line : List.of("Line1", "Line2", "Line3")) {
                String value = values.get(scope + "/Address/Structured/" + line);
                if (value != null) lines.add(value);
            }
            String address =
                    formatted != null
                            ? formatted
                            : lines.isEmpty() ? null : String.join("\n", lines);
            String postal = values.get(scope + "/Address/Structured/PostalZipCode/PostalCode");
            if (postal == null)
                postal = values.get(scope + "/Address/Structured/PostalZipCode/ZipCode");
            String provincePath = scope + "/Address/Structured/CountrySubdivisionCode";
            String sourceProvince = values.get(provincePath);
            String province = CdsHealthCardAuthority.normalize(sourceProvince);
            if (!java.util.Objects.equals(sourceProvince, province)) {
                notice(notices, "CDS_CANADIAN_PROVINCE_NORMALIZED", provincePath);
            } else if (province != null && !CdsHealthCardAuthority.CANADIAN.contains(province)) {
                notice(notices, "CDS_CONTEXT_PHARMACY_PROVINCE_REQUIRES_REVIEW", provincePath);
            }
            pharmacy =
                    new Pharmacy(
                            name,
                            address,
                            values.get(scope + "/Address/Structured/City"),
                            province,
                            postal,
                            phone(projection, scope + "/PhoneNumber", "phone1", changes, linesToAppend, notices),
                            phone(projection, scope + "/FaxNumber", "fax", changes, linesToAppend, notices),
                            values.get(scope + "/EmailAddress"));
            notice(notices, "CDS_PHARMACY_CONSENT_NOT_ASSERTED", scope);
        } else if (name != null) notice(notices, "CDS_CONTEXT_PHARMACY_SOURCE_ONLY", scope);
        Map<String, String> carried =
                pharmacy == null ? Map.of() : carriedPharmacy(record, projection, notices);
        if (!linesToAppend.isEmpty()) {
            carried = new java.util.TreeMap<>(carried);
            String before = carried.get("notes");
            String notes = before;
            for (var line : linesToAppend) notes = line.appendTo(notes);
            carried.put("notes", notes);
            CdsPhoneProjection.noteChange(changes, "notes", before, notes);
        }
        return new CdsDemographicRelationsDto(
                family,
                referring,
                pharmacy,
                command.facilityId() == null ? 0 : command.facilityId(),
                List.copyOf(notices.values()),
                carried, changes);
    }

    /** Reported once when a carried preferred-pharmacy value was restored. */
    static final String PHARMACY_RESTORED = "CDS_PHARMACY_CARRIED_VALUES_RESTORED";

    /** Reported for a carried preferred-pharmacy value that does not prove itself or fit. */
    static final String PHARMACY_NOT_RESTORED = "CDS_PHARMACY_CARRIED_VALUE_NOT_RESTORED";

    /**
     * The exact stored values of the preferred pharmacy a CARLOS sender carries in its native
     * demographic record because PreferredPharmacy could not hold them exactly, each proven
     * against the element the sender wrote ({@code CdsExportPharmacyMapper}): a column with no
     * element (Phone 2, Notes, the service location, the status of a pharmacy deleted in Manage
     * Pharmacy) is restored as carried; one the sender left out (a free-text province, a line
     * longer than Line1) only when the element is absent; one written in another form only when
     * the element is that form of the carried value (a postal code without its display space,
     * the {@code xs:token} form of a line, city, phone or e-mail, a name with U+FFFD). The
     * preferred pharmacy's row is the related {@code pharmacyInfo} row that no carried link
     * names: the sender carries every other pharmacy with its link. Anything else is reported
     * and stays in the import's retained record.
     */
    private Map<String, String> carriedPharmacy(
            CdsRecordDto record,
            Projection projection,
            Map<String, CdsClinicalDiagnosticDto> notices)
            throws IOException {
        var rows =
                new CdsDemographicResidualReader(fields)
                        .relatedPharmacies(
                                record, CdsDemographicRelationsDto.PHARMACY_COLUMNS.keySet());
        String scope = "PreferredPharmacy";
        if (rows == null) {
            notice(notices, PHARMACY_NOT_RESTORED, scope);
            return Map.of();
        }
        var linked = new HashSet<String>();
        for (var row : rows)
            if (row.table().equals("demographicPharmacy")) linked.add(row.fields().get("pharmacyID"));
        CdsDemographicResidualReader.RelatedRow preferred = null;
        for (var row : rows) {
            if (!row.table().equals("pharmacyInfo") || linked.contains(row.id())) continue;
            if (preferred != null) {
                // Two pharmacies no carried link names: neither can be told for the element's.
                notice(notices, PHARMACY_NOT_RESTORED, scope);
                return Map.of();
            }
            preferred = row;
        }
        if (preferred == null) return Map.of();
        var values = projection.values();
        Map<String, String> restored = new java.util.TreeMap<>();
        for (var entry : preferred.fields().entrySet()) {
            String column = entry.getKey(), value = entry.getValue();
            if (!CdsDemographicRelationsDto.PHARMACY_COLUMNS.containsKey(column)) continue;
            boolean proven =
                    switch (column) {
                        case "name" ->
                                value != null
                                        && io.github.carlos_emr.carlos.demographic.cds.contract
                                                .CdsNativeExtensionContract.xmlElementText(value)
                                                .equals(values.get(scope + "/Name"));
                        case "address" ->
                                values.get(scope + "/Address/Formatted") == null
                                        && values.get(scope + "/Address/Structured/Line2") == null
                                        && values.get(scope + "/Address/Structured/Line3") == null
                                        && written(
                                                values.get(scope + "/Address/Structured/Line1"),
                                                value);
                        case "city" -> written(values.get(scope + "/Address/Structured/City"), value);
                        case "province" ->
                                values.get(scope + "/Address/Structured/CountrySubdivisionCode")
                                        == null;
                        case "postalCode" -> {
                            String element =
                                    values.get(scope + "/Address/Structured/PostalZipCode/PostalCode");
                            if (element == null)
                                element =
                                        values.get(
                                                scope + "/Address/Structured/PostalZipCode/ZipCode");
                            yield element == null
                                    || value != null && element.equals(postalElement(value));
                        }
                        case "phone1" -> writtenPhone(values, scope + "/PhoneNumber", value);
                        case "fax" -> writtenPhone(values, scope + "/FaxNumber", value);
                        case "email" -> written(values.get(scope + "/EmailAddress"), value);
                        // No PreferredPharmacy element holds these.
                        case "phone2", "notes", "serviceLocationIdentifier", "status" -> true;
                        default -> false;
                    };
            boolean storable =
                    value == null
                            ? !column.equals("status")
                            : io.github.carlos_emr.carlos.demographic.cds.contract
                                            .CdsNativeExtensionContract.storable(value)
                                    && value.codePointCount(0, value.length())
                                            <= CdsDemographicRelationsDto.PHARMACY_COLUMNS.get(column)
                                    && !(column.equals("status") && value.isEmpty());
            if (proven && storable) restored.put(column, value);
            else notice(notices, PHARMACY_NOT_RESTORED, scope);
        }
        if (!restored.isEmpty()) notice(notices, PHARMACY_RESTORED, scope);
        return restored;
    }

    /** A carried inline extension is restored only against the exact wire projection. */
    private static boolean writtenPhone(Map<String, String> values, String path, String value) {
        if (values.containsKey(path + "/number") || values.containsKey(path + "/areaCode")) return false;
        String wire = values.get(path + "/phoneNumber");
        if (written(wire, value)) return true;
        var stored = PhoneColumn.number(value);
        return stored.isNumber() && stored.extension().length() > CdsPhoneComposer.MAX_EXTENSION
                && CdsPhoneComposer.phoneNumberText(stored).equals(wire)
                && values.get(path + "/extension") == null;
    }

    /** An element the exporter left out, or wrote as the value's xs:token form. */
    private static boolean written(String element, String value) {
        return element == null
                || value != null
                        && element.equals(
                                io.github.carlos_emr.carlos.demographic.cds.contract
                                        .CdsDemographicCarrierContract.token(value));
    }

    /** A postal code as PostalCode holds it: a Canadian code without its display space. */
    private static String postalElement(String value) {
        String token =
                io.github.carlos_emr.carlos.demographic.cds.contract.CdsDemographicCarrierContract
                        .token(value);
        return token.matches("[A-Za-z][0-9][A-Za-z] [0-9][A-Za-z][0-9]")
                ? token.substring(0, 3) + token.substring(4)
                : token;
    }

    private Person person(
            Map<String, String> values,
            String path,
            Map<String, CdsClinicalDiagnosticDto> notices) {
        String first = values.get(path + "/FirstName"), last = values.get(path + "/LastName");
        if (first == null && last == null) return null;
        if (first == null || last == null || first.isBlank() && last.isBlank()) {
            notice(notices, "CDS_CONTEXT_PHYSICIAN_SOURCE_ONLY", path);
            return null;
        }
        notice(notices, "CDS_CONTEXT_PHYSICIAN_CONSENT_NOT_ASSERTED", path);
        return new Person(first, last);
    }

    private static String phone(Projection input, String path, String column, List<CdsPhoneChangeDto> changes,
                                List<CdsPhoneProjection.Note> lines, Map<String, CdsClinicalDiagnosticDto> notices) {
        if (input.unavailable().stream().anyMatch(field -> field.startsWith(path + "/"))) {
            notice(notices, "CDS_CONTEXT_PHONE_SOURCE_ONLY", path);
            return null;
        }
        var parts = new LinkedHashMap<String, String>();
        input.values().forEach((name, value) -> {
            if (name.startsWith(path + "/")) parts.put(name.substring(path.length() + 1), value);
        });
        boolean fax = column.equals("fax");
        var phone = CdsPhoneProjection.read(parts, fax ? PhoneFieldKind.FAX : PhoneFieldKind.PHONE, false, null);
        if (parts.containsKey("areaCode")) notice(notices, phone.number() != null
                ? "CDS_PHONE_COMPONENTS_COMBINED" : "CDS_CONTEXT_PHONE_SOURCE_ONLY", path);
        phone.record(column, path, false, changes, event -> notice(notices, event.code(), event.field()));
        if (phone.moved() != null) lines.add(new CdsPhoneProjection.Note(fax ? "Fax" : "Phone 1", phone.moved()));
        return phone.number();
    }

    /** One metadata traversal and at most24 bounded values, independent of source child count. */
    private Projection project(CdsRecordDto record, Map<String, CdsClinicalDiagnosticDto> notices)
            throws IOException {
        Map<String, String> values = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>(), unavailable = new HashSet<>();
        try {
            fields.forEachField(
                    record,
                    field -> {
                        if (field.kind().equals("BINARY")
                                || !(field.namespace().equals("cds")
                                        || field.namespace().equals("cds_dt"))) return;
                        String path = CdsFieldParser.unindexed(field.path());
                        Integer maximum = SCALARS.get(path);
                        if (maximum == null || !seen.add(path)) return;
                        try {
                            values.put(path, fields.readLogicalText(record, field, maximum));
                        } catch (CdsInputException over) {
                            if (!"CDS_TARGET_TEXT_CAPACITY_EXCEEDED".equals(over.code()))
                                throw new UncheckedIOException(over);
                            unavailable.add(path);
                            notice(notices, "CDS_NATIVE_SCALAR_SOURCE_ONLY", path);
                        } catch (IOException failed) {
                            throw new UncheckedIOException(failed);
                        }
                    });
        } catch (UncheckedIOException failed) {
            throw failed.getCause();
        }
        return new Projection(values, unavailable);
    }

    private static void notice(
            Map<String, CdsClinicalDiagnosticDto> notices, String code, String path) {
        notices.putIfAbsent(code + "/" + path, new CdsClinicalDiagnosticDto(code, path));
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Map<String, String> write(
            int patient, String auditProvider, CdsDemographicRelationsDto value) {
        if (!CdsImportUnitService.isActiveForMaintenance())
            throw new CdsImportException("PARTICIPATING_UNIT_REQUIRED");
        if (patient < 1 || auditProvider == null || !auditProvider.matches("[A-Za-z0-9_-]{1,16}"))
            throw new IllegalArgumentException("DEMOGRAPHIC_RELATIONS_TARGET_INVALID");
        Map<String, String> references = new LinkedHashMap<>();
        physician(
                patient,
                auditProvider,
                value.facilityId(),
                value.familyPhysician(),
                "Family Doctor",
                "family",
                references);
        physician(
                patient,
                auditProvider,
                value.facilityId(),
                value.referringPhysician(),
                "Referring Doctor",
                "referring",
                references);
        if (value.preferredPharmacy() != null) {
            Pharmacy p = value.preferredPharmacy();
            PharmacyInfo row = new PharmacyInfo();
            row.setName(p.name());
            row.setAddress(p.address());
            row.setCity(p.city());
            row.setProvince(p.province());
            row.setPostalCode(p.postal());
            row.setPhone1(p.phone());
            row.setFax(p.fax());
            row.setEmail(p.email());
            row.setStatus(PharmacyInfo.ACTIVE);
            row.setAddDate(new Date());
            // The exact values a CARLOS sender carries for its preferred pharmacy, proven when
            // the relations were prepared (carriedPharmacy).
            value.pharmacyCarried().forEach((column, carried) -> restore(row, column, carried));
            pharmacies.persist(row);
            pharmacies.flush();
            int pharmacyId = requiredId(row.getId());
            CdsPhoneProjection.archive(originals, value.phoneChanges(), "pharmacyInfo",
                    Integer.toString(pharmacyId), Map.of());
            DemographicPharmacy association = new DemographicPharmacy();
            association.setPharmacyId(pharmacyId);
            association.setDemographicNo(patient);
            association.setPreferredOrder(1);
            association.setStatus(DemographicPharmacy.ACTIVE);
            association.setConsentToContact(null);
            association.setAddDate(new Date());
            preferences.persist(association);
            preferences.flush();
            references.put("pharmacyInfo", Integer.toString(pharmacyId));
            references.put(
                    "demographicPharmacy", Integer.toString(requiredId(association.getId())));
        }
        return Map.copyOf(references);
    }

    /** Stores one carried preferred-pharmacy column exactly. */
    static void restore(PharmacyInfo row, String column, String value) {
        switch (column) {
            case "name" -> row.setName(value);
            case "address" -> row.setAddress(value);
            case "city" -> row.setCity(value);
            case "province" -> row.setProvince(value);
            case "postalCode" -> row.setPostalCode(value);
            case "phone1" -> row.setPhone1(value);
            case "phone2" -> row.setPhone2(value);
            case "fax" -> row.setFax(value);
            case "email" -> row.setEmail(value);
            case "notes" -> row.setNotes(value);
            case "serviceLocationIdentifier" -> row.setServiceLocationIdentifier(value);
            case "status" -> row.setStatus(value.charAt(0));
            default -> throw new CdsImportException("DEMOGRAPHIC_PHARMACY_CARRIED_COLUMN_INVALID");
        }
    }

    private void physician(
            int patient,
            String provider,
            int facility,
            Person person,
            String role,
            String key,
            Map<String, String> references) {
        if (person == null) return;
        ProfessionalContact contact = new ProfessionalContact();
        contact.setFirstName(person.firstName());
        contact.setLastName(person.lastName());
        contacts.persist(contact);
        contacts.flush();
        int contactId = requiredId(contact.getId());
        DemographicContact relation = new DemographicContact();
        relation.setContactId(Integer.toString(contactId));
        relation.setDemographicNo(patient);
        relation.setCategory(DemographicContact.CATEGORY_PROFESSIONAL);
        relation.setType(DemographicContact.TYPE_CONTACT);
        relation.setRole(role);
        relation.setCreator(provider);
        relation.setFacilityId(facility);
        relation.setConsentToContact((Boolean) null);
        relation.setCreated(new Date());
        relations.persist(relation);
        relations.flush();
        references.put("Contact#" + key, Integer.toString(contactId));
        references.put("DemographicContact#" + key, Integer.toString(requiredId(relation.getId())));
    }

    private static int requiredId(Integer id) {
        if (id == null || id < 1)
            throw new CdsImportException("DEMOGRAPHIC_RELATION_NATIVE_ID_MISSING");
        return id;
    }
}
