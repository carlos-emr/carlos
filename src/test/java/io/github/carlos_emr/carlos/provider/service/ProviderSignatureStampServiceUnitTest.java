/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.service;

import java.awt.image.BufferedImage;
import java.awt.image.RenderedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The picture and the preference that names it change together or not at all. */
@Tag("unit")
@Tag("provider")
@DisplayName("ProviderSignatureStampService")
class ProviderSignatureStampServiceUnitTest extends CarlosUnitTestBase {

    private static final String OWNER = "999998";
    private static final String STAMP = UserProperty.CONSULT_SIGNATURE_PREFIX + OWNER + ".png";

    @TempDir
    private Path pictures;
    private final CarlosProperties configuration = mock(CarlosProperties.class);
    private final UserPropertyDAO preferences = mock(UserPropertyDAO.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final SimpleTransactionStatus transaction = new SimpleTransactionStatus();
    private MockedStatic<CarlosProperties> configured;
    private ProviderSignatureStampService stamps;

    @BeforeEach
    void setUp() {
        when(configuration.getEformImageDirectory()).thenReturn(pictures.toString());
        configured = mockStatic(CarlosProperties.class);
        configured.when(CarlosProperties::getInstance).thenReturn(configuration);
        when(transactions.getTransaction(any())).thenReturn(transaction);
        ProxyFactory proxy = new ProxyFactory(new ProviderSignatureStampService(preferences));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        stamps = (ProviderSignatureStampService) proxy.getProxy();
    }

    @AfterEach
    void tearDown() {
        configured.close();
    }

    @Test
    void shouldKeepTheOldPicture_whenTheNewOneIsDamaged() throws Exception {
        byte[] old = png(20, 10);
        Files.write(pictures.resolve(STAMP), old);
        byte[] damaged = Arrays.copyOf(png(30, 30), 60);

        assertThat(stamps.store(OWNER, damaged)).isFalse();

        assertThat(pictures.resolve(STAMP)).hasBinaryContent(old);
        verifyNoInteractions(preferences);
    }

    /** Without a writer for the picture there is nothing to store. An empty file must not take the place of the old one. */
    @Test
    void shouldKeepTheOldPicture_whenTheNewOneCannotBeConverted() throws Exception {
        byte[] old = png(20, 10);
        Files.write(pictures.resolve(STAMP), old);
        byte[] picture = png(30, 30);

        try (MockedStatic<ImageIO> images = mockStatic(ImageIO.class, CALLS_REAL_METHODS)) {
            images.when(() -> ImageIO.write(any(RenderedImage.class), eq("png"), any(OutputStream.class))).thenReturn(false);

            assertThatThrownBy(() -> stamps.store(OWNER, picture)).isInstanceOf(IOException.class);
        }

        assertThat(pictures.resolve(STAMP)).hasBinaryContent(old);
        verifyNoInteractions(preferences);
    }

    @Test
    void shouldUndoThePreference_whenTheFileCannotBeWritten() throws Exception {
        blockTheFile();

        assertThatThrownBy(() -> stamps.store(OWNER, png(20, 10))).isInstanceOf(IOException.class);

        verify(transactions).rollback(transaction);
        verify(transactions, never()).commit(any());
    }

    @Test
    void shouldKeepThePreference_whenTheFileCannotBeRemoved() throws Exception {
        when(preferences.getProp(OWNER, UserProperty.PROVIDER_CONSULT_SIGNATURE)).thenReturn(new UserProperty());
        blockTheFile();

        assertThatThrownBy(() -> stamps.delete(OWNER)).isInstanceOf(IOException.class);

        verify(transactions).rollback(transaction);
        verify(transactions, never()).commit(any());
    }

    /** The pages show a picture as soon as its file exists, so a file without a preference must go as well. */
    @Test
    void shouldRemoveTheFile_withoutAPreferenceThatNamesIt() throws Exception {
        Files.write(pictures.resolve(STAMP), png(20, 10));

        stamps.delete(OWNER);

        assertThat(pictures).isEmptyDirectory();
        verify(preferences, never()).delete(any());
        verify(transactions).commit(transaction);
    }

    @Test
    void shouldMakeTheDirectory_forTheFirstPicture() throws Exception {
        Path missing = pictures.resolve("eform").resolve("images");
        when(configuration.getEformImageDirectory()).thenReturn(missing.toString());

        assertThat(stamps.store(OWNER, png(20, 10))).isTrue();

        assertThat(missing.resolve(STAMP)).exists();
    }

    /** A directory with content at the place of the file can neither be overwritten nor removed. */
    private void blockTheFile() throws IOException {
        Files.createDirectory(pictures.resolve(STAMP));
        Files.writeString(pictures.resolve(STAMP).resolve("FAKE"), "FAKE");
    }

    private static byte[] png(int width, int height) throws IOException {
        ByteArrayOutputStream picture = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", picture);
        return picture.toByteArray();
    }
}
