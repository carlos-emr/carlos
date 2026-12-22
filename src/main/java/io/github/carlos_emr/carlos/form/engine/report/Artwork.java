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
package io.github.carlos_emr.carlos.form.engine.report;

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import com.github.benmanes.caffeine.cache.Cache;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import javax.imageio.ImageIO;
import org.openpdf.text.Image;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfImportedPage;
import org.openpdf.text.pdf.PdfReader;

/** Page art of a package. Only media of the plan can be read, and only while they are the reviewed bytes. */
final class Artwork {
    /** Greatest number of pixels that is decoded: a Letter page at 600 dpi. */
    private static final long MAX_PIXELS = 34_000_000;
    private final Map<String, FormPlan.Asset> assets;
    private final Cache<Ink, PageInk> inks;
    private final Map<String, byte[]> contents = new HashMap<>();
    private final Map<String, PdfReader> readers = new HashMap<>();
    private final Map<String, Image> images = new HashMap<>();

    /** What decides which places of a page the art prints on. */
    record Ink(String sha256, int page, float width, float height) { }

    /** @param inks outlives this report, because looking at the art takes much longer than printing it */
    Artwork(Map<String, FormPlan.Asset> assets, Cache<Ink, PageInk> inks) {
        this.assets = assets;
        this.inks = inks;
    }

    /** What the art prints at the lower edge of a page of this size. */
    PageInk ink(Located background, float width, float height) {
        String path = background.text("asset", "");
        int page = page(background);
        return inks.get(new Ink(asset(path).sha256(), page, width, height), _ -> {
            try {
                return isPdf(path) ? PageInk.ofPdf(content(path), page, width, height) : PageInk.ofImage(content(path), width, height);
            } catch (IOException error) {
                throw new UncheckedIOException(path + " cannot be read", error);
            }
        });
    }

    byte[] content(String path) {
        return contents.computeIfAbsent(path, key -> {
            FormPlan.Asset asset = asset(key);
            try {
                byte[] bytes = Files.readAllBytes(asset.file());
                if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(asset.sha256()))
                    throw new IllegalStateException(key + " is not the reviewed file");
                return bytes;
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            } catch (NoSuchAlgorithmException error) {
                throw new IllegalStateException(error);
            }
        });
    }

    String contentType(String path) {
        return asset(path).contentType();
    }

    private FormPlan.Asset asset(String path) {
        FormPlan.Asset asset = assets.get(path);
        if (asset == null) throw new IllegalStateException(path + " is not part of the package");
        return asset;
    }

    /** Width and height in points for a PDF page, in pixels for an image. */
    float[] size(Located background) {
        String path = background.text("asset", "");
        if (isPdf(path)) {
            Rectangle page = reader(path).getPageSizeWithRotation(page(background));
            return new float[] {page.getWidth(), page.getHeight()};
        }
        Image image = image(path);
        return new float[] {image.getWidth(), image.getHeight()};
    }

    /** Fills a page of the given size. */
    void draw(Located background, Paper paper, float width, float height) {
        String path = background.text("asset", "");
        PdfContentByte canvas = paper.canvas();
        if (!isPdf(path)) {
            canvas.addImage(image(path), width, 0, 0, height, 0, 0);
            return;
        }
        PdfReader reader = reader(path);
        int number = page(background);
        PdfImportedPage page = paper.imported(reader, number);
        Rectangle shown = reader.getPageSizeWithRotation(number);
        float x = width / shown.getWidth();
        float y = height / shown.getHeight();
        Rectangle box = reader.getPageSize(number);
        float left = box.getLeft();
        float bottom = box.getBottom();
        switch (Math.floorMod(reader.getPageRotation(number), 360)) {
            case 90 -> canvas.addTemplate(page, 0, -y, x, 0, -bottom * x, height + left * y);
            case 180 -> canvas.addTemplate(page, -x, 0, 0, -y, width + left * x, height + bottom * y);
            case 270 -> canvas.addTemplate(page, 0, y, -x, 0, width + bottom * x, -left * y);
            default -> canvas.addTemplate(page, x, 0, 0, y, -left * x, -bottom * y);
        }
    }

    private boolean isPdf(String path) {
        return "application/pdf".equals(contentType(path));
    }

    private static int page(Located background) {
        return background.node().path("page").asInt(1);
    }

    private PdfReader reader(String path) {
        return readers.computeIfAbsent(path, key -> {
            try {
                return new PdfReader(content(key));
            } catch (IOException error) {
                throw new UncheckedIOException(key + " cannot be read as PDF", error);
            }
        });
    }

    private Image image(String path) {
        return images.computeIfAbsent(path, key -> {
            byte[] bytes = content(key);
            try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                var decoders = ImageIO.getImageReaders(input);
                if (!decoders.hasNext()) throw new IllegalStateException(key + " is not an image");
                var decoder = decoders.next();
                try {
                    decoder.setInput(input, true, true);
                    if ((long) decoder.getWidth(0) * decoder.getHeight(0) > MAX_PIXELS) throw new IllegalStateException(key + " has too many pixels");
                } finally {
                    decoder.dispose();
                }
                return Image.getInstance(bytes);
            } catch (IOException error) {
                throw new UncheckedIOException(key + " cannot be read as an image", error);
            }
        });
    }
}
