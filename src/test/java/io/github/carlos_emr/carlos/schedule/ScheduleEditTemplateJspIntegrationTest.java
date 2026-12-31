/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleDayTemplateService;
import io.github.carlos_emr.carlos.schedule.web.ScheduleEditTemplateController;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The window in which a schedule administrator saves, changes and deletes the day templates. */
@Tag("integration")
@Tag("schedule")
@DisplayName("Day template window")
class ScheduleEditTemplateJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/schedule/scheduleedittemplate.jsp";
    private static final String PUBLIC = "Public";
    private static final String PROVIDER = "990001";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    /** The table: its key does not tell capitals from small letters. */
    private static final Map<String, ScheduleTemplate> STORED = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        ScheduleTemplateDao templates = mock(ScheduleTemplateDao.class);
        when(templates.remove(any(Object.class))).thenAnswer(call -> STORED.remove(key(call.getArgument(0))) != null);
        doAnswer(call -> {
            ScheduleTemplate template = call.getArgument(0);
            if (template.getId().getName().length() > 20) {
                throw new IllegalStateException("Data too long for column 'name'");
            }
            if (STORED.putIfAbsent(key(template.getId()), template) != null) {
                throw new IllegalStateException("Duplicate entry for key 'PRIMARY'");
            }
            return null;
        }).when(templates).persist(any(ScheduleTemplate.class));
        when(templates.findByProviderNo(anyString())).thenAnswer(call -> STORED.values().stream()
                .filter(template -> template.getId().getProviderNo().equals(call.getArgument(0))).toList());
        when(templates.findByProviderNoAndName(anyString(), anyString())).thenAnswer(call -> {
            ScheduleTemplate template = STORED.get(call.getArgument(0) + "/" + call.getArgument(1));
            return template == null ? List.of() : List.of(template);
        });
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .bean(SecurityInfoManager.class, rights)
                .controller(ScheduleEditTemplateController.class, () -> new ScheduleEditTemplateController(templates,
                        mock(ScheduleTemplateCodeDao.class), new ScheduleDayTemplateService(templates),
                        mock(SecurityInfoManager.class), mock(SiteDao.class)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @BeforeEach
    void clearTable() {
        STORED.clear();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE Monday", "P:FAKE Monday", "p:FAKE Monday", "fake MONDAY", "p:fake monday"})
    @DisplayName("a public template saved under a name that exists replaces the stored one")
    void shouldReplaceAPublicTemplate_whenItsNameExists(String typed) throws Exception {
        post(PUBLIC, "FAKE Monday", "Save", "FAKE first");
        post(PUBLIC, typed, "Save", "FAKE second");

        assertThat(STORED).hasSize(1);
        assertThat(names()).allSatisfy(name -> assertThat(name).startsWith("P:").isEqualToIgnoringCase("P:FAKE Monday"));
        assertThat(STORED.values().iterator().next().getSummary()).isEqualTo("FAKE second");
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE Monday", "P:FAKE Monday", "p:fake monday"})
    @DisplayName("Delete removes a public template, whether or not its name is typed with P:")
    void shouldDeleteAPublicTemplate_withOrWithoutItsPrefix(String typed) throws Exception {
        post(PUBLIC, "FAKE Monday", "Save", "FAKE");
        post(PUBLIC, "FAKE Tuesday", "Save", "FAKE");

        post(PUBLIC, typed, "Delete", "");

        assertThat(names()).containsExactly("P:FAKE Tuesday");
    }

    @Test
    @DisplayName("a public template stored without P: is deleted by its own name, and its namesake stays")
    void shouldDeleteTheNamedTemplate_whenItIsStoredWithoutThePrefix() throws Exception {
        store(PUBLIC, "FAKE Monday");
        store(PUBLIC, "P:FAKE Monday");

        post(PUBLIC, "FAKE Monday", "Delete", "");

        assertThat(names()).containsExactly("P:FAKE Monday");
    }

    @Test
    @DisplayName("a public template stored without P: gets it when it is saved again, as before")
    void shouldLeaveOneTemplate_whenOneStoredWithoutThePrefixIsSaved() throws Exception {
        store(PUBLIC, "FAKE Monday");

        post(PUBLIC, "FAKE Monday", "Save", "FAKE");

        assertThat(names()).containsExactly("P:FAKE Monday");
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE Monday clinicA", "FAKE Monday clinic A", "p:FAKE Monday clinicA"})
    @DisplayName("a public name that does not fit is refused with a message, and what was typed stays in the form")
    void shouldRefuseAPublicName_whenItIsTooLongToStore(String typed) throws Exception {
        post(PUBLIC, "FAKE Monday clinic", "Save", "FAKE earlier");

        Document page = post(PUBLIC, typed, "Save", "FAKE later");

        assertThat(names()).containsExactly("P:FAKE Monday clinic");
        assertThat(page.select("[role=alert]").text()).contains("not saved").contains("18");
        assertThat(page.select("form[name=addtemplatecode] input[name=name]").val()).isEqualTo(typed);
        assertThat(page.select("form[name=addtemplatecode] input[name=summary]").val()).isEqualTo("FAKE later");
        assertThat(page.select("form[name=addtemplatecode] input[name=timecode36]").val()).isEqualTo("1");
        assertThat(page.select("form[name=addtemplatecode] input[name^=timecode]")).hasSize(96);
    }

    @ParameterizedTest
    @CsvSource({"Public, FAKE Monday clinic, P:FAKE Monday clinic", "Public, P:FAKE Monday clinic, P:FAKE Monday clinic",
            "990001, FAKE Monday clinic A, FAKE Monday clinic A", "990001, P:FAKE Monday, P:FAKE Monday"})
    @DisplayName("the longest names that fit are stored whole, and a provider's own names as they are typed")
    void shouldStoreTheWholeName_whenItFits(String owner, String typed, String stored) throws Exception {
        post(owner, typed, "Save", "FAKE first");
        Document page = post(owner, typed, "Save", "FAKE second");

        assertThat(names()).containsExactly(stored);
        assertThat(STORED.values().iterator().next().getSummary()).isEqualTo("FAKE second");
        assertThat(STORED.values().iterator().next().getTimecode()).hasSize(96).contains("1");
        assertThat(page.select("[role=alert]")).isEmpty();
    }

    @Test
    @DisplayName("the list of templates shows a stored name and summary as text, and Edit sends the whole name")
    void shouldListTemplatesAsText_whateverTheyContain() throws Exception {
        String name = "FAKE \"5\" <s>&amp;";
        store(PROVIDER, name);
        STORED.values().iterator().next().setSummary("FAKE </option><b>\"rest\" &lt;");

        Document page = server.open("/schedule/EditTemplate").parameter("providerid", PROVIDER)
                .parameter("providername", "FAKE owner").render(_ -> { }).assertOk().document();

        assertThat(page.select("s, b")).isEmpty();
        assertThat(page.select("form[name=addtemplatecode1] select[name=name] option").eachAttr("value"))
                .containsExactly(name);
        assertThat(page.select("form[name=addtemplatecode1] select[name=name] option").eachText())
                .containsExactly(name + " |FAKE </option><b>\"rest\" &lt;");
    }

    @ParameterizedTest
    @CsvSource({"Public,''", "Public,'  '", "Public,P:", "Public,'p: '", "990001,''", "990001,'  '"})
    @DisplayName("a template without a name is refused with a message, and what was typed stays in the form")
    void shouldRefuseATemplate_withoutAName(String owner, String typed) throws Exception {
        Document page = post(owner, typed, "Save", "FAKE summary");

        assertThat(names()).isEmpty();
        assertThat(page.select("[role=alert]").text()).contains("not saved").contains("name");
        assertThat(page.select("form[name=addtemplatecode] input[name=summary]").val()).isEqualTo("FAKE summary");
        assertThat(page.select("form[name=addtemplatecode] input[name=timecode36]").val()).isEqualTo("1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Save", "Delete"})
    @DisplayName("a Public Save or Delete that sends no name changes nothing")
    void shouldChangeNothing_whenPublicSaveOrDeleteOmitsNameParameter(String operation) throws Exception {
        store(PUBLIC, "P:FAKE Existing");

        Document page = server.open("/schedule/EditTemplate" + operation)
                .parameter("providerid", PUBLIC)
                .parameter("providername", "Public")
                .post().render(_ -> { }).assertOk().document();

        assertThat(names()).containsExactly("P:FAKE Existing");
        assertThat(page.select("[role=alert]")).hasSize("Save".equals(operation) ? 1 : 0);
    }

    /** The button Edit is there before a provider has a template, and the list beside it is empty then. */
    @Test
    void shouldShowAnEmptyForm_whenThereIsNoTemplateToEdit() throws Exception {
        Document page = press(window(PROVIDER).selectFirst("form[name=addtemplatecode1] input[type=submit]"));

        assertThat(page.select("form[name=addtemplatecode] input[name=name]").val()).isEmpty();
        assertThat(page.select("form[name=addtemplatecode] input[name^=timecode]")).hasSize(96);
    }

    @Test
    void shouldOpenTheChosenTemplate_withOneFieldForEachLetter() throws Exception {
        store(PROVIDER, "FAKE five");
        STORED.values().iterator().next().setTimecode("_".repeat(287) + "Q");

        Document page = press(window(PROVIDER).selectFirst("form[name=addtemplatecode1] input[type=submit]"));

        assertThat(page.select("form[name=addtemplatecode] input[name=name]").val()).isEqualTo("FAKE five");
        assertThat(page.select("form[name=addtemplatecode] input[name^=timecode]")).hasSize(288);
        assertThat(page.select("form[name=addtemplatecode] input[name=timecode287]").val()).isEqualTo("Q");
        assertThat(page.select("select[name=step] option[selected]").eachAttr("value")).containsExactly("5");
    }

    @ParameterizedTest
    @CsvSource({"5, 288", "20, 72", "30, 48"})
    void shouldDivideTheHour_asChosen(String step, int fields) throws Exception {
        Element choice = window(PROVIDER).selectFirst("form[name=addtemplatecode2] select[name=step]");
        choice.select("option").removeAttr("selected");
        choice.selectFirst("option[value=" + step + "]").attr("selected", true);

        Document page = press(choice.closest("form").selectFirst("input[type=submit]"));

        assertThat(page.select("form[name=addtemplatecode] input[name^=timecode]")).hasSize(fields);
        assertThat(page.select("form[name=addtemplatecode] [name=providerid]").val()).isEqualTo(PROVIDER);
    }

    /** Enter presses the first button of the form. */
    @Test
    void shouldSave_whenEnterIsPressed() throws Exception {
        Element name = window(PROVIDER).selectFirst("form[name=addtemplatecode] input[name=name]").val("FAKE Monday");

        press(name.closest("form").selectFirst("input[type=submit]"));

        assertThat(names()).containsExactly("FAKE Monday");
    }

    private static Document window(String owner) throws Exception {
        return server.open("/schedule/EditTemplate").parameter("providerid", owner)
                .parameter("providername", "FAKE owner").render(_ -> { }).assertOk().document();
    }

    private static Document press(Element button) throws Exception {
        return server.press(button).render(_ -> { }).assertOk().document();
    }

    /** @param operation the button: Save or Delete */
    private static Document post(String owner, String name, String operation, String summary) throws Exception {
        Element form = window(owner).selectFirst("form[name=addtemplatecode]");
        form.selectFirst("[name=name]").val(name);
        form.selectFirst("[name=summary]").val(summary);
        form.selectFirst("[name=timecode36]").val("1");
        return press(form.selectFirst("Save".equals(operation) ? "input[type=submit]" : "[formaction$=EditTemplateDelete]"));
    }

    private static void store(String owner, String name) {
        ScheduleTemplate template = new ScheduleTemplate();
        template.setId(new ScheduleTemplatePrimaryKey(owner, name));
        template.setSummary("FAKE");
        template.setTimecode("_".repeat(96));
        STORED.put(key(template.getId()), template);
    }

    private static List<String> names() {
        return STORED.values().stream().map(template -> template.getId().getName()).toList();
    }

    private static String key(Object id) {
        ScheduleTemplatePrimaryKey key = (ScheduleTemplatePrimaryKey) id;
        return key.getProviderNo() + "/" + key.getName();
    }
}
