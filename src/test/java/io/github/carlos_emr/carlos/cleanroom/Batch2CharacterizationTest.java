/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo2;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.DefaultGenericHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.lang.reflect.Method;
import java.util.Date;
import java.util.List;
import java.util.Optional;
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
    @DisplayName("Hl7TextMessageInfo & Hl7TextMessageInfo2 Tier B entity contracts")
    class Hl7TextMessageInfoContract {

        @Test
        void shouldPreserveEntityMappingAndPublicFields_whenHl7TextMessageInfoPopulated() {
            assertThat(Hl7TextMessageInfo.class.isAnnotationPresent(Entity.class)).isTrue();
            assertThat(AbstractModel.class.isAssignableFrom(Hl7TextMessageInfo.class)).isTrue();
            Table table = Hl7TextMessageInfo.class.getAnnotation(Table.class);
            assertThat(table).isNotNull();
            assertThat(table.name()).isEqualTo("hl7TextMessageInfo");

            Hl7TextMessageInfo info = new Hl7TextMessageInfo();
            assertThat(info.getId()).isNull();

            info.labDate_A = "2026-12-01";
            info.labDate_B = "2026-12-02";
            info.lab_no_A = 1001;
            info.lab_no_B = 1002;
            info.message = "MSH|^~\\&|LAB";

            assertThat(info.labDate_A).isEqualTo("2026-12-01");
            assertThat(info.labDate_B).isEqualTo("2026-12-02");
            assertThat(info.lab_no_A).isEqualTo(1001);
            assertThat(info.lab_no_B).isEqualTo(1002);
            assertThat(info.message).isEqualTo("MSH|^~\\&|LAB");

            info.labDate_A = "2026-12-03";
            info.labDate_B = "2026-12-04";
            info.lab_no_A = 2001;
            info.lab_no_B = 2002;
            info.message = "UPDATED";

            assertThat(info.labDate_A).isEqualTo("2026-12-03");
            assertThat(info.labDate_B).isEqualTo("2026-12-04");
            assertThat(info.lab_no_A).isEqualTo(2001);
            assertThat(info.lab_no_B).isEqualTo(2002);
            assertThat(info.message).isEqualTo("UPDATED");
        }

        @Test
        void shouldPreserveEncapsulatedEntityContract_forHl7TextMessageInfo2() throws NoSuchMethodException {
            assertThat(Hl7TextMessageInfo2.class.isAnnotationPresent(Entity.class)).isTrue();
            assertThat(AbstractModel.class.isAssignableFrom(Hl7TextMessageInfo2.class)).isTrue();
            Table table = Hl7TextMessageInfo2.class.getAnnotation(Table.class);
            assertThat(table).isNotNull();
            assertThat(table.name()).isEqualTo("hl7TextMessageInfo2");

            assertThat(Hl7TextMessageInfo2.class.getFields()).isEmpty();
            assertThat(Hl7TextMessageInfo2.class.getMethod("getId").getReturnType()).isEqualTo(Integer.class);
            assertThat(Hl7TextMessageInfo2.class.getMethod("getLab_no_A").getReturnType()).isEqualTo(int.class);
            assertThat(Hl7TextMessageInfo2.class.getMethod("getLabDate_A").getReturnType()).isEqualTo(String.class);
            assertThat(Hl7TextMessageInfo2.class.getMethod("getMessage").getReturnType()).isEqualTo(String.class);

            Hl7TextMessageInfo2 info2 = new Hl7TextMessageInfo2();
            assertThat(info2.getId()).isNull();
        }
    }

    @Nested
    @DisplayName("ProviderLabRoutingModel Tier B entity contract")
    class ProviderLabRoutingModelContract {

        @Test
        void shouldMapProviderLabRoutingTableAndNormalizeFields_whenSettersCalled() {
            assertThat(ProviderLabRoutingModel.class.isAnnotationPresent(Entity.class)).isTrue();
            assertThat(AbstractModel.class.isAssignableFrom(ProviderLabRoutingModel.class)).isTrue();
            Table table = ProviderLabRoutingModel.class.getAnnotation(Table.class);
            assertThat(table).isNotNull();
            assertThat(table.name()).isEqualTo("providerLabRouting");

            ProviderLabRoutingModel model = new ProviderLabRoutingModel();
            assertThat(model.getId()).isNull();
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
        void shouldPreserveSixArgConstructorFields_whenConstructedWithValues() {
            Date ts = new Date(1700000000000L);
            ProviderLabRoutingModel model = new ProviderLabRoutingModel("  100  ", 77, "  A  ", "  Filed  ", ts, "  DOC  ");

            assertThat(model.getProviderNo()).isEqualTo("100");
            assertThat(model.getLabNo()).isEqualTo(77);
            assertThat(model.getStatus()).isEqualTo("A");
            assertThat(model.getComment()).isEqualTo("  Filed  ");
            assertThat(model.getTimestamp()).isEqualTo(ts);
            assertThat(model.getLabType()).isEqualTo("DOC");
        }
    }

    @Nested
    @DisplayName("ProviderLabRoutingDao Tier B interface contract")
    class ProviderLabRoutingDaoContract {

        @Test
        void shouldExposeLiveConstantsAndEnums_forExternalCallers() {
            assertThat(ProviderLabRoutingDao.class.isInterface()).isTrue();
            assertThat(AbstractDao.class.isAssignableFrom(ProviderLabRoutingDao.class)).isTrue();
            assertThat(ProviderLabRoutingDao.PROVIDER_LINKING_RULES_LOCK).isEqualTo(Integer.MIN_VALUE);
            assertThat(ProviderLabRoutingDao.UNCLAIMED_PROVIDER).isEqualTo("0");
            assertThat(ProviderLabRoutingDao.LAB_TYPE.values())
                    .containsExactlyInAnyOrder(
                            ProviderLabRoutingDao.LAB_TYPE.DOC,
                            ProviderLabRoutingDao.LAB_TYPE.HL7);
            assertThat(ProviderLabRoutingDao.STATUS.values())
                    .containsExactly(ProviderLabRoutingDao.STATUS.N);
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
        void shouldExposeExactInboxResultsDaoSignaturesAndCompletenessContract_forExternalCallers()
                throws NoSuchMethodException {
            assertThat(InboxResultsDao.class.isInterface()).isTrue();

            Class<?>[] paramTypes = new Class<?>[] {
                String.class, String.class, String.class, String.class, String.class, String.class,
                boolean.class, Integer.class, Integer.class, boolean.class, Boolean.class,
                Date.class, Date.class, Date.class
            };

            Method populate = InboxResultsDao.class.getMethod("populateDocumentResultsData", paramTypes);
            assertThat(populate.getReturnType()).isEqualTo(List.class);

            Method read = InboxResultsDao.class.getMethod("readDocumentResults", paramTypes);
            assertThat(read.getReturnType()).isEqualTo(InboxDocumentResults.class);

            InboxDocumentResults complete = new InboxDocumentResults(List.of(), 0);
            assertThat(complete.omittedRows()).isZero();
            assertThat(complete.requireComplete()).isEmpty();

            InboxDocumentResults partial = new InboxDocumentResults(List.of(), 1);
            assertThatThrownBy(partial::requireComplete)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("inbox items");

            assertThatThrownBy(() -> new InboxDocumentResults(List.of(), -1))
                    .isInstanceOf(IllegalArgumentException.class);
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
