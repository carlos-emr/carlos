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
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("UploadLoginTextController")
@Tag("unit")
@Tag("web")
@Tag("login")
class UploadLoginTextControllerUnitTest extends CarlosWebTestBase {

    private static final String PAGE = "admin/uploadEntryText";
    private static final String ADDRESS = "/admin/uploadEntryText";

    /** What the page sends when the administrator changes nothing in the choices. */
    private static final LoginAgreementForm ONE_YEAR = new LoginAgreementForm("1", "year", null, "");

    @TempDir
    private Path documentDir;

    private String originalDocumentDir;

    private final PropertyDao properties = mock(PropertyDao.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final UploadLoginTextController controller =
            new UploadLoginTextController(new LoginAgreementService(properties, transactions));
    private final PageMessages messages = new PageMessages(new StaticMessageSource(), Locale.ENGLISH);
    private final ExtendedModelMap model = new ExtendedModelMap();

    @BeforeEach
    void setUpDocumentDir() {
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
    void shouldReturnSuccess_whenUploadFileIsMissing() {
        save(null);

        assertThat(model.get("error")).isEqualTo(false);
        assertThat(documentDir.resolve("login/AcceptableUseAgreement.txt")).doesNotExist();
        assertThat(storedValidity()).isEqualTo("aua_valid_duration=1 year");
    }

    @Test
    @DisplayName("should write login text when upload file is present")
    void shouldWriteLoginText_whenUploadFileIsPresent() throws Exception {
        MultipartFile upload = file("updated login text");

        assertThat(AcceptableUseAgreementManager.getAUAText()).isNull(); // cache the missing-file result
        save(upload);

        assertThat(model.get("error")).isEqualTo(false);
        assertThat(documentDir.resolve("login/AcceptableUseAgreement.txt"))
                .hasContent("updated login text");
        assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo("updated login text");
        assertThat(documentDir.resolve("OSCARloginText.txt")).doesNotExist();
    }

    @Test
    @DisplayName("should set error when configured document directory is invalid")
    void shouldSetError_whenDocumentDirectoryIsInvalid() throws Exception {
        Path invalidDocumentDir = Files.createTempFile(documentDir, "not-a-dir-", ".txt");
        Files.writeString(invalidDocumentDir, "not a directory", StandardCharsets.UTF_8);
        CarlosProperties.getInstance().setProperty("BASE_DOCUMENT_DIR", invalidDocumentDir.toString());
        MultipartFile upload = file("updated login text");

        save(upload);

        assertThat(model.get("error")).isEqualTo(true);
        assertThat(invalidDocumentDir).hasContent("not a directory");
    }

    @Test
    @DisplayName("should preserve existing login text when upload read fails")
    void shouldPreserveLoginText_whenUploadReadFails() throws Exception {
        Path existingLoginText = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(existingLoginText.getParent());
        Files.writeString(existingLoginText, "existing login text", StandardCharsets.UTF_8);
        MultipartFile upload = new MockMultipartFile("importFile", "updated login text".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public InputStream getInputStream() throws IOException {
                throw new IOException("Synthetic read failure");
            }
        };

        save(upload);

        assertThat(model.get("error")).isEqualTo(true);
        assertThat(existingLoginText).hasContent("existing login text");
        try (Stream<Path> documentFiles = Files.list(existingLoginText.getParent())) {
            assertThat(documentFiles)
                    .extracting(path -> path.getFileName().toString())
                    .containsExactly("AcceptableUseAgreement.txt");
        }
    }

    @Test
    void shouldRejectMalformedUtf8_beforeReplacingActiveAgreement() throws Exception {
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Existing agreement", StandardCharsets.UTF_8);
        String originalPolicy = CarlosProperties.getInstance().getProperty("show_aua");
        CarlosProperties.getInstance().setProperty("show_aua", "true");
        try {
            assertThat(AcceptableUseAgreementManager.hasAUA()).isTrue();
            MultipartFile upload = new MockMultipartFile("importFile", new byte[] {(byte) 0xC3, 0x28});

            save(upload);
            assertThat(model.get("error")).isEqualTo(true);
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
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Existing agreement", StandardCharsets.UTF_8);
        MultipartFile upload = file("Replacement agreement");

        when(properties.findByName(any())).thenThrow(new IllegalStateException("Synthetic property lookup outage"));

        save(upload);

        assertThat(model.get("error")).isEqualTo(true);
        assertOnlyAgreement(agreement, "Existing agreement");
    }

    @Test
    void shouldRestorePreviousAgreement_whenTheValidityIsNotCommitted() throws Exception {
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Existing agreement", StandardCharsets.UTF_8);
        doThrow(new TransactionSystemException("Synthetic commit outage")).when(transactions).commit(any());

        save(file("Replacement agreement"));

        verify(properties).persist(any(Property.class));
        assertThat(model.get("error")).isEqualTo(true);
        assertOnlyAgreement(agreement, "Existing agreement");
    }

    @Test
    void shouldRemoveNewAgreement_whenValidityPersistenceFailsWithoutPreviousFile() {
        doThrow(new IllegalStateException("Synthetic property write outage")).when(properties).persist(any(Property.class));

        save(file("New agreement"));

        verify(transactions).rollback(any());
        assertThat(model.get("error")).isEqualTo(true);
        assertThat(documentDir.resolve("login")).isEmptyDirectory();
        assertThat(AcceptableUseAgreementManager.getAUAText()).isNull();
    }

    @Test
    void shouldStoreNoSecondRow_whenTheValidityStays() {
        Property stored = new Property("aua_valid_duration");
        stored.setValue("1 year");
        when(properties.findByName("aua_valid_duration")).thenReturn(List.of(stored));

        save(file("Replacement agreement"));

        assertThat(model.get("error")).isEqualTo(false);
        verify(properties, never()).persist(any(Property.class));
    }

    @Test
    void shouldRefreshExistingText_withoutEnablingAgreementPolicy() throws Exception {
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Previous agreement", StandardCharsets.UTF_8);
        assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo("Previous agreement");
        MultipartFile upload = file("Updated café agreement");
        String originalPolicy = CarlosProperties.getInstance().getProperty("show_aua");
        CarlosProperties.getInstance().setProperty("show_aua", "false");
        try {
            save(upload);
            assertThat(model.get("error")).isEqualTo(false);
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
        String uploaded = "<h2>Agreement</h2><table><tr><td>Clause</td></tr></table>"
                + "<div style=\"position:fixed;inset:0\">Overlay</div>"
                + "<p>Use <b>only</b> for care. <a href=\"https://example.com/terms\" onclick=\"steal()\">Terms</a></p>"
                + "<script>window.auaInjected = 1;</script><img src=x onerror=\"steal()\">"
                + "<a href=\"javascript:steal()\">Run</a><iframe src=\"https://example.com\"></iframe>";
        MultipartFile upload = file(uploaded);

        save(upload);

        assertThat(model.get("error")).isEqualTo(false);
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
        Path agreement = documentDir.resolve("login/AcceptableUseAgreement.txt");
        Files.createDirectories(agreement.getParent());
        Files.writeString(agreement, "Original agreement", StandardCharsets.UTF_8);
        MultipartFile upload = file("Replacement agreement");
        var executor = Executors.newSingleThreadExecutor();
        var reader = new AtomicReference<Future<String>>();
        doAnswer(_ -> {
            // Publication has happened, but validity has not finished saving.
            assertThat(agreement).hasContent("Replacement agreement");
            var started = new CountDownLatch(1);
            reader.set(executor.submit(() -> {
                started.countDown();
                return AcceptableUseAgreementManager.getAUAText();
            }));
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            var reading = reader.get();
            assertThatThrownBy(() -> reading.get(500, TimeUnit.MILLISECONDS))
                    .isInstanceOf(TimeoutException.class);
            if (failPersistence) throw new IllegalStateException("Synthetic validity write outage");
            return null;
        }).when(properties).persist(any(Property.class));
        try {
            save(upload);
            assertThat(model.get("error")).isEqualTo(failPersistence);
            String expected = failPersistence ? "Original agreement" : "Replacement agreement";
            assertThat(reader.get()).isNotNull();
            assertThat(reader.get().get(5, TimeUnit.SECONDS)).isEqualTo(expected);
            assertThat(agreement).hasContent(expected);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldOnlyShowThePage_withoutPost(String verb) throws Exception {
        IntegrationPages pages = IntegrationPages.around(controller, administrator());

        pages.send(verb, ADDRESS, "validDurationNumber", "1", "validDurationPeriod", "year");

        assertThat(pages.page()).isEqualTo(PAGE);
        assertThat(pages.attribute("error")).isNull();
        verify(properties, never()).persist(any());
    }

    @Test
    void shouldTakeTheFile_fromTheFormOfThePage() throws Exception {
        IntegrationPages pages = IntegrationPages.around(controller, administrator());

        pages.send(ADDRESS, signedIn(PostedForm.request(PostedForm.text("validDurationNumber", "3"),
                PostedForm.text("validDurationPeriod", "month"), PostedForm.text("foreverFrom", ""),
                PostedForm.file("importFile", "FAKE.txt", "text/plain", "Agreement of the clinic"))));

        assertThat(pages.page()).isEqualTo(PAGE);
        assertThat(pages.attribute("error")).isEqualTo(false);
        assertThat(documentDir.resolve("login/AcceptableUseAgreement.txt")).hasContent("Agreement of the clinic");
        assertThat(storedValidity()).isEqualTo("aua_valid_duration=3 month");
    }

    @Test
    void shouldSayWhyAFileIsRefused_whenItIsEmpty() throws Exception {
        IntegrationPages pages = IntegrationPages.around(controller, administrator());

        pages.send(ADDRESS, signedIn(PostedForm.request(PostedForm.text("validDurationNumber", "3"),
                PostedForm.text("validDurationPeriod", "month"), PostedForm.file("importFile", "FAKE.txt", "text/plain", ""))));

        assertThat(pages.page()).isEqualTo(PAGE);
        assertThat(pages.attribute("actionErrors")).asInstanceOf(LIST).hasSize(1);
        verify(properties, never()).persist(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldRefuse_withoutWriteAccessToTheAdministration(String verb) throws Exception {
        IntegrationPages pages = IntegrationPages.around(controller, mock(SecurityInfoManager.class));

        pages.send(verb, ADDRESS, "validDurationNumber", "1", "validDurationPeriod", "year");

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_admin)");
        verifyNoInteractions(properties);
    }

    @ParameterizedTest
    @CsvSource({"not-a-number, days", ", days", "'', days", "0, days", "-1, days", "19, days", "2147483648, days", "1, hours", "1,"})
    void shouldPublishNothing_whenTheDurationIsNotOffered(String number, String period) {
        assertRefused(new LoginAgreementForm(number, period, null, ""));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"not-a-date", "2026-02-30 00:00:00", "2026-09-19", "2026-09-19 00:00:00 extra"})
    void shouldPublishNothing_whenTheDateIsNotExact(String date) {
        assertRefused(new LoginAgreementForm("1", "year", "forever", date));
    }

    @Test
    void shouldPublishNothing_whenTheChoiceIsUnknown() {
        assertRefused(new LoginAgreementForm("1", "year", "always", "2026-09-19 00:00:00"));
    }

    private void assertRefused(LoginAgreementForm form) {
        assertThat(controller.save(form, file("Must not publish"), model, messages)).isEqualTo(PAGE);

        assertThat(messages.errors()).singleElement().asString().startsWith("Choose a valid agreement duration");
        assertThat(model.get("error")).isEqualTo(true);
        assertThat(documentDir.resolve("login")).doesNotExist();
        verify(properties, never()).persist(any());
    }

    @Test
    void shouldStoreTheDate_forConsentThatCountsForGood() {
        controller.save(new LoginAgreementForm("1", "year", "forever", "2026-09-19 00:00:00"), null, model, messages);

        assertThat(messages.hasErrors()).isFalse();
        assertThat(model.get("error")).isEqualTo(false);
        assertThat(storedValidity()).isEqualTo("aua_valid_from=2026-09-19 00:00:00");
    }

    private void save(MultipartFile upload) {
        assertThat(controller.save(ONE_YEAR, upload, model, messages)).isEqualTo(PAGE);
        assertThat(messages.hasErrors()).isFalse();
    }

    private static MultipartFile file(String text) {
        return new MockMultipartFile("importFile", text.getBytes(StandardCharsets.UTF_8));
    }

    private String storedValidity() {
        ArgumentCaptor<Property> stored = ArgumentCaptor.forClass(Property.class);
        verify(properties).persist(stored.capture());
        return stored.getValue().getName() + "=" + stored.getValue().getValue();
    }

    private static void assertOnlyAgreement(Path agreement, String text) throws IOException {
        assertThat(agreement).hasContent(text);
        assertThat(agreement.getParent()).isDirectoryNotContaining(file -> !file.equals(agreement));
        assertThat(AcceptableUseAgreementManager.getAUAText()).isEqualTo(text);
    }

    private static SecurityInfoManager administrator() {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
        return rights;
    }

    private static MockHttpServletRequest signedIn(MockHttpServletRequest request) {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        return request;
    }
}
