/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * Maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.apache.logging.log4j.Level;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for {@link QrCodeUtils} QR code generation utilities.
 *
 * @since 2026-03-31
 */
@DisplayName("QrCodeUtils Unit Tests")
@Tag("unit") @Tag("fast") @Tag("utility")
class QrCodeUtilsUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"https://example.com", "CARLOS café 中文"})
    @DisplayName("should round-trip ASCII and Unicode text through a single QR code")
    void shouldGeneratePng_forValidContent(String payload) throws Exception {
        byte[] png = QrCodeUtils.toSingleQrCodePng(payload, ErrorCorrectionLevel.M, 8);
        assertThat(png).isNotNull().hasSizeGreaterThan(0);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
        var source = new RGBLuminanceSource(image.getWidth(), image.getHeight(), pixels);
        var bitmap = new BinaryBitmap(new HybridBinarizer(source));
        assertThat(new QRCodeReader().decode(bitmap).getText()).isEqualTo(payload);
    }

    @Test
    @DisplayName("should generate valid PNGs with different error correction levels")
    void shouldGeneratePng_withDifferentErrorLevels() throws Exception {
        byte[] pngL = QrCodeUtils.toSingleQrCodePng("test", ErrorCorrectionLevel.L, 4);
        byte[] pngH = QrCodeUtils.toSingleQrCodePng("test", ErrorCorrectionLevel.H, 4);

        assertThat(pngL).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
        assertThat(pngH).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');

        BufferedImage imageL = ImageIO.read(new ByteArrayInputStream(pngL));
        BufferedImage imageH = ImageIO.read(new ByteArrayInputStream(pngH));
        assertThat(imageL).isNotNull();
        assertThat(imageH).isNotNull();
        assertThat(imageH.getWidth()).isEqualTo(imageL.getWidth());
        assertThat(imageH.getHeight()).isEqualTo(imageL.getHeight());
    }

    @Test
    @DisplayName("should generate valid PNG header bytes")
    void shouldGenerateValidPngHeader_forGeneratedPng() throws Exception {
        byte[] png = QrCodeUtils.toSingleQrCodePng("test", ErrorCorrectionLevel.M, 4);
        assertThat(png).isNotNull().hasSizeGreaterThanOrEqualTo(4);
        // PNG magic number: 0x89 0x50 0x4E 0x47
        assertThat(png[0] & 0xFF).isEqualTo(0x89);
        assertThat(png[1]).isEqualTo((byte) 'P');
        assertThat(png[2]).isEqualTo((byte) 'N');
        assertThat(png[3]).isEqualTo((byte) 'G');
    }

    @Test
    @DisplayName("should throw IllegalArgumentException for empty content")
    void shouldThrowException_forEmptyContent() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> QrCodeUtils.toSingleQrCodePng("", ErrorCorrectionLevel.M, 4))
                .withMessageContaining("empty contents");
    }

    @ParameterizedTest
    @CsvSource({"L,2953", "M,2331", "Q,1663", "H,1273"})
    void shouldSplitAtByteCapacity_forEachCorrectionLevel(ErrorCorrectionLevel level, int capacity) throws Exception {
        String first = "a".repeat(capacity);
        byte[] png = QrCodeUtils.toMultipleQrCodePngs(first + "b", level,
                QrCodeUtils.QrCodesOrientation.VERTICAL, 2);
        assertThat(decodeVerticalStrip(png)).containsExactly(first, "b");
    }

    @Test
    void shouldRoundTripLongPrescription_withUtf8AcrossHighCorrectionCodes() throws Exception {
        String order = "RXO|Synthetic medication|1|tablet\rNTE|1|L|Prendre un comprimé après le déjeuner\r";
        String prefix = "MSH|Synthetic prescription|\r" + order.repeat(12);
        // Leave two bytes in the first code. The four-byte symbol must start the next code.
        String first = prefix + "x".repeat(1270 - prefix.getBytes(StandardCharsets.UTF_8).length);
        String payload = first + "💊" + order.repeat(23);
        byte[] png = QrCodeUtils.toMultipleQrCodePngs(payload, ErrorCorrectionLevel.H,
                QrCodeUtils.QrCodesOrientation.VERTICAL, 2);
        List<String> parts = decodeVerticalStrip(png);
        assertThat(parts).hasSize(3);
        assertThat(parts.get(0)).isEqualTo(first);
        assertThat(String.join("", parts)).isEqualTo(payload);
    }

    @Test
    void shouldRejectUnencodableSegments_withoutReplacingCharacters() {
        assertThatIllegalArgumentException().isThrownBy(() -> QrCodeUtils.toMultipleQrCodePngs(
                "é", ErrorCorrectionLevel.H, QrCodeUtils.QrCodesOrientation.VERTICAL, null, 1, 2));
        assertThatThrownBy(() -> QrCodeUtils.toMultipleQrCodePngs(
                "\uD83D", ErrorCorrectionLevel.H, QrCodeUtils.QrCodesOrientation.VERTICAL, 2))
                .isInstanceOf(MalformedInputException.class);
    }

    private static List<String> decodeVerticalStrip(byte[] png) throws Exception {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        List<String> parts = new ArrayList<>();
        int row = 0;
        while (row < image.getHeight()) {
            // The opaque squares may have different sizes. Transparent rows separate them.
            int top = row;
            while (row < image.getHeight() && (image.getRGB(0, row) >>> 24) != 0) row++;
            int size = row - top;
            int[] pixels = image.getRGB(0, top, size, size, null, 0, size);
            var bitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(size, size, pixels)));
            parts.add(new QRCodeReader().decode(bitmap, Map.of(DecodeHintType.PURE_BARCODE, true)).getText());
            while (row < image.getHeight() && (image.getRGB(0, row) >>> 24) == 0) row++;
        }
        return parts;
    }

    @Test
    void shouldPreserveMultipleChunks_withoutLoggingTheirContents() throws Exception {
        String payload = "SYNTHETIC5322PATIENT" + "X".repeat(80) + "SYNTHETIC5322MEDICATION";
        try (LogCapture logs = LogCapture.forLogger(QrCodeUtils.class)) {
            byte[] png = QrCodeUtils.toMultipleQrCodePngs(payload, ErrorCorrectionLevel.M,
                    QrCodeUtils.QrCodesOrientation.VERTICAL, 20, 50, 4);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
            var source = new com.google.zxing.RGBLuminanceSource(image.getWidth(), image.getHeight(), pixels);
            var bitmap = new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(source));
            var codes = new com.google.zxing.multi.qrcode.QRCodeMultiReader().decodeMultiple(bitmap);
            String restored = java.util.Arrays.stream(codes)
                    .sorted(java.util.Comparator.comparingDouble(code -> code.getResultPoints()[0].getY()))
                    .map(com.google.zxing.Result::getText).collect(java.util.stream.Collectors.joining());
            assertThat(restored).isEqualTo(payload);
            assertThat(logs.events()).anyMatch(event -> event.getLevel() == Level.DEBUG);
            assertThat(String.join("\n", logs.messages()))
                    .contains("chunkIndex=0", "chunkIndex=1", "chunkIndex=2")
                    .doesNotContain("SYNTHETIC5322PATIENT", "SYNTHETIC5322MEDICATION", payload, "XXXXX");
        }
    }
}
