/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.fail;

@Tag("unit")
@Tag("eform")
@DisplayName("Visual editor PDF page publication")
class EFormPdfPagesUnitTest {
    private static final String ONE = "pdf-" + "1".repeat(32) + ".png";
    private static final String TWO = "pdf-" + "2".repeat(32) + ".png";
    private static final String HTML = "${oscar_image_path}" + ONE + " ${oscar_image_path}" + TWO;
    @TempDir Path images;

    private static String png(int width) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    private static ObjectNode pages(String[] names, String... pngs) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        var nameArray = node.putArray("names");
        for (String name : names) {
            nameArray.add(name);
        }
        node.put("pngs", String.join(",", pngs));
        return node;
    }

    private static ObjectNode pages() throws IOException {
        return pages(new String[] { ONE, TWO }, png(3), png(4));
    }

    @Test
    void shouldRecognizeReservedNames_whenLibraryUsesDifferentCase() {
        String upper = "PDF-" + "A".repeat(32) + ".PNG";
        String dated = "PDF-20261213-" + "B".repeat(32) + ".PNG";
        assertThat(EFormPdfPages.canonicalPageName(null)).isNull();
        assertThat(EFormPdfPages.isPageName(null)).isFalse();
        assertThat(EFormPdfPages.pageDate(null)).isNull();
        assertThat(EFormPdfPages.canonicalPageName(upper)).isEqualTo("pdf-" + "a".repeat(32) + ".png");
        assertThat(EFormPdfPages.canonicalPageName(dated)).isEqualTo("pdf-20261213-" + "b".repeat(32) + ".png");
        assertThat(EFormPdfPages.pageDate(dated)).isEqualTo(java.time.LocalDate.of(2026, 12, 13));
        assertThat(EFormPdfPages.pageDate(upper)).isNull();
        assertThat(EFormPdfPages.canonicalPageName("pdf-20260230-" + "b".repeat(32) + ".png")).isNull();
        assertThat(EFormPdfPages.pageDate("pdf-20260230-" + "b".repeat(32) + ".png")).isNull();
        assertThat(EFormPdfPages.isPageName(upper)).isTrue();
        assertThat(EFormPdfPages.isPageName(dated)).isTrue();
        assertThat(EFormPdfPages.isPageName("ordinary.png")).isFalse();
        assertThat(EFormPdfPages.canonicalPageName(upper + ".bak")).isNull();
        assertThat(EFormPdfPages.currentPageDate()).matches("\\d{8}");
    }

    @Test
    @DisplayName("should publish both images before saving the template")
    void shouldPublishBothImages_whenSavingTemplate() throws Exception {
        String dated = "pdf-" + EFormPdfPages.currentPageDate() + "-" + "9".repeat(32) + ".png";
        String past = "pdf-20260101-" + "8".repeat(32) + ".png";
        String datedHtml = "${oscar_image_path}" + dated + " ${oscar_image_path}" + past;
        EFormPdfPages.publish(images.toFile(), pages(new String[] { dated, past }, png(3), png(4)), datedHtml, () -> {
            assertThat(images.resolve(dated)).isRegularFile();
            assertThat(images.resolve(past)).isRegularFile();
        });
        assertThat(ImageIO.read(images.resolve(past).toFile()).getWidth()).isEqualTo(4);
    }

    @Test
    @DisplayName("should reuse identical images on retry and preserve them if a later save fails")
    void shouldKeepExistingImages_whenRetryFails() throws Exception {
        EFormPdfPages.publish(images.toFile(), pages(), HTML, () -> { });
        EFormPdfPages.publish(images.toFile(), pages(), HTML, () -> { });
        Files.delete(images.resolve(TWO));
        var directory = images.toFile();
        var batch = pages();
        Runnable failingSave = () -> { throw new IllegalStateException("test"); };
        assertThatThrownBy(() -> EFormPdfPages.publish(directory, batch, HTML, failingSave))
                .isInstanceOf(IllegalStateException.class);
        assertThat(images.resolve(ONE)).isRegularFile();
        assertThat(images.resolve(TWO)).doesNotExist();
    }

    @Test
    @DisplayName("should only roll back new images on a collision")
    void shouldRollbackNewImages_whenNameCollides() throws Exception {
        Files.writeString(images.resolve(TWO), "existing");
        var batch = pages();
        assertThatThrownBy(() -> EFormPdfPages.publish(images.toFile(), batch, HTML, () -> fail()))
                .isInstanceOf(IOException.class);
        assertThat(images.resolve(ONE)).doesNotExist();
        assertThat(Files.readString(images.resolve(TWO))).isEqualTo("existing");
    }

    @Test
    @DisplayName("should remove provisional assets on a failed database save")
    void shouldUndoPublication_whenSaveFails() throws IOException {
        var directory = images.toFile();
        var batch = pages();
        Runnable failingSave = () -> { throw new IllegalStateException("test"); };
        assertThatThrownBy(() -> EFormPdfPages.publish(directory, batch, HTML, failingSave))
                .isInstanceOf(IllegalStateException.class);
        assertThat(images.resolve(ONE)).doesNotExist();
        assertThat(images.resolve(TWO)).doesNotExist();
    }

    @Test
    @DisplayName("should reject invalid names, bad images and oversized or unreferenced pages")
    void shouldRejectInvalidBatch_whenAnyPageInvalid() throws Exception {
        ObjectNode extraField = pages().put("extra", "nope");
        ObjectNode nonArrayNames = JsonNodeFactory.instance.objectNode().put("names", ONE).put("pngs", png(3));
        ObjectNode missingPngs = JsonNodeFactory.instance.objectNode();
        missingPngs.putArray("names").add(ONE);
        ObjectNode nullName = JsonNodeFactory.instance.objectNode();
        nullName.putArray("names").addNull();
        nullName.put("pngs", png(3));
        ObjectNode tooMany = JsonNodeFactory.instance.objectNode();
        var manyNames = tooMany.putArray("names");
        var manyPngs = new StringBuilder();
        String small = png(2);
        for (int i = 0; i < 21; i++) {
            manyNames.add(ONE);
            if (i > 0) manyPngs.append(',');
            manyPngs.append(small);
        }
        tooMany.put("pngs", manyPngs.toString());
        String future = "pdf-20991231-" + "5".repeat(32) + ".png";
        String tooOld = "pdf-20251231-" + "6".repeat(32) + ".png";
        String badDate = "pdf-20260230-" + "7".repeat(32) + ".png";
        String badDateHtml = HTML + " ${oscar_image_path}" + future + " ${oscar_image_path}" + tooOld
                + " ${oscar_image_path}" + badDate;
        for (var batch : java.util.List.of(
                JsonNodeFactory.instance.arrayNode(),
                JsonNodeFactory.instance.objectNode(),
                extraField,
                nonArrayNames,
                missingPngs,
                nullName,
                tooMany,
                pages(new String[] {}),
                pages(new String[] { ONE, TWO }, png(3)),
                pages(new String[] { ONE, ONE }, png(3), png(4)),
                pages(new String[] { ONE, TWO }, png(3), ""),
                pages(new String[] { ONE, "logo.png" }, png(3), png(4)),
                pages(new String[] { future }, png(3)),
                pages(new String[] { tooOld }, png(3)),
                pages(new String[] { badDate }, png(3)),
                pages(new String[] { ONE, TWO }, png(3), "bad!"),
                pages(new String[] { ONE, TWO }, png(3), png(2001)),
                pages(new String[] { ONE, TWO }, png(3), "AAAA"))) {
            assertThatThrownBy(() -> EFormPdfPages.publish(images.toFile(), batch, badDateHtml, () -> fail()))
                    .isInstanceOf(IOException.class);
        }
        var unreferenced = pages();
        assertThatThrownBy(() -> EFormPdfPages.publish(images.toFile(), unreferenced, "", () -> fail()))
                .isInstanceOf(IOException.class);
        assertThat(images.resolve(ONE)).doesNotExist();
    }
}
