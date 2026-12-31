/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Page of the lookup lists")
class LookupListJspIntegrationTest {

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        LookupList reasons = list(3, "FAKE reasons", entry(31, "FAKE <follow-up>", true), entry(32, "FAKE removed", false));
        LookupList instructions = list(5, "FAKE instructions", entry(51, "FAKE call us", true));
        LookupListManager lists = mock(LookupListManager.class);
        when(lists.findAllActiveLookupLists(any())).thenReturn(List.of(reasons, instructions));
        when(lists.findLookupListByName(any(), eq("consultApptInst"))).thenReturn(instructions);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/lookUpLists/index.jsp", "/WEB-INF/jsp/admin/lookUpLists/manageLookUpLists.jsp",
                        "/WEB-INF/jsp/admin/lookUpLists/lookupList.jsp")
                .grantRole("doctor", "x", rights)
                .controller(LookupListController.class, () -> new LookupListController(lists))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static LookupList list(int id, String title, LookupListItem... entries) {
        LookupList list = new LookupList();
        list.setId(id);
        list.setListTitle(title);
        list.setItems(List.of(entries));
        return list;
    }

    private static LookupListItem entry(int id, String label, boolean active) {
        LookupListItem entry = new LookupListItem();
        entry.setId(id);
        entry.setLabel(label);
        entry.setActive(active);
        return entry;
    }

    private static Document open(String address) throws Exception {
        return server.open(address).render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "doctor");
        }).assertOk().document();
    }

    @Test
    void shouldShowTheActiveEntriesOfEveryList_forAnAdministratorWithAllRights() throws Exception {
        Document page = open("/lookupListManagerAll");

        assertThat(page.select("h3").eachText()).containsExactly("FAKE reasons", "FAKE instructions");
        assertThat(page.select("li.lookupListItem .label").eachText()).containsExactly("FAKE <follow-up>", "FAKE call us");
        assertThat(page.select("a.removeLookupListItem").eachAttr("id"))
                .containsExactly("removeLookupListItem_31_3", "removeLookupListItem_51_5");
        assertThat(page.expectFirst("#lookUpListWrapper > #lookupListSubmission").val()).hasSize(36);
        assertThat(page.select("input.addLookupListItemButton").eachAttr("id"))
                .containsExactly("addLookupListItemButton_3", "addLookupListItemButton_5");
    }

    @Test
    void shouldShowOneList_forTheMenuEntryOfTheConsultations() throws Exception {
        Document page = open("/lookupListManagerSingle?listName=consultApptInst");

        assertThat(page.select("h3").eachText()).containsExactly("FAKE instructions");
    }

    @Test
    void shouldSendChanges_toAddressesThatExist() throws Exception {
        List<String> addresses = Pattern.compile("\"" + JspRenderServer.CONTEXT_PATH + "(/lookupListManager\\w+)\"")
                .matcher(open("/lookupListManagerAll").html()).results().map(match -> match.group(1)).toList();

        assertThat(addresses).containsExactly("/lookupListManagerAddItem", "/lookupListManagerRemoveItem")
                .allMatch(PageRoutes::has);
    }
}
