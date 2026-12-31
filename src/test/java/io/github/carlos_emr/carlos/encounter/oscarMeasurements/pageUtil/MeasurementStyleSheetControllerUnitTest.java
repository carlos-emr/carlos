/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctStyleSheetBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementStyleSheetPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("measurement")
@DisplayName("Style sheets of the measurement groups")
class MeasurementStyleSheetControllerUnitTest extends CarlosUnitTestBase {

    private static final String AREA = "/encounter/oscarMeasurements/";
    private static final String PAGES = "/WEB-INF/jsp/encounter/oscarMeasurements/";
    private static final String UPLOAD_FORM = "encounter/oscarMeasurements/AddMeasurementStyleSheet";
    private static final String GROUP = "Synthetic group A";
    private static final String TEN = "FAKE name ";
    private static final String LONGER_THAN_ANY_NAME = TEN + TEN + TEN + TEN + TEN + TEN + TEN + TEN + TEN + TEN + ".";

    private final MeasurementGroupLoader groups = mock(MeasurementGroupLoader.class);
    private final MeasurementStyleSheetPersister persister = mock(MeasurementStyleSheetPersister.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PageMessages messages = PageRequests.messages();
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        grant("_admin", true);
        grant("_admin.measurements", true);
        pages = PageServletFixture.with(rights, MeasurementStyleSheetController.class, this::controller);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MeasurementStyleSheetController controller() {
        return new MeasurementStyleSheetController(groups, persister);
    }

    private void grant(String object, boolean granted) {
        when(rights.hasPrivilege(any(), eq(object), any(), isNull())).thenReturn(granted);
    }

    /** @param values names and values in turn; a name with the value null is left out */
    private MockHttpServletResponse send(String method, String address, String... values) throws Exception {
        request = pages.signedIn(method, AREA + address);
        for (int i = 0; i < values.length; i += 2) {
            if (values[i + 1] != null) {
                request.addParameter(values[i], values[i + 1]);
            }
        }
        return pages.send(request);
    }

    private static MultipartFile file(String name) {
        return new MockMultipartFile("file", name, "text/css", "p { color: #000; }".getBytes(StandardCharsets.UTF_8));
    }

    /** Uploads the file; the page that comes back always has the form for the next one. */
    private void upload(MultipartFile file) {
        assertThat(controller().add(file, messages)).isEqualTo(UPLOAD_FORM);
    }

    // Rights and methods

    @ParameterizedTest
    @ValueSource(strings = {"AddMeasurementStyleSheet", "EditMeasurementStyle", "DeleteMeasurementStyleSheet"})
    void shouldAnswerPostOnly_forAWrite(String address) throws Exception {
        for (String method : List.of("GET", "HEAD", "post", "PoSt", "PO\u017fT")) {
            MockHttpServletResponse response = send(method, address, "deleteCheckbox", "27", "groupName", GROUP, "styleSheet", "27");
            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).contains("POST").doesNotContain("GET");
        }
        verifyNoInteractions(groups, persister, rights);
    }

    @ParameterizedTest
    @CsvSource({"GET,SetupDisplayMeasurementStyleSheet", "GET,SetupAddMeasurementStyleSheet",
        "POST,AddMeasurementStyleSheet", "POST,EditMeasurementStyle", "POST,DeleteMeasurementStyleSheet"})
    void shouldRefuse_withoutARight(String method, String address) throws Exception {
        grant("_admin", false);
        grant("_admin.measurements", false);

        assertThat(send(method, address, "deleteCheckbox", "27", "groupName", GROUP, "styleSheet", "27").getStatus())
                .isEqualTo(403);
        verifyNoInteractions(groups, persister);
    }

    /** Everybody who may look at the administration may see the form; it stores nothing without the right to write. */
    @ParameterizedTest
    @CsvSource({"GET,SetupDisplayMeasurementStyleSheet,w", "GET,SetupAddMeasurementStyleSheet,r",
        "POST,AddMeasurementStyleSheet,w", "POST,EditMeasurementStyle,w", "POST,DeleteMeasurementStyleSheet,w"})
    void shouldLetIn_withEitherRightOfTheLevel(String method, String address, String level) throws Exception {
        for (String object : List.of("_admin", "_admin.measurements")) {
            grant("_admin", false);
            grant("_admin.measurements", false);
            when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);

            assertThat(send(method, address, "groupName", GROUP).getStatus()).as(object).isNotEqualTo(403);
        }
    }

    // The list

    @Test
    void shouldShowTheStyleSheets_inTheList() throws Exception {
        when(groups.styleSheets()).thenReturn(List.of(new EctStyleSheetBean("FAKE.css", 3), new EctStyleSheetBean("FAKE2.css", 7)));

        assertThat(send("GET", "SetupDisplayMeasurementStyleSheet").getForwardedUrl())
                .isEqualTo(PAGES + "DisplayMeasurementStyleSheet.jsp");

        assertThat(((MeasurementStyleSheetsViewModel) request.getAttribute("page")).styleSheets())
                .extracting(EctStyleSheetBean::getCssId, EctStyleSheetBean::getStyleSheetName)
                .containsExactly(tuple(3, "FAKE.css"), tuple(7, "FAKE2.css"));
    }

    @Test
    void shouldDeleteTheTickedOnes_andShowTheListAnew() throws Exception {
        request = pages.signedIn("POST", AREA + "DeleteMeasurementStyleSheet");
        request.addParameter("deleteCheckbox", "27", "26");

        assertThat(pages.send(request).getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupDisplayMeasurementStyleSheet");
        verify(persister).delete(List.of(27, 26));
    }

    @Test
    void shouldShowTheListAnew_whenNoneIsTicked() throws Exception {
        assertThat(send("POST", "DeleteMeasurementStyleSheet").getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupDisplayMeasurementStyleSheet");
        verify(persister).delete(List.of());
    }

    /** The page encodes the message, so the name goes into it as it is. */
    @Test
    void shouldNameTheFileAboveTheList_whenAGroupStillUsesIt() throws Exception {
        when(persister.delete(List.of(27))).thenReturn("<script>owned</script>");
        when(groups.styleSheets()).thenReturn(List.of(new EctStyleSheetBean("<script>owned</script>", 27)));

        assertThat(send("POST", "DeleteMeasurementStyleSheet", "deleteCheckbox", "27").getForwardedUrl())
                .isEqualTo(PAGES + "DisplayMeasurementStyleSheet.jsp");

        assertThat(request.getAttribute("actionErrors")).isEqualTo(
                List.of("The style sheet <script>owned</script> cannot be deleted since some groups are using it"));
        assertThat(((MeasurementStyleSheetsViewModel) request.getAttribute("page")).styleSheets()).hasSize(1);
    }

    @Test
    void shouldDeleteNothing_whenATickIsNoNumber() throws Exception {
        assertThat(send("POST", "DeleteMeasurementStyleSheet", "deleteCheckbox", "27x").getStatus()).isEqualTo(400);
        verifyNoInteractions(persister);
    }

    // A new style sheet

    @Test
    void shouldSayThatTheStyleSheetIsThere_whenItIsStored() throws Exception {
        MultipartFile file = file("FAKE style.css");
        when(persister.add("FAKE style.css", file)).thenReturn(true);

        upload(file);

        assertThat(messages.notes()).containsExactly("Style Sheet FAKE style.css added successfully!");
        assertThat(messages.errors()).isEmpty();
    }

    @Test
    void shouldSayThatNothingWasAdded_withoutAFile() {
        upload(null);

        assertThat(messages.errors()).containsExactly("File not Added");
        verifyNoInteractions(persister);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"../FAKE.css", "C:\\FAKE.css", "styles/FAKE.css", ".css", "FAKE.jsp"})
    void shouldRefuseTheFile_withANameThatIsNotOne(String name) {
        upload(file(name));

        assertThat(messages.errors()).containsExactly(PathValidationUtils.INVALID_FILENAME_MESSAGE);
        verifyNoInteractions(persister);
    }

    @Test
    void shouldSayThatNothingWasAdded_whenTheNameIsTaken() {
        upload(file("FAKE.css"));

        assertThat(messages.errors()).containsExactly("File not Added");
        assertThat(messages.notes()).isEmpty();
    }

    @Test
    void shouldSayThatNothingWasAdded_whenTheFileCannotBeStored() throws Exception {
        for (Exception failure : List.of(new FileAlreadyExistsException("/FAKE folder/FAKE.css"), new IOException("FAKE disk full"),
                new SecurityException("FAKE folder"))) {
            MeasurementStyleSheetPersister failing = mock(MeasurementStyleSheetPersister.class);
            when(failing.add(anyString(), any())).thenThrow(failure);
            PageMessages said = PageRequests.messages();
            try (LogCapture log = LogCapture.forLogger(MeasurementStyleSheetController.class)) {
                assertThat(new MeasurementStyleSheetController(groups, failing).add(file("FAKE.css"), said))
                        .isEqualTo(UPLOAD_FORM);
                assertThat(log.messages()).singleElement().asString()
                        .startsWith("A measurement style sheet could not be stored").doesNotContain("FAKE");
            }
            assertThat(said.errors()).containsExactly("File not Added");
            assertThat(said.notes()).isEmpty();
        }
    }

    // The style sheet of a group

    @ParameterizedTest
    @ValueSource(ints = {0, 27, Integer.MAX_VALUE})
    void shouldGiveTheStyleSheetToTheGroup_andGoBackToTheGroups(int styleSheet) throws Exception {
        assertThat(send("POST", "EditMeasurementStyle", "groupName", GROUP, "styleSheet", "" + styleSheet).getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupGroupList");
        verify(persister).assign(GROUP, styleSheet);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldChangeNothing_whenTheClinicHasNoStyleSheetToChoose(String styleSheet) throws Exception {
        assertThat(send("POST", "EditMeasurementStyle", "groupName", GROUP, "styleSheet", styleSheet).getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupGroupList");
        verifyNoInteractions(persister);
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalid", "2147483648"})
    void shouldChangeNothing_whenTheStyleSheetIsNoNumber(String styleSheet) throws Exception {
        assertThat(send("POST", "EditMeasurementStyle", "groupName", GROUP, "styleSheet", styleSheet).getStatus())
                .isEqualTo(400);
        verifyNoInteractions(persister);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "FAKE\nname", LONGER_THAN_ANY_NAME})
    void shouldChangeNothing_whenNoGroupCanHaveTheName(String groupName) throws Exception {
        assertThat(send("POST", "EditMeasurementStyle", "groupName", groupName, "styleSheet", "27").getStatus()).isEqualTo(400);
        verifyNoInteractions(persister);
    }
}
