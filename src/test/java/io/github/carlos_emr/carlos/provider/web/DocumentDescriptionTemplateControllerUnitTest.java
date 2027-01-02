/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CtlDocTypeDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDescriptionTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CtlDocType;
import io.github.carlos_emr.carlos.commn.model.DocumentDescriptionTemplate;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.DocumentDescriptionTemplateService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Who may open, read and change document description templates (issue #5057): the clinic-wide list belongs to
 * administration, the own list of a provider to their preferences, and the shortcut buttons of the incoming documents
 * read both. A write is checked against the stored entry and not against the posted owner.
 */
@Tag("unit")
@Tag("security")
@DisplayName("DocumentDescriptionTemplateController")
class DocumentDescriptionTemplateControllerUnitTest extends CarlosUnitTestBase {

    private static final String SELF = "999998";
    private static final String OTHER = "200202";
    private static final String PAGE = "/admin/DisplayDocumentDescriptionTemplate";
    private static final String ENDPOINT = "/DocumentDescriptionTemplate";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DocumentDescriptionTemplateDao dao = mock(DocumentDescriptionTemplateDao.class);
    private final UserPropertyDAO userPropertyDAO = mock(UserPropertyDAO.class);
    private final CtlDocTypeDao types = mock(CtlDocTypeDao.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(security, DocumentDescriptionTemplateController.class,
                () -> new DocumentDescriptionTemplateController(
                        new DocumentDescriptionTemplateService(dao, userPropertyDAO, types), security));
    }

    @AfterEach
    void tearDown() throws Exception {
        pages.close();
    }

    /** Grants a right the way SecurityInfoManagerImpl reads it: write includes read. */
    private void grant(String object, String right) {
        when(security.hasPrivilege(any(), eq(object), eq(right), isNull())).thenReturn(true);
        if ("w".equals(right)) {
            when(security.hasPrivilege(any(), eq(object), eq("r"), isNull())).thenReturn(true);
        }
    }

    /** The seeded doctor role: its own preferences and Incoming Docs, no administration objects. */
    private void signInAsDoctor() {
        grant("_pref", "w");
        grant("_edoc", "r");
    }

    private void signInAsAdministrator() {
        grant("_admin", "w");
        grant("_pref", "w");
        grant("_edoc", "r");
    }

    private int send(String method, String address, String... params) throws Exception {
        request = pages.signedIn(method, address);
        for (int i = 0; i < params.length; i += 2) {
            request.setParameter(params[i], params[i + 1]);
        }
        response = pages.send(request);
        return response.getStatus();
    }

    private int post(String operation, String... params) throws Exception {
        return send("POST", ENDPOINT + operation, params);
    }

    private DocumentDescriptionTemplate stored(int id, String owner) {
        DocumentDescriptionTemplate template = new DocumentDescriptionTemplate();
        template.setId(id);
        template.setProviderNo(owner);
        template.setDocType("lab");
        template.setDescriptionShortcut("old");
        template.setDescription("old description");
        when(dao.find((Object) id)).thenReturn(template);
        when(dao.remove((Object) id)).thenReturn(true);
        return template;
    }

    @Nested
    @DisplayName("page")
    class Page {

        private int open(String... params) throws Exception {
            return send("GET", PAGE, params);
        }

        private Object shown(String name) {
            return request.getAttribute(name);
        }

        @Test
        @DisplayName("should open a provider's own list with preference write and no administration right")
        void shouldOpenOwnList_forProviderWithPreferenceWrite() throws Exception {
            grant("_pref", "w");
            CtlDocType lab = new CtlDocType();
            lab.setDocType("lab");
            when(types.findByStatusAndModule(List.of("A", "H", "I"), "demographic")).thenReturn(List.of(lab));

            assertThat(open()).isEqualTo(200);

            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/displayDocumentDescriptionTemplate.jsp");
            assertThat(shown("ofClinic")).isEqualTo(false);
            assertThat(shown("mayChange")).isEqualTo(true);
            assertThat(shown("owner")).isEqualTo(SELF);
            assertThat(shown("usesClinicList")).isEqualTo(true);
            assertThat(shown("documentTypes")).isEqualTo(List.of("lab"));
        }

        @Test
        @DisplayName("should refuse a provider's own list without preference write, even to an administrator")
        void shouldRefuseOwnList_withoutPreferenceWrite() throws Exception {
            grant("_admin", "w");
            grant("_pref", "r");

            assertThat(open()).isEqualTo(403);
        }

        @ParameterizedTest(name = "{0} {1}")
        @CsvSource({"_admin,r,false", "_admin.document,r,false", "_admin,w,true", "_admin.document,w,true"})
        @DisplayName("should open the clinic-wide list for an administration reader")
        void shouldOpenClinicList_forAdministrationReader(String object, String right, boolean mayChange) throws Exception {
            grant(object, right);

            assertThat(open("setDefault", "true")).isEqualTo(200);

            assertThat(shown("ofClinic")).isEqualTo(true);
            assertThat(shown("mayChange")).isEqualTo(mayChange);
            assertThat(shown("owner")).isEqualTo("null");
        }

        @Test
        @DisplayName("should refuse the clinic-wide list to a provider who only holds preferences")
        void shouldRefuseClinicList_forProviderWithoutAdministration() throws Exception {
            signInAsDoctor();

            assertThat(open("setDefault", "true")).isEqualTo(403);
        }

        @ParameterizedTest(name = "setDefault={0}")
        @ValueSource(strings = {"false", "TRUE", "1", ""})
        @DisplayName("should treat any setDefault but the exact value true as the provider's own list")
        void shouldOpenOwnList_whenSetDefaultIsNotTrue(String value) throws Exception {
            grant("_pref", "w");

            assertThat(open("setDefault", value)).isEqualTo(200);

            assertThat(shown("ofClinic")).isEqualTo(false);
        }

        @ParameterizedTest
        @CsvSource({"User,false", "Clinic,true"})
        void shouldShowTheStoredChoice_ofTheProvider(String stored, boolean usesClinicList) throws Exception {
            grant("_pref", "w");
            UserProperty choice = new UserProperty();
            choice.setValue(stored);
            when(userPropertyDAO.getProp(SELF, UserProperty.DOCUMENT_DESCRIPTION_TEMPLATE)).thenReturn(choice);

            open();

            assertThat(shown("usesClinicList")).isEqualTo(usesClinicList);
        }
    }

    @Nested
    @DisplayName("entry check")
    class EntryCheck {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"ByDocType", "ById", "Add", "Update", "Delete", "SavePreference"})
        @DisplayName("should refuse every operation before DAO access for a user with no template right")
        void shouldRefuseEveryOperation_withoutAnyTemplateRight(String operation) throws Exception {
            assertThat(post(operation, "id", "7", "providerNo", SELF, "doctype", "lab", "description", "d", "shortcut", "s"))
                    .isEqualTo(403);
            verifyNoInteractions(dao, userPropertyDAO);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"ByDocType", "ById", "Add", "Update", "Delete", "SavePreference"})
        @DisplayName("should answer posts only")
        void shouldRejectOtherMethods_beforeDaoAccess(String operation) throws Exception {
            signInAsAdministrator();
            for (String method : List.of("GET", "HEAD")) {
                assertThat(send(method, ENDPOINT + operation, "id", "7", "providerNo", "null", "doctype", "lab",
                        "description", "d", "shortcut", "s")).isEqualTo(405);
                assertThat(response.getHeader("Allow")).isEqualTo("POST");
            }
            verifyNoInteractions(dao, userPropertyDAO);
        }
    }

    @Nested
    @DisplayName("reads")
    class Reads {

        @Test
        @DisplayName("should list a document type's clinic-wide entries for a doctor")
        void shouldListClinicEntries_whenClinicListRequested() throws Exception {
            signInAsDoctor();
            DocumentDescriptionTemplate clinicEntry = stored(3, null);
            when(dao.findByDocTypeAndProviderNo("lab", null)).thenReturn(List.of(clinicEntry));

            assertThat(post("ByDocType", "doctype", "lab", "useDocumentDescriptionTemplateType", UserProperty.CLINIC,
                    "providerNo", SELF)).isEqualTo(200);

            assertThat(response.getContentType()).startsWith("application/json");
            assertThat(response.getContentAsString()).isEqualTo("{\"documentDescriptionTemplate\":[{\"id\":3,\"docType\":\"lab\","
                    + "\"descriptionShortcut\":\"old\",\"description\":\"old description\"}]}");
        }

        @ParameterizedTest
        @ValueSource(strings = {SELF, "", "null"})
        @DisplayName("should list the signed-in provider's own entries, also when the request names nobody")
        void shouldListOwnEntries_whenUserListRequested(String providerNo) throws Exception {
            signInAsDoctor();

            assertThat(post("ByDocType", "doctype", "lab", "useDocumentDescriptionTemplateType", UserProperty.USER,
                    "providerNo", providerNo)).isEqualTo(200);

            verify(dao).findByDocTypeAndProviderNo("lab", SELF);
        }

        @Test
        @DisplayName("should refuse another provider's own list, even to an administrator")
        void shouldRefuseList_whenUserListNamesAnotherProvider() throws Exception {
            signInAsAdministrator();

            assertThat(post("ByDocType", "doctype", "lab", "useDocumentDescriptionTemplateType", UserProperty.USER,
                    "providerNo", OTHER)).isEqualTo(403);
            verifyNoInteractions(dao);
        }

        @Test
        @DisplayName("should let an Incoming Docs reader without preferences list the clinic-wide entries")
        void shouldListClinicEntries_forIncomingDocsReader() throws Exception {
            grant("_edoc", "r");

            assertThat(post("ByDocType", "doctype", "lab", "useDocumentDescriptionTemplateType", UserProperty.CLINIC))
                    .isEqualTo(200);

            verify(dao).findByDocTypeAndProviderNo("lab", null);
        }

        @Test
        @DisplayName("should return a clinic-wide entry by id to a doctor")
        void shouldReturnClinicEntry_byIdForDoctor() throws Exception {
            signInAsDoctor();
            stored(7, null);

            assertThat(post("ById", "id", "7")).isEqualTo(200);

            assertThat(response.getContentAsString()).isEqualTo("{\"documentDescriptionTemplate\":{\"id\":7,\"docType\":\"lab\","
                    + "\"descriptionShortcut\":\"old\",\"description\":\"old description\"}}");
        }

        @Test
        @DisplayName("should refuse another provider's entry by id")
        void shouldRefuseEntry_whenItBelongsToAnotherProvider() throws Exception {
            signInAsAdministrator();
            stored(7, OTHER);

            assertThat(post("ById", "id", "7")).isEqualTo(403);
            assertThat(response.getContentAsString()).doesNotContain("old");
        }

        @ParameterizedTest(name = "id={0}")
        @ValueSource(strings = {"7", "-1"})
        @DisplayName("should answer 404 for an entry that does not exist")
        void shouldAnswerNotFound_whenEntryMissing(String id) throws Exception {
            signInAsDoctor();

            assertThat(post("ById", "id", id)).isEqualTo(404);
        }

        @ParameterizedTest(name = "id={0}")
        @ValueSource(strings = {"", "abc", "1e3", "12345678901"})
        @DisplayName("should answer 400 for a missing or malformed id before DAO access")
        void shouldAnswerBadRequest_whenIdMalformed(String id) throws Exception {
            signInAsDoctor();

            for (String operation : List.of("ById", "Update", "Delete")) {
                assertThat(post(operation, "id", id)).as(operation).isEqualTo(400);
            }
            verifyNoInteractions(dao);
        }
    }

    @Nested
    @DisplayName("add")
    class Add {

        private DocumentDescriptionTemplate added() {
            ArgumentCaptor<DocumentDescriptionTemplate> saved = ArgumentCaptor.forClass(DocumentDescriptionTemplate.class);
            verify(dao).persist(saved.capture());
            return saved.getValue();
        }

        @Test
        @DisplayName("should add a doctor's own entry under their provider number")
        void shouldAddOwnEntry_forDoctor() throws Exception {
            signInAsDoctor();

            assertThat(post("Add", "providerNo", SELF, "doctype", "lab", "description", "Bloodwork A&B+", "shortcut", "bw"))
                    .isEqualTo(204);

            assertThat(added()).returns(SELF, DocumentDescriptionTemplate::getProviderNo)
                    .returns("Bloodwork A&B+", DocumentDescriptionTemplate::getDescription)
                    .returns("bw", DocumentDescriptionTemplate::getDescriptionShortcut)
                    .returns("lab", DocumentDescriptionTemplate::getDocType);
            logActionMock.verify(() -> LogAction.addLog(SELF, "add", "documentDescriptionTemplate", SELF,
                    request.getRemoteAddr(), null, "[lab] bw | Bloodwork A&B+"));
        }

        @Test
        @DisplayName("should refuse a clinic-wide entry from a doctor without document administration")
        void shouldRefuseClinicEntry_forDoctorWithoutAdministration() throws Exception {
            signInAsDoctor();

            assertThat(post("Add", "providerNo", "null", "doctype", "lab", "description", "d", "shortcut", "s")).isEqualTo(403);
            verify(dao, never()).persist(any());
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest(name = "{0} write")
        @ValueSource(strings = {"_admin", "_admin.document"})
        @DisplayName("should add a clinic-wide entry for an administration writer")
        void shouldAddClinicEntry_forAdministrationWriter(String object) throws Exception {
            grant(object, "w");

            assertThat(post("Add", "providerNo", "null", "doctype", "lab", "description", "d", "shortcut", "s")).isEqualTo(204);

            assertThat(added().getProviderNo()).isNull();
        }

        @Test
        @DisplayName("should refuse adding an entry to another provider's list, even to an administrator")
        void shouldRefuseAddingEntry_forAnotherProvider() throws Exception {
            signInAsAdministrator();

            assertThat(post("Add", "providerNo", OTHER, "doctype", "lab", "description", "d", "shortcut", "s")).isEqualTo(403);
            verify(dao, never()).persist(any());
        }

        @Test
        @DisplayName("should refuse an own entry from a user without preference write")
        void shouldRefuseOwnEntry_withoutPreferenceWrite() throws Exception {
            grant("_edoc", "r");

            assertThat(post("Add", "providerNo", SELF, "doctype", "lab", "description", "d", "shortcut", "s")).isEqualTo(403);
            verify(dao, never()).persist(any());
        }

        @ParameterizedTest(name = "doctype=[{0}] description=[{1}] shortcut=[{2}]")
        @CsvSource({
                "lab,'',s",
                "lab,'   ',s",
                "lab,d,''",
                "'',d,s",
                "lab,d,abcdefghijklmnopqrstu",
        })
        @DisplayName("should answer 400 and save nothing for a blank or oversized field")
        void shouldRejectAdd_whenFieldBlankOrTooLong(String docType, String description, String shortcut) throws Exception {
            signInAsDoctor();

            assertThat(post("Add", "providerNo", SELF, "doctype", docType, "description", description, "shortcut", shortcut))
                    .isEqualTo(400);
            verify(dao, never()).persist(any());
        }

        @ParameterizedTest
        @CsvSource({"255,60,204", "256,60,400", "255,61,400"})
        @DisplayName("should answer 400 for a description or a type longer than its column")
        void shouldRejectAdd_whenLongerThanItsColumn(int description, int type, int status) throws Exception {
            signInAsDoctor();

            assertThat(post("Add", "providerNo", SELF, "doctype", "t".repeat(type), "description", "x".repeat(description),
                    "shortcut", "abcdefghijklmnopqrst")).isEqualTo(status);
        }
    }

    @Nested
    @DisplayName("update")
    class Update {

        @Test
        @DisplayName("should change a doctor's own entry and keep its owner")
        void shouldUpdateOwnEntry_keepingItsOwner() throws Exception {
            signInAsDoctor();
            DocumentDescriptionTemplate template = stored(7, SELF);

            assertThat(post("Update", "id", "7", "providerNo", SELF, "doctype", "consult",
                    "description", "new description", "shortcut", "new")).isEqualTo(204);

            verify(dao).merge(template);
            assertThat(template.getProviderNo()).isEqualTo(SELF);
            assertThat(template.getDescription()).isEqualTo("new description");
            assertThat(template.getDescriptionShortcut()).isEqualTo("new");
            assertThat(template.getDocType()).isEqualTo("consult");
            logActionMock.verify(() -> LogAction.addLog(SELF, "update", "documentDescriptionTemplate", SELF,
                    request.getRemoteAddr(), null, "7 [consult] new | new description"));
        }

        @ParameterizedTest(name = "stored {0}, posted {1}")
        @CsvSource(nullValues = "-", value = {"-," + SELF, OTHER + "," + OTHER, OTHER + "," + SELF})
        @DisplayName("should refuse a doctor changing an entry that is not their own, whatever owner is posted")
        void shouldRefuseUpdate_whenEntryIsNotTheirOwn(String owner, String posted) throws Exception {
            signInAsDoctor();
            DocumentDescriptionTemplate template = stored(7, owner);

            assertThat(post("Update", "id", "7", "providerNo", posted, "doctype", "lab", "description", "d", "shortcut", "s"))
                    .isEqualTo(403);
            verify(dao, never()).merge(any());
            assertThat(template.getDescription()).isEqualTo("old description");
        }

        @Test
        @DisplayName("should refuse changing another provider's entry, even to an administrator")
        void shouldRefuseUpdate_whenEntryBelongsToAnotherProvider() throws Exception {
            signInAsAdministrator();
            stored(7, OTHER);

            assertThat(post("Update", "id", "7", "providerNo", OTHER, "doctype", "lab", "description", "d", "shortcut", "s"))
                    .isEqualTo(403);
            verify(dao, never()).merge(any());
        }

        @Test
        @DisplayName("should refuse moving a clinic-wide entry into the administrator's own list")
        void shouldRefuseUpdate_whenPostedOwnerDiffersFromStored() throws Exception {
            signInAsAdministrator();
            DocumentDescriptionTemplate template = stored(7, null);

            assertThat(post("Update", "id", "7", "providerNo", SELF, "doctype", "lab", "description", "d", "shortcut", "s"))
                    .isEqualTo(403);
            verify(dao, never()).merge(any());
            assertThat(template.getProviderNo()).isNull();
        }

        @Test
        @DisplayName("should change a clinic-wide entry for an administrator")
        void shouldUpdateClinicEntry_forAdministrator() throws Exception {
            signInAsAdministrator();
            DocumentDescriptionTemplate template = stored(7, null);

            assertThat(post("Update", "id", "7", "providerNo", "null", "doctype", "lab", "description", "edited", "shortcut", "s"))
                    .isEqualTo(204);

            verify(dao).merge(template);
            assertThat(template.getProviderNo()).isNull();
            assertThat(template.getDescription()).isEqualTo("edited");
        }

        @Test
        void shouldAnswerBadRequest_forAnIncompleteChange() throws Exception {
            signInAsDoctor();
            stored(7, SELF);

            assertThat(post("Update", "id", "7", "providerNo", SELF, "doctype", "lab", "description", " ", "shortcut", "s"))
                    .isEqualTo(400);
            verify(dao, never()).merge(any());
        }

        @Test
        @DisplayName("should answer 404 when updating an entry that does not exist")
        void shouldAnswerNotFound_whenUpdatingMissingEntry() throws Exception {
            signInAsDoctor();

            assertThat(post("Update", "id", "7", "providerNo", SELF, "doctype", "lab", "description", "d", "shortcut", "s"))
                    .isEqualTo(404);
            verify(dao, never()).merge(any());
        }

        @Test
        void shouldAnswerNotFound_whenTheEntryIsDeletedMeanwhile() throws Exception {
            signInAsDoctor();
            DocumentDescriptionTemplate template = stored(7, SELF);
            when(dao.find((Object) 7)).thenReturn(template, (DocumentDescriptionTemplate) null);

            assertThat(post("Update", "id", "7", "providerNo", SELF, "doctype", "lab", "description", "d", "shortcut", "s"))
                    .isEqualTo(404);
            verify(dao, never()).merge(any());
            logActionMock.verifyNoInteractions();
        }
    }

    @Nested
    @DisplayName("delete")
    class Delete {

        @Test
        @DisplayName("should delete a doctor's own entry")
        void shouldDeleteOwnEntry_forDoctor() throws Exception {
            signInAsDoctor();
            stored(7, SELF);

            assertThat(post("Delete", "id", "7")).isEqualTo(204);

            verify(dao).remove((Object) 7);
            logActionMock.verify(() -> LogAction.addLog(SELF, "delete", "documentDescriptionTemplate", "7", request.getRemoteAddr()));
        }

        @Test
        @DisplayName("should refuse a doctor deleting a clinic-wide entry")
        void shouldRefuseDelete_whenEntryIsClinicWideForDoctor() throws Exception {
            signInAsDoctor();
            stored(7, null);

            assertThat(post("Delete", "id", "7")).isEqualTo(403);
            verify(dao, never()).remove(any(Object.class));
        }

        @Test
        @DisplayName("should refuse deleting another provider's entry, even to an administrator")
        void shouldRefuseDelete_whenEntryBelongsToAnotherProvider() throws Exception {
            signInAsAdministrator();
            stored(7, OTHER);

            assertThat(post("Delete", "id", "7")).isEqualTo(403);
            verify(dao, never()).remove(any(Object.class));
        }

        @Test
        @DisplayName("should delete a clinic-wide entry for an administrator")
        void shouldDeleteClinicEntry_forAdministrator() throws Exception {
            signInAsAdministrator();
            stored(7, null);

            assertThat(post("Delete", "id", "7")).isEqualTo(204);

            verify(dao).remove((Object) 7);
        }

        @Test
        @DisplayName("should answer 404 when deleting an entry that does not exist")
        void shouldAnswerNotFound_whenDeletingMissingEntry() throws Exception {
            signInAsDoctor();

            assertThat(post("Delete", "id", "7")).isEqualTo(404);
            verify(dao, never()).remove(any(Object.class));
        }
    }

    @Nested
    @DisplayName("template preference")
    class Preference {

        @ParameterizedTest
        @CsvSource({"User,User", "Clinic,Clinic", "FAKE,Clinic"})
        @DisplayName("should save the signed-in provider's own preference")
        void shouldSavePreference_forSignedInProvider(String chosen, String stored) throws Exception {
            signInAsDoctor();

            assertThat(post("SavePreference", "defaultShortcut", chosen, "providerNo", OTHER)).isEqualTo(204);

            verify(userPropertyDAO).saveProp(SELF, UserProperty.DOCUMENT_DESCRIPTION_TEMPLATE, stored);
            logActionMock.verify(() -> LogAction.addLog(SELF, "update", "documentDescriptionTemplatePreference", stored,
                    request.getRemoteAddr()));
        }

        @Test
        @DisplayName("should refuse the preference to a user without preference write")
        void shouldRefusePreference_withoutPreferenceWrite() throws Exception {
            grant("_admin", "w");
            grant("_pref", "r");

            assertThat(post("SavePreference", "defaultShortcut", UserProperty.USER)).isEqualTo(403);
            verify(userPropertyDAO, never()).saveProp(anyString(), anyString(), anyString());
            verify(dao, never()).find(anyInt());
        }
    }
}
