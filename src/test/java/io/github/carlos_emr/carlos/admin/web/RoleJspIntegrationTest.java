/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.PMmodule.dao.DefaultRoleAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.utility.RoleCache;
import io.github.carlos_emr.carlos.admin.service.PrivilegeChangeNotificationService;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService;
import io.github.carlos_emr.carlos.admin.service.RoleCatalogueService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CaisiAccessTypeDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjectNameDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SecPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.SecObjectName;
import io.github.carlos_emr.carlos.commn.model.SecPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Presses the buttons of "Add A Role" and "Assign Role/Rights to Object". The roles and their rights live in maps here. */
@Tag("integration")
@Tag("web")
@Tag("admin")
@DisplayName("Pages of the roles and their rights")
class RoleJspIntegrationTest {

    private static final String NAMES = "/admin/ProviderAddRole";
    private static final String RIGHTS = "/admin/ProviderPrivilege";

    private static final Map<String, SecRole> catalogue = new TreeMap<>();
    private static final Map<String, SecObjPrivilege> rows = new TreeMap<>();
    private static final SecurityInfoManager RIGHTS_OF_USER = mock(SecurityInfoManager.class);
    private static final UserAdminTargetValidator TARGETS = mock(UserAdminTargetValidator.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static Object previousLogDao;
    private static AtomicReference<Object> cache;
    private static Object previousCache;

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void startServer() throws Exception {
        SecRoleDao roles = mock(SecRoleDao.class);
        when(roles.findByName(any())).thenAnswer(call -> catalogue.get(call.<String>getArgument(0)));
        when(roles.findAllNames()).thenAnswer(call -> List.copyOf(catalogue.keySet()));
        when(roles.findAllOrderByRole()).thenAnswer(call -> List.copyOf(catalogue.values()));
        doAnswer(call -> catalogue.put(call.<SecRole>getArgument(0).getName(), call.getArgument(0))).when(roles).persist(any());
        doAnswer(call -> {
            catalogue.values().remove(call.<SecRole>getArgument(0));
            return catalogue.put(call.<SecRole>getArgument(0).getName(), call.getArgument(0));
        }).when(roles).merge(any());

        SecPrivilegeDao letters = mock(SecPrivilegeDao.class);
        when(letters.findAll()).thenReturn(List.of(letter("x", "FAKE all"), letter("r", "FAKE read"), letter("w", "FAKE write")));
        SecObjectNameDaoImpl objects = mock(SecObjectNameDaoImpl.class);
        SecObjectName edoc = new SecObjectName();
        edoc.setId("_edoc");
        when(objects.findAll()).thenReturn(List.of(edoc));

        previousLogDao = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", mock(OscarLogDao.class));
        cache = (AtomicReference<Object>) ReflectionTestUtils.getField(RoleCache.class, "snapshot");
        previousCache = cache.get();

        server = JspRenderServer.builder(Files.createDirectory(directory.resolve("web")))
                .jsp("/WEB-INF/jsp/admin/providerAddRole.jsp", "/WEB-INF/jsp/admin/providerPrivilege.jsp")
                .grantRole("doctor", "x", RIGHTS_OF_USER)
                .bean(SecRoleDao.class, roles)
                .bean(SecPrivilegeDao.class, letters)
                .bean(SecObjectNameDaoImpl.class, objects)
                .bean(ProviderDataDao.class, mock(ProviderDataDao.class))
                .bean(UserAdminTargetValidator.class, TARGETS)
                .bean(SecroleDao.class, mock(SecroleDao.class))
                .bean(DefaultRoleAccessDAO.class, mock(DefaultRoleAccessDAO.class))
                .bean(CaisiAccessTypeDao.class, mock(CaisiAccessTypeDao.class))
                .controller(RoleController.class, () -> new RoleController(new RoleCatalogueService(roles, TARGETS),
                        new ProviderPrivilegeService(SpringUtils.getBean(SecObjPrivilegeDao.class), roles,
                                mock(RecycleBinDao.class), TARGETS, mock(SecUserRoleDao.class),
                                mock(SmartGrantRevocationCollaborator.class)),
                        mock(PrivilegeChangeNotificationService.class), RIGHTS_OF_USER))
                .start();

        SecObjPrivilegeDao stored = SpringUtils.getBean(SecObjPrivilegeDao.class);
        when(stored.find(any(SecObjPrivilegePrimaryKey.class))).thenAnswer(call -> rows.get(key(call.getArgument(0))));
        when(stored.findByRoleUserGroup(anyString())).thenAnswer(call -> List.copyOf(rows.values()));
        doAnswer(call -> rows.put(key(call.<SecObjPrivilege>getArgument(0).getId()), call.getArgument(0)))
                .when(stored).persist(any());
        when(stored.remove(any(SecObjPrivilegePrimaryKey.class))).thenAnswer(call -> rows.remove(key(call.getArgument(0))) != null);
    }

    @AfterAll
    static void stopServer() throws Exception {
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousLogDao);
        cache.set(previousCache);
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void startWithTwoRoles() {
        catalogue.clear();
        rows.clear();
        for (String name : List.of("doctor", "FAKE nurse")) {
            SecRole role = new SecRole();
            role.setName(name);
            role.setDescription(name);
            catalogue.put(name, role);
        }
        when(RIGHTS_OF_USER.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(TARGETS.isFullAdmin(any())).thenReturn(true);
        when(TARGETS.isSuperAdmin(any())).thenReturn(true);
        when(TARGETS.mayManageExistingRole(any(), any())).thenReturn(true);
        when(TARGETS.mayAdministerProvider(any(), any())).thenReturn(true);
    }

    private static SecPrivilege letter(String letter, String description) {
        SecPrivilege privilege = new SecPrivilege();
        privilege.setPrivilege(letter);
        privilege.setDescription(description);
        return privilege;
    }

    private static String key(SecObjPrivilegePrimaryKey id) {
        return id.getRoleUserGroup() + "/" + id.getObjectName();
    }

    private static JspRenderServer.RenderedPage send(JspRenderServer.Request request, String language) throws Exception {
        return request.header("Accept-Language", language).render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "doctor");
        });
    }

    private static Document open(String address) throws Exception {
        return send(server.open(address), "en").assertOk().document();
    }

    /** Sends a form with a button, also one that stands between the rows of a table. */
    private static JspRenderServer.RenderedPage press(Document page, String button, String language) throws Exception {
        Element pressed = page.expectFirst(button);
        FormElement form = page.forms().stream().filter(each -> each.elements().contains(pressed)).findFirst().orElseThrow();
        String address = pressed.hasAttr("formaction") ? pressed.attr("formaction") : form.attr("action");
        assertThat(pressed.hasAttr("name")).as("the button sends a value").isFalse();
        JspRenderServer.Request request = server.open(address.substring(JspRenderServer.CONTEXT_PATH.length())).post();
        form.formData().forEach(field -> request.parameter(field.key(), field.value()));
        return send(request, language);
    }

    private static Document afterRedirect(JspRenderServer.RenderedPage answer, String language) throws Exception {
        assertThat(answer.status()).isEqualTo(302);
        String next = answer.header("Location").orElseThrow();
        String session = answer.header("Set-Cookie").orElseThrow().split(";")[0];
        return send(server.open(next.substring(next.indexOf(JspRenderServer.CONTEXT_PATH) + JspRenderServer.CONTEXT_PATH.length()))
                .header("Cookie", session), language).assertOk().document();
    }

    /** The texts of the buttons are translated, so what they do cannot depend on them (issue #5140). */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"en | Search | Save | FAKE team is added.",
            "fr | Rechercher | Enregistrer | FAKE team est ajouté.", "pl | | | FAKE team została dodana."})
    void shouldAddARole_inEveryLanguage(String language, String search, String save, String saved) throws Exception {
        Document page = send(server.open(NAMES), language).assertOk().document();
        assertThat(page.select(".save-role")).isEmpty();
        page.expectFirst("#role_name").val("FAKE team");

        Document found = press(page, ".search-role", language).assertOk().document();
        assertThat(found.expectFirst("#role_name").val()).isEqualTo("FAKE team");
        Document answer = afterRedirect(press(found, ".save-role", language), language);

        assertThat(catalogue).containsKey("FAKE team").hasSize(3);
        assertThat(answer.expectFirst("span.alert").text()).startsWith(saved);
        assertThat(answer.select(".save-role")).isEmpty();
        assertThat(answer.select("script").html()).contains("\"FAKE\\x20team\"");
        if (search != null) {
            assertThat(page.expectFirst(".search-role").text()).isEqualTo(search);
            assertThat(found.expectFirst(".save-role").text()).isEqualTo(save);
        }
    }

    @Test
    void shouldRenameTheRole_thatWasFound() throws Exception {
        Document page = open(NAMES);
        page.expectFirst("#role_name").val("FAKE nurse");
        Document found = press(page, ".search-role", "en").assertOk().document();
        assertThat(found.expectFirst("span.alert").text()).startsWith("You can edit the role.");

        found.expectFirst("#role_name").val("FAKE <b>");
        Document refused = press(found, ".save-role", "en").assertOk().document();
        assertThat(refused.expectFirst("span.alert").text()).isEqualTo("You can NOT save the role");
        assertThat(refused.expectFirst("#role_name").val()).isEqualTo("FAKE <b>");
        assertThat(refused.select(".save-role")).isEmpty();

        found.expectFirst("#role_name").val("FAKE intake");
        assertThat(afterRedirect(press(found, ".save-role", "en"), "en").expectFirst("span.alert").text())
                .startsWith("FAKE intake is updated.");
        assertThat(catalogue).containsOnlyKeys("doctor", "FAKE intake");
    }

    @Test
    void shouldAddNothing_whenTheNameWasChangedAfterTheSearch() throws Exception {
        Document page = open(NAMES);
        page.expectFirst("#role_name").val("FAKE team");
        Document found = press(page, ".search-role", "en").assertOk().document();

        found.expectFirst("#role_name").val("FAKE other");

        assertThat(press(found, ".save-role", "en").assertOk().document().expectFirst("span.alert").text())
                .isEqualTo("You can NOT save the role");
        assertThat(catalogue).hasSize(2);
    }

    @Test
    void shouldOfferNoSave_toAReader() throws Exception {
        when(RIGHTS_OF_USER.hasPrivilege(any(), anyString(), eq("w"), nullable(String.class)))
                .thenReturn(false);
        for (String name : List.of("FAKE nurse", "FAKE team")) {
            Document page = open(NAMES);
            page.expectFirst("#role_name").val(name);

            Document found = press(page, ".search-role", "en").assertOk().document();

            assertThat(found.expectFirst("span.alert").text()).as(name).startsWith(name.endsWith("team") ? "It is a NEW role" : "You can edit");
            assertThat(found.select(".save-role, [name=searchedName]")).as(name).isEmpty();
        }
    }

    private static Element row(Document page) {
        return page.select("#tblpp tbody tr").stream().filter(row -> row.text().contains("_edoc")).findFirst().orElseThrow();
    }

    @Test
    void shouldAddChangeAndDeleteARight_withTheButtonsOfThePage() throws Exception {
        Document page = open(RIGHTS);
        assertThat(page.select("#tblpp tbody tr")).isEmpty();
        page.expectFirst("[name=roleUserGroup] option[value='FAKE nurse']").attr("selected", true);
        page.expectFirst("[name='object$_edoc']").attr("checked", true);
        page.expectFirst("[name='privilege$_edoc$r']").attr("checked", true);

        Document added = press(page, "#addtbl .add-privilege", "en").assertOk().document();

        assertThat(added.expectFirst("div.alert").text()).isEqualTo("Role/Obj/Rights FAKE nurse/_edoc/r is added.");
        assertThat(rows.get("FAKE nurse/_edoc").getPrivilege()).isEqualTo("r");
        assertThat(row(added).select("input[checked]").eachAttr("name")).containsExactly("privileger");

        row(added).expectFirst("[name=privilegew]").attr("checked", true);
        row(added).expectFirst("[name=priority] option[value=5]").attr("selected", true);
        row(added).select("[name=priority] option[value=0]").removeAttr("selected");
        Document updated = press(added, ".update-privilege", "en").assertOk().document();

        assertThat(updated.expectFirst("div.alert").text()).endsWith("is updated.");
        assertThat(rows.get("FAKE nurse/_edoc").getPrivilege()).contains("r").contains("w").hasSize(2);
        assertThat(rows.get("FAKE nurse/_edoc").getPriority()).isEqualTo(5);

        Document deleted = press(updated, ".delete-privilege", "fr").assertOk().document();

        assertThat(deleted.expectFirst("div.alert").text()).endsWith("a été supprimé.");
        assertThat(rows).isEmpty();
        assertThat(press(updated, ".delete-privilege", "en").assertOk().document().expectFirst("div.alert").text())
                .isEqualTo("Role/Obj/Rights FAKE nurse/_edoc/ is NOT deleted!!!");
    }

    /** Several objects can be stored at once; each has a line of its own, and a typed name is shown as it was typed. */
    @Test
    void shouldNameEveryObject_onALineOfItsOwn() throws Exception {
        Document page = open(RIGHTS);
        page.expectFirst("[name=roleUserGroup] option[value=doctor]").attr("selected", true);
        page.expectFirst("[name='object$_edoc']").attr("checked", true);
        page.expectFirst("[name='object$Name1']").val("_fake<b>x</b>");
        page.expectFirst("[name='privilege$Name1$x']").attr("checked", true);

        Element message = press(page, "#addtbl .add-privilege", "en").assertOk().document().expectFirst("div.alert");

        assertThat(message.select("br")).hasSize(1);
        assertThat(message.select("b")).isEmpty();
        assertThat(message.text()).contains("doctor/_edoc/ is added.").contains("doctor/_fake<b>x</b>/x is added.");
    }

    @Test
    void shouldShowTheListWithoutButtons_toAnAdministratorOfTheUsers() throws Exception {
        SecObjPrivilege row = new SecObjPrivilege();
        row.setId(new SecObjPrivilegePrimaryKey("FAKE nurse", "_edoc"));
        row.setPrivilege("r");
        rows.put("FAKE nurse/_edoc", row);
        assertThat(open(RIGHTS).select(".update-privilege, .delete-privilege, .add-privilege")).hasSizeGreaterThan(3);
        when(TARGETS.isFullAdmin(any())).thenReturn(false);
        when(TARGETS.isSuperAdmin(any())).thenReturn(false);

        Document page = open(RIGHTS);

        assertThat(row(page).text()).contains("FAKE nurse");
        assertThat(page.select(".update-privilege, .delete-privilege, .add-privilege, [name=myform2]")).isEmpty();
    }
}
