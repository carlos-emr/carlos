/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Modifications by CARLOS Contributors, 2026: adapted to Spring MVC EFormImageLibraryController.
 */
package io.github.carlos_emr.carlos.eform.upload;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ConcurrentModel;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.eform.EFormImageFolder;
import io.github.carlos_emr.carlos.eform.service.EFormImageLibraryService;
import io.github.carlos_emr.carlos.eform.web.EFormImageLibraryController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

@DisplayName("eForm upload filename validation")
@Tag("unit")
@Tag("security")
class EFormUploadFilenameValidationUnitTest extends CarlosUnitTestBase {

    @TempDir
    private Path tempDir;

    private EFormImageLibraryController controller() {
        return new EFormImageLibraryController(new EFormImageLibraryService(mock(EFormDao.class)));
    }

    @Test
    @DisplayName("image upload should reject hidden filename before writing")
    void shouldRejectImageUpload_whenFilenameIsHidden() throws Exception {
        Path images = Files.createDirectory(tempDir.resolve("images"));
        MockMultipartFile upload = new MockMultipartFile(
                "image", ".hidden.png", "image/png", "FAKE hidden image".getBytes(StandardCharsets.UTF_8));
        PageMessages messages = PageRequests.messages(Locale.ENGLISH);
        ConcurrentModel model = new ConcurrentModel();

        try (var folders = mockStatic(EFormImageFolder.class)) {
            folders.when(EFormImageFolder::getImageFolder).thenReturn(images.toFile());
            controller().upload(upload, messages, model);
        }

        assertThat(model.getAttribute("status")).isNull();
        assertThat(messages.errors()).anySatisfy(error -> assertThat(error).contains("Invalid filename"));
        assertThat(images).isEmptyDirectory();
    }

    @Test
    @DisplayName("image upload should refuse a destination symlink pointing outside the image folder")
    void shouldRefuseImageUpload_whenDestinationSymlinkPointsOutsideFolder() throws Exception {
        Path foreign = Files.createDirectory(tempDir.resolve("foreign"));
        Path images = Files.createDirectory(tempDir.resolve("images"));
        Path outside = Files.writeString(foreign.resolve("outside.png"), "FAKE outside upload root");
        Path alias = Files.createSymbolicLink(images.resolve("diagram.png"), outside);
        MockMultipartFile upload = new MockMultipartFile(
                "image", "diagram.png", "image/png", "FAKE replacement image".getBytes(StandardCharsets.UTF_8));
        PageMessages messages = PageRequests.messages(Locale.ENGLISH);
        ConcurrentModel model = new ConcurrentModel();

        try (var folders = mockStatic(EFormImageFolder.class)) {
            folders.when(EFormImageFolder::getImageFolder).thenReturn(images.toFile());
            controller().upload(upload, messages, model);
        }

        assertThat(model.getAttribute("status")).isNull();
        assertThat(messages.errors()).anySatisfy(error -> assertThat(error).contains("Upload failed"));
        assertThat(Files.isSymbolicLink(alias)).isTrue();
        assertThat(Files.readString(outside)).isEqualTo("FAKE outside upload root");
        try (var entries = Files.list(images)) {
            assertThat(entries.toList()).containsExactlyInAnyOrder(alias, images.resolve("extractFolder"));
        }
    }

    @Test
    @DisplayName("image upload should refuse a destination alias changed after path validation")
    void shouldRefuseChangedDestination_whenAliasEscapesAfterPathValidation() throws Exception {
        Path foreign = Files.createDirectory(tempDir.resolve("foreign"));
        Path images = Files.createDirectory(tempDir.resolve("images"));
        Path accepted = Files.writeString(images.resolve("accepted.png"), "FAKE accepted image");
        Path outside = Files.writeString(foreign.resolve("outside.png"), "FAKE outside upload root");
        Path alias = Files.createSymbolicLink(images.resolve("diagram.png"), accepted);
        MockMultipartFile upload = new MockMultipartFile(
                "image", "diagram.png", "image/png", "FAKE replacement image".getBytes(StandardCharsets.UTF_8));
        PageMessages messages = PageRequests.messages(Locale.ENGLISH);
        ConcurrentModel model = new ConcurrentModel();

        try (var folders = mockStatic(EFormImageFolder.class);
             var validation = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS)) {
            folders.when(EFormImageFolder::getImageFolder).thenReturn(images.toFile());
            validation.when(() -> PathValidationUtils.validatePath("diagram.png", images.toFile()))
                    .thenAnswer(call -> {
                        // Both path checks are real. Swap only the alias after validatePath has
                        // accepted its original target, before the service publishes the staged file.
                        Object destination = call.callRealMethod();
                        Files.delete(alias);
                        Files.createSymbolicLink(alias, outside);
                        return destination;
                    });
            controller().upload(upload, messages, model);
        }

        assertThat(model.getAttribute("status")).isNull();
        assertThat(messages.errors()).anySatisfy(error -> assertThat(error).contains("Upload failed"));
        assertThat(Files.isSymbolicLink(alias)).isTrue();
        assertThat(Files.readString(accepted)).isEqualTo("FAKE accepted image");
        assertThat(Files.readString(outside)).isEqualTo("FAKE outside upload root");
        try (var entries = Files.list(images)) {
            assertThat(entries.toList()).containsExactlyInAnyOrder(accepted, alias, images.resolve("extractFolder"));
        }
    }
}
