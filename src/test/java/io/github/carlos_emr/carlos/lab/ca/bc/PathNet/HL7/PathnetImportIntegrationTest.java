/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.*;
import io.github.carlos_emr.carlos.billing.CA.BC.model.*;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.PathnetLabTest;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7.V2_3.OBR;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7.V2_3.OBX;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7.V2_3.ORC;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7.V2_3.PID;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7.V2_3.PIDContainer;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import static org.assertj.core.api.Assertions.assertThat;

/** Parse and persist real synthetic HL7, then follow the same joins as the inbox and chart. */
@Tag("integration")
@Tag("lab")
class PathnetImportIntegrationTest extends CarlosTestBase {
    @Autowired private Hl7MessageDao hl7Messages;
    @Autowired private Hl7MshDao hl7Mshs;
    @Autowired private Hl7PidDao pids;
    @Autowired private Hl7OrcDao hl7Orcs;
    @Autowired private Hl7ObrDao obrs;
    @Autowired private Hl7ObxDao obxs;
    @Autowired private Hl7LinkDao links;
    @Autowired private DemographicDao demographics;
    @Autowired private PatientLabRoutingDao routing;
    @Autowired private ProviderLabRoutingDao providerRouting;
    @Autowired private ProviderDao providers;
    @Autowired private MrpRoutingService mrpRouting;
    @Autowired private org.springframework.transaction.PlatformTransactionManager transactionManager;
    @PersistenceContext private EntityManager em;
    private Object previousPatientRoutingDao;

    @BeforeEach
    void bindCommonLabResultDataDao() {
        // The routing lock has no entity, so the generated schema lacks it. Created before a test
        // writes anything, because H2 commits at a table creation.
        em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate();
        // Production caches this DAO when the class loads. A unit test in the
        // same Surefire fork can initialize it under a mocked Spring context.
        previousPatientRoutingDao = ReflectionTestUtils.getField(CommonLabResultData.class, "patientLabRoutingDao");
        ReflectionTestUtils.setField(CommonLabResultData.class, "patientLabRoutingDao", routing);
    }

    @AfterEach
    void restoreCommonLabResultDataDao() {
        ReflectionTestUtils.setField(CommonLabResultData.class, "patientLabRoutingDao", previousPatientRoutingDao);
    }

    private Demographic patient(String phn, String status) {
        Demographic demo = new Demographic();
        demo.setFirstName("FAKE-PATHNET");
        demo.setLastName("FAKE-5052");
        demo.setHin(phn);
        demo.setHcType("BC");
        demo.setPatientStatus(status);
        demo.setYearOfBirth("1980");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("15");
        demo.setSex("M");
        demographics.save(demo);
        hibernateTemplate.flush();
        return demo;
    }

    private Hl7Pid upload(String phn, String dob) throws Exception {
        return upload(phn, dob, "FAKE5052");
    }

    private Hl7Pid upload(String phn, String dob, String filler) throws Exception {
        return upload(phn, dob, filler, "", "");
    }

    private Hl7Pid upload(String phn, String dob, String filler, String orderedBy, String copiedTo) throws Exception {
        String[] obr = new String[29];
        java.util.Arrays.fill(obr, "");
        obr[0] = "OBR"; obr[1] = "1"; obr[3] = filler; obr[4] = "GLU^Glucose";
        for (int field : new int[]{6, 7, 14, 22}) obr[field] = "20261023090000";
        obr[24] = "CH"; obr[25] = "F"; obr[16] = orderedBy; obr[28] = copiedTo;
        Message message = new Message("now", hl7Messages, hl7Mshs, pids, hl7Orcs, obrs, obxs, links,
                routing, providerRouting, providers, demographics, mrpRouting, transactionManager);
        message.Parse("MSH|^~\\&|FAKE|PATHNET|CARLOS|TEST|20261023090000||ORU^R01|FAKE5052|P|2.3\n"
                + "PID|1|" + phn + "|||O'BRIEN^NAME||" + dob + "|F\n"
                + "NTE|1|L|First patient comment. O'Brien \\F\\. \n"
                + "NTE|2|L|Second patient comment.\n"
                + "ORC|RE||" + filler + "\n"
                + String.join("|", obr) + "\n"
                + "OBX|1|NM|GLU^Glucose||5.2|mmol/L|3.6-6.0|N|||F\n");
        message.ToDatabase();
        em.flush();
        return em.createQuery("FROM Hl7Pid p WHERE p.externalId = :phn ORDER BY p.id DESC", Hl7Pid.class)
                .setParameter("phn", phn).setMaxResults(1).getSingleResult();
    }

    @ParameterizedTest
    @ValueSource(strings = {"19800115", "1980011512", "198001151230", "19800115123000", "19800115123000.1234-0800"})
    void shouldStoreConnectedSegmentsAndBothPatientLinks_whenPhnAndDateMatch(String birthDate) throws Exception {
        Demographic demo = patient("5052000001", "AC");
        Hl7Pid pid;
        try (LogCapture log = LogCapture.forLogger(Message.class)) {
            pid = upload("5052000001", birthDate);
            assertThat(log.messages()).contains("Parsing 7 lines")
                    .allSatisfy(message -> assertThat(message).doesNotContain("5052000001", "patient comment", "Glucose"));
        }
        assertThat(pid.getPatientName()).isEqualTo("O'BRIEN^NAME");
        Hl7Msh header = em.createQuery("FROM Hl7Msh m WHERE m.messageId = :message", Hl7Msh.class)
                .setParameter("message", pid.getMessageId()).getSingleResult();
        assertThat(header.getEncoding()).isEqualTo("^~\\&");
        assertThat(header.getSeperator()).isEqualTo("|");
        assertThat(pid.getNote()).containsSubsequence("First patient comment. O'Brien \\F\\.", "Second patient comment.");
        assertThat(pid.getMessageId()).isPositive();
        assertThat(pid.getDateOfBirth()).hasYear(1980).hasMonth(1).hasDayOfMonth(15);
        Hl7Obr obr = obrs.findByPid(pid.getId()).get(0);
        assertThat(obxs.findByObrId(obr.getId())).singleElement()
                .satisfies(obx -> assertThat(obx.getObservationResults()).isEqualTo("5.2"));
        assertThat(em.createQuery("FROM Hl7Orc o WHERE o.pidId = :pid", Hl7Orc.class)
                .setParameter("pid", pid.getId()).getResultList()).hasSize(1);
        assertThat(links.find(pid.getId()).getDemographicNo()).isEqualTo(demo.getDemographicNo());
        assertThat(links.find(pid.getId()).getStatus()).isEqualTo("N");
        assertThat(links.findLabs()).noneSatisfy(row -> assertThat(((Hl7Pid) row[0]).getId()).isEqualTo(pid.getId()));
        assertThat(routing.findByLabNoAndLabType(pid.getMessageId(), "BCP")).singleElement()
                .satisfies(route -> assertThat(route.getDemographicNo()).isEqualTo(demo.getDemographicNo()));
    }

    @Test
    void shouldLogOnlySegmentLength_whenALabParserCannotRecognizeTheSegment() {
        String marker = "SYNTHETIC-PATIENT-MARKER";
        String segment = "ZZZ|1|" + marker;
        for (Node parser : List.of(new PID(), new PIDContainer(), new ORC(), new OBR(), new OBX())) {
            try (LogCapture log = LogCapture.forLogger(parser.getClass())) {
                assertThat(parser.Parse(segment)).isNull();
                assertThat(log.messages()).as(parser.getClass().getSimpleName())
                        .contains("Unrecognized HL7 segment (" + segment.length() + " characters)")
                        .allSatisfy(message -> assertThat(message).doesNotContain(marker));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"19810115", "19800230", "1980", "garbage", "19800115junk", "19800115999999"})
    void shouldStoreVisibleUnmatchedLab_whenSuppliedBirthDateDoesNotMatch(String dob) throws Exception {
        patient("5052000002", "AC");
        Hl7Pid pid = upload("5052000002", dob);
        assertThat(links.find(pid.getId()).getDemographicNo()).isZero();
        assertThat(links.find(pid.getId()).getStatus()).isEqualTo("P");
        assertThat(links.findLabs()).anySatisfy(row -> assertThat(((Hl7Pid) row[0]).getId()).isEqualTo(pid.getId()));
    }

    @Test
    void shouldRelinkOnlyExactAccessionVersions_whenAnotherAccessionContainsTheSameDigits() throws Exception {
        Demographic demo = patient("5052000013", "AC");
        Hl7Pid selected = upload("5052999901", "19800115", "123-01-01");
        Hl7Pid version = upload("5052999901", "19800115", "123-01-02");
        Hl7Pid unrelated = upload("5052999902", "19800115", "9123-01-01");
        links.find(version.getId()).setStatus("S");
        em.flush();
        String chain = new CommonLabResultData()
                .getMatchingLabsForMutation(Integer.toString(selected.getMessageId()), "BCP");
        assertThat(chain.split(",")).containsExactly(Integer.toString(selected.getMessageId()), Integer.toString(version.getMessageId()));
        assertThat(CommonLabResultData.updatePatientLabRouting(
                java.util.Arrays.stream(chain.split(",")).map(Integer::valueOf).toList(), demo.getDemographicNo().toString(), "BCP")).isTrue();
        em.flush();
        assertThat(links.find(selected.getId()).getDemographicNo()).isEqualTo(demo.getDemographicNo());
        assertThat(links.find(version.getId()).getDemographicNo()).isEqualTo(demo.getDemographicNo());
        assertThat(links.find(version.getId()).getStatus()).isEqualTo("S");
        assertThat(links.find(unrelated.getId()).getDemographicNo()).isZero();
        assertThat(routing.findByLabNoAndLabType(unrelated.getMessageId(), "BCP")).singleElement()
                .satisfies(route -> assertThat(route.getDemographicNo()).isZero());
    }

    private void provider(String providerNo, String lastName, String ministryNo, String status) {
        Provider provider = new Provider(providerNo, lastName, "doctor", "F", "01", "FAKE-PATHNET");
        provider.setOhipNo(ministryNo);
        provider.setStatus(status);
        providers.saveProvider(provider);
        hibernateTemplate.flush();
    }

    private List<String> recipients(Hl7Pid pid) {
        em.flush();
        return providerRouting.findAllLabRoutingByIdandType(pid.getMessageId(), "BCP").stream()
                .map(ProviderLabRoutingModel::getProviderNo).toList();
    }

    @Test
    void shouldStoreUnclaimedLab_whenOrderingProviderIsNotInCarlos() throws Exception {
        assertThat(recipients(upload("5052999904", "19800115", "FAKE5052", "77123^FAKE OUTSIDE", "")))
                .containsExactly("0");
    }

    @Test
    void shouldRouteToKnownProvider_whenCopiedToProviderIsNotInCarlos() throws Exception {
        provider("fp5051", "FAKE-ONE", "76501", "1");
        assertThat(recipients(upload("5052999905", "19800115", "FAKE5052", "76501^FAKE ONE", "77123^FAKE OUTSIDE")))
                .containsExactly("fp5051");
    }

    @Test
    void shouldRouteToCurrentAccount_whenRetiredAccountSharesTheMinistryNumber() throws Exception {
        provider("fp5052", "FAKE-AAA", "76502", "0");
        provider("fp5053", "FAKE-ZZZ", "76502", "1");
        assertThat(recipients(upload("5052999906", "19800115", "FAKE5052", "76502^FAKE", "")))
                .containsExactly("fp5053");
    }

    @ParameterizedTest
    @CsvSource({"FAKE5052,FAKE5052", "FAKE5052-1-1,FAKE5052", "'',''"})
    void shouldFillTheLabPage_whenReportIsOpened(String filler, String accession) throws Exception {
        upload("5052999907", "19700301", "OTHER-1-1");
        Hl7Pid pid = upload("5052999908", "19800115", filler, "76501^FAKE^ONE", "76502^FAKE^TWO");

        PathnetLabTest lab = new PathnetLabTest();
        lab.populateLab(Integer.toString(pid.getMessageId()));

        assertThat(lab.isReportFound()).isTrue();
        assertThat(lab.pName).isEqualTo("O'BRIEN NAME");
        assertThat(lab.pHealthNum).isEqualTo("5052999908");
        assertThat(lab.pDOB).isEqualTo("1980-01-15");
        assertThat(lab.getAge()).isEqualTo(UtilDateUtilities.calcAge(java.sql.Date.valueOf("1980-01-15")));
        assertThat(lab.patientLocation).isEqualTo("PATHNET");
        assertThat(lab.accessionNum).isEqualTo(accession);
        assertThat(lab.status).isEqualTo("F");
        assertThat(lab.docNum).isEqualTo("76501");
        assertThat(lab.docName).isEqualTo("FAKE ONE");
        assertThat(lab.ccedDocs).isEqualTo("FAKE TWO");
        assertThat(lab.getResults(lab.pid)).singleElement().satisfies(group -> {
            assertThat(group.groupName).isEqualTo("CH");
            assertThat(group.getLabResults()).singleElement().satisfies(result -> {
                assertThat(result.testName).isEqualTo("Glucose");
                assertThat(result.result).isEqualTo("5.2");
            });
        });
        assertThat(lab.isLoadFailed()).isFalse();
    }

    @Test
    void shouldShowReportAsPartial_whenOnlySomeOrdersAreFinal() throws Exception {
        Hl7Pid pid = upload("5052999909", "19800115");
        Hl7Obr pending = obrs.findByPid(pid.getId()).get(0);
        pending.setResultStatus("P");
        em.flush();
        em.clear();
        Hl7Obr last = obrs.findByPid(pid.getId()).get(0);
        em.detach(last);
        last.setId(null);
        last.setResultStatus("F");
        obrs.persist(last);
        em.flush();

        PathnetLabTest lab = new PathnetLabTest();
        lab.populateLab(Integer.toString(pid.getMessageId()));

        assertThat(lab.status).isEqualTo("P");
    }

    @Test
    void shouldSayReportWasNotFound_whenLabHasNoPatientRecord() {
        PathnetLabTest lab = new PathnetLabTest();
        lab.populateLab("505299");

        assertThat(lab.isReportFound()).isFalse();
        assertThat(lab.getResults(lab.pid)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE5052", "FAKE-5052", ""})
    void shouldResolveSelectedReport_whenFillerHasNoLegacyVersionSuffix(String filler) throws Exception {
        Hl7Pid pid = upload("5052999903", "19800115", filler);
        assertThat(new CommonLabResultData()
                .getMatchingLabsForMutation(Integer.toString(pid.getMessageId()), "BCP"))
                .isEqualTo(Integer.toString(pid.getMessageId()));
    }

    @Test
    void shouldMatchUniquePhnAndDobCombination_whenOnlyOneSharedPhnPatientHasMatchingDob() throws Exception {
        Demographic matching = patient("5052000012", "AC");
        Demographic other = patient("5052000012", "AC");
        other.setYearOfBirth("1981");
        demographics.save(other);
        hibernateTemplate.flush();
        Hl7Pid pid = upload("5052000012", "19800115");
        assertThat(links.find(pid.getId()).getDemographicNo()).isEqualTo(matching.getDemographicNo());
        assertThat(links.find(pid.getId()).getStatus()).isEqualTo("N");
    }

    @Test
    void shouldMatchUniquePhn_whenBirthDateIsAbsent() throws Exception {
        Demographic demo = patient("5052000003", "AC");
        Hl7Pid pid = upload("5052000003", "");
        assertThat(links.find(pid.getId()).getDemographicNo()).isEqualTo(demo.getDemographicNo());
    }

    @Test
    void shouldLeaveUnmatched_whenPhnIsAmbiguous() throws Exception {
        patient("5052000004", "AC");
        patient("5052000004", "AC");
        Hl7Pid pid = upload("5052000004", "19800115");
        assertThat(links.find(pid.getId()).getDemographicNo()).isZero();
    }

    @Test
    void shouldLeaveUnmatched_whenPhnMissingOrOnlyInactivePatientExists() throws Exception {
        patient("5052000005", "IN");
        assertThat(links.find(upload("5052000005", "19800115").getId()).getDemographicNo()).isZero();
        assertThat(links.find(upload("", "19800115").getId()).getDemographicNo()).isZero();
    }

    @Test
    void shouldListLabWithoutLinkOrOrder_whenLegacyRowsHaveNoLink() {
        Hl7Pid pid = new Hl7Pid();
        pid.setPatientName("FAKE-5052^UNLINKED");
        pids.persist(pid);
        em.flush();
        assertThat(links.findLabs()).anySatisfy(row -> {
            assertThat(((Hl7Pid) row[0]).getId()).isEqualTo(pid.getId());
            assertThat(row[1]).isNull();
            assertThat(row[2]).isNull();
            assertThat(row[3]).isNull();
        });
    }

    @Test
    void shouldTreatWildcardPhnAsLiteral_whenLookingUpPatients() {
        patient("5052000006", "AC");
        assertThat(demographics.findActiveByExactHin("5052%")).isEmpty();
        assertThat(demographics.findActiveByExactHin(" ")).isEmpty();
    }
    @Test
    void shouldSynchronizeLegacyLink_whenInboxMatchesPatient() throws Exception {
        Demographic demo = patient("5052000007", "AC");
        Hl7Pid pid = upload("5052999999", "19800115");
        assertThat(links.find(pid.getId()).getDemographicNo()).isZero();
        assertThat(CommonLabResultData.updatePatientLabRouting(
                java.util.List.of(pid.getMessageId()), demo.getDemographicNo().toString(), "BCP")).isTrue();
        em.flush();
        assertThat(links.find(pid.getId()).getDemographicNo()).isEqualTo(demo.getDemographicNo());
        assertThat(links.find(pid.getId()).getStatus()).isEqualTo("N");
    }

    @Test
    void shouldSearchPickerByName_whenLegacyDisplayColumnsAreUsed() {
        Demographic demo = patient("5052000008", "AC");
        assertThat(demographics.findByField("LastName", "FAKE-5052%", "LastName", 0))
                .extracting(Demographic::getDemographicNo).contains(demo.getDemographicNo());
    }

    @Test
    void shouldSearchPickerByPatientNumber_whenNumberIsSelected() {
        Demographic demo = patient("5052000009", "AC");
        assertThat(demographics.findByField("DemographicNo", demo.getDemographicNo(), "DemographicNo", 0))
                .extracting(Demographic::getDemographicNo).containsExactly(demo.getDemographicNo());
    }

    @Test
    void shouldRenderInitialPicker_whenSearchIsEmpty() {
        patient("5052000010", "AC");
        assertThat(demographics.findByField(null, "", "LastName", 0)).isNotEmpty();
    }

    @Test
    void shouldUseSafeDefaultPickerColumns_whenColumnInputIsInvalid() {
        Demographic demo = patient("5052000011", "AC");
        assertThat(demographics.findByField("invalid", "FAKE-5052%", "invalid", 0))
                .extracting(Demographic::getDemographicNo).contains(demo.getDemographicNo());
    }

}
