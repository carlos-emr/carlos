/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.edt.EDTDelegate;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilder;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilderConfig;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.UserController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import java.util.ArrayList;
import javax.crypto.KeyGenerator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Isolated("MCEDT delegate cache and application encryption key")
class DelegateFactoryUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldRetryInFlightCreationAndReadLegacyValues_whenAccountChanges() throws Exception {
        var dao = createAndRegisterMock(UserPropertyDAO.class);
        var original = DelegateFactory.getUserPropertyDAO();
        Object previousKey = ReflectionTestUtils.getField(EncryptionUtils.class, "SECRET_KEY_SPEC");
        var request = new MockHttpServletRequest();
        var props = mock(CarlosProperties.class);
        when(props.getProperty("mcedt.service.id")).thenReturn("default");
        when(props.getProperty("mcedt.service.pass")).thenReturn("synthetic fallback");
        var row = new UserProperty();
        row.setName(UserProperty.MCEDT_ACCOUNT_PASSWORD);
        row.setValue("synthetic legacy");
        when(dao.getProp(UserProperty.MCEDT_ACCOUNT_PASSWORD)).thenReturn(row);
        org.mockito.Mockito.doAnswer(invocation -> {
            row.setValue(invocation.getArgument(0));
            return null;
        }).when(dao).replaceMcedtPassword(any(String.class));
        var configs = new ArrayList<EdtClientBuilderConfig>();
        try (var servlet = mockStatic(CurrentRequest.class);
             var properties = mockStatic(CarlosProperties.class);
             var clients = mockConstruction(EdtClientBuilder.class, (builder, context) -> {
                 configs.add((EdtClientBuilderConfig) context.arguments().getFirst());
                 if (configs.size() == 1) DelegateFactory.refreshDelegates();
                 when(builder.build(EDTDelegate.class)).thenReturn(mock(EDTDelegate.class));
             })) {
            properties.when(CarlosProperties::getInstance).thenReturn(props);
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            ReflectionTestUtils.setField(EncryptionUtils.class, "SECRET_KEY_SPEC", KeyGenerator.getInstance("AES").generateKey());
            DelegateFactory.setUserPropertyDAO(dao);
            assertThat(DelegateFactory.accountPassword(null, props)).isEqualTo("synthetic fallback");
            var initial = DelegateFactory.getEDTDelegateInstance(null);
            assertThat(DelegateFactory.getEDTDelegateInstance("default")).isSameAs(initial);
            assertThat(configs.getFirst().getUserNameTokenPassword()).isEqualTo("synthetic legacy");
            var action = newController(UserController.class);
            action.setPassword("synthetic replacement");
            action.changePassword();
            verify(dao).replaceMcedtPassword(row.getValue());
            assertThat(request.getSession().getAttribute("isPassChange")).isEqualTo("true");
            assertThat(row.getValue()).startsWith(UserProperty.MCEDT_PASSWORD_PREFIX + "{ENC}").doesNotContain("synthetic replacement");
            assertThat(DelegateFactory.getEDTDelegateInstance()).isNotSameAs(initial);
            assertThat(clients.constructed()).hasSize(3);
            assertThat(configs.getLast().getUserNameTokenPassword()).isEqualTo("synthetic replacement");
            row.setValue("{ENC}legacy");
            assertThat(DelegateFactory.accountPassword(row, props)).isEqualTo("{ENC}legacy");
            row.setValue(UserProperty.MCEDT_PASSWORD_PREFIX + "{ENC}invalid");
            assertThatThrownBy(() -> DelegateFactory.accountPassword(row, props))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            DelegateFactory.setUserPropertyDAO(original);
            ReflectionTestUtils.setField(EncryptionUtils.class, "SECRET_KEY_SPEC", previousKey);
        }
    }

    @Test
    void shouldLeaveStorageAndCacheAlone_whenEncryptionIsUnavailable() throws Exception {
        var dao = createAndRegisterMock(UserPropertyDAO.class);
        var request = new MockHttpServletRequest();
        try (var servlet = mockStatic(CurrentRequest.class);
             var encryption = mockStatic(EncryptionUtils.class);
             var factory = mockStatic(DelegateFactory.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            encryption.when(() -> EncryptionUtils.encrypt("example")).thenThrow(new IllegalStateException());
            var action = newController(UserController.class);
            action.setPassword("example");
            action.changePassword();
            assertThat(request.getSession().getAttribute("isPassChange")).isEqualTo("false");
            verify(dao, never()).replaceMcedtPassword(any(String.class));
            factory.verifyNoInteractions();
        }
    }

    @Test
    void shouldForwardConfiguredKeystorePathEvenWhenMissing_whenCreatingDelegate(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) {
        var dao = createAndRegisterMock(UserPropertyDAO.class);
        var original = DelegateFactory.getUserPropertyDAO();
        var missingPath = tempDir.resolve("missing-mcedt.properties");
        var props = mock(CarlosProperties.class);
        when(props.getProperty("mcedt.service.id")).thenReturn("svc-blank");
        when(props.getProperty("mcedt.service.clientKeystore.properties"))
                .thenReturn("   ", missingPath.toString());
        try (var properties = mockStatic(CarlosProperties.class);
             var clients = mockConstruction(EdtClientBuilder.class,
                     (builder, context) -> when(builder.build(EDTDelegate.class)).thenReturn(mock(EDTDelegate.class)))) {
            properties.when(CarlosProperties::getInstance).thenReturn(props);
            DelegateFactory.setUserPropertyDAO(dao);

            DelegateFactory.getEDTDelegateInstance("svc-blank");
            DelegateFactory.getEDTDelegateInstance("svc-missing");

            verify(clients.constructed().get(0), never()).setClientKeystoreFilename(any());
            verify(clients.constructed().get(1)).setClientKeystoreFilename(missingPath.toFile().toURI().toString());
        } finally {
            DelegateFactory.setUserPropertyDAO(original);
        }
    }
}
