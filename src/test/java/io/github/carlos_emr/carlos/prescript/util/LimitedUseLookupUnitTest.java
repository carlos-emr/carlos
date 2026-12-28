/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ResourceStorageDao;
import io.github.carlos_emr.carlos.commn.model.ResourceStorage;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Hashtable;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * Limited use code lookup by DIN, loaded from each of its three formulary sources.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("prescription")
@Isolated("LimitedUseLookup and CarlosProperties hold static state")
class LimitedUseLookupUnitTest extends CarlosUnitTestBase {

    private static final String PROPERTY = "odb_formulary_file";

    private static final String FORMULARY =
            "<extract><formulary>"
                    + "<pcg9><pcgGroup>"
                    + "<lccNote seq='001' reasonForUseId='9001'>FAKE first note</lccNote>"
                    + "<lccNote seq='002' type='R'>FAKE second note</lccNote>"
                    + "<pcg9 id='1'><drug id='90000001'/><drug id='90000002'/></pcg9>"
                    + "</pcgGroup>"
                    + "<pcgGroup><pcg9 id='2'><drug id='90000003'/></pcg9></pcgGroup>"
                    + "</pcg9></formulary></extract>";

    @TempDir Path directory;

    private ResourceStorageDao resourceStorageDao;
    private Hashtable<String, ArrayList<LimitedUseCode>> originalLookup;
    private boolean originalLoaded;
    private String originalProperty;

    @BeforeEach
    void setUp() {
        originalLookup = new Hashtable<>(LimitedUseLookup.luLookup);
        originalLoaded = LimitedUseLookup.loaded;
        originalProperty = CarlosProperties.getInstance().getProperty(PROPERTY);
        LimitedUseLookup.luLookup.clear();
        LimitedUseLookup.loaded = false;
        CarlosProperties.getInstance().remove(PROPERTY);
        resourceStorageDao = createAndRegisterMock(ResourceStorageDao.class);
        when(resourceStorageDao.findActive(ResourceStorage.LU_CODES)).thenReturn(null);
    }

    @AfterEach
    void tearDown() {
        LimitedUseLookup.luLookup.clear();
        LimitedUseLookup.luLookup.putAll(originalLookup);
        LimitedUseLookup.loaded = originalLoaded;
        if (originalProperty == null) {
            CarlosProperties.getInstance().remove(PROPERTY);
        } else {
            CarlosProperties.getInstance().setProperty(PROPERTY, originalProperty);
        }
    }

    private static void assertFakeNotes(ArrayList<LimitedUseCode> notes) {
        assertThat(notes).hasSize(2);
        assertThat(notes.get(0).getSeq()).isEqualTo("001");
        assertThat(notes.get(0).getUseId()).isEqualTo("9001");
        assertThat(notes.get(0).getType()).isEmpty();
        assertThat(notes.get(0).getTxt()).isEqualTo("FAKE first note");
        assertThat(notes.get(1).getSeq()).isEqualTo("002");
        assertThat(notes.get(1).getUseId()).isEmpty();
        assertThat(notes.get(1).getType()).isEqualTo("R");
        assertThat(notes.get(1).getTxt()).isEqualTo("FAKE second note");
    }

    @Test
    void shouldReadNotesFromConfiguredFile_whenFormularyPropertyIsSet() throws Exception {
        Path file = directory.resolve("formulary.xml");
        Files.writeString(file, FORMULARY);
        CarlosProperties.getInstance().setProperty(PROPERTY, file.toString());

        assertFakeNotes(LimitedUseLookup.getLUInfoForDin("90000001"));
        assertThat(LimitedUseLookup.getLUInfoForDin("90000002"))
                .isSameAs(LimitedUseLookup.getLUInfoForDin("90000001"));
        assertThat(LimitedUseLookup.getLUInfoForDin("90000003")).isNull();
        assertThat(LimitedUseLookup.getLUInfoForDin(null)).isNull();
    }

    @Test
    void shouldReadNotesFromResourceStorage_whenNoFormularyPropertyIsSet() {
        ResourceStorage stored = mock(ResourceStorage.class);
        when(stored.getFileContents()).thenReturn(FORMULARY.getBytes(StandardCharsets.UTF_8));
        when(resourceStorageDao.findActive(ResourceStorage.LU_CODES)).thenReturn(stored);

        assertFakeNotes(LimitedUseLookup.getLUInfoForDin("90000002"));
        assertThat(LimitedUseLookup.getLUInfoForDin("90000003")).isNull();
    }

    @Test
    void shouldReadNotesFromBundledFormulary_whenNoOtherSourceIsConfigured() {
        // DIN 02024152 is listed in oscar/oscarRx/data_extract_20250730.xml under a group with two notes.
        ArrayList<LimitedUseCode> notes = LimitedUseLookup.getLUInfoForDin("02024152");

        assertThat(notes).hasSize(2);
        assertThat(notes.get(0).getSeq()).isEqualTo("001");
        assertThat(notes.get(0).getUseId()).isEqualTo("528");
        assertThat(notes.get(0).getTxt()).startsWith("For patients who are unable to swallow");
        assertThat(notes.get(1).getSeq()).isEqualTo("002");
        assertThat(notes.get(1).getType()).isEqualTo("R");
        assertThat(notes.get(1).getTxt()).isEqualTo("LU Authorization Period: 1 year");
        assertThat(LimitedUseLookup.getLUInfoForDin("00000000")).isNull();
    }

    @Test
    void shouldReadNotesFromResourceStorage_whenConfiguredFileIsMissing() {
        CarlosProperties.getInstance().setProperty(PROPERTY, directory.resolve("missing.xml").toString());
        ResourceStorage stored = mock(ResourceStorage.class);
        when(stored.getFileContents()).thenReturn(FORMULARY.getBytes(StandardCharsets.UTF_8));
        when(resourceStorageDao.findActive(ResourceStorage.LU_CODES)).thenReturn(stored);

        assertFakeNotes(LimitedUseLookup.getLUInfoForDin("90000001"));
    }

    @Test
    void shouldLoadBundledFormularyOnce_whenConfiguredFileIsMissing() {
        CarlosProperties.getInstance().setProperty(PROPERTY, directory.resolve("missing.xml").toString());

        try (LogCapture logs = LogCapture.forLogger(DrugPriceLookup.class)) {
            assertThat(LimitedUseLookup.getLUInfoForDin("02024152")).hasSize(2);
            assertThat(LimitedUseLookup.getLUInfoForDin("02024152")).hasSize(2);

            assertThat(logs.events()).filteredOn(event -> event.getLevel().isMoreSpecificThan(Level.WARN))
                    .singleElement().satisfies(event -> assertThat(event.getMessage().getFormattedMessage()).contains(PROPERTY));
        }
        verify(resourceStorageDao, times(1)).findActive(ResourceStorage.LU_CODES);
    }

    @Test
    void shouldReadNotesFromBundledFormulary_whenStoredResourceHasNoContents() {
        ResourceStorage empty = mock(ResourceStorage.class);
        when(resourceStorageDao.findActive(ResourceStorage.LU_CODES)).thenReturn(empty);

        assertThat(LimitedUseLookup.getLUInfoForDin("02024152")).hasSize(2);
    }

    @Test
    void shouldKeepOtherDrugs_whenOneDrugHasNoId() throws Exception {
        Path file = directory.resolve("formulary.xml");
        Files.writeString(file, FORMULARY.replace("<drug id='90000001'/>", "<drug/>"));
        CarlosProperties.getInstance().setProperty(PROPERTY, file.toString());

        assertFakeNotes(LimitedUseLookup.getLUInfoForDin("90000002"));
    }

    @Test
    void shouldLeaveLookupEmpty_whenFormularyElementIsMissing() throws Exception {
        Path file = directory.resolve("no-formulary.xml");
        Files.writeString(file, "<extract/>");
        CarlosProperties.getInstance().setProperty(PROPERTY, file.toString());

        assertThat(LimitedUseLookup.getLUInfoForDin("90000001")).isNull();
        assertThat(LimitedUseLookup.loaded).isFalse();
    }

    @Test
    void shouldLeaveLookupEmpty_whenConfiguredFileIsMalformed() throws Exception {
        Path file = directory.resolve("malformed.xml");
        Files.writeString(file, "<extract><formulary><pcgGroup>");
        CarlosProperties.getInstance().setProperty(PROPERTY, file.toString());

        assertThat(LimitedUseLookup.getLUInfoForDin("90000001")).isNull();
        assertThat(LimitedUseLookup.loaded).isFalse();
    }

    @Test
    void shouldLeaveLookupEmpty_whenConfiguredFileDeclaresDoctype() throws Exception {
        Path file = directory.resolve("doctype.xml");
        Files.writeString(file, "<!DOCTYPE extract [<!ENTITY fake 'FAKE'>]>" + FORMULARY);
        CarlosProperties.getInstance().setProperty(PROPERTY, file.toString());

        assertThat(LimitedUseLookup.getLUInfoForDin("90000001")).isNull();
        assertThat(LimitedUseLookup.loaded).isFalse();
    }
}
