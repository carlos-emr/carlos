/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.eform.service.EFormImageLibraryService;
import io.github.carlos_emr.carlos.eform.web.EFormImageLibraryController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ConcurrentModel;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;


/** Run as an unprivileged user to exercise real filesystem access refusal. */
@Tag("integration")
@org.junit.jupiter.api.parallel.Isolated("Temporarily selects the portable metadata path")
class EFormImageUploadFilesystemIntegrationTest extends CarlosUnitTestBase {
    @TempDir Path scratch;

    @ParameterizedTest @ValueSource(strings={"missing","writable","read-only","write-only"})
    void shouldHonorEffectiveDestinationAccess_beforeAtomicReplacement(String mode) throws Exception {
        Path images=Files.createDirectory(scratch.resolve("images"));
        Path destination=images.resolve("owned.png");
        boolean exists=!mode.equals("missing");
        if(exists)Files.writeString(destination,"FAKE previous image");
        boolean posix=Files.getFileStore(images).supportsFileAttributeView("posix");
        if(posix && mode.equals("read-only"))Files.setPosixFilePermissions(destination,
                PosixFilePermissions.fromString("r--r--r--"));
        if(posix && mode.equals("write-only"))Files.setPosixFilePermissions(destination,
                PosixFilePermissions.fromString("-w-------"));
        var originalPermissions=posix && exists ? Files.getPosixFilePermissions(destination) : null;
        boolean unreadable="Linux".equals(System.getProperty("os.name")) && exists && !Files.isReadable(destination);
        boolean allowed=!exists || Files.isWritable(destination) && !unreadable;
        var upload=new MockMultipartFile("image","owned.png","image/png","FAKE replacement image".getBytes(StandardCharsets.UTF_8));
        var messages=PageRequests.messages();
        var model=new ConcurrentModel();
        try(var folders=mockStatic(EFormImageFolder.class)) {
            folders.when(EFormImageFolder::getImageFolder).thenReturn(images.toFile());
            new EFormImageLibraryController(new EFormImageLibraryService(null)).upload(upload,messages,model);
            assertEquals(allowed?"uploaded":null,model.getAttribute("status"));
            assertEquals(!allowed,messages.hasErrors());
            if(unreadable)assertTrue(messages.errors().stream().anyMatch(message -> message.contains("read and write access")));
        }
        if(originalPermissions!=null)assertEquals(originalPermissions,Files.getPosixFilePermissions(destination));
        if(posix && !Files.isReadable(destination))Files.setPosixFilePermissions(destination,
                PosixFilePermissions.fromString("rw-------"));
        assertEquals(allowed?"FAKE replacement image":"FAKE previous image",Files.readString(destination));
        try(var entries=Files.list(images)) {
            assertEquals(java.util.Set.of(destination,images.resolve("extractFolder")),new java.util.HashSet<>(entries.toList()));
        }
    }

    @Test
    void shouldKeepPortableReplacement_whenTheLinuxCopierDoesNotApply() throws Exception {
        String existingOs = System.getProperty("os.name");
        try {
            System.setProperty("os.name", "Portable test");
            shouldHonorEffectiveDestinationAccess_beforeAtomicReplacement("writable");
        } finally {
            System.setProperty("os.name", existingOs);
        }
    }
}
