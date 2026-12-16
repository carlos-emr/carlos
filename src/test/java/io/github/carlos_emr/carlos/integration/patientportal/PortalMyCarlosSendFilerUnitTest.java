/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.StoredFile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Filing a clean file a patient sent through myCarlos as a document for the provider (issue #282). */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendFilerUnitTest {
    private static final String PROVIDER = "999998";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 'F', 'A', 'K', 'E'};

    @TempDir
    Path dir;

    private File documents;
    private PortalMyCarlosSendQuarantine quarantine;
    private final List<EDoc> added = new ArrayList<>();
    private final List<String> providers = new ArrayList<>();
    private final PortalMyCarlosSendFiler.Documents recording = (document, providerNo) -> {
        added.add(document);
        providers.add(providerNo);
        return 4100 + added.size();
    };

    @BeforeEach
    void setUp() throws IOException {
        documents = Files.createDirectories(dir.resolve("documents")).toFile();
        quarantine = new PortalMyCarlosSendQuarantine(dir.resolve("quarantine").toFile(), documents);
    }

    private StoredFile stored(String mediaType, byte[] bytes) throws IOException {
        String token = quarantine.store(new ByteArrayInputStream(bytes), bytes.length);
        return new StoredFile(UUID.randomUUID(), mediaType, bytes.length, new byte[32], token);
    }

    private PortalMyCarlosSendFiler.Filed file(StoredFile stored, String name, PortalMyCarlosSendFiler.Documents to)
            throws IOException {
        PortalMyCarlosSendFiler.Copied copied = PortalMyCarlosSendFiler.copy(quarantine, stored, documents);
        return PortalMyCarlosSendFiler.add(copied, name, 7, PROVIDER, "2026-12-16", documents, to);
    }

    private static byte[] pdf(int pages) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        org.openpdf.text.Document document = new org.openpdf.text.Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        for (int i = 0; i < pages; i++) {
            writer.setPageEmpty(false);
            document.newPage();
        }
        document.close();
        return out.toByteArray();
    }

    @Test
    @DisplayName("should file a clean file as the patient's document in the provider's inbox, under a generated name")
    void shouldFileACleanFile_asTheProvidersDocument() throws IOException {
        StoredFile stored = stored("image/png", PNG);

        PortalMyCarlosSendFiler.Filed filed = file(stored, "FAKE rash photo.png", recording);

        assertThat(filed.documentNo()).isEqualTo(4101);
        assertThat(filed.fileName()).isEqualTo("mycarlos-" + stored.attachmentId() + ".png");
        assertThat(Files.readAllBytes(new File(documents, filed.fileName()).toPath())).isEqualTo(PNG);
        assertThat(providers).containsExactly(PROVIDER);
        EDoc document = added.get(0);
        assertThat(document.getDescription()).isEqualTo("FAKE rash photo.png");
        assertThat(document.getFileName()).isEqualTo(filed.fileName());
        assertThat(document.getSource()).isEqualTo("mycarlos-patient");
        assertThat(document.getStatus()).isEqualTo('A');
        assertThat(document.getContentType()).isEqualTo("image/png");
        assertThat(document.getNumberOfPages()).isEqualTo(1);
        assertThat(document.getModule()).isEqualTo("demographic");
        assertThat(document.getModuleId()).isEqualTo("7");
        assertThat(document.getDocPublic()).isEqualTo("0");
        assertThat(document.getCreatorId()).isEqualTo(PROVIDER);
        assertThat(document.getResponsibleId()).isEqualTo(PROVIDER);
        assertThat(document.getObservationDate()).isEqualTo("2026-12-16");
        assertThat(document.getType()).isEmpty();
        assertThat(quarantine.holds(stored.token())).as("the quarantine copy is the caller's to discard").isTrue();
    }

    @Test
    @DisplayName("should count a PDF's pages")
    void shouldCountAPdfsPages_forAPdf() throws IOException {
        PortalMyCarlosSendFiler.Filed filed = file(stored("application/pdf", pdf(3)), "FAKE letter.pdf", recording);

        assertThat(added.get(0).getNumberOfPages()).isEqualTo(3);
        assertThat(filed.fileName()).endsWith(".pdf");
    }

    @Test
    @DisplayName("should leave nothing when a PDF cannot be read for its pages")
    void shouldLeaveNothing_whenAPdfCannotBeRead() throws IOException {
        StoredFile stored = stored("application/pdf", "%PDF-1.4 FAKE and nothing more".getBytes(StandardCharsets.US_ASCII));

        assertThatThrownBy(() -> PortalMyCarlosSendFiler.copy(quarantine, stored, documents)).isInstanceOf(Exception.class);

        assertThat(documents.list()).isEmpty();
    }

    @Test
    @DisplayName("should copy before the transaction and add nothing, and remove a copy whose rows were never added")
    void shouldCopyAlone_andDiscardACopyNeverAdded() throws IOException {
        StoredFile stored = stored("image/png", PNG);

        PortalMyCarlosSendFiler.Copied copied = PortalMyCarlosSendFiler.copy(quarantine, stored, documents);

        assertThat(copied.file()).exists();
        assertThat(copied.fileName()).isEqualTo("mycarlos-" + stored.attachmentId() + ".png");
        assertThat(copied.pages()).isEqualTo(1);
        assertThat(added).isEmpty();
        PortalMyCarlosSendFiler.discard(copied, documents);
        assertThat(documents.list()).isEmpty();
    }

    @Test
    @DisplayName("should cut a long name to the description column, keeping its extension")
    void shouldCutALongName_toTheColumn() throws IOException {
        file(stored("image/png", PNG), "FAKE ".repeat(80) + "scan.png", recording);

        String description = added.get(0).getDescription();
        assertThat(description.codePointCount(0, description.length())).isLessThanOrEqualTo(Document.DESCRIPTION_MAX_LENGTH);
        assertThat(description).startsWith("FAKE FAKE").endsWith(".png");
    }

    @Test
    @DisplayName("should file a file whose name was not kept under the fixed description")
    void shouldFileAnUnnamedFile_underTheFixedDescription() throws IOException {
        file(stored("image/png", PNG), null, recording);

        assertThat(added.get(0).getDescription()).isEqualTo("Sent by the patient through myCarlos");
    }

    @Test
    @DisplayName("should remove its copy when the rows cannot be added")
    void shouldRemoveItsCopy_whenTheRowsCannotBeAdded() throws IOException {
        StoredFile stored = stored("image/png", PNG);

        assertThatThrownBy(() -> file(stored, "FAKE.png", (document, providerNo) -> {
            throw new IOException("FAKE database down");
        })).hasMessage("FAKE database down");

        assertThat(documents.list()).isEmpty();
        assertThat(quarantine.holds(stored.token())).isTrue();
    }

    @Test
    @DisplayName("should never write over or remove a file already in the document directory")
    void shouldNeverTouch_aFileAlreadyThere() throws IOException {
        StoredFile stored = stored("image/png", PNG);
        Path taken = documents.toPath().resolve("mycarlos-" + stored.attachmentId() + ".png");
        Files.write(taken, "FAKE earlier file".getBytes(StandardCharsets.US_ASCII));

        assertThatThrownBy(() -> file(stored, "FAKE.png", recording)).isInstanceOf(FileAlreadyExistsException.class);

        assertThat(Files.readString(taken)).isEqualTo("FAKE earlier file");
        assertThat(added).isEmpty();
    }

    @Test
    @DisplayName("should remove its copy when the caller's transaction rolls back, and keep it on a commit")
    void shouldFollowTheCallersTransaction_forItsCopy() throws IOException {
        for (int status : new int[] {TransactionSynchronization.STATUS_ROLLED_BACK, TransactionSynchronization.STATUS_COMMITTED}) {
            TransactionSynchronizationManager.initSynchronization();
            PortalMyCarlosSendFiler.Filed filed;
            try {
                filed = file(stored("image/png", PNG), "FAKE.png", recording);
                for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                    synchronization.afterCompletion(status);
                }
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
            assertThat(new File(documents, filed.fileName()).exists()).as("status " + status)
                    .isEqualTo(status == TransactionSynchronization.STATUS_COMMITTED);
        }
    }

    @Test
    @DisplayName("should name each allowed type's file by its type, and refuse any other type")
    void shouldNameEachType_byItsType() {
        assertThat(Arrays.asList("application/pdf", "image/jpeg", "image/png", "image/heic", "video/mp4",
                "video/quicktime", "video/webm").stream().map(PortalMyCarlosSendFiler::extension).toList())
                .containsExactly("pdf", "jpg", "png", "heic", "mp4", "mov", "webm");
        assertThatThrownBy(() -> PortalMyCarlosSendFiler.extension("text/html"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
