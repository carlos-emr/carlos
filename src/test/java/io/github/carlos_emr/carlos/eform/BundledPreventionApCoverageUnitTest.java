/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-2.0-or-later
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.xml.bind.JAXBContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.eform.data.EFormApConfig;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.utility.XmlUtils;

/**
 * Keeps the eForm prevention auto-fill tags in {@code apconfig.xml} in step with the prevention
 * codes CARLOS records ({@code PreventionItems.xml}) and the codes the OSCAR 19 import renames
 * (issue #6478).
 *
 * <p>A tag that matches no stored code leaves its eForm field blank, and on a referral, school or
 * travel form a blank immunization date reads as "not given". Nothing reports it. The test therefore
 * runs every bundled tag that reads {@code preventions}, exactly as shipped, against an in-memory
 * table that holds one record per code, and checks which codes each tag finds.</p>
 *
 * <p>The table compares text without regard to case, like the {@code preventions.prevention_type}
 * column under MariaDB's default collation, and H2's {@code LIKE} treats brackets as plain text, as
 * MariaDB's does. H2 has no {@code DATE_FORMAT}, so the test supplies one for the single pattern the
 * tags use.</p>
 */
@Tag("unit")
@Tag("eform")
class BundledPreventionApCoverageUnitTest {

    private static final String CLINIC_DEFINED =
            "a test or procedure CARLOS does not ship as a prevention item; reads a type a clinic defines itself";
    private static final String NO_CARLOS_ITEM =
            "a product CARLOS has no prevention item for; reads records kept under that older type";
    private static final String HELD_FOR_6476 =
            "held for #6476, which decides what OSCAR 19's TdP recorded and so which code this tag should read";

    /**
     * Prevention tags allowed to match no code CARLOS records. Kept rather than retired, because an
     * eForm that names a missing tag silently renders blank, and a clinic may record these types.
     */
    private static final Map<String, String> TAGS_WITHOUT_A_CARLOS_CODE = Map.ofEntries(
            Map.entry("dpt_polio_immunization_date", NO_CARLOS_ITEM),
            Map.entry("dptp_hib_immunization_date", NO_CARLOS_ITEM),
            Map.entry("mumps_immunization_date", NO_CARLOS_ITEM),
            Map.entry("rubella_immunization_date", NO_CARLOS_ITEM),
            Map.entry("opv_immunization_date", NO_CARLOS_ITEM),
            Map.entry("prevnar_immunization_date", NO_CARLOS_ITEM),
            Map.entry("tdp_immunization_date", HELD_FOR_6476),
            Map.entry("prolia_immunization_date", CLINIC_DEFINED),
            Map.entry("hepa_screen_immunization_date", CLINIC_DEFINED),
            Map.entry("bone_scan_immunization_date", CLINIC_DEFINED),
            Map.entry("cpx_immunization_date", CLINIC_DEFINED),
            Map.entry("ct_scan_immunization_date", CLINIC_DEFINED),
            Map.entry("cxr_immunization_date", CLINIC_DEFINED),
            Map.entry("ecg_immunization_date", CLINIC_DEFINED),
            Map.entry("eeg_immunization_date", CLINIC_DEFINED),
            Map.entry("ekg_immunization_date", CLINIC_DEFINED),
            Map.entry("emg_immunization_date", CLINIC_DEFINED),
            Map.entry("endoscopy_immunization_date", CLINIC_DEFINED),
            Map.entry("echo_immunization_date", CLINIC_DEFINED),
            Map.entry("mmse_immunization_date", CLINIC_DEFINED),
            Map.entry("mri_immunization_date", CLINIC_DEFINED),
            Map.entry("moca_immunization_date", CLINIC_DEFINED),
            Map.entry("pet_scan_immunization_date", CLINIC_DEFINED),
            Map.entry("pft_immunization_date", CLINIC_DEFINED),
            Map.entry("sleep_study_immunization_date", CLINIC_DEFINED),
            Map.entry("stress_test_immunization_date", CLINIC_DEFINED),
            Map.entry("ultrasound_immunization_date", CLINIC_DEFINED),
            Map.entry("virtual_colonoscopy_immunization_date", CLINIC_DEFINED),
            Map.entry("xrays_immunization_date", CLINIC_DEFINED),
            Map.entry("hba1_lastvalue", CLINIC_DEFINED),
            Map.entry("trig_lastvalue", CLINIC_DEFINED),
            Map.entry("hpbs_lastvalue", CLINIC_DEFINED),
            Map.entry("hpba_lastvalue", CLINIC_DEFINED));

    /**
     * Immunization items allowed to have no tag. Empty: every immunization CARLOS records can be
     * read into an eForm. Add an item here, with the reason, only when it deliberately has none.
     */
    private static final Map<String, String> IMMUNIZATIONS_WITHOUT_A_TAG = Map.of();

    /**
     * Renames in the import map that the tags deliberately do not follow, so a tag may read one
     * side and not the other. Every other rename must leave each tag's answer unchanged.
     */
    private static final Map<String, String> RENAMES_TAGS_DO_NOT_FOLLOW = Map.of(
            "TdP", HELD_FOR_6476,
            "TdP-IPV", "#6476 asks whether this was pertussis-containing; td_ipv_immunization_date reads Td-IPV only",
            "H1N1", "CARLOS still records H1N1, read by h1n1_immunization_date; #6476 decides whether the import"
                    + " should fold it into seasonal influenza",
            "CTC", "#6476: CTC may mean CT colonography, not low-dose chest CT",
            "Pneumococcus", "#6476: no formulation is stated, so it is not read as Pneu-P-23",
            "Pneu", "#6476: the import sends the same concept to both Pneu-C and Pneu-P-23",
            "Poliovirus", "#6476: the name does not say inactivated or oral",
            "Tetanus", "#6476: a generic tetanus entry may have been Td",
            "dTap", "the column ignores case, so this is also the paediatric DTaP; tdap_immunization_date reads Tdap",
            "dTaP", "the column ignores case, so this is also the paediatric DTaP; tdap_immunization_date reads Tdap");

    /**
     * Every code each tag behind a clinical choice in #6496 reads, out of all the codes the test
     * stores. The comparison is exact, so it also pins what a tag must not read: the DTaP tag does not
     * read Tdap, and the flu tag does not read H1N1. Change an entry only together with the #6496
     * decision it records (the letter and number after each entry).
     */
    private static final Map<String, Set<String>> DECIDED_TAG_CODES = Map.ofEntries(
            Map.entry("flu_immunization_date", Set.of("Inf", "Flu", "Influenza")), // B1
            Map.entry("shingles_immunization_date",
                    Set.of("RZV", "LZV", "HZV", "Zostavax", "Zos", "SHINGLES")), // B2
            // dTap and dTaP are not in this tag's list. It reads them because the column ignores case.
            Map.entry("dtap_immunization_date", Set.of("DTaP", "dTap", "dTaP")), // B3
            Map.entry("tdap_immunization_date", Set.of("Tdap")), // B3
            Map.entry("pneu_c_immunization_date",
                    Set.of("Pneu-C", "Pneu-C-7", "Pneu-C-13", "Pneu-C-15", "Pneu-C-20")), // B4
            Map.entry("rot_immunization_date", Set.of("Rota", "Rota-1", "Rota-5", "Rot", "Rotavirus")), // B5
            Map.entry("typhoid_immunization_date", Set.of("Typh-I", "Typhoid", "Typhoid-I", "Typh")), // B6
            Map.entry("typh-o_immunization_date", Set.of("Typh-O")), // B6
            Map.entry("rsv_immunization_date", Set.of("RSVAb", "RSV (Synagis)")), // B7
            Map.entry("rsv_vaccine_immunization_date", Set.of("RSV")), // B7
            Map.entry("hepa_immunization_date", Set.of("HA", "HepA")), // B10
            Map.entry("ha_typh_i_immunization_date", Set.of("HA-Typh-I")), // B10
            Map.entry("tdp_immunization_date", Set.of("TdP"))); // B11

    private static final Set<String> SCREENING_LAYOUTS = Set.of("PAPMAM", "history");
    private static final String BRACKET_CONTROL = "[Inf] bracket-prefixed";
    private static final Pattern READS_PREVENTIONS = Pattern.compile("(?i)\\bpreventions\\b");
    private static final Pattern BRACKET_LIKE = Pattern.compile("(?i)\\blike\\s*'\\[");
    private static final String DEMOGRAPHIC_MARKER = "424242";
    private static final int DELETED_COPY_OFFSET = 500_000;
    private static final int EXAMPLE_PATIENT = 900_001;

    private static List<DatabaseAP> catalog;
    private static Map<String, String> itemLayouts;
    private static Map<String, String> renames;
    private static List<String> codes;
    private static Map<String, Set<String>> codesReadByTag;
    private static Connection database;

    @BeforeAll
    static void runEveryPreventionTagAgainstEveryCode() throws Exception {
        catalog = loadCatalog();
        itemLayouts = loadPreventionItems();
        renames = loadImportRenames();

        codes = new ArrayList<>(new LinkedHashSet<>(itemLayouts.keySet()));
        for (Map.Entry<String, String> rename : renames.entrySet()) {
            if (!codes.contains(rename.getKey())) codes.add(rename.getKey());
            if (!codes.contains(rename.getValue())) codes.add(rename.getValue());
        }
        // Store the decided codes too, so the exact comparison sees every code a decided tag lists.
        DECIDED_TAG_CODES.values().stream().flatMap(Set::stream).sorted().distinct()
                .filter(code -> !codes.contains(code)).forEach(codes::add);
        codes.add(BRACKET_CONTROL);

        database = DriverManager.getConnection(
                "jdbc:h2:mem:prevention_ap_" + UUID.randomUUID() + ";MODE=MySQL;IGNORECASE=TRUE");
        try (Statement ddl = database.createStatement()) {
            ddl.execute("CREATE ALIAS DATE_FORMAT FOR \"" + MySqlDateFormat.class.getName() + ".format\"");
            ddl.execute("CREATE TABLE preventions (id INT PRIMARY KEY, demographic_no INT NOT NULL,"
                    + " prevention_date TIMESTAMP, prevention_type VARCHAR(255), deleted CHAR(1) DEFAULT '0',"
                    + " lastUpdateDate TIMESTAMP NOT NULL)");
            ddl.execute("CREATE TABLE preventionsExt (id INT AUTO_INCREMENT PRIMARY KEY, prevention_id INT,"
                    + " keyval VARCHAR(20), val VARCHAR(255))");
        }
        // One patient per code, so a row returned for patient n means the tag reads code n.
        // A second patient per code holds only a deleted copy of that record.
        for (int n = 0; n < codes.size(); n++) {
            insert(n + 1, n + 1, codes.get(n), "2020-06-15", "0");
            insert(DELETED_COPY_OFFSET + n + 1, DELETED_COPY_OFFSET + n + 1, codes.get(n), "2020-06-15", "1");
        }

        codesReadByTag = new TreeMap<>();
        for (DatabaseAP ap : preventionTags()) {
            Set<String> found = new LinkedHashSet<>();
            try (PreparedStatement query = prepare(ap)) {
                for (int n = 0; n < codes.size(); n++) {
                    if (firstValue(query, n + 1) != null) found.add(codes.get(n));
                }
            }
            codesReadByTag.merge(ap.getApName(), found, (first, later) -> first);
        }
    }

    @AfterAll
    static void closeDatabase() throws SQLException {
        if (database != null) database.close();
    }

    @Test
    void shouldReadACodeCarlosRecords_forEveryPreventionTag() {
        assertThat(codesReadByTag).hasSizeGreaterThan(120);
        assertThat(TAGS_WITHOUT_A_CARLOS_CODE.keySet()).isSubsetOf(codesReadByTag.keySet());

        List<String> failures = new ArrayList<>();
        codesReadByTag.forEach((tag, readCodes) -> {
            boolean readsCarlosCode = readCodes.stream().anyMatch(itemLayouts::containsKey);
            boolean exempt = TAGS_WITHOUT_A_CARLOS_CODE.containsKey(tag);
            if (!readsCarlosCode && !exempt) {
                failures.add(tag + " reads no code CARLOS records (it reads " + readCodes + ")");
            } else if (readsCarlosCode && exempt) {
                failures.add(tag + " now reads a CARLOS code; remove it from TAGS_WITHOUT_A_CARLOS_CODE");
            }
        });
        assertThat(failures).as("A tag that reads no stored code leaves its eForm field blank").isEmpty();
    }

    @Test
    void shouldReadEveryImmunizationItem_fromAtLeastOneTag() {
        assertThat(IMMUNIZATIONS_WITHOUT_A_TAG.keySet()).isSubsetOf(itemLayouts.keySet());

        List<String> unread = new ArrayList<>();
        itemLayouts.forEach((item, layout) -> {
            if (SCREENING_LAYOUTS.contains(layout) || IMMUNIZATIONS_WITHOUT_A_TAG.containsKey(item)) return;
            boolean read = codesReadByTag.values().stream().anyMatch(readCodes -> readCodes.contains(item));
            if (!read) unread.add(item);
        });
        assertThat(unread)
                .as("Immunization items no apconfig.xml tag reads; add a tag or list the item with a reason")
                .isEmpty();
    }

    @Test
    void shouldGiveTheSameAnswerBeforeAndAfterTheImportRename_forEveryTag() {
        assertThat(renames).as("import rename map").hasSizeGreaterThan(30);
        assertThat(RENAMES_TAGS_DO_NOT_FOLLOW.keySet()).isSubsetOf(renames.keySet());

        List<String> failures = new ArrayList<>();
        renames.forEach((legacy, current) -> {
            if (RENAMES_TAGS_DO_NOT_FOLLOW.containsKey(legacy)) return;
            codesReadByTag.forEach((tag, readCodes) -> {
                if (readCodes.contains(legacy) != readCodes.contains(current)) {
                    failures.add(tag + (readCodes.contains(legacy) ? " reads " + legacy + " but not " + current
                            : " reads " + current + " but not " + legacy) + " (the import renames "
                            + legacy + " to " + current + ")");
                }
            });
        });
        assertThat(failures).as("A tag must fill the same date for a record before and after the import renames it")
                .isEmpty();
    }

    @Test
    void shouldReadExactlyTheDecidedCodes_forTagsBehindAClinicalChoice() {
        List<String> failures = new ArrayList<>();
        DECIDED_TAG_CODES.forEach((tag, decided) -> {
            Set<String> read = codesReadByTag.get(tag);
            if (read == null) {
                failures.add(tag + " is not a prevention tag in apconfig.xml");
            } else if (!read.equals(decided)) {
                failures.add(tag + " reads " + new TreeSet<>(read) + ", but #6496 decided " + new TreeSet<>(decided));
            }
        });
        assertThat(failures)
                .as("A tag behind a clinical choice must read exactly the codes decided for it, and no others")
                .isEmpty();
    }

    @Test
    void shouldNotMatchCodesWithBracketPatterns_becauseMariaDbLikeHasNoBracketClasses() {
        List<String> bracketTags = catalog.stream()
                .filter(ap -> ap.getApSQL() != null && BRACKET_LIKE.matcher(ap.getApSQL()).find())
                .map(DatabaseAP::getApName)
                .toList();
        assertThat(bracketTags).isEmpty();
        assertThat(codesReadByTag).isNotEmpty();
        List<String> tagsReadingBracketControl = codesReadByTag.entrySet().stream()
                .filter(entry -> entry.getValue().contains(BRACKET_CONTROL))
                .map(Map.Entry::getKey)
                .toList();
        assertThat(tagsReadingBracketControl)
                .as("Tags that match a record whose type literally starts with [Inf]")
                .isEmpty();
    }

    @Test
    void shouldIgnoreDeletedRecords_forEveryPreventionDateTag() throws Exception {
        List<String> failures = new ArrayList<>();
        for (DatabaseAP ap : preventionTags()) {
            String name = ap.getApName().toLowerCase(Locale.ROOT);
            if (!name.endsWith("_date") && !name.endsWith("_lastdate")) continue;
            try (PreparedStatement query = prepare(ap)) {
                for (int n = 0; n < codes.size(); n++) {
                    if (firstValue(query, DELETED_COPY_OFFSET + n + 1) != null) {
                        failures.add(ap.getApName() + " returns a deleted " + codes.get(n) + " record");
                    }
                }
            }
        }
        assertThat(failures).as("A deleted prevention record must not fill an eForm date").isEmpty();
    }

    @Test
    void shouldDefinePreventionTagsOnce_becauseLookupIgnoresCaseAndReturnsTheFirst() {
        Map<String, List<String>> byLookupName = new TreeMap<>();
        for (DatabaseAP ap : preventionTags()) {
            byLookupName.computeIfAbsent(ap.getApName().toLowerCase(Locale.ROOT), name -> new ArrayList<>())
                    .add(ap.getApName());
        }
        assertThat(byLookupName.values().stream().filter(names -> names.size() > 1).toList())
                .as("EFormLoader.getAP ignores case and returns the first definition, so a repeat never runs")
                .isEmpty();
    }

    @Test
    void shouldFillTheNewestFluDate_whetherItIsStoredAsInfOrUnderItsOscar19Name() throws Exception {
        insert(1_000_001, EXAMPLE_PATIENT, "Flu", "2019-10-02", "0");
        insert(1_000_002, EXAMPLE_PATIENT, "Inf", "2024-10-15", "0");
        insert(1_000_003, EXAMPLE_PATIENT, "Inf", "2025-10-20", "1");
        insert(1_000_004, EXAMPLE_PATIENT + 1, "Flu", "2018-11-05", "0");

        DatabaseAP flu = catalog.stream().filter(ap -> "flu_immunization_date".equals(ap.getApName()))
                .findFirst().orElseThrow();
        try (PreparedStatement query = prepare(flu)) {
            assertThat(firstValue(query, EXAMPLE_PATIENT)).as("newest dose that is not deleted").isEqualTo("2024-10-15");
            assertThat(firstValue(query, EXAMPLE_PATIENT + 1)).as("OSCAR 19 code only").isEqualTo("2018-11-05");
        }
    }

    @Test
    void shouldStillFillTheCholeraDate_forAPreventionTypeAClinicCreated() throws Exception {
        // Before #6478 the tag matched any type containing CHOLERA, so a type a clinic created must still match.
        insert(1_000_005, EXAMPLE_PATIENT + 2, "Cholera (Vaxchora)", "2023-04-11", "0");
        insert(1_000_006, EXAMPLE_PATIENT + 3, "Chol-O", "2022-02-08", "0");

        DatabaseAP cholera = catalog.stream().filter(ap -> "cholera_immunization_date".equals(ap.getApName()))
                .findFirst().orElseThrow();
        try (PreparedStatement query = prepare(cholera)) {
            assertThat(firstValue(query, EXAMPLE_PATIENT + 2)).as("clinic-created type").isEqualTo("2023-04-11");
            assertThat(firstValue(query, EXAMPLE_PATIENT + 3)).as("CARLOS code").isEqualTo("2022-02-08");
        }
    }

    /** @return the bundled tags that read the {@code preventions} table, in file order */
    private static List<DatabaseAP> preventionTags() {
        return catalog.stream()
                .filter(ap -> ap.getApSQL() != null && READS_PREVENTIONS.matcher(ap.getApSQL()).find())
                .toList();
    }

    private static PreparedStatement prepare(DatabaseAP ap) throws SQLException {
        ParameterizedSql sql = DatabaseAP.parameterizeSql(ap.getApSQL(), Map.of("demographic", DEMOGRAPHIC_MARKER));
        assertThatCode(() -> EFormSqlSafety.validateLegacySqlSafety(sql.getSql())).doesNotThrowAnyException();
        assertThat(sql.getParams()).as(ap.getApName() + " binds only the patient").containsOnly(DEMOGRAPHIC_MARKER);
        return database.prepareStatement(sql.getSql());
    }

    private static String firstValue(PreparedStatement query, int demographicNo) throws SQLException {
        int parameters = query.getParameterMetaData().getParameterCount();
        for (int i = 1; i <= parameters; i++) query.setInt(i, demographicNo);
        try (ResultSet row = query.executeQuery()) {
            return row.next() ? String.valueOf(row.getObject(1)) : null;
        }
    }

    private static void insert(int id, int demographicNo, String type, String date, String deleted) throws SQLException {
        try (PreparedStatement row = database.prepareStatement(
                "INSERT INTO preventions (id, demographic_no, prevention_date, prevention_type, deleted, lastUpdateDate)"
                        + " VALUES (?, ?, ?, ?, ?, ?)");
             PreparedStatement ext = database.prepareStatement(
                     "INSERT INTO preventionsExt (prevention_id, keyval, val) VALUES (?, ?, 'synthetic')")) {
            Timestamp when = Timestamp.valueOf(date + " 09:00:00");
            row.setInt(1, id);
            row.setInt(2, demographicNo);
            row.setTimestamp(3, when);
            row.setString(4, type);
            row.setString(5, deleted);
            row.setTimestamp(6, when);
            row.executeUpdate();
            // The *_lastvalue and *_last_value tags read a dose or result detail row.
            for (String key : List.of("dose", "result")) {
                ext.setInt(1, id);
                ext.setString(2, key);
                ext.executeUpdate();
            }
        }
    }

    private static List<DatabaseAP> loadCatalog() throws Exception {
        try (InputStream stream = BundledPreventionApCoverageUnitTest.class.getResourceAsStream("/oscar/eform/apconfig.xml")) {
            assertThat(stream).isNotNull();
            var unmarshaller = JAXBContext.newInstance(EFormApConfig.class).createUnmarshaller();
            return ((EFormApConfig) unmarshaller.unmarshal(XmlUtils.createSecureJaxbSource(stream))).getDatabaseAPs();
        }
    }

    /** @return each item name (the code CARLOS stores) mapped to its display layout */
    private static Map<String, String> loadPreventionItems() throws Exception {
        try (InputStream stream = BundledPreventionApCoverageUnitTest.class
                .getResourceAsStream("/oscar/prevention/PreventionItems.xml")) {
            assertThat(stream).isNotNull();
            NodeList items = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().parse(stream)
                    .getElementsByTagName("item");
            Map<String, String> layouts = new LinkedHashMap<>();
            for (int i = 0; i < items.getLength(); i++) {
                Element item = (Element) items.item(i);
                layouts.put(item.getAttribute("name"), item.getAttribute("layout"));
            }
            assertThat(layouts).hasSizeGreaterThan(70);
            return layouts;
        }
    }

    /** @return the OSCAR 19 import's prevention_type renames, as shipped in its manifest */
    private static Map<String, String> loadImportRenames() throws Exception {
        Path manifest = Path.of("debian", "assets", "o19-manifest", "o19map_schema.json");
        JsonNode map = new ObjectMapper().readTree(Files.readString(manifest)).path("PREVENTION_TYPE_MAP");
        assertThat(map.isObject()).as("PREVENTION_TYPE_MAP in " + manifest).isTrue();
        Map<String, String> result = new LinkedHashMap<>();
        map.properties().forEach(entry -> result.put(entry.getKey(), entry.getValue().asText()));
        return result;
    }

    /** The one MariaDB {@code DATE_FORMAT} pattern the prevention tags use, registered as an H2 alias. */
    public static final class MySqlDateFormat {
        private MySqlDateFormat() {
        }

        public static String format(Timestamp value, String pattern) {
            if (!"%Y-%m-%d".equals(pattern)) {
                throw new IllegalArgumentException("Add DATE_FORMAT pattern " + pattern + " to this test");
            }
            return value == null ? null : value.toLocalDateTime().toLocalDate().toString();
        }
    }
}
