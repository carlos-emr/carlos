/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the provider finder, which the schedule opens to change the user's own group and Manage
 * Contacts opens ({@code custom=true}) to fill in one contact.
 */
@Tag("integration")
@Tag("provider")
@DisplayName("Provider finder popup")
class ReceptionistFindProviderJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/provider/receptionistfindprovider.jsp";
    private static final String VIEWER = "999997";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final List<Provider> PROVIDERS = new ArrayList<>();
    private static final List<MyGroupAccessRestriction> RESTRICTIONS = new ArrayList<>();

    @BeforeAll
    static void startServer() throws Exception {
        MyGroup group = new MyGroup(new MyGroupPrimaryKey("FAKE Team", "101"), "FAKE-Adams", "Ada");
        MyGroupDao groups = mock(MyGroupDao.class);
        when(groups.search_mygroup(anyString())).thenReturn(List.of(group));
        when(groups.search_providersgroup(anyString(), anyString())).thenReturn(List.of(group));
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProviderLikeFirstLastName(anyString(), anyString())).thenReturn(PROVIDERS);
        MyGroupAccessRestrictionDao restrictions = mock(MyGroupAccessRestrictionDao.class);
        when(restrictions.findByProviderNo(VIEWER)).thenReturn(RESTRICTIONS);

        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .bean(MyGroupDao.class, groups)
                .bean(ProviderDao.class, providers)
                .bean(MyGroupAccessRestrictionDao.class, restrictions)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void startWithTwoProviders() {
        PROVIDERS.clear();
        PROVIDERS.add(provider("101", "FAKE-Adams", "Ada"));
        PROVIDERS.add(provider("102", "FAKE-O'Brien", "Bo"));
        RESTRICTIONS.clear();
    }

    @Test
    @DisplayName("Manage Contacts is offered the providers, and no schedule group")
    void shouldOfferOnlyProviders_forContactForm() throws Exception {
        assertThat(clicks(forContact("")))
                .containsExactly("selectProviderCustom('101','FAKE-Adams, Ada')",
                        "selectProviderCustom('102','FAKE-O\\x27Brien, Bo')");
    }

    @Test
    @DisplayName("Manage Contacts is not offered the groups of a '.' search either")
    void shouldNotSearchGroups_forContactForm() throws Exception {
        PROVIDERS.clear();

        Document page = forContact(".FAKE");

        assertThat(clicks(page)).isEmpty();
        assertThat(page.html()).doesNotContain("FAKE Team");
    }

    @Test
    @DisplayName("the only provider is filled into the contact at once, under the name that the row shows")
    void shouldFillInTheOnlyProvider_forContactForm() throws Exception {
        PROVIDERS.remove(0);

        assertThat(onLoad(forContact("")))
                .contains("selectProviderCustom('102', 'FAKE-O\\'Brien, Bo');");
    }

    @Test
    @DisplayName("a provider hidden from the user is never the one that is filled in at once")
    void shouldFillInTheProviderShown_whenAnotherIsHidden() throws Exception {
        hide("102");

        Document page = forContact("");

        assertThat(clicks(page)).containsExactly("selectProviderCustom('101','FAKE-Adams, Ada')");
        assertThat(onLoad(page)).contains("selectProviderCustom('101', 'FAKE-Adams, Ada');");
    }

    @Test
    @DisplayName("the schedule still offers the groups, for a name and for a '.' search")
    void shouldOfferGroups_forSchedule() throws Exception {
        assertThat(clicks(open(server.request(PAGE))))
                .containsExactly("return selectProvider('101')", "return selectProvider('102')",
                        "return selectProvider('FAKE Team')");
        assertThat(clicks(open(server.request(PAGE).parameter("providername", ".FAKE"))))
                .containsExactly("return selectProvider('FAKE Team')", "return selectProvider('FAKE Team')");
    }

    /** The finder as {@code ManageContacts.jsp} opens it. */
    private static Document forContact(String name) throws Exception {
        return open(server.request(PAGE).parameter("custom", "true").parameter("form", "contactForm")
                .parameter("elementName", "procontact_1.contactName").parameter("elementId", "procontact_1.contactId")
                .parameter("providername", name));
    }

    private static Document open(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(provider(VIEWER, "FAKE-Viewer", "Vi"));
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
            setup.getSession().setAttribute("user", VIEWER);
            setup.getSession().setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, new ProviderPreference());
            setup.getSession().setAttribute("default_servicetype", "");
        }).assertOk().document();
    }

    /** What a click on each result does, in page order. */
    private static List<String> clicks(Document page) {
        return page.select("a[onclick]").eachAttr("onclick");
    }

    /** The script that runs once the page has loaded, its strings as the browser reads them. */
    private static String onLoad(Document page) {
        return Pattern.compile("\\\\x(\\p{XDigit}{2})").matcher(page.select("body script").html())
                .replaceAll(code -> Character.toString(Integer.parseInt(code.group(1), 16)));
    }

    private static void hide(String providerNo) {
        MyGroupAccessRestriction restriction = new MyGroupAccessRestriction();
        restriction.setMyGroupNo(providerNo);
        RESTRICTIONS.add(restriction);
    }

    private static Provider provider(String number, String lastName, String firstName) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setLastName(lastName);
        provider.setFirstName(firstName);
        return provider;
    }
}
