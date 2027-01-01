/*
 * Copyright (c) 2026 CARLOS EMR Project Contributors. All Rights Reserved.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * The addresses of the note editor, and what the pages and the script of the chart send there.
 *
 * <p>The answer to a save can be a page that gets the fields of the same request. A field that some address refuses must therefore
 * be refused by the address that stores, before it stores anything.</p>
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("security")
@DisplayName("Addresses of the chart note editor")
class ChartNoteAddressesUnitTest extends CarlosUnitTestBase {

    private static final Path WEBAPP = Path.of("src/main/webapp");
    private static final Path SCRIPT = WEBAPP.resolve("js/newCaseManagementView.js");
    private static final Pattern LISTED = Pattern.compile("^ {8}(\\w+): \"(/CaseManagementEntry\\w*)\",?$", Pattern.MULTILINE);
    private static final Pattern NAMED = Pattern.compile("(/CaseManagementEntry[A-Za-z]*)");
    private static final Pattern FIELD_METHOD =
            Pattern.compile("name\\s*=\\s*[\"']method[\"']|elements\\.method\\b|\\.method\\.value\\b|/CaseManagement\\w*\\?(?:[^\"'\\s]*&)?method=");
    /** Read with GET as well: the editor for a link to a stored note, and what the script or a link only reads. */
    private static final Set<String> READ = Set.of("/CaseManagementEntry", "/CaseManagementEntryIssueList",
            "/CaseManagementEntryRestoreDraft", "/CaseManagementEntrySetUpMainEncounter");

    private final CaseManagementManager manager = mock(CaseManagementManager.class);
    private final CasemgmtNoteLockDao locks = mock(CasemgmtNoteLockDao.class);
    private final CaseManagementNoteDAO notes = mock(CaseManagementNoteDAO.class);
    private final CaseManagementIssueDAO issues = mock(CaseManagementIssueDAO.class);

    @Test
    @DisplayName("should send every request of the chart script to a handler of the note editor")
    void shouldSendEveryRequestToAHandler_fromTheListOfTheScript() throws IOException {
        Map<String, String> listed = new TreeMap<>();
        Matcher line = LISTED.matcher(Files.readString(SCRIPT));
        while (line.find()) listed.put(line.group(1), line.group(2));

        assertThat(listed).hasSize(16);
        assertThat(handlers().keySet()).containsAll(listed.values());
        listed.values().stream().filter(address -> !READ.contains(address))
                .forEach(address -> assertThat(handlers().get(address)).as(address).containsExactly(RequestMethod.POST));
    }

    @ParameterizedTest
    @MethodSource("pagesAndScripts")
    @DisplayName("should have no field that chooses an operation, and name existing addresses only")
    void shouldNameExistingAddressesWithoutAnOperationField_inPagesAndScripts(Path file) throws IOException {
        String text = Files.readString(file);
        Set<String> elsewhere = Set.of("/CaseManagementEntryHistory", "/CaseManagementEntryIssueHistory",
                "/CaseManagementEntryNoteHistory", "/CaseManagementEntryPrint", "/CaseManagementEntryDisplayNotes",
                "/CaseManagementEntryTicklerNote");

        assertThat(FIELD_METHOD.matcher(text).results().map(MatchResult::group)).isEmpty();
        Set<String> named = NAMED.matcher(text).results().map(found -> found.group(1)).collect(Collectors.toCollection(TreeSet::new));
        named.removeAll(elsewhere);
        assertThat(handlers().keySet()).containsAll(named);
    }

    static Stream<Path> pagesAndScripts() throws IOException {
        try (Stream<Path> pages = Files.walk(WEBAPP.resolve("WEB-INF/jsp/casemgmt"));
                Stream<Path> scripts = Files.walk(WEBAPP.resolve("js/chartspace"))) {
            return Stream.of(pages.toList().stream(), scripts.toList().stream(),
                            Stream.of("js/newCaseManagementView.js", "js/chartNotes.js", "js/encounterLayout.js",
                                    "js/ticklerNoteDialog.js", "WEB-INF/jsp/tickler/ticklerMain.jsp",
                                    "WEB-INF/jsp/tickler/ticklerDemoMain.jsp").map(WEBAPP::resolve))
                    .flatMap(files -> files)
                    .filter(file -> file.toString().matches(".*\\.(js|jsp|jspf)"))
                    .filter(file -> read(file).contains("/CaseManagementEntry"))
                    .toList().stream();
        }
    }

    @ParameterizedTest
    @MethodSource("changingAddresses")
    @DisplayName("should refuse every method but POST, and a request that still names an operation, before anything is read or stored")
    void shouldRefuseTheRequest_beforeAnythingIsReadOrStored(String address) throws Exception {
        try (PageServletFixture pages = editor()) {
            for (String method : new String[]{"GET", "HEAD", "PUT", "DELETE"}) {
                assertThat(pages.send(request(pages, method, address)).getStatus()).as(method).isEqualTo(405);
            }
            MockHttpServletRequest retired = request(pages, "POST", address);
            retired.setParameter("method", "save");
            assertThat(pages.send(retired).getStatus()).isEqualTo(400);
        }

        verifyNoInteractions(manager, locks, notes, issues);
    }

    static Stream<String> changingAddresses() {
        return handlers().keySet().stream().filter(address -> !READ.contains(address));
    }

    @ParameterizedTest
    @MethodSource("readAddresses")
    @DisplayName("should refuse a request that still names an operation, whichever method it has")
    void shouldRefuseTheOperationField_onTheAddressesThatAreRead(String address) throws Exception {
        try (PageServletFixture pages = editor()) {
            for (RequestMethod method : handlers().get(address)) {
                MockHttpServletRequest retired = request(pages, method.name(), address);
                retired.setParameter("method", "edit");
                assertThat(pages.send(retired).getStatus()).as(method.name()).isEqualTo(400);
            }
        }

        verifyNoInteractions(manager, locks, notes, issues);
    }

    static Stream<String> readAddresses() {
        return READ.stream().sorted();
    }

    /** A new note takes the place of a draft that waits, so no link can open one. */
    @Test
    @DisplayName("should open a new note by POST only")
    void shouldRefuseALinkToANewNote_whenItIsSentByGet() throws Exception {
        try (PageServletFixture pages = editor()) {
            MockHttpServletRequest link = request(pages, "GET", "/CaseManagementEntry");
            link.setParameter("note_edit", "new");

            MockHttpServletResponse answer = pages.send(link);

            assertThat(answer.getStatus()).isEqualTo(405);
            assertThat(answer.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(locks, notes, issues);
        verify(manager, never()).deleteTmpSave(any(), any(), any());
    }

    private PageServletFixture editor() {
        SecurityInfoManager permissions = mock(SecurityInfoManager.class);
        when(permissions.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        registerMock(CaseManagementManager.class, manager);
        registerMock(CasemgmtNoteLockDao.class, locks);
        registerMock(CaseManagementNoteDAO.class, notes);
        registerMock(CaseManagementIssueDAO.class, issues);
        registerMock(SecurityInfoManager.class, permissions);
        registerMock(IssueDAO.class, mock(IssueDAO.class));
        registerMock(CaseManagementIssueListLoader.class, mock(CaseManagementIssueListLoader.class));
        return PageServletFixture.withRegisteredMocks(
                CaseManagementEntryController.class,
                CaseManagementNoteLockController.class,
                CaseManagementIssueController.class);
    }

    private static MockHttpServletRequest request(PageServletFixture pages, String method, String address) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.getSession().setAttribute("userrole", "doctor");
        request.setParameter("demographicNo", "101");
        return request;
    }

    /** The addresses of the split note editor controllers with their HTTP methods. */
    private static Map<String, Set<RequestMethod>> handlers() {
        Map<String, Set<RequestMethod>> handlers = new TreeMap<>();
        for (Class<?> controller : new Class<?>[]{
                CaseManagementEntryController.class,
                CaseManagementNoteLockController.class,
                CaseManagementIssueController.class}) {
            for (Method handler : controller.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(handler, RequestMapping.class);
                if (mapping == null) continue;
                assertThat(mapping.params()).as(handler.getName()).containsExactly("!method");
                for (String address : mapping.path()) {
                    handlers.put(address, new TreeSet<>(Arrays.asList(mapping.method())));
                }
            }
        }
        return handlers;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
