/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.lab.service.ForwardingRulesService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("unit")
@DisplayName("The pages of the forwarding rules")
class ForwardingRulesControllerUnitTest extends CarlosUnitTestBase {

    private static final String SIGNED_IN = "999998";

    private SecurityInfoManager rights;
    private ForwardingRulesService rules;
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        rights = authorizeEndpoint("w", "_lab");
        rules = createAndRegisterMock(ForwardingRulesService.class);
        pages = PageServletFixture.withRegisteredMocks(ForwardingRulesController.class);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    /** What the form of the page holds, whichever of its buttons is pressed. */
    private MockHttpServletResponse press(String address, String provider) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        request.setParameter("providerNo", provider);
        request.setParameter("providerNums", "101", "102");
        request.setParameter("status", "F");
        request.setParameter("remProviderNum", "103");
        return pages.send(request);
    }

    @ParameterizedTest
    @CsvSource({"/oscarMDS, oscarMDS/ForwardingRules", "/admin, admin/labforwardingrules"})
    void shouldChangeTheRulesAndDrawThemAgain_forEachButton(String section, String page) throws Exception {
        for (String button : List.of("Update", "RemoveProvider", "Clear")) {
            assertThat(press(section + "/ForwardingRules" + button, SIGNED_IN).getForwardedUrl()).as(button)
                    .isEqualTo("/WEB-INF/jsp/" + page + ".jsp");
        }
        verify(rules).update(SIGNED_IN, List.of("101", "102"), true);
        verify(rules).removeRecipient(SIGNED_IN, "103");
        verify(rules).clear(SIGNED_IN);
    }

    @Test
    void shouldLeaveTheRecipients_whenNoneIsChosen() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/oscarMDS/ForwardingRulesUpdate");
        request.setParameter("providerNo", SIGNED_IN);
        request.setParameter("status", "N");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        verify(rules).update(SIGNED_IN, List.of(), false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/oscarMDS", "/admin"})
    void shouldRefuseTheRulesOfSomebodyElse_withoutTheRightOfAnAdministrator(String section) throws Exception {
        for (String button : List.of("Update", "RemoveProvider", "Clear")) {
            for (String provider : List.of("100", "0", "", SIGNED_IN + " ")) {
                assertThat(press(section + "/ForwardingRules" + button, provider).getStatus())
                        .as(button + " " + provider).isEqualTo(403);
            }
        }
        verifyNoInteractions(rules);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.misc"})
    void shouldChangeTheRulesOfSomebodyElse_forAnAdministrator(String right) throws Exception {
        grantEndpointPrivileges(rights, "w", right);

        assertThat(press("/oscarMDS/ForwardingRulesClear", "100").getStatus()).isEqualTo(200);

        verify(rules).clear("100");
    }

    @Test
    void shouldShowTheRules_ofTheUserAloneInTheInbox() throws Exception {
        MockHttpServletRequest own = pages.signedIn("GET", "/oscarMDS/ForwardingRules");
        own.setParameter("providerNo", SIGNED_IN);
        MockHttpServletRequest others = pages.signedIn("GET", "/oscarMDS/ForwardingRules");
        others.setParameter("providerNo", "100");

        assertThat(pages.send(own).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarMDS/ForwardingRules.jsp");
        assertThat(pages.send(others).getStatus()).isEqualTo(403);
    }

    @Test
    void shouldShowThePageOfTheAdministration_onlyToAnAdministrator() throws Exception {
        assertThat(pages.send(pages.signedIn("GET", "/admin/labForwardingRules")).getStatus()).isEqualTo(403);

        grantEndpointPrivileges(rights, "w", "_admin.misc");

        assertThat(pages.send(pages.signedIn("GET", "/admin/labForwardingRules")).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/admin/labforwardingrules.jsp");
    }
}
