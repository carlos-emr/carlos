/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider;

import java.nio.file.Path;
import java.util.List;

import jakarta.persistence.PersistenceException;

import org.apache.logging.log4j.ThreadContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.stubbing.Answer;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Preferences that cannot be saved: the page asks the user to give support a reference. */
@Tag("integration")
@DisplayName("provider/providerupdatepreference: reference for support")
class ProviderUpdatePreferenceJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/provider/providerupdatepreference.jsp";
    private static final ProviderDao PROVIDERS = mock(ProviderDao.class);

    @TempDir
    private static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x", rights)
                .bean(ProviderDao.class, PROVIDERS).bean(UserPropertyDAO.class, mock(UserPropertyDAO.class)).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Arguments failure(String message, Answer<Boolean> providerExists) {
        return Arguments.of(message, providerExists);
    }

    private static List<Arguments> failures() {
        return List.of(
                failure("Invalid provider number. Please contact support with ID: ", _ -> false),
                failure("A database error occurred while saving preferences. Please contact support with reference ID: ", _ -> {
                    throw new PersistenceException("FAKE detail");
                }),
                failure("An unexpected error occurred while saving preferences. Please contact support with reference ID: ", _ -> {
                    throw new IllegalStateException("FAKE detail");
                }));
    }

    @ParameterizedTest
    @MethodSource("failures")
    @DisplayName("should be the number of the request")
    void shouldShowTheNumberOfTheRequest_whenSavingFails(String message, Answer<Boolean> providerExists) throws Exception {
        doAnswer(providerExists).when(PROVIDERS).providerExists("FAKE");

        String page = server.request(PAGE).post().parameter("ticklerforproviderno", "FAKE").render(request -> {
            ThreadContext.put(RequestNumber.KEY, "FAKE-number");
            Provider provider = new Provider();
            provider.setProviderNo("999998");
            LoggedInInfo user = new LoggedInInfo();
            user.setLoggedInProvider(provider);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
            request.getSession().setAttribute("user", "999998");
            request.getSession().setAttribute("userrole", "doctor");
        }).assertOk().document().text();

        assertThat(page).contains(message + "FAKE-number").doesNotContain("FAKE detail");
    }
}
