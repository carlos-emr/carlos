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
package io.github.carlos_emr.carlos.eform.util;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.utility.FileValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit") @Tag("fast") @Tag("eform")
class EFormAssetPathUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"clinic/site 1/banner.png", "group/visit[2].JPG", "clinic/style.css",
            "clinic/pre-fill.js", "clinic/list.json", "clinic/one+two.svg", "clinic/visite été.png"})
    void shouldKeepExactSpelling_whenAReferenceHasAlreadyBeenDecoded(String asset) {
        assertThat(EFormAssetPath.validate(asset)).isEqualTo(asset);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/root.png", "clinic//file.png", "clinic/", "clinic/image.png/", "clinic/../file.png", "./image.png",
            "clinic/.other/file.png", "clinic/.image.png", "clinic/sub\\image.png"})
    void shouldRejectNonAssetReferences_whenAnImportedFormUsesFolders(String name) {
        assertThatThrownBy(() -> EFormAssetPath.validate(name)).isInstanceOf(FileValidationException.class);
    }

    @Test
    void shouldKeepPlusAndSpaceNamesDistinct_whenCollectingAssetsForPrint() {
        String html = "<img src='/carlos/EFormImageViewForPdfGenerationServlet?imagefile=clinic/a+b.png'>"
                + "<img src='/carlos/EFormImageViewForPdfGenerationServlet?imagefile=clinic/a%2Bb.png'>";

        assertThat(EFormRenderPdfHtmlComposer.referencedImageFiles(html))
                .containsExactlyInAnyOrder("clinic/a b.png", "clinic/a+b.png");
    }

    @Test
    void shouldLimitDirectoryHandles_whenAnAssetIsDeeplyNested() {
        String name = "one/".repeat(32) + "logo.png";
        assertThatThrownBy(() -> EFormAssetPath.validate(name)).isInstanceOf(FileValidationException.class);
    }

    @Test
    void shouldKeepFlatAssetsOnTheExistingRoute_whenCalledWithoutADirectory() {
        assertThatThrownBy(() -> EFormAssetPath.serveNested("flat.png", null))
                .isInstanceOf(FileValidationException.class);
    }
}
