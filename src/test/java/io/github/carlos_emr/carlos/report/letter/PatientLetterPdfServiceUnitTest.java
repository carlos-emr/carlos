/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.letter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.UserPrincipal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderDegradation;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderRequest;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderResult;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderSource;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException.Reason;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Mocked renderer unit tests for {@link PatientLetterPdfService}.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterPdfService")
@Tag("unit")
@Tag("report")
class PatientLetterPdfServiceUnitTest {

    private static byte[] minimalPdf() {
        try (var document = new PDDocument(); var out = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Test
    void shouldPassOnlyAnEmptyPrivateDirectory_toTheRenderer() throws Exception {
        HtmlPdfRenderService renderer = mock(HtmlPdfRenderService.class);
        AtomicReference<Path> capturedBase = new AtomicReference<>();
        byte[] pdf = minimalPdf();
        when(renderer.render(any())).thenAnswer(invocation -> {
            HtmlPdfRenderRequest req = invocation.getArgument(0);
            assertThat(req.source()).isEqualTo(HtmlPdfRenderSource.PATIENT_LETTER);
            assertThat(req.baseDirectory()).isNotNull();
            assertThat(req.allowedDirectories()).containsExactly(req.baseDirectory());
            assertThat(Files.isDirectory(req.baseDirectory())).isTrue();
            try (var files = Files.list(req.baseDirectory())) {
                assertThat(files.toList()).isEmpty();
            }
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(req.baseDirectory());
            assertThat(perms).containsExactlyInAnyOrder(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE);
            capturedBase.set(req.baseDirectory());
            return new HtmlPdfRenderResult(pdf, Set.of());
        });

        byte[] rendered = new PatientLetterPdfService(renderer).render("<!DOCTYPE html><html><body><p>Hi</p></body></html>");

        assertThat(rendered).isEqualTo(pdf);
        assertThat(capturedBase.get()).isNotNull();
        assertThat(Files.exists(capturedBase.get())).isFalse();
    }

    @ParameterizedTest
    @EnumSource(names = {"SAFE_MODE", "TEXT_ONLY", "IMAGE_UNAVAILABLE", "FALLBACK_FONT_UNAVAILABLE"})
    void shouldRefuseLetter_whenTheRenderDegraded(HtmlPdfRenderDegradation degradation) throws Exception {
        HtmlPdfRenderService renderer = mock(HtmlPdfRenderService.class);
        when(renderer.render(any())).thenReturn(new HtmlPdfRenderResult(minimalPdf(), EnumSet.of(degradation)));

        var service = new PatientLetterPdfService(renderer);
        assertThatThrownBy(() -> service.render("<!DOCTYPE html><html><body><p>Hi</p></body></html>"))
                .isInstanceOfSatisfying(PatientLetterRenderException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(Reason.NOT_PRINTABLE));
    }

    @Test
    void shouldAcceptLetter_whenOnlyInfoLevelDegradationsOccurred() throws Exception {
        HtmlPdfRenderService renderer = mock(HtmlPdfRenderService.class);
        byte[] pdf = minimalPdf();
        when(renderer.render(any())).thenReturn(new HtmlPdfRenderResult(
                pdf,
                EnumSet.of(
                        HtmlPdfRenderDegradation.IMAGE_DOWNSCALED,
                        HtmlPdfRenderDegradation.IMAGE_CONVERTED,
                        HtmlPdfRenderDegradation.MARGINS_REDUCED,
                        HtmlPdfRenderDegradation.RTL_BEST_EFFORT)));

        byte[] rendered = new PatientLetterPdfService(renderer).render("<!DOCTYPE html><html><body><p>Hi</p></body></html>");

        assertThat(rendered).isEqualTo(pdf);
    }

    @Test
    void shouldRetryThenReportBusy_whenImagesWereOmitted() throws Exception {
        HtmlPdfRenderService renderer = mock(HtmlPdfRenderService.class);
        when(renderer.render(any())).thenReturn(new HtmlPdfRenderResult(
                minimalPdf(), EnumSet.of(HtmlPdfRenderDegradation.IMAGES_OMITTED_FOR_MEMORY)));

        var service = new PatientLetterPdfService(renderer);
        assertThatThrownBy(() -> service.render("<!DOCTYPE html><html><body><p>Hi</p></body></html>"))
                .isInstanceOfSatisfying(PatientLetterRenderException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(Reason.BUSY));
        verify(renderer, times(PatientLetterPdfService.RENDER_ATTEMPTS)).render(any());
    }

    @Test
    void shouldReturnSecondAttempt_whenImagesWereOmittedOnce() throws Exception {
        HtmlPdfRenderService renderer = mock(HtmlPdfRenderService.class);
        byte[] pdf = minimalPdf();
        when(renderer.render(any()))
                .thenReturn(new HtmlPdfRenderResult(pdf, EnumSet.of(HtmlPdfRenderDegradation.IMAGES_OMITTED_FOR_MEMORY)))
                .thenReturn(new HtmlPdfRenderResult(pdf, Set.of()));

        byte[] rendered = new PatientLetterPdfService(renderer).render("<!DOCTYPE html><html><body><p>Hi</p></body></html>");

        assertThat(rendered).isEqualTo(pdf);
        verify(renderer, times(2)).render(any());
    }

    @Test
    void shouldReportNotPrintable_whenTheRendererThrows() throws Exception {
        HtmlPdfRenderService renderer = mock(HtmlPdfRenderService.class);
        when(renderer.render(any())).thenThrow(new PDFGenerationException("synthetic"));

        var service = new PatientLetterPdfService(renderer);
        assertThatThrownBy(() -> service.render("<!DOCTYPE html><html><body><p>Hi</p></body></html>"))
                .isInstanceOfSatisfying(PatientLetterRenderException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(Reason.NOT_PRINTABLE));
    }

    @Test
    void shouldRefuseLetter_whenComposedHtmlExceedsMaxChars() {
        HtmlPdfRenderService renderer = mock(HtmlPdfRenderService.class);
        var service = new PatientLetterPdfService(renderer);
        String oversized = "a".repeat(PatientLetterPdfService.MAX_COMPOSED_CHARS + 1);

        assertThatThrownBy(() -> service.render(oversized))
                .isInstanceOfSatisfying(PatientLetterRenderException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(Reason.NOT_PRINTABLE));
        verifyNoInteractions(renderer);
    }

    @Test
    void shouldReportBusy_whenRenderConcurrencyLimitTimesOut() throws Exception {
        HtmlPdfRenderService renderer = mock(HtmlPdfRenderService.class);
        byte[] pdf = minimalPdf();
        CountDownLatch insideRenderer = new CountDownLatch(1);
        CountDownLatch releaseRenderer = new CountDownLatch(1);
        when(renderer.render(any())).thenAnswer(invocation -> {
            insideRenderer.countDown();
            releaseRenderer.await(5, TimeUnit.SECONDS);
            return new HtmlPdfRenderResult(pdf, Set.of());
        });

        var service = new PatientLetterPdfService(renderer, 1, 10L, 0L);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<byte[]> inFlight = executor.submit(
                    () -> service.render("<!DOCTYPE html><html><body><p>First</p></body></html>"));
            assertThat(insideRenderer.await(5, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> service.render("<!DOCTYPE html><html><body><p>Second</p></body></html>"))
                    .isInstanceOfSatisfying(PatientLetterRenderException.class,
                            ex -> assertThat(ex.reason()).isEqualTo(Reason.BUSY));
            releaseRenderer.countDown();
            assertThat(inFlight.get(5, TimeUnit.SECONDS)).isEqualTo(pdf);
        } finally {
            releaseRenderer.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void shouldUseOwnerOnlyAcl_whenPosixPermissionsAreUnavailable(@TempDir Path fixture) throws Exception {
        Path parent = Path.of(System.getProperty("java.io.tmpdir"));
        Path directory = fixture.resolve("acl-sandbox");
        FileStore store = mock(FileStore.class);
        when(store.supportsFileAttributeView(AclFileAttributeView.class)).thenReturn(true);
        var owner = parent.getFileSystem().getUserPrincipalLookupService()
                .lookupPrincipalByName(System.getProperty("user.name"));
        var expected = AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(owner)
                .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                .build();
        AclFileAttributeView view = mock(AclFileAttributeView.class);
        when(view.getOwner()).thenReturn(owner);
        when(view.getAcl()).thenReturn(List.of(expected));

        try (var files = mockStatic(Files.class)) {
            files.when(() -> Files.getFileStore(parent)).thenReturn(store);
            files.when(() -> Files.createTempDirectory(eq(parent), eq("patient-letter-"), any(FileAttribute.class)))
                    .thenAnswer(call -> {
                        FileAttribute<?> initialPermissions = call.getArgument(2);
                        assertThat(initialPermissions.name()).isEqualTo("acl:acl");
                        assertThat(initialPermissions.value()).isEqualTo(List.of(expected));
                        return directory;
                    });
            files.when(() -> Files.getFileAttributeView(directory, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS))
                    .thenReturn(view);

            assertThat(PatientLetterPdfService.createAclPrivateDirectory()).isEqualTo(directory);

            UserPrincipal other = mock(UserPrincipal.class);
            var inherited = AclEntry.newBuilder(expected).setPrincipal(other).build();
            when(view.getAcl()).thenReturn(List.of(expected, inherited));
            assertThatThrownBy(PatientLetterPdfService::createAclPrivateDirectory)
                    .isInstanceOfSatisfying(PatientLetterRenderException.class,
                            failure -> assertThat(failure.reason()).isEqualTo(Reason.NOT_PRINTABLE));
            files.verify(() -> Files.deleteIfExists(directory));
        }
    }

    @Test
    void shouldRefuseAnUnsupportedFilesystem_whenPosixPermissionsAreUnavailable() throws Exception {
        Path parent = Path.of(System.getProperty("java.io.tmpdir"));
        FileStore store = mock(FileStore.class);
        try (var files = mockStatic(Files.class)) {
            files.when(() -> Files.getFileStore(parent)).thenReturn(store);
            assertThatThrownBy(PatientLetterPdfService::createAclPrivateDirectory)
                    .isInstanceOfSatisfying(PatientLetterRenderException.class,
                            failure -> assertThat(failure.reason()).isEqualTo(Reason.NOT_PRINTABLE));
            files.verify(() -> Files.getFileStore(parent));
            files.verifyNoMoreInteractions();
        }
    }
}
