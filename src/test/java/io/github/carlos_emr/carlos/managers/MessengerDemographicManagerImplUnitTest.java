/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.managers;
import org.mockito.Mockito;
import java.util.Collections;
import io.github.carlos_emr.carlos.commn.dao.MsgDemoMapDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.MsgDemoMap;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the privilege checks of {@link MessengerDemographicManagerImpl}, which links
 * patients to Messenger messages.
 *
 * <p>Every test starts from a user who holds no privilege at all and grants only what the case
 * needs, so a check that is dropped, or that asks for the wrong access level, shows up as a
 * test that fails rather than as a user who can reach a chart through a message. Each refusal
 * is also checked to happen before any patient is fetched or any link is saved.</p>
 *
 * <p>The patient numbers and names below are made up.</p>
 *
 * @since 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MessengerDemographicManagerImpl privilege checks")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("messenger")
@Tag("security")
class MessengerDemographicManagerImplUnitTest extends CarlosUnitTestBase {

    private static final int MESSAGE_ID = 42;
    private static final int READABLE_PATIENT = 101;
    private static final int UNREADABLE_PATIENT = 202;

    private static final String MESSAGE_REFUSAL = "missing required sec object (_msg)";
    private static final String PATIENT_REFUSAL = "missing required sec object (_demographic)";

    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private DemographicManager demographicManager;
    @Mock
    private MsgDemoMapDao msgDemoMapDao;
    @Mock
    private LoggedInInfo loggedInInfo;

    private MessengerDemographicManagerImpl manager;

    @BeforeEach
    void setUp() {
        manager = new MessengerDemographicManagerImpl();
        injectDependency(manager, "securityInfoManager", securityInfoManager);
        injectDependency(manager, "demographicManager", demographicManager);
        injectDependency(manager, "msgDemoMapDao", msgDemoMapDao);
        // A mock answers false to every hasPrivilege call, so nothing is allowed until a test grants it.
    }

    /** Grants the message-wide read check, which the manager asks with no patient number. */
    private void allowMessageRead() {
        lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "r", (String) null)).thenReturn(true);
    }

    /** Grants the read of the chart of one patient. */
    private void allowPatientRead(int demographicNo) {
        lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", demographicNo))
                .thenReturn(true);
    }

    private static MsgDemoMap link(int demographicNo) {
        MsgDemoMap map = new MsgDemoMap();
        map.setMessageID(MESSAGE_ID);
        map.setDemographic_no(demographicNo);
        return map;
    }

    /** A patient with a birth date, since an age is only produced from one. */
    private static Demographic patientBornIn2000(int demographicNo, String lastName, String firstName) {
        Demographic demographic = patient(demographicNo, lastName, firstName);
        demographic.setYearOfBirth("2000");
        demographic.setMonthOfBirth("01");
        demographic.setDateOfBirth("01");
        return demographic;
    }

    private static Demographic patient(int demographicNo, String lastName, String firstName) {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(demographicNo);
        demographic.setLastName(lastName);
        demographic.setFirstName(firstName);
        return demographic;
    }

    @Nested
    @DisplayName("reading what is attached to a message")
    class ReadingAttachments {

        @Test
        @DisplayName("should refuse the list of links when the message read is not allowed")
        void shouldRefuseTheList_whenMessageReadIsNotAllowed() {
            assertThatThrownBy(() -> manager.getAttachedDemographicList(loggedInInfo, MESSAGE_ID))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(MESSAGE_REFUSAL);

            verifyNoInteractions(msgDemoMapDao, demographicManager);
        }

        @Test
        @DisplayName("should return the links of a message when the message read is allowed")
        void shouldReturnTheLinks_whenMessageReadIsAllowed() {
            allowMessageRead();
            List<MsgDemoMap> links = List.of(link(READABLE_PATIENT));
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID)).thenReturn(links);

            assertThat(manager.getAttachedDemographicList(loggedInInfo, MESSAGE_ID)).isSameAs(links);
        }

        @Test
        @DisplayName("should refuse the patients of a message when the message read is not allowed")
        void shouldRefuseThePatients_whenMessageReadIsNotAllowed() {
            assertThatThrownBy(() -> manager.getAttachedDemographics(loggedInInfo, MESSAGE_ID))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(MESSAGE_REFUSAL);

            verifyNoInteractions(msgDemoMapDao, demographicManager);
        }

        @Test
        @DisplayName("should return every attached patient when each chart may be read")
        void shouldReturnEveryPatient_whenEachChartMayBeRead() {
            allowMessageRead();
            allowPatientRead(READABLE_PATIENT);
            allowPatientRead(UNREADABLE_PATIENT);
            Demographic first = patient(READABLE_PATIENT, "Testperson", "Alpha");
            Demographic second = patient(UNREADABLE_PATIENT, "Testperson", "Bravo");
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID))
                    .thenReturn(List.of(link(READABLE_PATIENT), link(UNREADABLE_PATIENT)));
            when(demographicManager.getDemographic(loggedInInfo, READABLE_PATIENT)).thenReturn(first);
            when(demographicManager.getDemographic(loggedInInfo, UNREADABLE_PATIENT)).thenReturn(second);

            assertThat(manager.getAttachedDemographics(loggedInInfo, MESSAGE_ID))
                    .containsExactlyInAnyOrder(first, second);
        }

        @Test
        @DisplayName("should refuse the whole call and never fetch a patient whose chart may not be read")
        void shouldRefuseTheWholeCall_whenOneChartMayNotBeRead() {
            allowMessageRead();
            allowPatientRead(READABLE_PATIENT);
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID))
                    .thenReturn(List.of(link(READABLE_PATIENT), link(UNREADABLE_PATIENT)));
            lenient().when(demographicManager.getDemographic(loggedInInfo, READABLE_PATIENT))
                    .thenReturn(patient(READABLE_PATIENT, "Testperson", "Alpha"));

            assertThatThrownBy(() -> manager.getAttachedDemographics(loggedInInfo, MESSAGE_ID))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(PATIENT_REFUSAL);

            verify(demographicManager, never()).getDemographic(any(LoggedInInfo.class), eq(UNREADABLE_PATIENT));
        }

        @Test
        @DisplayName("should ask for the chart read of each patient by that patient's number")
        void shouldAskForTheChartRead_byPatientNumber() {
            allowMessageRead();
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID)).thenReturn(List.of(link(UNREADABLE_PATIENT)));

            assertThatThrownBy(() -> manager.getAttachedDemographics(loggedInInfo, MESSAGE_ID))
                    .isInstanceOf(SecurityException.class);

            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_demographic", "r", UNREADABLE_PATIENT);
        }

        @Test
        @DisplayName("should return no patients for a message that has no links")
        void shouldReturnNoPatients_forAMessageWithNoLinks() {
            allowMessageRead();
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID)).thenReturn(List.of());

            assertThat(manager.getAttachedDemographics(loggedInInfo, MESSAGE_ID)).isEmpty();
            verifyNoInteractions(demographicManager);
        }

        @Test
        @DisplayName("should return no patients when the DAO has no list of links for the message")
        void shouldReturnNoPatients_whenTheDaoHasNoListOfLinks() {
            allowMessageRead();
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID)).thenReturn(null);

            assertThat(manager.getAttachedDemographics(loggedInInfo, MESSAGE_ID)).isEmpty();
            verifyNoInteractions(demographicManager);
        }

        @Test
        @DisplayName("should refuse the names and ages when the message read is not allowed")
        void shouldRefuseTheNamesAndAges_whenMessageReadIsNotAllowed() {
            assertThatThrownBy(() -> manager.getAttachedDemographicNamesAndAges(loggedInInfo, MESSAGE_ID))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(MESSAGE_REFUSAL);

            verifyNoInteractions(msgDemoMapDao, demographicManager);
        }

        @Test
        @DisplayName("should refuse the names and ages when a chart may not be read")
        void shouldRefuseTheNamesAndAges_whenAChartMayNotBeRead() {
            allowMessageRead();
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID)).thenReturn(List.of(link(UNREADABLE_PATIENT)));

            assertThatThrownBy(() -> manager.getAttachedDemographicNamesAndAges(loggedInInfo, MESSAGE_ID))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(PATIENT_REFUSAL);

            verify(demographicManager, never()).getDemographic(any(LoggedInInfo.class), anyInt());
        }

        @Test
        @DisplayName("should give the name and age of the one attached patient when the chart may be read")
        void shouldGiveTheNameAndAge_forOneAttachedPatient() {
            allowMessageRead();
            allowPatientRead(READABLE_PATIENT);
            Demographic only = patientBornIn2000(READABLE_PATIENT, "Testperson", "Alpha");
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID)).thenReturn(List.of(link(READABLE_PATIENT)));
            when(demographicManager.getDemographic(loggedInInfo, READABLE_PATIENT)).thenReturn(only);

            // The age is read from the same patient, so the check does not depend on today's date.
            assertThat(manager.getAttachedDemographicNamesAndAges(loggedInInfo, MESSAGE_ID))
                    .isEqualTo("Testperson, Alpha " + only.getAge() + " years");
        }

        @Test
        @DisplayName("should give the name and age of every attached patient when each chart may be read")
        void shouldGiveTheNameAndAge_forEveryAttachedPatient() {
            allowMessageRead();
            allowPatientRead(READABLE_PATIENT);
            allowPatientRead(UNREADABLE_PATIENT);
            Demographic first = patientBornIn2000(READABLE_PATIENT, "Testperson", "Alpha");
            Demographic second = patientBornIn2000(UNREADABLE_PATIENT, "Testperson", "Bravo");
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID))
                    .thenReturn(List.of(link(READABLE_PATIENT), link(UNREADABLE_PATIENT)));
            when(demographicManager.getDemographic(loggedInInfo, READABLE_PATIENT)).thenReturn(first);
            when(demographicManager.getDemographic(loggedInInfo, UNREADABLE_PATIENT)).thenReturn(second);

            // Only the text of each entry is pinned, not how the entries are joined or in what order.
            assertThat(manager.getAttachedDemographicNamesAndAges(loggedInInfo, MESSAGE_ID))
                    .contains("Testperson, Alpha " + first.getAge() + " years")
                    .contains("Testperson, Bravo " + second.getAge() + " years");
        }

        @Test
        @DisplayName("should return an empty entry when the patient manager has no patient for a link")
        void shouldReturnAnEmptyEntry_whenThePatientManagerFindsNoPatient() {
            allowMessageRead();
            allowPatientRead(READABLE_PATIENT);
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID)).thenReturn(List.of(link(READABLE_PATIENT)));
            when(demographicManager.getDemographic(loggedInInfo, READABLE_PATIENT)).thenReturn(null);

            // KNOWN DEFECT, pinned so that a fix changes this test on purpose: a link whose patient is missing
            // comes back as one null entry, not as no entry, and the names-and-ages and name-map methods then
            // fail with a NullPointerException. One link only, since several missing patients collapse into the
            // one null of the set.
            assertThat(manager.getAttachedDemographics(loggedInInfo, MESSAGE_ID)).hasSize(1).containsOnlyNulls();
        }

        @Test
        @DisplayName("should refuse the name map when the message read is not allowed")
        void shouldRefuseTheNameMap_whenMessageReadIsNotAllowed() {
            assertThatThrownBy(() -> manager.getAttachedDemographicNameMap(loggedInInfo, MESSAGE_ID))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(MESSAGE_REFUSAL);

            verifyNoInteractions(msgDemoMapDao, demographicManager);
        }

        @Test
        @DisplayName("should refuse the name map when a chart may not be read")
        void shouldRefuseTheNameMap_whenAChartMayNotBeRead() {
            allowMessageRead();
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID)).thenReturn(List.of(link(UNREADABLE_PATIENT)));

            assertThatThrownBy(() -> manager.getAttachedDemographicNameMap(loggedInInfo, MESSAGE_ID))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(PATIENT_REFUSAL);

            verify(demographicManager, never()).getDemographic(any(LoggedInInfo.class), anyInt());
        }

        @Test
        @DisplayName("should key the name map by patient number when every chart may be read")
        void shouldKeyTheNameMap_byPatientNumber() {
            allowMessageRead();
            allowPatientRead(READABLE_PATIENT);
            when(msgDemoMapDao.findByMessageId(MESSAGE_ID)).thenReturn(List.of(link(READABLE_PATIENT)));
            when(demographicManager.getDemographic(loggedInInfo, READABLE_PATIENT))
                    .thenReturn(patient(READABLE_PATIENT, "Testperson", "Alpha"));

            Map<Integer, String> names = manager.getAttachedDemographicNameMap(loggedInInfo, MESSAGE_ID);

            assertThat(names).containsOnlyKeys(READABLE_PATIENT);
            assertThat(names.get(READABLE_PATIENT)).isEqualTo("Testperson, Alpha");
        }

        @Test
        @DisplayName("should return single patient info without trailing separator")
        void shouldReturnSinglePatientInfo_withoutTrailingSeparator() {
            Demographic patient = new Demographic();
            patient.setLastName("Doe");
            patient.setFirstName("John");
            patient.setAge(30);
            LoggedInInfo loggedInInfo = new LoggedInInfo();
            int messageId = 1;


            Mockito.doReturn(List.of(patient))
                .when(manager).getAttachedDemographics(loggedInInfo, messageId);

            String result = manager.getAttachedDemographicNamesAndAges(loggedInInfo, messageId);
            assertThat(result).isEqualTo("Doe, John 30 years");
        }

        @Test
        @DisplayName("should return multiple patients separated by semicolon without trailing separator")
        void shouldReturnMultiplePatients_withoutTrailingSeparator() {
            // Given
            Demographic patient1 = Mockito.mock(Demographic.class);
            Mockito.when(patient1.getLastName()).thenReturn("Doe");
            Mockito.when(patient1.getFirstName()).thenReturn("John");
            Mockito.when(patient1.getAge()).thenReturn(30);

            Demographic patient2 = Mockito.mock(Demographic.class);
            Mockito.when(patient2.getLastName()).thenReturn("Smith");
            Mockito.when(patient2.getFirstName()).thenReturn("Jane");
            Mockito.when(patient2.getAge()).thenReturn(25);

            LoggedInInfo loggedInInfo = new LoggedInInfo();
            int messageId = 1;

            Mockito.doReturn(List.of(patient1, patient2))
                .when(manager).getAttachedDemographics(loggedInInfo, messageId);

            // When
            String result = manager.getAttachedDemographicNamesAndAges(loggedInInfo, messageId);

            // Then
            assertThat(result).isEqualTo("Doe, John 30 years; Smith, Jane 25 years");
        }

        @Test
        @DisplayName("should return empty string when no patients are attached")
        void shouldReturnEmptyString_whenNoPatients() {
            // Given
            LoggedInInfo loggedInInfo = new LoggedInInfo();
            int messageId = 1;
            Mockito.doReturn(Collections.emptyList())
                .when(manager).getAttachedDemographics(loggedInInfo, messageId);

            // When
            String result = manager.getAttachedDemographicNamesAndAges(loggedInInfo, messageId);

            // Then
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("attaching a patient to a message")
    class Attaching {

        /** The real DAO sets the generated key when it saves; the mock does the same. */
        private void assignKeyOnPersist(long id) {
            // Lenient: a refusal that saves nothing at all must not fail the test as an unused stub.
            lenient().doAnswer(invocation -> {
                invocation.<MsgDemoMap>getArgument(0).setId(id);
                return null;
            }).when(msgDemoMapDao).persist(any(MsgDemoMap.class));
        }

        @Test
        @DisplayName("should refuse to attach a patient when nothing is allowed")
        void shouldRefuseToAttach_whenNothingIsAllowed() {
            assertThatThrownBy(() -> manager.attachDemographicToMessage(loggedInInfo, MESSAGE_ID, READABLE_PATIENT))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(MESSAGE_REFUSAL);

            verifyNoInteractions(msgDemoMapDao);
        }

        @Test
        @DisplayName("should refuse to attach a patient when the user can only read messages")
        void shouldRefuseToAttach_whenTheUserCanOnlyRead() {
            allowMessageRead();
            allowPatientRead(READABLE_PATIENT);
            lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "r", READABLE_PATIENT))
                    .thenReturn(true);

            assertThatThrownBy(() -> manager.attachDemographicToMessage(loggedInInfo, MESSAGE_ID, READABLE_PATIENT))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(MESSAGE_REFUSAL);

            verifyNoInteractions(msgDemoMapDao);
        }

        @Test
        @DisplayName("should save the link and return its key when the message write is allowed")
        void shouldSaveTheLink_whenTheMessageWriteIsAllowed() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", READABLE_PATIENT)).thenReturn(true);
            assignKeyOnPersist(900L);

            Long key = manager.attachDemographicToMessage(loggedInInfo, MESSAGE_ID, READABLE_PATIENT);

            assertThat(key).isEqualTo(900L);
            ArgumentCaptor<MsgDemoMap> saved = ArgumentCaptor.forClass(MsgDemoMap.class);
            verify(msgDemoMapDao).persist(saved.capture());
            assertThat(saved.getValue().getMessageID()).isEqualTo(MESSAGE_ID);
            assertThat(saved.getValue().getDemographic_no()).isEqualTo(READABLE_PATIENT);
        }

        @Test
        @DisplayName("should ask for the message write by the number of the patient being attached")
        void shouldAskForTheWrite_byPatientNumber() {
            lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", READABLE_PATIENT)).thenReturn(true);

            assertThatThrownBy(() -> manager.attachDemographicToMessage(loggedInInfo, MESSAGE_ID, UNREADABLE_PATIENT))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(MESSAGE_REFUSAL);

            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_msg", "w", UNREADABLE_PATIENT);
            verifyNoInteractions(msgDemoMapDao);
        }

        @Test
        @DisplayName("should never save a link for a patient in a list whom the user may not attach")
        void shouldNeverSaveTheLink_forAPatientInAListWhoMayNotBeAttached() {
            lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", READABLE_PATIENT)).thenReturn(true);
            assignKeyOnPersist(901L);

            assertThatThrownBy(() -> manager.attachDemographicToMessage(
                    loggedInInfo, MESSAGE_ID, new Integer[]{READABLE_PATIENT, UNREADABLE_PATIENT}))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(MESSAGE_REFUSAL);

            // Today the patients before the refused one are already saved, because the manager is not
            // transactional. That is not pinned here: only that the refused patient is never saved.
            ArgumentCaptor<MsgDemoMap> saved = ArgumentCaptor.forClass(MsgDemoMap.class);
            verify(msgDemoMapDao, atLeast(0)).persist(saved.capture());
            assertThat(saved.getAllValues()).extracting(MsgDemoMap::getDemographic_no)
                    .doesNotContain(UNREADABLE_PATIENT);
        }

        @Test
        @DisplayName("should return one key for each patient in a list when all may be attached")
        void shouldReturnOneKeyEach_whenAllMayBeAttached() {
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_msg"), eq("w"), anyInt())).thenReturn(true);
            long[] next = {500L};
            doAnswer(invocation -> {
                invocation.<MsgDemoMap>getArgument(0).setId(next[0]++);
                return null;
            }).when(msgDemoMapDao).persist(any(MsgDemoMap.class));

            Long[] keys = manager.attachDemographicToMessage(
                    loggedInInfo, MESSAGE_ID, new Integer[]{READABLE_PATIENT, UNREADABLE_PATIENT});

            assertThat(keys).containsExactly(500L, 501L);
        }
    }

    @Nested
    @DisplayName("finding the messages attached to a patient")
    class FindingByPatient {

        @Test
        @DisplayName("should refuse the messages of a patient when the message read is not allowed")
        void shouldRefuse_whenTheMessageReadIsNotAllowed() {
            assertThatThrownBy(() -> manager.getMessageMapByDemographicNo(loggedInInfo, READABLE_PATIENT))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(MESSAGE_REFUSAL);

            verifyNoInteractions(msgDemoMapDao);
        }

        @Test
        @DisplayName("should ask for the message read by the number of the patient asked about")
        void shouldAskForTheRead_byPatientNumber() {
            lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "r", READABLE_PATIENT)).thenReturn(true);

            assertThatThrownBy(() -> manager.getMessageMapByDemographicNo(loggedInInfo, UNREADABLE_PATIENT))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(MESSAGE_REFUSAL);

            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_msg", "r", UNREADABLE_PATIENT);
            verifyNoInteractions(msgDemoMapDao);
        }

        @Test
        @DisplayName("should return the links of a patient when the message read is allowed")
        void shouldReturnTheLinks_whenTheMessageReadIsAllowed() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "r", READABLE_PATIENT)).thenReturn(true);
            List<MsgDemoMap> links = List.of(link(READABLE_PATIENT));
            when(msgDemoMapDao.findByDemographicNo(READABLE_PATIENT)).thenReturn(links);

            assertThat(manager.getMessageMapByDemographicNo(loggedInInfo, READABLE_PATIENT)).isSameAs(links);
        }
    }
}
