/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementCSSLocation;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** Each call has a transaction of its own, as it has for a page, so the test removes what it has stored. */
@Tag("integration")
@Tag("measurement")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MeasurementStyleSheetPersisterIntegrationTest extends CarlosTestBase {

    private static final String FOLDER = "oscarMeasurement_css_upload_path";
    private static final String NAME = "FAKE it style.css";
    private static final String GROUP = "FAKE it group";
    private static final String OTHER_GROUP = "FAKE it other group";
    private static final String CONTENT = "/* FAKE */ p { color: #000; }";

    @Autowired
    private MeasurementStyleSheetPersister persister;
    @Autowired
    private MeasurementCSSLocationDao styleSheets;
    @Autowired
    private MeasurementGroupStyleDao groups;
    @Autowired
    private PlatformTransactionManager transactions;
    @TempDir
    private Path directory;
    private Path folder;
    private String configured;
    private final List<Integer> storedStyleSheets = new ArrayList<>();

    @BeforeEach
    void configure() {
        folder = directory.resolve("styles");
        configured = CarlosProperties.getInstance().getProperty(FOLDER);
        CarlosProperties.getInstance().setProperty(FOLDER, folder.toString());
    }

    @AfterEach
    void restore() {
        if (configured == null) {
            CarlosProperties.getInstance().remove(FOLDER);
        } else {
            CarlosProperties.getInstance().setProperty(FOLDER, configured);
        }
        List.of(GROUP, OTHER_GROUP).forEach(name -> groups.findByGroupName(name).forEach(row -> groups.remove(row.getId())));
        styleSheets.findByLocation(NAME).forEach(row -> styleSheets.remove(row.getId()));
        storedStyleSheets.forEach(id -> styleSheets.remove(id));
    }

    private static MultipartFile file(String content) {
        return new MockMultipartFile("file", NAME, "text/css", content.getBytes(StandardCharsets.UTF_8));
    }

    /** A row of its own, with a file if it is given a content. */
    private int styleSheet(String name, String content) throws IOException {
        if (content != null) {
            Files.createDirectories(folder);
            Files.writeString(folder.resolve(name), content);
        }
        MeasurementCSSLocation row = new MeasurementCSSLocation();
        row.setLocation(name);
        styleSheets.persist(row);
        storedStyleSheets.add(row.getId());
        return row.getId();
    }

    private int group(String name, int styleSheet) {
        MeasurementGroupStyle row = new MeasurementGroupStyle();
        row.setGroupName(name);
        row.setCssId(styleSheet);
        groups.persist(row);
        return row.getId();
    }

    private Integer styleSheetOf(int group) {
        return groups.find(group).getCssId();
    }

    // Adding one

    @Test
    void shouldStoreTheFileAndItsName_alsoInAFolderThatIsNotThereYet() throws Exception {
        assertThat(persister.add(NAME, file(CONTENT))).isTrue();

        assertThat(folder.resolve(NAME)).hasContent(CONTENT);
        assertThat(styleSheets.findByLocation(NAME)).hasSize(1);
    }

    @Test
    void shouldLeaveTheFirstOneAlone_whenTheNameIsTaken() throws Exception {
        persister.add(NAME, file(CONTENT));

        assertThat(persister.add(NAME, file("other"))).isFalse();

        assertThat(folder.resolve(NAME)).hasContent(CONTENT);
        assertThat(styleSheets.findByLocation(NAME)).hasSize(1);
    }

    @Test
    void shouldStoreNoName_whenTheFileIsInTheFolderAlready() throws Exception {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve(NAME), CONTENT);

        assertThatThrownBy(() -> persister.add(NAME, file("other"))).isInstanceOf(FileAlreadyExistsException.class);

        assertThat(folder.resolve(NAME)).hasContent(CONTENT);
        assertThat(styleSheets.findByLocation(NAME)).isEmpty();
    }

    @Test
    void shouldStoreNothing_withoutAFolder() {
        CarlosProperties.getInstance().setProperty(FOLDER, " ");

        assertThatThrownBy(() -> persister.add(NAME, file(CONTENT))).isInstanceOf(SecurityException.class);

        assertThat(styleSheets.findByLocation(NAME)).isEmpty();
    }

    // The style sheet of a group

    @Test
    void shouldChangeEachRowOfTheGroup_andNoOtherGroup() {
        int first = group(GROUP, 3);
        int second = group(GROUP, 4);
        int other = group(OTHER_GROUP, 5);

        persister.assign(GROUP, 27);

        assertThat(styleSheetOf(first)).isEqualTo(27);
        assertThat(styleSheetOf(second)).isEqualTo(27);
        assertThat(styleSheetOf(other)).isEqualTo(5);
        assertThat(groups.findByGroupName(GROUP)).extracting(MeasurementGroupStyle::getId)
                .containsExactlyInAnyOrder(first, second);
    }

    @Test
    void shouldMakeNoGroup_whenThereIsNoneOfTheName() {
        persister.assign(GROUP, 27);

        assertThat(groups.findByGroupName(GROUP)).isEmpty();
    }

    // Deleting

    @Test
    void shouldDeleteTheRowAndTheFile_whenNoGroupUsesIt() throws Exception {
        int unused = styleSheet("FAKE it unused.css", CONTENT);
        int withoutFile = styleSheet("FAKE it lost.css", null);
        int other = styleSheet("FAKE it other.css", CONTENT);

        assertThat(persister.delete(List.of(unused, withoutFile))).isNull();

        assertThat(styleSheets.find(unused)).isNull();
        assertThat(styleSheets.find(withoutFile)).isNull();
        assertThat(styleSheets.find(other)).isNotNull();
        assertThat(folder.resolve("FAKE it unused.css")).doesNotExist();
        assertThat(folder.resolve("FAKE it other.css")).exists();
    }

    @Test
    void shouldDeleteNone_whenAGroupUsesOneOfThem() throws Exception {
        int unused = styleSheet("FAKE it unused.css", CONTENT);
        int used = styleSheet("FAKE it used.css", CONTENT);
        int group = group(GROUP, used);

        assertThat(persister.delete(List.of(unused, used))).isEqualTo("FAKE it used.css");

        assertThat(styleSheets.find(unused)).isNotNull();
        assertThat(styleSheets.find(used)).isNotNull();
        assertThat(styleSheetOf(group)).isEqualTo(used);
        assertThat(folder.resolve("FAKE it unused.css")).exists();
        assertThat(folder.resolve("FAKE it used.css")).exists();
    }

    /** A page that was open while somebody else deleted the style sheet sends its number again. */
    @Test
    void shouldRemoveOnlyWhatStillPointsToIt_whenItIsGoneAlready() throws Exception {
        int gone = styleSheet("FAKE it gone.css", null);
        int other = styleSheet("FAKE it other.css", null);
        int pointsToGone = group(GROUP, gone);
        int pointsToOther = group(OTHER_GROUP, other);
        styleSheets.remove(gone);

        for (int time = 0; time < 2; time++) {
            assertThat(persister.delete(List.of(gone))).isNull();
            assertThat(groups.find(pointsToGone)).isNull();
            assertThat(styleSheetOf(pointsToOther)).isEqualTo(other);
            assertThat(styleSheets.find(other)).isNotNull();
        }
    }

    @Test
    void shouldKeepTheFile_untilTheDeletionIsCommitted() throws Exception {
        int unused = styleSheet("FAKE it unused.css", CONTENT);

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            persister.delete(List.of(unused));
            status.setRollbackOnly();
        });

        assertThat(styleSheets.findAll()).extracting(MeasurementCSSLocation::getId, MeasurementCSSLocation::getLocation)
                .contains(tuple(unused, "FAKE it unused.css"));
        assertThat(folder.resolve("FAKE it unused.css")).hasContent(CONTENT);
    }

    /** The row is what the pages read; a file that cannot be deleted is only named in the log. */
    @Test
    void shouldDeleteTheRow_whenTheFileCannotBeDeleted() throws Exception {
        int unused = styleSheet("FAKE it folder.css", null);
        Files.createDirectories(folder.resolve("FAKE it folder.css").resolve("not empty"));

        assertThat(persister.delete(List.of(unused))).isNull();

        assertThat(styleSheets.find(unused)).isNull();
    }
}
