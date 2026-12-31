/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.LabKeyPairService;
import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeyStatus;
import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeys;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Administration &gt; Key Pair Generator &gt; Create New Key.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("New key pairs for the programs of the labs")
class LabKeyControllerUnitTest {

    private static final String SHOW = "/admin/ViewKeygenCreateKey";
    private static final String CREATE = "/admin/KeygenCreateKey";
    private static final String PAGE = "/WEB-INF/jsp/admin/keygen/createKey.jsp";
    private static final String SERVICE = "fake-lab.client";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final LabKeyPairService keys = mock(LabKeyPairService.class);
    private PageServletFixture servlet;

    @BeforeEach
    void setUp() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
        servlet = PageServletFixture.with(rights, LabKeyController.class, () -> new LabKeyController(keys));
    }

    @AfterEach
    void tearDown() {
        servlet.close();
    }

    private MockHttpServletRequest post(String... parameters) {
        return request("POST", CREATE, parameters);
    }

    private MockHttpServletRequest request(String method, String address, String... parameters) {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.setParameter(parameters[i], parameters[i + 1]);
        }
        return request;
    }

    private String messageFor(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = servlet.send(request);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        return (String) request.getAttribute("message");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldShowTheEmptyForm_withoutAName(String method) throws Exception {
        MockHttpServletRequest request = request(method, SHOW);

        assertThat(messageFor(request)).isNull();

        verifyNoInteractions(keys);
    }

    /** A key pair keeps its name for good (#6321). */
    @ParameterizedTest
    @CsvSource({"GET, " + SHOW + ", 400", "HEAD, " + SHOW + ", 400", "POST, " + SHOW + ", 405", "GET, " + CREATE + ", 405",
            "HEAD, " + CREATE + ", 405", "PUT, " + CREATE + ", 405", "DELETE, " + CREATE + ", 405"})
    void shouldCreateNothing_forARequestThatIsNoPostOfTheForm(String method, String address, int status) throws Exception {
        for (String name : new String[]{SERVICE, "oscar", ""}) {
            MockHttpServletResponse response = servlet.send(request(method, address, "name", name, "type", "CML"));

            assertThat(response.getStatus()).isEqualTo(status);
        }

        verifyNoInteractions(keys);
    }

    @Test
    void shouldAskForTheRightOfAdministrators_forThePageAndTheForm() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn(true);

        assertThat(servlet.send(request("GET", SHOW)).getStatus()).isEqualTo(403);
        assertThat(servlet.send(post("name", SERVICE, "type", "CML")).getStatus()).isEqualTo(403);

        verifyNoInteractions(keys);
    }

    /** The programs of the labs read this file: every character counts. */
    @Test
    void shouldAnswerWithTheKeyFile_whenAKeyPairWasCreated() throws Exception {
        when(keys.createClientKeys(SERVICE, "CML"))
                .thenReturn(new ClientKeys(ClientKeyStatus.CREATED, "FAKEclient+/=", "FAKEcarlos+/="));

        MockHttpServletResponse response = servlet.send(post("name", SERVICE, "type", "CML", "otherType", ""));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(response.getContentType()).startsWith("text/plain");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=keyPair.key");
        String file = """
                -------- Service Name --------
                fake-lab.client
                ------------------------------
                ----- Client Private Key -----
                FAKEclient+/=
                ------------------------------
                ------ Oscar Public Key ------
                FAKEcarlos+/=
                ------------------------------""";
        assertThat(response.getContentAsString()).isEqualTo(file);
        assertThat(response.getContentLength()).isEqualTo(file.length());
    }

    @Test
    void shouldStoreTheTypeThatWasTyped_forAnotherType() throws Exception {
        when(keys.createClientKeys(SERVICE, "FAKE type"))
                .thenReturn(new ClientKeys(ClientKeyStatus.CREATED, "FAKEclient", "FAKEcarlos"));

        servlet.send(post("name", SERVICE, "type", "OTHER", "otherType", "FAKE type"));

        verify(keys).createClientKeys(SERVICE, "FAKE type");
    }

    @ParameterizedTest
    @EnumSource(value = ClientKeyStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "CREATED")
    void shouldSayWhyThereIsNoKeyFile_onThePage(ClientKeyStatus reason) throws Exception {
        when(keys.createClientKeys(SERVICE, "CML")).thenReturn(new ClientKeys(reason, null, null));
        MockHttpServletRequest request = post("name", SERVICE, "type", "CML");

        String message = messageFor(request);

        assertThat(request.getAttribute("failed")).isEqualTo(true);
        assertThat(message).isEqualTo(switch (reason) {
            case NAME_TAKEN -> "Failed: Key pair has already been created for the service 'fake-lab.client'";
            case CARLOS_KEY_MISSING -> "Failed: The CARLOS key pair has not been created yet. Create it first with the service"
                    + " name 'oscar', then create the key pair for 'fake-lab.client' again";
            case CARLOS_KEY_UNUSABLE -> "Failed: Could not create key pair. The server log records the cause";
            case CREATED -> throw new IllegalStateException();
        });
    }

    @Test
    void shouldCreateTheKeyPairOfCarlos_forItsOwnName() throws Exception {
        when(keys.createCarlosKeys()).thenReturn(true, false);
        MockHttpServletRequest first = post("name", "oscar", "type", "ALPHA");
        MockHttpServletRequest second = post("name", "oscar", "type", "ALPHA");

        assertThat(messageFor(first)).isEqualTo("CARLOS key pair created successfully");
        assertThat(first.getAttribute("failed")).isNull();
        assertThat(messageFor(second)).isEqualTo("Failed: The oscar key pair has already been created");
        assertThat(second.getAttribute("failed")).isEqualTo(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "FAKE lab", "FAKE/lab", "FAKE'lab", "FAKE\nlab", "FAKElab\n", "FAKÉ"})
    void shouldRefuseAName_withOtherCharacters(String name) throws Exception {
        assertThat(messageFor(post("name", name, "type", "CML"))).isEqualTo("Failed: Service name contains invalid"
                + " characters. Only letters, numbers, periods, hyphens and underscores are allowed.");

        verifyNoInteractions(keys);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void shouldAskForTheType_whenAnotherTypeWasChosen(String otherType) throws Exception {
        assertThat(messageFor(post("name", SERVICE, "type", "OTHER", "otherType", otherType)))
                .isEqualTo("Failed: Please specify the other message type");

        verifyNoInteractions(keys);
    }

    @Test
    void shouldAnswerBadRequest_whenAFieldOfTheFormIsMissing() throws Exception {
        assertThat(servlet.send(post("type", "CML")).getStatus()).isEqualTo(400);
        assertThat(servlet.send(post("name", SERVICE)).getStatus()).isEqualTo(400);

        verifyNoInteractions(keys);
    }
}
