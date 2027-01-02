/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModel.QueuedFile;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModel.RecentPatient;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModel.RecentProvider;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModelAssembler.Selection;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("documentManager")
class IncomingDocumentsViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    @TempDir
    Path directory;

    private final QueueDao queues = mock(QueueDao.class);
    private final CtlDocClassDao classes = mock(CtlDocClassDao.class);
    private final ProviderLabRoutingDao routes = mock(ProviderLabRoutingDao.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final UserPropertyDAO properties = mock(UserPropertyDAO.class);
    private String directoryBefore;

    @BeforeEach
    void queueTwoDocuments() throws Exception {
        directoryBefore = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", directory.toString());
        Files.createDirectories(directory.resolve("1/Mail"));
        store("FAKE a.pdf", 1);
        store("FAKE b.pdf", 3);
        when(queues.getQueues()).thenReturn(List.of(new Hashtable<>(Map.of("id", 1, "queue", "default"))));
    }

    @AfterEach
    void restoreDirectory() {
        if (directoryBefore == null) {
            CarlosProperties.getInstance().remove("INCOMINGDOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", directoryBefore);
        }
    }

    private void store(String name, int pages) throws IOException {
        Path file = Files.createDirectories(directory.resolve("1/Fax")).resolve(name);
        try (PDDocument pdf = new PDDocument()) {
            for (int page = 0; page < pages; page++) {
                pdf.addPage(new PDPage());
            }
            pdf.save(file.toFile());
        }
    }

    private IncomingDocumentsViewModel assemble(String folder, int number, int page, String mode, Integer... recent)
            throws IOException {
        try (MockedStatic<EDocUtil> types = mockStatic(EDocUtil.class)) {
            types.when(EDocUtil::getIncomingDocTypes).thenReturn(new java.util.ArrayList<>(List.of("Lab", "Other")));
            return new IncomingDocumentsViewModelAssembler(queues, classes, routes, patients, properties)
                    .assemble("999998", new Selection("1", folder, number, page, "Pdf", mode, List.of(recent)), "");
        }
    }

    /** A document that has been filed leaves a gap, and the page opens the one that has taken its place. */
    @ParameterizedTest
    @CsvSource({"1,1", "2,2", "3,2", "99,2"})
    void shouldOpenTheNearestDocument_whenThePlaceIsGone(int wanted, int opened) throws Exception {
        IncomingDocumentsViewModel page = assemble("Fax", wanted, 1, "Normal");

        assertThat(page.number()).isEqualTo(opened);
        assertThat(page.name()).isEqualTo(page.files().get(opened - 1).name());
        assertThat(page.files()).extracting(QueuedFile::name).containsExactlyInAnyOrder("FAKE a.pdf", "FAKE b.pdf");
        assertThat(page.files()).extracting(QueuedFile::modified).noneMatch(String::isBlank);
        assertThat(page.revision()).isEqualTo(StoredDocumentRevision.sha256(directory.resolve("1/Fax").resolve(page.name())));
        assertThat(page.queues()).containsExactly(new IncomingDocumentsViewModel.Queue(1, "default"));
    }

    @Test
    void shouldOpenTheLastPage_whenThePageIsGone() throws Exception {
        for (int number = 1; number <= 2; number++) {
            IncomingDocumentsViewModel page = assemble("Fax", number, 9, "Normal");

            assertThat(page.pages()).isEqualTo("FAKE a.pdf".equals(page.name()) ? 1 : 3);
            assertThat(page.page()).isEqualTo(page.pages());
        }
    }

    @Test
    void shouldOpenNothing_whenTheFolderIsEmpty() throws Exception {
        IncomingDocumentsViewModel page = assemble("Mail", 1, 1, "Normal");

        assertThat(page.files()).isEmpty();
        assertThat(page.number()).isZero();
        assertThat(page.page()).isZero();
        assertThat(page.pages()).isZero();
        assertThat(page.name()).isEmpty();
        assertThat(page.revision()).isEmpty();
    }

    /** The subclass of a consultant report has two parts, which the clinic keeps in two lists. */
    @Test
    void shouldJoinTheTwoLists_ofConsultantReports() throws Exception {
        when(classes.findUniqueReportClasses())
                .thenReturn(List.of("Lab Report", "Consultant ReportA", "Consultant ReportB"));
        when(classes.findSubClassesByReportClass("Lab Report")).thenReturn(List.of("Blood"));
        when(classes.findSubClassesByReportClass("Consultant ReportA")).thenReturn(List.of("Heart", "Lung"));
        when(classes.findSubClassesByReportClass("Consultant ReportB")).thenReturn(List.of("Clinic", "Letter"));

        IncomingDocumentsViewModel page = assemble("Fax", 1, 1, "Normal");

        assertThat(page.classes()).containsExactly("Lab Report", "Consultant Report");
        assertThat(page.subClasses())
                .containsExactly("Blood", "Heart Clinic", "Heart Letter", "Lung Clinic", "Lung Letter");
        assertThat(page.documentTypes()).containsExactly("Lab", "Other");
    }

    @Test
    void shouldAskForNoPatients_whenTheEntryModeIsNormal() throws Exception {
        IncomingDocumentsViewModel page = assemble("Fax", 1, 1, "Normal", 11);

        assertThat(page.recentPatients()).isEmpty();
        assertThat(page.recentProviders()).isEmpty();
        verifyNoInteractions(patients, routes);
    }

    @Test
    void shouldOfferThePatients_whoseDocumentsWereFiledLast() throws Exception {
        Demographic first = patient("FAKE-A");
        Demographic second = patient("FAKE-B");
        second.setProviderNo("101");
        second.setProvider(new Provider("101", "FAKE-Doctor", "doctor", "F", "", "Ada"));
        when(patients.getDemographic("11")).thenReturn(first);
        when(patients.getDemographic("12")).thenReturn(second);

        assertThat(assemble("Fax", 1, 1, "Fast", 11, 12, 13).recentPatients()).containsExactly(
                new RecentPatient(12, "FAKE-B, Test (1980-01-02)", "101", "FAKE-Doctor, Ada"),
                new RecentPatient(11, "FAKE-A, Test (1980-01-02)", first.getProviderNo(), ""));
    }

    private static Demographic patient(String lastName) {
        Demographic patient = new Demographic();
        patient.setLastName(lastName);
        patient.setFirstName("Test");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        return patient;
    }

    /** Two spaces in a name stopped the whole page once (they gave an empty part without a first letter). */
    @Test
    void shouldGiveInitials_whateverSpacesANameHas() throws Exception {
        when(routes.findLastRoutingIdGroupedByProviderAndCreatedByDocCreator("999998")).thenReturn(List.of(5, 9, 7));
        when(routes.findProviderAndLabRoutingById(5)).thenReturn(routed("103", " FAKE  de  Bruin ", "Eva"));
        when(routes.findProviderAndLabRoutingById(7)).thenReturn(routed("102", "FAKE-Cole", ""));
        when(routes.findProviderAndLabRoutingById(9)).thenReturn(routed("101", "FAKE-Berg", "Ada"));

        assertThat(assemble("Fax", 1, 1, "Fast").recentProviders()).extracting(RecentProvider::initials)
                .containsExactly("FdBE", "FA", "F");
    }

    @Test
    void shouldGiveInitials_whenFirstNameHasDoubleSpace() throws Exception {
        when(routes.findLastRoutingIdGroupedByProviderAndCreatedByDocCreator("999998")).thenReturn(List.of(12));
        when(routes.findProviderAndLabRoutingById(12)).thenReturn(routed("104", "FAKE-Lin", "Ann  Marie"));

        assertThat(assemble("Fax", 1, 1, "Fast").recentProviders()).extracting(RecentProvider::initials)
                .containsExactly("FAM");
    }

    private static List<Object[]> routed(String number, String lastName, String firstName) {
        return List.<Object[]>of(new Object[] {new Provider(number, lastName, "doctor", "F", "", firstName), null});
    }

    @ParameterizedTest
    @CsvSource({",Clinic", "Clinic,Clinic", "User,User", "Other,Clinic"})
    void shouldUseTheTemplatesOfTheClinic_unlessTheUserHasChosenTheirOwn(String stored, String used) throws Exception {
        if (stored != null) {
            UserProperty property = new UserProperty();
            property.setValue(stored);
            when(properties.getProp("999998", UserProperty.DOCUMENT_DESCRIPTION_TEMPLATE)).thenReturn(property);
        }

        assertThat(assemble("Fax", 1, 1, "Normal").templateType()).isEqualTo(used);
    }
}
