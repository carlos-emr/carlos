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
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("UploadLoginTextController")
@Tag("unit")
@Tag("web")
@Tag("login")
class UploadLoginTextControllerUnitTest extends CarlosWebTestBase {

    @TempDir
    private Path documentDir;

    @TempDir
    private Path uploadDir;

    private String originalDocumentDir;

    @BeforeEach
    void setUpDocumentDir() {
        getMockRequest().setMethod("POST");
        originalDocumentDir = CarlosProperties.getInstance().getProperty("BASE_DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("BASE_DOCUMENT_DIR", documentDir.toString());
        AcceptableUseAgreementManager.invalidateCache();
    }

    @AfterEach
    void restoreDocumentDir() {
        AcceptableUseAgreementManager.invalidateCache();
        if (originalDocumentDir == null) {
            CarlosProperties.getInstance().remove("BASE_DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("BASE_DOCUMENT_DIR", originalDocumentDir);
        }
    }

    @Test
    @DisplayName("should return success when upload file is missing")
    void shouldReturnSuccess_whenUploadFileIsMissing() throws Exception {
        addValidDurationParameters();
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        action.setImportFile(null);

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(getMockRequest().getAttribute("error")).isEqualTo(false);
        assertThat(documentDir.resolve("login/AcceptableUseAgreement.txt")).doesNotExist();
    }

    @Test
    @DisplayName("should write login text when upload file is present")
    void shouldWriteLoginText_whenUploadFileIsPresent() throws Exception {
        addValidDurationParameters();
        Path uploadFile = Files.createTempFile(uploadDir, "login-text-", ".txt");
        Files.writeString(uploadFile, "updated login text", StandardCharsets.UTF_8);
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        action.setImportFile(uploadFile.toFile());

        assertThat(AcceptableUseAgreementManager.getAUAText()).isNull(); // cache the missing-file result
        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(getMockRequest().getAttribute("error")).isEqualTo(false);
        assertThat(documentDir.resolve("login/AcceptableUseAgreement.txt"))
                .hasContent("updated login text");
        assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo("updated login text");
        assertThat(documentDir.resolve("OSCARloginText.txt")).doesNotExist();
    }

    @Test
    @DisplayName("should set error when configured document directory is invalid")
    void shouldSetError_whenDocumentDirectoryIsInvalid() throws Exception {
        addValidDurationParameters();
        Path invalidDocumentDir = Files.createTempFile(documentDir, "not-a-dir-", ".txt");
        Files.writeString(invalidDocumentDir, "not a directory", StandardCharsets.UTF_8);
        CarlosProperties.getInstance().setProperty("BASE_DOCUMENT_DIR", invalidDocumentDir.toString());
        Path uploadFile = Files.createTempFile(uploadDir, "login-text-", ".txt");
        Files.writeString(uploadFile, "updated login text", StandardCharsets.UTF_8);
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        action.setImportFile(uploadFile.toFile());

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(getMockRequest().getAttribute("error")).isEqualTo(true);
        assertThat(invalidDocumentDir).hasContent("not a directory");
    }

    @Test
    @DisplayName("should preserve existing login text when upload read fails")
    void shouldPreserveLoginText_whenUploadReadFails() throws Exception {
        addValidDurationParameters();
        Path existingLoginText = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(existingLoginText.getParent());
        Files.writeString(existingLoginText, "existing login text", StandardCharsets.UTF_8);
        Path uploadFile = Files.createTempFile(uploadDir, "login-text-", ".txt");
        Files.writeString(uploadFile, "updated login text", StandardCharsets.UTF_8);
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        action.setImportFile(uploadFile.toFile());
        Files.delete(uploadFile);

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(getMockRequest().getAttribute("error")).isEqualTo(true);
        assertThat(existingLoginText).hasContent("existing login text");
        try (Stream<Path> documentFiles = Files.list(existingLoginText.getParent())) {
            assertThat(documentFiles)
                    .extracting(path -> path.getFileName().toString())
                    .containsExactly("AcceptableUseAgreement.txt");
        }
    }

    @Test
    void shouldRejectMalformedUtf8_beforeReplacingActiveAgreement() throws Exception {
        addValidDurationParameters();
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Existing agreement", StandardCharsets.UTF_8);
        String originalPolicy = CarlosProperties.getInstance().getProperty("show_aua");
        CarlosProperties.getInstance().setProperty("show_aua", "true");
        try {
            assertThat(AcceptableUseAgreementManager.hasAUA()).isTrue();
            Path upload = Files.write(uploadDir.resolve("malformed.txt"), new byte[] {(byte) 0xC3, 0x28});
            UploadLoginTextController action = newController(UploadLoginTextController.class);
            action.setImportFile(upload.toFile());

            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(getMockRequest().getAttribute("error")).isEqualTo(true);
            assertThat(agreement).hasContent("Existing agreement");
            assertThat(AcceptableUseAgreementManager.hasAUA()).isTrue();
            assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo("Existing agreement");
            try (Stream<Path> files = Files.list(agreement.getParent())) {
                assertThat(files.map(path -> path.getFileName().toString()))
                        .containsExactly("AcceptableUseAgreement.txt");
            }
        } finally {
            if (originalPolicy == null) CarlosProperties.getInstance().remove("show_aua");
            else CarlosProperties.getInstance().setProperty("show_aua", originalPolicy);
        }
    }

    @Test
    void shouldRestorePreviousAgreement_whenValidityLookupFails() throws Exception {
        addValidDurationParameters();
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Existing agreement", StandardCharsets.UTF_8);
        Path upload = Files.writeString(uploadDir.resolve("replacement.txt"), "Replacement agreement", StandardCharsets.UTF_8);
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        action.setImportFile(upload.toFile());

        try (MockedStatic<AcceptableUseAgreementManager> manager =
                mockStatic(AcceptableUseAgreementManager.class, CALLS_REAL_METHODS)) {
            manager.when(AcceptableUseAgreementManager::findLatestProperty)
                    .thenThrow(new IllegalStateException("Synthetic property lookup outage"));
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(getMockRequest().getAttribute("error")).isEqualTo(true);
            assertThat(agreement).hasContent("Existing agreement");
            assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo("Existing agreement");
        }
    }

    @Test
    void shouldRemoveNewAgreement_whenValidityPersistenceFailsWithoutPreviousFile() throws Exception {
        addValidDurationParameters();
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Path upload = Files.writeString(uploadDir.resolve("new.txt"), "New agreement", StandardCharsets.UTF_8);
        PropertyDao failingDao = mock(PropertyDao.class);
        doThrow(new IllegalStateException("Synthetic property write outage"))
                .when(failingDao).persist(any(Property.class));
        replaceSpringUtilsBean(PropertyDao.class, failingDao);
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        action.setImportFile(upload.toFile());

        try (MockedStatic<AcceptableUseAgreementManager> manager =
                mockStatic(AcceptableUseAgreementManager.class, CALLS_REAL_METHODS)) {
            manager.when(AcceptableUseAgreementManager::findLatestProperty).thenReturn(null);
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(getMockRequest().getAttribute("error")).isEqualTo(true);
            assertThat(agreement).doesNotExist();
            assertThat(AcceptableUseAgreementManager.getAUAText()).isNull();
        }
    }

    @Test
    void shouldRefreshExistingText_withoutEnablingAgreementPolicy() throws Exception {
        addValidDurationParameters();
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Previous agreement", StandardCharsets.UTF_8);
        assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo("Previous agreement");
        Path upload = Files.writeString(uploadDir.resolve("replacement.txt"), "Updated café agreement", StandardCharsets.UTF_8);
        String originalPolicy = CarlosProperties.getInstance().getProperty("show_aua");
        CarlosProperties.getInstance().setProperty("show_aua", "false");
        try {
            UploadLoginTextController action = newController(UploadLoginTextController.class);
            action.setImportFile(upload.toFile());
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(getMockRequest().getAttribute("error")).isEqualTo(false);
            assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo("Updated café agreement");
            assertThat(AcceptableUseAgreementManager.hasAUA()).isFalse();
            assertThat(CarlosProperties.getInstance().getProperty("show_aua")).isEqualTo("false");
        } finally {
            if (originalPolicy == null) CarlosProperties.getInstance().remove("show_aua");
            else CarlosProperties.getInstance().setProperty("show_aua", originalPolicy);
        }
    }

    @Test
    void shouldNoticeRestoredAndRemovedText_withoutServingStaleAgreement() throws Exception {
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Original agreement", StandardCharsets.UTF_8);
        assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo("Original agreement");
        // Change the size too, so reload is deterministic on filesystems with coarse modification times.
        Files.writeString(agreement, "A replacement agreement with different content", StandardCharsets.UTF_8);
        assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo("A replacement agreement with different content");
        Files.delete(agreement);
        assertThat(AcceptableUseAgreementManager.getAUAText()).isNull();
    }

    @Test
    @DisplayName("should keep the uploaded bytes but display the agreement without script")
    void shouldDisplaySanitizedAgreement_whileStoringUploadedBytes() throws Exception {
        addValidDurationParameters();
        String uploaded = "<h2>Agreement</h2><table><tr><td>Clause</td></tr></table>"
                + "<div style=\"position:fixed;inset:0\">Overlay</div>"
                + "<p>Use <b>only</b> for care. <a href=\"https://example.com/terms\" onclick=\"steal()\">Terms</a></p>"
                + "<script>window.auaInjected = 1;</script><img src=x onerror=\"steal()\">"
                + "<a href=\"javascript:steal()\">Run</a><iframe src=\"https://example.com\"></iframe>";
        Path upload = Files.writeString(uploadDir.resolve("formatted.txt"), uploaded, StandardCharsets.UTF_8);
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        action.setImportFile(upload.toFile());

        assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);

        assertThat(getMockRequest().getAttribute("error")).isEqualTo(false);
        assertThat(documentDir.resolve("login/AcceptableUseAgreement.txt")).hasContent(uploaded);
        assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo(uploaded);
        String html = AcceptableUseAgreementManager.getAUAHtml();
        assertThat(html)
                .contains("<h2>Agreement</h2>")
                .contains("<td>Clause</td>")
                .contains("<div>Overlay</div>")
                .contains("<p>Use <b>only</b> for care. ")
                .contains("href=\"https://example.com/terms\"")
                .contains(">Terms</a>")
                .doesNotContainIgnoringCase("<script")
                .doesNotContainIgnoringCase("auaInjected")
                .doesNotContainIgnoringCase("onerror")
                .doesNotContainIgnoringCase("onclick")
                .doesNotContainIgnoringCase("javascript:")
                .doesNotContainIgnoringCase("<img")
                .doesNotContainIgnoringCase("<iframe")
                .doesNotContainIgnoringCase("style=");
        assertThat(new AcceptableUseAgreementManager().getHtml()).isEqualTo(html);
    }

    @Test
    @DisplayName("should display plain-text agreement characters literally")
    void shouldEscapeMarkupCharacters_forPlainTextAgreement() throws Exception {
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Records & notes: a < b, caf\u00e9.\nSecond line.", StandardCharsets.UTF_8);

        assertThat(AcceptableUseAgreementManager.getAUAHtml())
                .isEqualTo("Records &amp; notes: a &lt; b, caf\u00e9.\nSecond line.");
        assertThat(AcceptableUseAgreementManager.getAUAText())
                .isEqualTo("Records & notes: a < b, caf\u00e9.\nSecond line.");
    }

    @Test
    @DisplayName("should stop displaying an agreement once its file is removed")
    void shouldClearDisplayedAgreement_whenFileIsRemoved() throws Exception {
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "<p>Displayed agreement</p>", StandardCharsets.UTF_8);
        assertThat(AcceptableUseAgreementManager.getAUAHtml()).isEqualTo("<p>Displayed agreement</p>");

        Files.delete(agreement);

        assertThat(AcceptableUseAgreementManager.getAUAHtml()).isNull();
        assertThat(AcceptableUseAgreementManager.getAUAText()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"text", "availability", "cutoff", "invalidate"})
    void shouldCompleteCacheOperation_whenClassMonitorIsHeldExternally(String operation) throws Exception {
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Agreement monitor fixture", StandardCharsets.UTF_8);
        Callable<Object> access = () -> switch (operation) {
            case "text" -> AcceptableUseAgreementManager.getAUAText();
            case "availability" -> AcceptableUseAgreementManager.hasAUA();
            case "cutoff" -> AcceptableUseAgreementManager.getAgreementCutoffDate();
            case "invalidate" -> {
                AcceptableUseAgreementManager.invalidateCache();
                yield Boolean.TRUE;
            }
            default -> throw new IllegalArgumentException(operation);
        };
        var executor = Executors.newSingleThreadExecutor();
        try {
            // A caller can acquire the public Class monitor. That must not block
            // cache readers or invalidation on another request thread.
            synchronized (AcceptableUseAgreementManager.class) {
                assertThat(executor.submit(access).get(5, TimeUnit.SECONDS)).isNotNull();
            }
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPublishAgreementToReaders_onlyAfterValidityUpdateCompletes(boolean failPersistence) throws Exception {
        addValidDurationParameters();
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Original agreement", StandardCharsets.UTF_8);
        Path upload = Files.writeString(uploadDir.resolve("replacement.txt"), "Replacement agreement", StandardCharsets.UTF_8);
        var executor = Executors.newSingleThreadExecutor();
        var reader = new AtomicReference<Future<String>>();
        PropertyDao dao = mock(PropertyDao.class);
        doAnswer(invocation -> {
            // Publication has happened, but validity has not finished saving.
            assertThat(agreement).hasContent("Replacement agreement");
            var started = new CountDownLatch(1);
            reader.set(executor.submit(() -> {
                started.countDown();
                return AcceptableUseAgreementManager.getAUAText();
            }));
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> reader.get().get(500, TimeUnit.MILLISECONDS))
                    .isInstanceOf(TimeoutException.class);
            if (failPersistence) throw new IllegalStateException("Synthetic validity write outage");
            return null;
        }).when(dao).persist(any(Property.class));
        replaceSpringUtilsBean(PropertyDao.class, dao);
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        action.setImportFile(upload.toFile());
        try {
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(getMockRequest().getAttribute("error")).isEqualTo(failPersistence);
            String expected = failPersistence ? "Original agreement" : "Replacement agreement";
            assertThat(reader.get()).isNotNull();
            assertThat(reader.get().get(5, TimeUnit.SECONDS)).isEqualTo(expected);
            assertThat(agreement).hasContent(expected);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void shouldRenderReadOnlyGet_withoutAgreementMutation() throws Exception {
        getMockRequest().setMethod("GET");
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
        assertThat(action.hasActionErrors()).isFalse();
        assertThat(documentDir.resolve("login/AcceptableUseAgreement.txt")).doesNotExist();
    }

    @Test
    void shouldRejectGetWithMutationParameters_beforeChangingAgreement() throws Exception {
        getMockRequest().setMethod("GET");
        addValidDurationParameters();
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        assertThat(executeAction(action)).isEqualTo(PageSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(405);
        assertThat(getMockResponse().getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldRejectInvalidValidity_withoutWritingUploadedFile() throws Exception {
        getMockRequest().setMethod("POST");
        addRequestParameter("validDurationNumber", "not-a-number");
        addRequestParameter("validDurationPeriod", "days");
        Path upload = Files.writeString(uploadDir.resolve("invalid-policy.txt"), "Must not publish", StandardCharsets.UTF_8);
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        action.setImportFile(upload.toFile());
        assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
        assertThat(action.hasActionErrors()).isTrue();
        assertThat(getMockRequest().getAttribute("error")).isEqualTo(true);
        assertThat(documentDir.resolve("login/AcceptableUseAgreement.txt")).doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "19", "2147483648"})
    void shouldRejectDuration_whenOutsideMenuRange(String duration) throws Exception {
        addRequestParameter("validDurationNumber", duration);
        addRequestParameter("validDurationPeriod", "days");
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
        assertThat(action.hasActionErrors()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-date", "2026-02-30 00:00:00", "2026-09-19", "2026-09-19 00:00:00 extra"})
    void shouldRejectForeverDate_whenNotStrictTimestamp(String date) throws Exception {
        addRequestParameter("validForever", "forever");
        addRequestParameter("foreverFrom", date);
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
        assertThat(action.hasActionErrors()).isTrue();
    }

    @Test
    void shouldAcceptForeverDate_withStrictTimestamp() throws Exception {
        addRequestParameter("validForever", "forever");
        addRequestParameter("foreverFrom", "2026-09-19 00:00:00");
        UploadLoginTextController action = newController(UploadLoginTextController.class);
        assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
        assertThat(action.hasActionErrors()).isFalse();
        assertThat(getMockRequest().getAttribute("error")).isEqualTo(false);
    }

    private void addValidDurationParameters() {
        addRequestParameter("validDurationNumber", "1");
        addRequestParameter("validDurationPeriod", "year");
    }
}
