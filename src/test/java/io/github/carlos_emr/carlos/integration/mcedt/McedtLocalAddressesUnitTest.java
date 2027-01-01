/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The browser check of the MCEDT mailbox runs against an installed CARLOS and may open the addresses of
 * {@code scripts/fixtures/mcedt-local-addresses.json}: none of them asks the service of the Ministry for anything.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("mcedt")
class McedtLocalAddressesUnitTest extends CarlosUnitTestBase {

    @TempDir
    Path folder;

    static List<String> addresses() throws Exception {
        return List.of(new ObjectMapper().readValue(
                Files.readString(Path.of("scripts/fixtures/mcedt-local-addresses.json")), String[].class));
    }

    @BeforeEach
    void allowEverything() {
        createAndRegisterMock(UserPropertyDAO.class);
        grantEndpointPrivileges(authorizeEndpoint("r", "_admin.billing"), "w", "_admin.billing");
    }

    @ParameterizedTest
    @MethodSource("addresses")
    void shouldNotAskTheMinistry_forAnAddressThatTheBrowserCheckOpens(String address) throws Exception {
        CarlosProperties settings = mock(CarlosProperties.class);
        for (String setting : List.of("ONEDT_OUTBOX", "ONEDT_SENT", "HOME_DIR")) {
            when(settings.getProperty(setting, "")).thenReturn(folder.toString());
        }
        DelegateFactory factory = createAndRegisterMock(DelegateFactory.class);
        try (var properties = mockStatic(CarlosProperties.class);
             var encryption = mockStatic(EncryptionUtils.class);
             var pages = PageServletFixture.withRegisteredMocks(PageRoutes.of(address).controllerType())) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            encryption.when(() -> EncryptionUtils.encrypt("FAKE-password")).thenReturn("FAKE-encrypted");
            String method = PageRoutes.of(address).methods().contains("POST") ? "POST" : "GET";
            MockHttpServletRequest request = pages.signedIn(method, address);
            request.setParameter("fileName", "HA123456.001");
            request.setParameter("password", "FAKE-password");
            request.setParameter("conPassword", "FAKE-password");

            assertThat(pages.send(request).getStatus()).isEqualTo(200);

            verify(factory, never()).getEDTDelegateInstance();
            verify(factory, never()).getEDTDelegateInstance(any());
        }
    }
}
