/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** A successful HTTP status for an image does not prove that an actual chart can be rendered. */
@Tag("form")
class NativeGraphAssetUnitTest {
    @ParameterizedTest
    @CsvSource({"BCAR2020_ref_pg1_top.png,1126,932", "BCAR2020_ref_pg2_top.png,1126,932"})
    void backgroundsAndMarkersDecodeAtTheCalibratedDimensions(String file, int width, int height) throws Exception {
        var path = Path.of("src/main/webapp/form/graphics", file);
        try (var stream = Files.newInputStream(path)) {
            var image = ImageIO.read(stream);
            assertNotNull(image, file);
            assertEquals(width, image.getWidth(), file);
            assertEquals(height, image.getHeight(), file);
        }
    }
}
