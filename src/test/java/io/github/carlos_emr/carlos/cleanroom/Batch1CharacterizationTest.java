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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.servlet.http.HttpServletRequest;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Date;
import java.util.Map;
import java.util.Optional;

import io.github.carlos_emr.carlos.admin.gate.ViewClinicNbrManage2Action;
import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDaoImpl;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.commn.model.enumerator.DemographicExtKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.stereotype.Repository;

/**
 * Pure black-box characterization tests for Track 1 Batch 1 external Tier A/B contracts.
 *
 * @since 2026-12-18
 */
@DisplayName("Track 1 Batch 1 Clean-Room Characterization")
@Tag("unit")
@Tag("cleanroom")
class Batch1CharacterizationTest extends CarlosUnitTestBase {

    @Nested
    @DisplayName("DemographicExtKey external enum contract")
    class DemographicExtKeyContract {

        @Test
        void shouldExposeAll64Constants_whenValuesEnumerated() {
            assertThat(DemographicExtKey.values()).hasSize(64);
        }

        @ParameterizedTest
        @CsvSource({
            "ABORIGINAL, aboriginal",
            "ALERT_ALLERGY, alertForAllergy",
            "ALERT_BOOKING, bookingAlert",
            "AREA, AREA",
            "CONSENT_GIVEN, given_consent",
            "CONSULT_INCLUDE_EMAIL, includeEmailOnConsults",
            "CONSENT_INFORMED, informedConsent",
            "CONSENT_PRIVACY, privacyConsent",
            "CONSENT_PATIENT_EMAIL, patientEmailConsent",
            "CONSENT_PATIENT_MERGE, patientMergeConsent",
            "CYTOLOGY_NUMBER, cytolNum",
            "DEMOGRAPHIC_MISC_ID, demographicMiscId",
            "DOCTOR_ROSTER, familyDoctorId",
            "DOCTOR_FAMILY, familyPhysicianId",
            "EMPLOYMENT_STATUS, EmploymentStatus",
            "ENABLE_MAILING, enableMailing",
            "ENROLLMENT_PROVIDER, enrollmentProvider",
            "ETHNICITY, ethnicity",
            "FIRST_NATION_COMMUNITY, fNationCom",
            "FIRST_NATION_FAMILY_NUMBER, fNationFamilyNumber",
            "FIRST_NATION_FAMILY_POSITION, fNationFamilyPosition",
            "FORMER_NAME, former_name",
            "INSURANCE_COMPANY, insurance_company",
            "INSURANCE_NUMBER, insurance_number",
            "MAILING_ADDRESS, address_mailing",
            "MAILING_CITY, city_mailing",
            "MAILING_POSTAL, postal_mailing",
            "MAILING_PROVINCE, province_mailing",
            "MIDWIFE, midwife",
            "NOT_MRP, notMrp",
            "NOTES, notes",
            "NURSE, nurse",
            "PAPER_CHART_ARCHIVED, paper_chart_archived",
            "PAPER_CHART_ARCHIVED_DATE, paper_chart_archived_date",
            "PAPER_CHART_ARCHIVED_PROGRAM, paper_chart_archived_program",
            "PATIENT_PORTAL_LAST_REQUEST_DATE_TIME, patient_portal_last_request_date_time",
            "PATIENT_PORTAL_REGISTERED_DATE_TIME, patient_portal_registered_date_time",
            "PATIENT_PORTAL_REGISTRATION_REQUEST_ID, patient_portal_registration_id",
            "PATIENT_PORTAL_REQUESTER_NAME, patient_portal_requester_name",
            "PATIENT_PORTAL_TERMINATION_DATE_TIME, patient_portal_termination_date_time",
            "PATIENT_PORTAL_TERMINATOR_NAME, patient_portal_terminator_name",
            "PATIENT_PORTAL_TERMINATION_REASON, patient_portal_termination_reason",
            "PATIENT_TYPE, patientType",
            "PHONE_CELL, demo_cell",
            "PHONE_COMMENT, phoneComment",
            "PHONE_EXT_HOME, hPhoneExt",
            "PHONE_EXT_WORK, wPhoneExt",
            "PHONE_PREFERENCE, phone_preference",
            "PHU, PHU",
            "PRESCRIBE_IT_OPT_OUT, opt_out_prescribeit",
            "PRIMARY_EMR, primaryEMR",
            "PRIMARY_CARE_PHYSICIAN_EXISTS, HasPrimaryCarePhysician",
            "REFERRAL_DATE, referralDate",
            "REFERRAL_SOURCE, referral_source",
            "REFERRAL_SOURCE_CUSTOM, referral_source",
            "REMINDER_ALLOW_REMINDERS, allow_appointment_reminders",
            "REMINDER_CELL, reminder_cell",
            "REMINDER_EMAIL, reminder_email",
            "REMINDER_PHONE, reminder_phone",
            "REMINDER_PREFERENCE_ID, reminder_preference",
            "RESIDENT, resident",
            "RX_INTERACTION_WARNING_LEVEL, rxInteractionWarningLevel",
            "STATUS_NUMBER, statusNum",
            "US_SIGNED, usSigned"
        })
        void shouldReturnExactDatabaseKey_forEveryEnumConstant(String constantName, String expectedKey) {
            DemographicExtKey key = DemographicExtKey.valueOf(constantName);
            assertThat(key.getKey()).isEqualTo(expectedKey);
        }

        @Test
        void shouldReturnTrueForHasXmlOnlyOnNotes_whenCheckedAcrossAllConstants() {
            for (DemographicExtKey key : DemographicExtKey.values()) {
                assertThat(key.hasXml()).isEqualTo(key == DemographicExtKey.NOTES);
            }
        }

        @Test
        void shouldResolveDuplicateReferralSourceKeyDeterministically_whenBuildingKeyMap() {
            Map<String, DemographicExtKey> map = DemographicExtKey.demographicExtKeyMap();

            assertThat(map).hasSize(63);
            assertThat(map.get("midwife")).isEqualTo(DemographicExtKey.MIDWIFE);
            assertThat(map.get("nurse")).isEqualTo(DemographicExtKey.NURSE);
            assertThat(map.get("resident")).isEqualTo(DemographicExtKey.RESIDENT);
            assertThat(map.get("notes")).isEqualTo(DemographicExtKey.NOTES);
            assertThat(map.get("referral_source")).isEqualTo(DemographicExtKey.REFERRAL_SOURCE_CUSTOM);
        }
    }

    @Nested
    @DisplayName("EReferAttachmentDataDaoImpl Tier B contract")
    class EReferAttachmentDataDaoContract {

        @Test
        void shouldRemainNonFinalSpringRepositoryBean_forCglibConcreteInjection() {
            assertThat(Modifier.isFinal(EReferAttachmentDataDaoImpl.class.getModifiers())).isFalse();
            assertThat(EReferAttachmentDataDaoImpl.class.isAnnotationPresent(Repository.class)).isTrue();
            assertThat(AbstractDaoImpl.class.isAssignableFrom(EReferAttachmentDataDaoImpl.class)).isTrue();
            assertThat(EReferAttachmentDataDao.class.isAssignableFrom(EReferAttachmentDataDaoImpl.class)).isTrue();
        }

        @Test
        void shouldRejectInvalidPendingAttachmentScope_whenRemoveRecentCalledWithBadArguments() {
            EReferAttachmentDataDaoImpl dao = new EReferAttachmentDataDaoImpl();
            Date now = new Date();

            assertThatThrownBy(() -> dao.removeRecentByDocumentId(0, "DOC", 10, now))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Invalid pending attachment scope");
            assertThatThrownBy(() -> dao.removeRecentByDocumentId(-1, "DOC", 10, now))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, "DOC", 0, now))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, " ", 10, now))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, null, 10, now))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, "DOC", 10, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("ClinicNbr entity, DAO interface & admin gate contract")
    class ClinicNbrContract {

        @Test
        void shouldMapClinicNbrTableAndNormalizeFields_whenEntityCreated() {
            assertThat(ClinicNbr.class.isAnnotationPresent(Entity.class)).isTrue();
            Table table = ClinicNbr.class.getAnnotation(Table.class);
            assertThat(table).isNotNull();
            assertThat(table.name()).isEqualTo("clinic_nbr");

            ClinicNbr nbr = new ClinicNbr();
            assertThat(nbr.getNbrStatus()).isEqualTo("A");

            nbr.setNbrValue("  04  ");
            nbr.setNbrString("  Main Clinic  ");
            assertThat(nbr.getNbrValue()).isEqualTo("04");
            assertThat(nbr.getNbrString()).isEqualTo("Main Clinic");

            nbr.setNbrValue("   ");
            nbr.setNbrString("");
            assertThat(nbr.getNbrValue()).isNull();
            assertThat(nbr.getNbrString()).isNull();

            nbr.setNbrStatus("D");
            assertThat(nbr.getNbrStatus()).isEqualTo("D");
        }

        @Test
        void shouldPreserveExactClinicNbrDaoInterfaceSignatures_forExternalCallers() throws NoSuchMethodException {
            assertThat(AbstractDao.class.isAssignableFrom(ClinicNbrDao.class)).isTrue();

            Method findAll = ClinicNbrDao.class.getMethod("findAll");
            assertThat(findAll.getReturnType()).isEqualTo(ArrayList.class);

            Method removeEntry = ClinicNbrDao.class.getMethod("removeEntry", Integer.class);
            assertThat(removeEntry.getReturnType()).isEqualTo(Integer.class);

            Method addEntry = ClinicNbrDao.class.getMethod("addEntry", String.class, String.class);
            assertThat(addEntry.getReturnType()).isEqualTo(int.class);
        }

        @Test
        void shouldEnforceAdminReadPrivilege_whenViewingClinicNbrManagePage() throws Exception {
            SecurityInfoManager security = mock(SecurityInfoManager.class);
            ClinicNbrDao clinicNbrDao = mock(ClinicNbrDao.class);
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/ViewClinicNbrManage");
            registerMock(SecurityInfoManager.class, security);
            registerMock(ClinicNbrDao.class, clinicNbrDao);
            when(security.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("r"), isNull())).thenReturn(false);

            try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
                 MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
                servletMock.when(ServletActionContext::getRequest).thenReturn(request);
                loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                        .thenReturn(loggedInInfo);

                ViewClinicNbrManage2Action action = new ViewClinicNbrManage2Action();
                assertThatThrownBy(action::execute)
                        .isInstanceOf(SecurityException.class)
                        .hasMessageContaining("_admin");
            }
        }
    }

    @Nested
    @DisplayName("External Tier A Struts action route contracts")
    class StrutsRouteContracts {

        @Test
        void shouldResolveOntarioMohStrutsActions_fromStrutsBillingXml() throws Exception {
            Optional<String> lreportAction = StrutsActionDispatchTestHarness.resolveActionClass(
                    "struts-billing.xml", "billing/CA/ON/billingLreport");
            Optional<String> moveMohAction = StrutsActionDispatchTestHarness.resolveActionClass(
                    "struts-billing.xml", "billing/CA/ON/moveMOHFiles");
            Optional<String> clinicNbrViewAction = StrutsActionDispatchTestHarness.resolveActionClass(
                    "struts-admin.xml", "admin/ViewClinicNbrManage");

            assertThat(lreportAction).isPresent();
            assertThat(moveMohAction).isPresent();
            assertThat(clinicNbrViewAction).isPresent();
        }
    }
}
