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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.commn.dao.CountryCodeDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import java.time.Year;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Test suite for {@link DemographicAddController}.
 *
 * <p>Covers security enforcement (null session, missing privilege),
 * write privilege requirement (not read), and session expiry
 * (null "user" attribute returns "logout").</p>
 *
 * @since 2026-04-04
 */
@DisplayName("DemographicAddController Tests")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class DemographicAddControllerTest extends CarlosWebTestBase {

    private static final String TEST_PROVIDER = "999998";
    private DemographicAddController action;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);

        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
        setSessionAttribute("user", TEST_PROVIDER);
        String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        setSessionAttribute(key, mockLoggedInInfo);

        action = newController(DemographicAddController.class);
    }

    @Nested
    @DisplayName("Security Enforcement")
    class SecurityEnforcement {

        @Test
        @DisplayName("should throw SecurityException when session is null")
        void shouldThrowSecurityException_whenSessionIsNull() {
            String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
            setSessionAttribute(key, null);

            assertThatThrownBy(() -> executeActionMethod(action, "show"))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
        }

        @Test
        @DisplayName("should throw SecurityException when user lacks demographic write privilege")
        void shouldThrowSecurityException_whenUserLacksWritePrivilege() {
            denyPrivilege("_demographic", "w");

            assertThatThrownBy(() -> executeActionMethod(action, "show"))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("missing required sec object (_demographic)");

            verifySecurityCheck("_demographic", "w");
        }

        @Test
        @DisplayName("should require write privilege, not read")
        void shouldRequireWritePrivilege_notRead() {
            // Allow read but deny write
            allowPrivilege("_demographic", "r");
            denyPrivilege("_demographic", "w");

            assertThatThrownBy(() -> executeActionMethod(action, "show"))
                    .isInstanceOf(SecurityException.class);

            // Verify it checked for "w", not "r"
            verify(mockSecurityInfoManager).hasPrivilege(
                    any(LoggedInInfo.class), eq("_demographic"), eq("w"), any());
        }
    }

    @Nested
    @DisplayName("Session Expiry")
    class SessionExpiry {

        @BeforeEach
        void allowAccess() {
            allowPrivilege("_demographic", "w");
        }

        @Test
        @DisplayName("should refuse the request when nobody is signed in")
        void shouldRefuse_whenNobodyIsSignedIn() throws Exception {
            mockSession.clearAttributes();

            assertThatThrownBy(() -> executeActionMethod(action, "show")).isInstanceOf(SecurityException.class);
        }
    }

    @Nested
    @DisplayName("Happy Path - Successful Add Page Load")
    class HappyPath {

        @Mock private CountryCodeDao mockCountryCodeDao;
        @Mock private UserPropertyDAO mockUserPropertyDAO;
        @Mock private ProviderDao mockProviderDao;
        @Mock private PatientConsentManager mockPatientConsentManager;
        @Mock private DemographicDao mockDemographicDao;
        @Mock private WaitingListNameDao mockWaitingListNameDao;
        @Mock private EFormDao mockEFormDao;
        @Mock private ProgramDao mockProgramDao;
        @Mock private ProgramManager mockProgramManager;
        @Mock private ProgramManager2 mockProgramManager2;
        @Mock private ProfessionalSpecialistDao mockProfessionalSpecialistDao;
        @Mock private OscarLogDao mockOscarLogDao;

        private MockedStatic<LogAction> logActionMock;

        @BeforeEach
        void setUpHappyPath() {
            MockitoAnnotations.openMocks(this);

            // Mock LogAction statically so that tests are deterministic regardless
            // of whether LogAction's static initializer has already run in the JVM.
            logActionMock = mockStatic(LogAction.class);

            registerSpringBeans();
            stubDefaultBehaviour();
            action = newController(DemographicAddController.class);
            allowPrivilege("_demographic", "w");
        }

        @AfterEach
        void tearDownHappyPath() {
            logActionMock.close();
        }

        /** Registers all SpringUtils beans needed by execute(). */
        private void registerSpringBeans() {
            replaceSpringUtilsBean(OscarLogDao.class, mockOscarLogDao);
            replaceSpringUtilsBean(MasterRecordCountries.class, new MasterRecordCountries(mockCountryCodeDao));
            replaceSpringUtilsBean(UserPropertyDAO.class, mockUserPropertyDAO);
            replaceSpringUtilsBean(ProviderDao.class, mockProviderDao);
            replaceSpringUtilsBean(PatientConsentManager.class, mockPatientConsentManager);
            replaceSpringUtilsBean(DemographicDao.class, mockDemographicDao);
            replaceSpringUtilsBean(WaitingListNameDao.class, mockWaitingListNameDao);
            replaceSpringUtilsBean(EFormDao.class, mockEFormDao);
            replaceSpringUtilsBean(ProgramDao.class, mockProgramDao);
            replaceSpringUtilsBean(ProgramManager.class, mockProgramManager);
            replaceSpringUtilsBean(ProgramManager2.class, mockProgramManager2);
            replaceSpringUtilsBean(ProfessionalSpecialistDao.class, mockProfessionalSpecialistDao);
            replaceSpringUtilsBean(DemographicAddViewModelAssembler.class, mock(DemographicAddViewModelAssembler.class));
        }

        /** Stubs default return values for DAO/manager calls. */
        private void stubDefaultBehaviour() {
            when(mockCountryCodeDao.getAllCountryCodes()).thenReturn(new ArrayList<>());
            when(mockProviderDao.getActiveProvidersByRole(anyString())).thenReturn(new ArrayList<>());
            when(mockPatientConsentManager.getActiveConsentTypes()).thenReturn(new ArrayList<>());
            // No UserProperty for HC_Type by default — exercises the fallback path
            when(mockUserPropertyDAO.getProp(anyString(), eq(UserProperty.HC_TYPE))).thenReturn(null);
        }

        @Test
        @DisplayName("should return SUCCESS when user has write privilege")
        void shouldReturnSuccess_whenUserHasWritePrivilege() throws Exception {
            String result = executeActionMethod(action, "show");

            assertThat(result).isEqualTo("demographic/add");
        }

        @Test
        void shouldKeepTheScriptAndDirectoryOptionsOnPhonePostback() throws Exception {
            mockRequest.setAttribute("phoneMessagesByInput", java.util.Map.of("phone", "Invalid phone"));
            assertThat(executeActionMethod(action, "show")).isEqualTo("demographic/phonePostback");
            assertThat(mockRequest.getAttribute("recordScripts")).isInstanceOf(MasterRecordScriptOptions.class);
            assertThat(mockRequest.getAttribute("countryList")).isEqualTo(java.util.List.of());
        }

        @Test
        @DisplayName("should set curMonth and curDay as two-digit zero-padded strings")
        void shouldSetZeroPaddedMonthAndDay_asTwoDigitStrings() throws Exception {
            executeActionMethod(action, "show");

            String curMonth = (String) mockRequest.getAttribute("curMonth");
            String curDay = (String) mockRequest.getAttribute("curDay");

            assertThat(curMonth).matches("^\\d{2}$");
            assertThat(curDay).matches("^\\d{2}$");
        }

        @Test
        @DisplayName("should set curYear to the actual current year")
        void shouldSetCurYear_toActualCurrentYear() throws Exception {
            executeActionMethod(action, "show");

            String curYear = (String) mockRequest.getAttribute("curYear");
            assertThat(curYear).isEqualTo(String.valueOf(Year.now().getValue()));
        }

        @Test
        @DisplayName("should set today attribute as yyyy-MM-dd formatted date matching curYear")
        void shouldSetToday_asYyyyMmDdFormattedDateMatchingCurYear() throws Exception {
            executeActionMethod(action, "show");

            String today = (String) mockRequest.getAttribute("today");
            String curYear = (String) mockRequest.getAttribute("curYear");

            assertThat(today).matches("^\\d{4}-\\d{2}-\\d{2}$");
            assertThat(today).startsWith(curYear + "-");
        }

        @Test
        @DisplayName("should set prov as uppercase billregion from configuration")
        void shouldSetProv_asUppercaseBillregionFromConfiguration() throws Exception {
            executeActionMethod(action, "show");

            // billregion=ON is set in carlos.properties
            assertThat(mockRequest.getAttribute("prov")).isEqualTo("ON");
        }

        @Test
        @DisplayName("should set defaultCity to empty string when billing centre is not N")
        void shouldSetDefaultCityToEmpty_whenBillingCentreIsNotN() throws Exception {
            // billcenter=G in carlos.properties (not "N"), so defaultCity is empty
            executeActionMethod(action, "show");

            assertThat(mockRequest.getAttribute("defaultCity")).isEqualTo("");
        }

        @Test
        @DisplayName("should set defaultCity to Toronto when prov is ON and billing centre is N")
        void shouldSetDefaultCityToToronto_whenProvIsOnAndBillingCentreIsN() throws Exception {
            CarlosProperties props = CarlosProperties.getInstance();
            String origBillcenter = props.getProperty("billcenter");
            try {
                props.setProperty("billcenter", "N");

                executeActionMethod(action, "show");

                assertThat(mockRequest.getAttribute("defaultCity")).isEqualTo("Toronto");
            } finally {
                if (origBillcenter != null) {
                    props.setProperty("billcenter", origBillcenter);
                } else {
                    props.remove("billcenter");
                }
            }
        }

        @Test
        @DisplayName("should use HC_Type value from UserProperty when the property is present")
        void shouldUseHCTypeFromUserProperty_whenPropertyIsPresent() throws Exception {
            UserProperty hcTypeProp = new UserProperty();
            hcTypeProp.setValue("AB");
            when(mockUserPropertyDAO.getProp(anyString(), eq(UserProperty.HC_TYPE))).thenReturn(hcTypeProp);

            executeActionMethod(action, "show");

            assertThat(mockRequest.getAttribute("HCType")).isEqualTo("AB");
            assertThat(mockRequest.getAttribute("defaultProvince")).isEqualTo("AB");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "  "})
        @DisplayName("should use the clinic's province and sex when Preferences was saved without a choice")
        void shouldUseTheClinicDefaults_whenTheSavedPreferenceIsBlank(String saved) throws Exception {
            UserProperty blank = new UserProperty();
            blank.setValue(saved);
            when(mockUserPropertyDAO.getProp(anyString(), eq(UserProperty.HC_TYPE))).thenReturn(blank);
            when(mockUserPropertyDAO.getProp(anyString(), eq(UserProperty.DEFAULT_SEX))).thenReturn(blank);
            CarlosProperties props = CarlosProperties.getInstance();
            String clinicSex = props.getProperty("defaultsex");
            try {
                props.setProperty("defaultsex", "F");

                executeActionMethod(action, "show");

                // billregion=ON is set in carlos.properties and hctype is not
                assertThat(mockRequest.getAttribute("HCType")).isEqualTo("ON");
                assertThat(mockRequest.getAttribute("defaultProvince")).isEqualTo("ON");
                assertThat(mockRequest.getAttribute("defaultSex")).isEqualTo("F");
            } finally {
                if (clinicSex != null) {
                    props.setProperty("defaultsex", clinicSex);
                } else {
                    props.remove("defaultsex");
                }
            }
        }

        @Test
        @DisplayName("should use the sex chosen in Preferences before the clinic's")
        void shouldUseTheChosenSex_whenThePreferenceIsSet() throws Exception {
            UserProperty chosen = new UserProperty();
            chosen.setValue("M");
            when(mockUserPropertyDAO.getProp(anyString(), eq(UserProperty.DEFAULT_SEX))).thenReturn(chosen);

            executeActionMethod(action, "show");

            assertThat(mockRequest.getAttribute("defaultSex")).isEqualTo("M");
        }

        @Test
        @DisplayName("should use hctype property when UserProperty is absent but hctype is configured")
        void shouldUseHctypeProperty_whenUserPropertyAbsentAndHctypeConfigured() throws Exception {
            CarlosProperties props = CarlosProperties.getInstance();
            String origHctype = (String) props.get("hctype");
            try {
                props.setProperty("hctype", "BC");

                executeActionMethod(action, "show");

                assertThat(mockRequest.getAttribute("HCType")).isEqualTo("BC");
                assertThat(mockRequest.getAttribute("defaultProvince")).isEqualTo("BC");
            } finally {
                if (origHctype != null) {
                    props.setProperty("hctype", origHctype);
                } else {
                    props.remove("hctype");
                }
            }
        }

        @ParameterizedTest
        @CsvSource(nullValues = "-", value = {
                // demographic.default_province, hctype, billregion, province the lists start on
                "-, -, BC, BC", "'', '', BC, BC", "-, AB, BC, AB", "CA-SK, AB, ON, CA-SK", "-, -, ON, ON", "-, -, -, ''"})
        @DisplayName("should start the ISO province lists on the clinic's province")
        void shouldSendTheClinicsProvince_toTheIsoProvinceLists(String setting, String hctype, String region,
                                                               String expected) throws Exception {
            UserProperty preference = new UserProperty();
            preference.setValue("QC");
            when(mockUserPropertyDAO.getProp(anyString(), eq(UserProperty.HC_TYPE))).thenReturn(preference);
            try (ClinicSettings settings = new ClinicSettings()) {
                settings.set("demographic.default_province", setting);
                settings.set("hctype", hctype);
                settings.set("billregion", region);

                executeActionMethod(action, "show");

                assertThat(((MasterRecordScriptOptions) mockRequest.getAttribute("recordScripts")).defaultProvince())
                        .isEqualTo(expected);
            }
        }

        @ParameterizedTest
        @CsvSource(nullValues = "-", value = {
                // phoneprefix, billregion, start of the home phone
                "-, ON, 905-", "-, BC, ''", "'', ON, ''", "604-, BC, 604-", "705-, ON, 705-"})
        @DisplayName("should start the home phone on the clinic's prefix, and on 905- only in Ontario")
        void shouldStartTheHomePhone_withTheClinicsPrefix(String setting, String region, String expected)
                throws Exception {
            try (ClinicSettings settings = new ClinicSettings()) {
                settings.set("phoneprefix", setting);
                settings.set("billregion", region);

                executeActionMethod(action, "show");

                assertThat(mockRequest.getAttribute("phonePrefix")).isEqualTo(expected);
            }
        }

        @Test
        @DisplayName("should ship no phone prefix, so that each province gets its own default")
        void shouldLeaveThePhonePrefixUnset_inTheShippedSettings() throws Exception {
            var shipped = new java.util.Properties();
            try (var in = java.nio.file.Files.newInputStream(java.nio.file.Path.of("src/main/resources/carlos.properties"))) {
                shipped.load(in);
            }

            assertThat(shipped).doesNotContainKeys("phoneprefix", "demographic.default_province", "hctype");
        }

        @Test
        @DisplayName("should fallback to billregion when hctype property is not configured and UserProperty absent")
        void shouldFallbackToBillregion_whenHctypePropertyIsNotConfiguredAndUserPropertyAbsent() throws Exception {
            // mockUserPropertyDAO.getProp(...) returns null (from setUp)
            // hctype is not set in carlos.properties, so it falls back to billregion=ON

            executeActionMethod(action, "show");

            assertThat(mockRequest.getAttribute("HCType")).isEqualTo("ON");
            assertThat(mockRequest.getAttribute("defaultProvince")).isEqualTo("ON");
        }

        @Test
        @DisplayName("should load consent types from PatientConsentManager when module is enabled")
        void shouldLoadConsentTypes_whenConsentModuleEnabled() throws Exception {
            var active = new io.github.carlos_emr.carlos.commn.model.ConsentType();
            active.setType("consentToContact");
            var retired = new io.github.carlos_emr.carlos.commn.model.ConsentType();
            retired.setType(" PROVIDER_CONSENT_FILTER ");
            when(mockPatientConsentManager.getActiveConsentTypes()).thenReturn(java.util.List.of(active, retired));
            executeActionMethod(action, "show");

            verify(mockPatientConsentManager).getActiveConsentTypes();
            assertThat(mockRequest.getAttribute("consentTypes")).isEqualTo(java.util.List.of(active));
        }

        @Test
        @DisplayName("should not offer a switched-off consent type, whose answer the save would drop")
        void shouldOfferOnlyActiveConsentTypes_whenOneIsSwitchedOff() throws Exception {
            var active = new io.github.carlos_emr.carlos.commn.model.ConsentType();
            active.setType("electronic_communication_consent");
            active.setActive(true);
            var switchedOff = new io.github.carlos_emr.carlos.commn.model.ConsentType();
            switchedOff.setType("default_consent_entry");
            switchedOff.setActive(false);
            when(mockPatientConsentManager.getConsentTypes()).thenReturn(java.util.List.of(switchedOff, active));
            when(mockPatientConsentManager.getActiveConsentTypes()).thenReturn(java.util.List.of(active));

            executeActionMethod(action, "show");

            assertThat(mockRequest.getAttribute("consentTypes")).isEqualTo(java.util.List.of(active));
        }

        @Test
        void shouldRenderAnEmptyConsentListWhenThereAreNoConfiguredTypes() throws Exception {
            when(mockPatientConsentManager.getActiveConsentTypes()).thenReturn(null);
            executeActionMethod(action, "show");
            assertThat(mockRequest.getAttribute("consentTypes")).isEqualTo(java.util.List.of());
        }
    }

    /** Changes clinic settings for one test and puts the old ones back; null takes a setting away. */
    private static final class ClinicSettings implements AutoCloseable {
        private final CarlosProperties props = CarlosProperties.getInstance();
        private final java.util.Map<String, Object> before = new java.util.HashMap<>();

        void set(String name, String value) {
            before.putIfAbsent(name, java.util.Optional.ofNullable(props.get(name)));
            put(name, value);
        }

        private void put(String name, Object value) {
            if (value == null) {
                props.remove(name);
            } else {
                props.put(name, value);
            }
        }

        @Override
        public void close() {
            before.forEach((name, value) -> put(name, ((java.util.Optional<?>) value).orElse(null)));
        }
    }
}
