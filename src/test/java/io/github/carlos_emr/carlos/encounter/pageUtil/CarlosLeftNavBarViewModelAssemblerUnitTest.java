/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosLeftNavBarViewModel.NavAction;
import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosLeftNavBarViewModel.TitleNode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link CarlosLeftNavBarViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("encounter")
class CarlosLeftNavBarViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private LoggedInInfo reader;
    private CarlosLeftNavBarViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        SecObjPrivilegeDao privilegeDao = createAndRegisterMock(SecObjPrivilegeDao.class);
        when(privilegeDao.findByObjectNames(any())).thenReturn(List.of());
        reader = new LoggedInInfo();
        reader.setLoggedInProvider(new Provider("999998"));
        reader.setLocale(Locale.ENGLISH);
        assembler = new CarlosLeftNavBarViewModelAssembler(security);
    }

    @Test
    void shouldPreserveSafeTitleMarkup_andStripDangerousElementsAndStyles() {
        List<TitleNode> nodes = CarlosLeftNavBarViewModelAssembler.parseTitleNodes(
                "<span class=\"expireInReference currentDrug bad!class\">FAKE Drug</span> "
                        + "<span style=\"color:red; background:url(javascript:alert(1))\">&#9873;</span> "
                        + "<b>FAKE &lt;b&gt;</b>"
                        + "<i class=\"fa-solid fa-triangle-exclamation\" role=\"img\" aria-label=\"FAKE warn\" title=\"FAKE warn\"></i>"
                        + "<font color=\"#0d6efd\">FAKE font</font>"
                        + "<br>"
                        + "<script>alert(1)</script>"
                        + "<img src=\"x\" onerror=\"alert(1)\">"
                        + "<a href=\"javascript:alert(1)\" onclick=\"alert(1)\">FAKE link</a>");

        assertThat(nodes).anySatisfy(n -> {
            assertThat(n.tag()).isEqualTo("span");
            assertThat(n.cssClass()).isEqualTo("expireInReference currentDrug");
            assertThat(n.text()).isEqualTo("FAKE Drug");
        });
        assertThat(nodes).anySatisfy(n -> {
            assertThat(n.tag()).isEqualTo("span");
            assertThat(n.cssStyle()).isEqualTo("color: red;");
            assertThat(n.text()).isEqualTo("\u2691");
        });
        assertThat(nodes).anySatisfy(n -> {
            assertThat(n.tag()).isEqualTo("b");
            assertThat(n.text()).isEqualTo("FAKE <b>");
        });
        assertThat(nodes).anySatisfy(n -> {
            assertThat(n.tag()).isEqualTo("i");
            assertThat(n.cssClass()).isEqualTo("fa-solid fa-triangle-exclamation");
            assertThat(n.role()).isEqualTo("img");
            assertThat(n.ariaLabel()).isEqualTo("FAKE warn");
            assertThat(n.title()).isEqualTo("FAKE warn");
        });
        assertThat(nodes).anySatisfy(n -> {
            assertThat(n.tag()).isEqualTo("span");
            assertThat(n.cssStyle()).isEqualTo("color: #0d6efd;");
            assertThat(n.text()).isEqualTo("FAKE font");
        });
        assertThat(nodes).anySatisfy(n -> assertThat(n.tag()).isEqualTo("br"));
        assertThat(nodes).anySatisfy(n -> {
            assertThat(n.tag()).isEqualTo("text");
            assertThat(n.text()).isEqualTo("FAKE link");
        });
        assertThat(nodes).noneSatisfy(n -> assertThat(n.tag()).isIn("script", "img", "a"));
        assertThat(nodes).noneSatisfy(n -> assertThat(n.text()).contains("alert(1)"));
    }

    @Test
    void shouldPreserveNestedFormatting_whenDepthExceedsOne() {
        List<TitleNode> nodes = CarlosLeftNavBarViewModelAssembler.parseTitleNodes(
                "<b><i>FAKE nested</i></b>");

        assertThat(nodes).hasSize(1);
        TitleNode outer = nodes.getFirst();
        assertThat(outer.tag()).isEqualTo("b");
        assertThat(outer.children()).hasSize(1);
        TitleNode inner = outer.children().getFirst();
        assertThat(inner.text()).isEqualTo("FAKE nested");
        assertThat(inner.cssStyle()).contains("font-style: italic;");
    }

    @Test
    void shouldParseAllLegacyEctDisplayActions_andRejectUnsafeStrings() {
        NavAction standardPopup = CarlosLeftNavBarViewModelAssembler.parseAction(
                "popupPage(700, 1000, 'hrmReport_1', '/carlos/hospitalReportManager/Display?id=31&duplicateLabIds=12,15'); return false;",
                true);
        assertThat(standardPopup.kind()).isEqualTo(CarlosLeftNavBarViewModel.ACTION_POPUP);
        assertThat(standardPopup.width()).isEqualTo(700);
        assertThat(standardPopup.height()).isEqualTo(1000);
        assertThat(standardPopup.windowName()).isEqualTo("hrmReport_1");
        assertThat(standardPopup.url()).isEqualTo("/carlos/hospitalReportManager/Display?id=31&duplicateLabIds=12,15");

        NavAction escapedPrevention = CarlosLeftNavBarViewModelAssembler.parseAction(
                "popupPage(600,900,'addPreventionData42','\\/carlos\\/prevention\\/ViewAddPreventionData?prevention=HPV\\-CERVIX\\x26demographic_no=42');return false;",
                true);
        assertThat(escapedPrevention.kind()).isEqualTo(CarlosLeftNavBarViewModel.ACTION_POPUP);
        assertThat(escapedPrevention.url())
                .isEqualTo("/carlos/prevention/ViewAddPreventionData?prevention=HPV-CERVIX&demographic_no=42");

        NavAction screenPopup = CarlosLeftNavBarViewModelAssembler.parseAction(
                "popupPage(window.screen.width,window.screen.height,'99','/carlos/documentManager/ViewShowDocument?segmentID=1'); return false;",
                true);
        assertThat(screenPopup.screenWidth()).isTrue();
        assertThat(screenPopup.screenHeight()).isTrue();

        NavAction fiveArgEform = CarlosLeftNavBarViewModelAssembler.parseAction(
                "popupPage(700, 800,'123','/carlos/eform/efmformadd_data?fid=1&demographic_no=2','1_2');",
                true);
        assertThat(fiveArgEform.kind()).isEqualTo(CarlosLeftNavBarViewModel.ACTION_POPUP);
        assertThat(fiveArgEform.url()).isEqualTo("/carlos/eform/efmformadd_data?fid=1&demographic_no=2");

        NavAction formAction = CarlosLeftNavBarViewModelAssembler.parseAction(
                "openEncounterForm.apply(null,[\"/carlos/form/FAKE\",\"win1\",\"FAKE Form\"]);", true);
        assertThat(formAction.kind()).isEqualTo(CarlosLeftNavBarViewModel.ACTION_OPEN_ENCOUNTER_FORM);
        assertThat(formAction.url()).isEqualTo("/carlos/form/FAKE");
        assertThat(formAction.windowName()).isEqualTo("win1");
        assertThat(formAction.formName()).isEqualTo("FAKE Form");

        assertThat(CarlosLeftNavBarViewModelAssembler.parseAction("return !showMenu('3', event);", true).kind())
                .isEqualTo(CarlosLeftNavBarViewModel.ACTION_SHOW_MENU);
        assertThat(CarlosLeftNavBarViewModelAssembler.parseAction("setIssueCheckbox('42');return filter(false);", true).issueId())
                .isEqualTo("42");
        assertThat(CarlosLeftNavBarViewModelAssembler.parseAction(
                "$('check_issue').value='';document.caseManagementViewForm.submit();", true).kind())
                .isEqualTo(CarlosLeftNavBarViewModel.ACTION_CLEAR_ISSUE_FILTER);
        assertThat(CarlosLeftNavBarViewModelAssembler.parseAction("alert('FAKE message');return false;", true).message())
                .isEqualTo("FAKE message");
        assertThat(CarlosLeftNavBarViewModelAssembler.parseAction("return false;", true).kind())
                .isEqualTo(CarlosLeftNavBarViewModel.ACTION_NOOP);
        assertThat(CarlosLeftNavBarViewModelAssembler.parseAction(
                "popupPage(500,500,'w','javascript:alert(1)');", true).kind())
                .isEqualTo(CarlosLeftNavBarViewModel.ACTION_NOOP);
        assertThat(CarlosLeftNavBarViewModelAssembler.parseAction(
                "popupPage(500,500,'w','//evil.example/x');", true).kind())
                .isEqualTo(CarlosLeftNavBarViewModel.ACTION_NOOP);
        assertThat(CarlosLeftNavBarViewModelAssembler.parseAction("evil();", true).kind())
                .isEqualTo(CarlosLeftNavBarViewModel.ACTION_NOOP);
    }

    @Test
    void shouldSanitizeColoursAndExternalUrls() {
        assertThat(CarlosLeftNavBarViewModelAssembler.sanitizeColour("#ff5409;")).isEqualTo("#ff5409");
        assertThat(CarlosLeftNavBarViewModelAssembler.sanitizeColour("FF0000")).isEqualTo("#FF0000");
        assertThat(CarlosLeftNavBarViewModelAssembler.sanitizeColour("red")).isEqualTo("red");
        assertThat(CarlosLeftNavBarViewModelAssembler.sanitizeColour("red; background:url(x)")).isEmpty();
        assertThat(CarlosLeftNavBarViewModelAssembler.sanitizeExternalUrl("https://example.org/doc"))
                .isEqualTo("https://example.org/doc");
        assertThat(CarlosLeftNavBarViewModelAssembler.sanitizeExternalUrl("javascript:alert(1)")).isEmpty();
        assertThat(CarlosLeftNavBarViewModelAssembler.sanitizeExternalUrl("data:text/html,hi")).isEmpty();
    }

    @Test
    void shouldSortFoldersWithLocalePrimaryCollator_andKeepUniqueImageIds() {
        NavBarDisplayDAO dao = baseDao("docs", "FAKE Docs");
        dao.setFiledInFolders(true);
        dao.addItem(folderItem("FAKE lab", "Labo"));
        dao.addItem(folderItem("FAKE echo", "Écho"));
        dao.addItem(folderItem("FAKE ecg", "ecg"));

        CarlosLeftNavBarViewModel vm = assembler.assemble(dao, "docs", "docs", null, null, reader, Locale.FRENCH);

        assertThat(vm.filedInFolders()).isTrue();
        assertThat(vm.numDisplayed()).isEqualTo(3);
        assertThat(vm.folders()).extracting(CarlosLeftNavBarViewModel.FolderGroup::name)
                .containsExactly("ecg", "Écho", "Labo");
        assertThat(vm.folders().get(0).rows().getFirst().controlImgId()).isEqualTo("imgdocs0");
        assertThat(vm.folders().get(1).rows().getFirst().controlImgId()).isEqualTo("imgdocs1");
        assertThat(vm.folders().get(2).rows().getFirst().controlImgId()).isEqualTo("imgdocs2");
    }

    @Test
    void shouldHandlePaginationColumnsPermissionsAndAutoComplete() {
        when(security.hasPrivilege(reader, "_eChart", SecurityInfoManager.WRITE, null)).thenReturn(true);
        NavBarDisplayDAO dao = baseDao("measurements", "FAKE Measurements");
        dao.setRightHeadingID("3");
        dao.setRightURL("return !showMenu('3', event);");
        dao.setMenuCallback("measurementLoaded");
        dao.setTrackHeadingPopups(true);
        for (int i = 0; i < 41; i++) {
            dao.addPopUpMenu(500, 1000, "grp" + i, "/carlos/measurements/FAKE?g=" + i);
            dao.addPopUpText("FAKE Group " + i);
        }
        for (int i = 0; i < 8; i++) {
            NavBarDisplayDAO.Item item = folderItem("FAKE Row " + i, "");
            item.setDate(Date.from(Instant.parse("2026-12-1" + i + "T12:00:00Z")));
            item.setURL("popupPage(500,800,'win" + i + "','/carlos/m?id=" + i + "'); return false;");
            dao.addItem(item);
        }

        CarlosLeftNavBarViewModel expanded = assembler.assemble(
                dao, "measurements", "measurements", "https://evil.example/bad", null, reader, Locale.ENGLISH);
        assertThat(expanded.showAddButton()).isTrue();
        assertThat(expanded.menuStyle()).isEqualTo("width: 250px;");
        assertThat(expanded.menuItems().get(0).cssClass()).isEqualTo("menuItemleft");
        assertThat(expanded.menuItems().get(1).cssClass()).isEqualTo("menuItemright");
        assertThat(expanded.menuItems().get(0).action().menuCallback()).isEqualTo("measurementLoaded");
        assertThat(expanded.rows().get(0).controlKind()).isEqualTo(CarlosLeftNavBarViewModel.CONTROL_COLLAPSE);
        assertThat(expanded.rows().get(7).controlKind()).isEqualTo(CarlosLeftNavBarViewModel.CONTROL_COLLAPSE);
        assertThat(expanded.rows().get(0).action().trackReloadUrl())
                .startsWith("/carlos/encounter/displaymeasurements?")
                .contains("numToDisplay=6&cmd=measurements")
                .doesNotContain("evil.example");
        // Malicious incoming reloadURL fell back to dao.getReloadUrl(), and numToDisplay/cmd appear only once each.
        assertThat(expanded.rows().get(0).action().trackReloadUrl().split("numToDisplay=", -1)).hasSize(2);
        assertThat(expanded.rows().get(0).action().trackReloadUrl().split("cmd=", -1)).hasSize(2);

        CarlosLeftNavBarViewModel collapsed = assembler.assemble(
                dao, "measurements", "measurements", null, "6", reader, Locale.ENGLISH);
        assertThat(collapsed.numDisplayed()).isEqualTo(6);
        assertThat(collapsed.rows().get(5).controlKind()).isEqualTo(CarlosLeftNavBarViewModel.CONTROL_EXPAND);
        assertThat(collapsed.rows().get(5).controlTitle()).isEqualTo("2 more items");

        when(security.hasPrivilege(any(LoggedInInfo.class), any(String.class), any(String.class), isNull()))
                .thenReturn(false);
        CarlosLeftNavBarViewModel readOnly = assembler.assemble(
                dao, "measurements", "measurements", null, null, reader, Locale.ENGLISH);
        assertThat(readOnly.showAddButton()).isFalse();
        assertThat(readOnly.menuItems()).isEmpty();

        NavBarDisplayDAO formsDao = baseDao("forms", "FAKE Forms");
        CarlosLeftNavBarViewModel formsVm = assembler.assemble(
                formsDao, "forms", "forms", null, null, reader, Locale.ENGLISH);
        assertThat(formsVm.hasAutoComplete()).isTrue();
        assertThat(formsVm.autoCompletePayload().forms()).isTrue();
        assertThat(formsVm.autoCompletePayload().items()).isEmpty();

        NavBarDisplayDAO nonFormsEmpty = baseDao("allergies", "FAKE Allergies");
        CarlosLeftNavBarViewModel nonFormsVm = assembler.assemble(
                nonFormsEmpty, "allergies", "allergies", null, null, reader, Locale.ENGLISH);
        assertThat(nonFormsVm.hasAutoComplete()).isFalse();
    }

    @Test
    void shouldDropDisallowedMenuCallbacks() {
        when(security.hasPrivilege(reader, "_eChart", SecurityInfoManager.WRITE, null)).thenReturn(true);
        NavBarDisplayDAO dao = baseDao("measurements", "FAKE Measurements");
        dao.setRightHeadingID("3");
        dao.setRightURL("return !showMenu('3', event);");
        dao.setMenuCallback("eval");
        dao.addPopUpMenu(500, 1000, "grp0", "/carlos/measurements/FAKE?g=0");
        dao.addPopUpText("FAKE Group 0");

        CarlosLeftNavBarViewModel vm = assembler.assemble(
                dao, "measurements", "measurements", null, null, reader, Locale.ENGLISH);

        assertThat(vm.menuItems().getFirst().action().menuCallback()).isEmpty();
    }

    private static NavBarDisplayDAO baseDao(String cmd, String heading) {
        NavBarDisplayDAO dao = new NavBarDisplayDAO();
        dao.setHeadingColour("6C2DC7");
        dao.setReloadUrl("/carlos/encounter/display" + cmd + "?hC=6C2DC7");
        dao.setDivId(cmd);
        dao.setLeftHeading(heading);
        return dao;
    }

    private static NavBarDisplayDAO.Item folderItem(String title, String folder) {
        NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
        item.setTitle(title);
        item.setLinkTitle(title);
        item.setURL("return false;");
        item.setFolder(folder);
        return item;
    }
}
