/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.DefaultGenericHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pure black-box characterization tests for Track 1 Batch 2 external Tier A/B contracts.
 *
 * @since 2026-12-18
 */
@DisplayName("Track 1 Batch 2 Clean-Room Characterization")
@Tag("unit")
@Tag("cleanroom")
class Batch2CharacterizationTest {

    @Nested
    @DisplayName("Hl7TextMessageInfo Tier B entity contract")
    class Hl7TextMessageInfoContract {

        @Test
        void shouldPreserveEntityMappingAndPublicFields_whenPopulated() {
            assertThat(Hl7TextMessageInfo.class.isAnnotationPresent(Entity.class)).isTrue();
            Table table = Hl7TextMessageInfo.class.getAnnotation(Table.class);
            assertThat(table).isNotNull();
            assertThat(table.name()).isEqualTo("hl7TextMessageInfo");

            Hl7TextMessageInfo info = new Hl7TextMessageInfo();
            info.setId(42);
            info.message = "MSH|^~\\&|LAB";
            info.lab_no_A = 1001;
            info.lab_no_B = 1002;
            info.labDate_A = "2026-12-01";
            info.labDate_B = "2026-12-02";

            assertThat(info.getId()).isEqualTo(42);
            assertThat(info.getMessage()).isEqualTo("MSH|^~\\&|LAB");
            assertThat(info.getLab_no_A()).isEqualTo(1001);
            assertThat(info.getLab_no_B()).isEqualTo(1002);
            assertThat(info.getLabDate_A()).isEqualTo("2026-12-01");
            assertThat(info.getLabDate_B()).isEqualTo("2026-12-02");

            info.setMessage("UPDATED");
            info.setLab_no_A(2001);
            info.setLab_no_B(2002);
            info.setLabDate_A("2026-12-03");
            info.setLabDate_B("2026-12-04");

            assertThat(info.message).isEqualTo("UPDATED");
            assertThat(info.lab_no_A).isEqualTo(2001);
            assertThat(info.lab_no_B).isEqualTo(2002);
            assertThat(info.labDate_A).isEqualTo("2026-12-03");
            assertThat(info.labDate_B).isEqualTo("2026-12-04");
        }
    }

    @Nested
    @DisplayName("ProviderLabRoutingModel Tier B entity contract")
    class ProviderLabRoutingModelContract {

        @Test
        void shouldMapProviderLabRoutingTableAndNormalizeFields_whenSettersCalled() {
            assertThat(ProviderLabRoutingModel.class.isAnnotationPresent(Entity.class)).isTrue();
            Table table = ProviderLabRoutingModel.class.getAnnotation(Table.class);
            assertThat(table).isNotNull();
            assertThat(table.name()).isEqualTo("providerLabRouting");

            ProviderLabRoutingModel model = new ProviderLabRoutingModel();
            assertThat(model.getComment()).isEmpty();

            model.setProviderNo("  999998  ");
            model.setLabNo(55);
            model.setStatus("  N  ");
            model.setLabType("  HL7  ");
            model.setComment("  Reviewed with patient  ");
            model.setMrpDemographicNo(12345);
            Date now = new Date();
            model.setTimestamp(now);

            assertThat(model.getProviderNo()).isEqualTo("999998");
            assertThat(model.getLabNo()).isEqualTo(55);
            assertThat(model.getStatus()).isEqualTo("N");
            assertThat(model.getLabType()).isEqualTo("HL7");
            assertThat(model.getComment()).isEqualTo("  Reviewed with patient  ");
            assertThat(model.getMrpDemographicNo()).isEqualTo(12345);
            assertThat(model.getTimestamp()).isEqualTo(now);

            model.setProviderNo(null);
            model.setStatus("   ");
            model.setLabType("");
            model.setComment(null);

            assertThat(model.getProviderNo()).isEmpty();
            assertThat(model.getStatus()).isNull();
            assertThat(model.getLabType()).isNull();
            assertThat(model.getComment()).isEmpty();
        }

        @Test
        void shouldCopyAllFieldsIncludingMrpDemographicNo_whenCopyConstructorInvoked() {
            Date ts = new Date(1700000000000L);
            ProviderLabRoutingModel source = new ProviderLabRoutingModel("100", 77, "A", "Filed", ts, "DOC");
            source.setMrpDemographicNo(888);

            ProviderLabRoutingModel copy = new ProviderLabRoutingModel(source);

            assertThat(copy.getProviderNo()).isEqualTo("100");
            assertThat(copy.getLabNo()).isEqualTo(77);
            assertThat(copy.getStatus()).isEqualTo("A");
            assertThat(copy.getComment()).isEqualTo("Filed");
            assertThat(copy.getTimestamp()).isEqualTo(ts);
            assertThat(copy.getLabType()).isEqualTo("DOC");
            assertThat(copy.getMrpDemographicNo()).isEqualTo(888);
        }
    }

    @Nested
    @DisplayName("ProviderLabRoutingDao Tier B interface contract")
    class ProviderLabRoutingDaoContract {

        @Test
        void shouldExposeExactConstantsAndEnums_forExternalCallers() {
            assertThat(AbstractDao.class.isAssignableFrom(ProviderLabRoutingDao.class)).isTrue();
            assertThat(ProviderLabRoutingDao.PROVIDER_LINKING_RULES_LOCK).isEqualTo(Integer.MIN_VALUE);
            assertThat(ProviderLabRoutingDao.UNCLAIMED_PROVIDER).isEqualTo("0");
            assertThat(ProviderLabRoutingDao.LAB_TYPE.values())
                    .containsExactly(ProviderLabRoutingDao.LAB_TYPE.DOC, ProviderLabRoutingDao.LAB_TYPE.HL7);
            assertThat(ProviderLabRoutingDao.STATUS.values())
                    .containsExactly(
                            ProviderLabRoutingDao.STATUS.X,
                            ProviderLabRoutingDao.STATUS.N,
                            ProviderLabRoutingDao.STATUS.A,
                            ProviderLabRoutingDao.STATUS.D,
                            ProviderLabRoutingDao.STATUS.F);
        }

        @Test
        void shouldDeclareConcurrencyAndTransitionMethods_withExactSignatures() throws NoSuchMethodException {
            Method lock = ProviderLabRoutingDao.class.getMethod("lockRoutingReport", int.class);
            assertThat(lock.getReturnType()).isEqualTo(void.class);

            Method forUpdate = ProviderLabRoutingDao.class.getMethod(
                    "findRoutingForUpdate", int.class, String.class, String.class);
            assertThat(forUpdate.getReturnType()).isEqualTo(List.class);

            Method transition = ProviderLabRoutingDao.class.getMethod(
                    "transitionNewRoutingRows", int.class, String.class, String.class, char.class);
            assertThat(transition.getReturnType()).isEqualTo(int.class);
        }
    }

    @Nested
    @DisplayName("InboxResultsDao & InboxDocumentResults contract")
    class InboxResultsDaoContract {

        @Test
        void shouldPreserveDefaultReadDocumentResultsDelegation_andRequireCompleteSemantics() {
            InboxResultsDao stubDao = new InboxResultsDao() {
                @Override
                public ArrayList populateHL7ResultsData(String demographicNo, String consultationId, boolean attached) {
                    return new ArrayList<>();
                }

                @Override
                public boolean isSentToProvider(String docNo, String providerNo) {
                    return false;
                }

                @Override
                public ArrayList populateDocumentResultsData(String providerNo, String demographicNo,
                        String patientFirstName, String patientLastName, String patientHealthNumber, String status) {
                    return new ArrayList<>();
                }

                @Override
                public ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo,
                        String patientFirstName, String patientLastName, String patientHealthNumber, String status,
                        boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal) {
                    return new ArrayList<>();
                }

                @Override
                public ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo,
                        String patientFirstName, String patientLastName, String patientHealthNumber, String status,
                        boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal,
                        Date startDate, Date endDate) {
                    return new ArrayList<>();
                }

                @Override
                public List<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo,
                        String patientFirstName, String patientLastName, String patientHealthNumber, String status,
                        boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal,
                        Date startDate, Date endDate, Date acknowledgedSince) {
                    return List.of();
                }
            };

            InboxDocumentResults results = stubDao.readDocumentResults(
                    "999998", null, "", "", "", "N", false, null, null, false, null, null, null, null);
            assertThat(results.omittedRows()).isZero();
            assertThat(results.requireComplete()).isEmpty();

            InboxDocumentResults partial = new InboxDocumentResults(List.of(), 1);
            assertThatThrownBy(partial::requireComplete)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("inbox items");
        }
    }

    @Nested
    @DisplayName("RouteReportResults Tier B carrier contract")
    class RouteReportResultsContract {

        @Test
        void shouldExposePublicSegmentIdField_whenConstructed() {
            RouteReportResults results = new RouteReportResults();
            assertThat(results.segmentId).isZero();
            results.segmentId = 9001;
            assertThat(results.segmentId).isEqualTo(9001);
        }
    }

    @Nested
    @DisplayName("External Tier A Struts route contract")
    class StrutsLabRouteContract {

        @Test
        void shouldResolveCreateLabLabelAction_fromStrutsLabXml() throws Exception {
            Optional<String> labelAction = StrutsActionDispatchTestHarness.resolveActionClass(
                    "struts-lab.xml", "lab/CA/ALL/createLabLabel");

            assertThat(labelAction).isPresent();
        }
    }

    @Nested
    @Tag("spec-fix")
    @DisplayName("Spec-Authorized Batch 2 OLIS_HL7 null-safety fix")
    class DefaultGenericHandlerSafetyFix {

        @Test
        void shouldReturnEmptyNonNullMsgType_whenDefaultGenericHandlerQueried() {
            DefaultGenericHandler handler = new DefaultGenericHandler();
            String msgType = handler.getMsgType();

            assertThat(msgType).isNotNull().isEmpty();
            assertThat(msgType.equals("MEDITECH")).isFalse();
        }
    }
}
