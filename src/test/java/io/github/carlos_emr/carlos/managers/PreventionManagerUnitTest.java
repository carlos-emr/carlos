/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.prevention.PreventionDS;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link PreventionManagerImpl} business logic.
 *
 * <p>This test class verifies prevention management operations including CRUD,
 * security privilege enforcement, stop-sign logic for disabling prevention warnings,
 * and hide-item property management. All tests run without a Spring context
 * or database using mocked DAOs.</p>
 *
 * <p><b>Key Patterns Demonstrated:</b></p>
 * <ul>
 *   <li>Security privilege verification for prevention access</li>
 *   <li>Prevention extension (PreventionExt) persistence</li>
 *   <li>Property-based configuration for hiding items and stop signs</li>
 *   <li>Regex-based parsing of disabled prevention lists</li>
 *   <li>Manager-DAO interaction patterns</li>
 * </ul>
 *
 * @since 2026-02-09
 * @see PreventionManagerImpl
 * @see PreventionUnitTestBase
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Prevention Manager Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("prevention")
public class PreventionManagerUnitTest extends PreventionUnitTestBase {

    @Test
    void shouldReturnOnlyReadableRecords_fromAnOrderedSyncBatch() {
        Date after = new Date(1000);
        Prevention first = mock(Prevention.class);
        Prevention second = mock(Prevention.class);
        when(first.getId()).thenReturn(1);
        when(second.getId()).thenReturn(2);
        when(first.getLastUpdateDate()).thenReturn(new Date(2000));
        when(second.getLastUpdateDate()).thenReturn(new Date(2000));
        when(mockPreventionDao.findByUpdateDateAndId(after, Integer.MAX_VALUE, 3)).thenReturn(List.of(first, second));

        List<Prevention> visible = preventionManager.getUpdatedAfterDateForSync(mockLoggedInInfo, after, 2,
                rows -> rows.stream().filter(row -> row == second).toList());

        assertThat(visible).containsExactly(second);
    }

    @Mock
    private PreventionDao mockPreventionDao;

    @Mock
    private PreventionExtDao mockPreventionExtDao;

    @Mock
    private PropertyDao mockPropertyDao;

    @Mock
    private ProviderLabRoutingDao coordination;

    @Mock
    private PreventionDS mockPreventionDS;

    private PreventionManagerImpl preventionManager;

    /**
     * Initializes the test environment before each test method.
     *
     * <p>Registers mock DAOs with SpringUtils (including PreventionDS used by
     * getCustomPreventionItems), stubs both SecurityInfoManager hasPrivilege
     * overloads (String and int) to grant all privileges by default, creates a
     * fresh {@link PreventionManagerImpl} instance, and injects mock dependencies
     * (PreventionDao, PreventionExtDao, PropertyDao, PreventionDS,
     * SecurityInfoManager) via reflection.</p>
     */
    @BeforeEach
    void setUp() {
        // Register mocks for SpringUtils (used by getCustomPreventionItems via SpringUtils.getBean)
        registerMock(PreventionDao.class, mockPreventionDao);
        registerMock(PreventionExtDao.class, mockPreventionExtDao);
        registerMock(PropertyDao.class, mockPropertyDao);
        registerMock(PreventionDS.class, mockPreventionDS);
        // PreventionData and the PreventionDisplayConfig it asks for look their DAOs up when the class
        // is first used, and this may be the first test class in the JVM to use them: a lookup that
        // fails there leaves the class broken for every later one.
        registerMock(PartialDateDao.class, mock(PartialDateDao.class));
        registerMock(CVCImmunizationDao.class, mock(CVCImmunizationDao.class));
        registerMock(CVCMappingDao.class, mock(CVCMappingDao.class));
        registerMock(CanadianVaccineCatalogueManager.class, mock(CanadianVaccineCatalogueManager.class));

        // Security manager returns true for all privilege checks by default
        // Must stub BOTH overloads: hasPrivilege(..., String) and hasPrivilege(..., int)
        lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any()))
            .thenReturn(true);
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt()))
            .thenReturn(true);

        // Create manager instance with injected dependencies
        preventionManager = new PreventionManagerImpl(
                mockPreventionDao,
                mockPreventionExtDao,
                mockPropertyDao,
                coordination,
                mockPreventionDS,
                mockSecurityInfoManager);
    }

    /**
     * Tests for {@link PreventionManagerImpl#getPrevention(io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer)}.
     */
    @Nested
    @DisplayName("getPrevention")
    @Tag("read")
    class GetPrevention {

        @Test
        @DisplayName("should return prevention when valid ID is provided")
        void shouldReturnPrevention_whenValidIdProvided() {
            // Given
            Prevention expected = createTestPreventionWithId(TEST_PREVENTION_ID);
            when(mockPreventionDao.findWithExtensions(TEST_PREVENTION_ID)).thenReturn(expected);

            // When
            Prevention result = preventionManager.getPrevention(mockLoggedInInfo, TEST_PREVENTION_ID);

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(TEST_PREVENTION_ID);
            assertThat(result.getDemographicId()).isEqualTo(TEST_DEMO_NO);
            verify(mockPreventionDao).findWithExtensions(TEST_PREVENTION_ID);
        }

        @Test
        @DisplayName("should return null when prevention not found")
        void shouldReturnNull_whenPreventionNotFound() {
            // Given
            when(mockPreventionDao.findWithExtensions(999)).thenReturn(null);

            // When
            Prevention result = preventionManager.getPrevention(mockLoggedInInfo, 999);

            // Then
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("should delegate to DAO find method with correct ID")
        void shouldDelegateToDao_whenCalled() {
            // Given
            Integer id = 42;
            when(mockPreventionDao.findWithExtensions(id)).thenReturn(null);

            // When
            preventionManager.getPrevention(mockLoggedInInfo, id);

            // Then
            verify(mockPreventionDao).findWithExtensions(id);
        }
    }

    /**
     * Tests for {@link PreventionManagerImpl#getPreventionsByDemographicNo(io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer)}.
     * This method includes a mandatory security privilege check.
     */
    @Nested
    @DisplayName("getPreventionsByDemographicNo")
    @Tag("read")
    class GetPreventionsByDemographicNo {

        @Test
        @DisplayName("should return preventions when authorized")
        void shouldReturnPreventions_whenAuthorized() {
            // Given
            List<Prevention> expected = List.of(
                createTestPreventionWithId(1),
                createTestPreventionWithId(2)
            );
            when(mockPreventionDao.findUniqueByDemographicId(TEST_DEMO_NO)).thenReturn(expected);

            // When
            List<Prevention> results = preventionManager.getPreventionsByDemographicNo(
                mockLoggedInInfo, TEST_DEMO_NO);

            // Then
            assertThat(results).hasSize(2);
            verify(mockPreventionDao).findUniqueByDemographicId(TEST_DEMO_NO);
        }

        @Test
        @DisplayName("should throw RuntimeException when security check fails")
        void shouldThrowException_whenSecurityCheckFails() {
            // Given - must deny BOTH String and int overloads of hasPrivilege
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_prevention"), anyString(), any()))
                .thenReturn(false);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_prevention"), anyString(), anyInt()))
                .thenReturn(false);

            // When / Then
            assertThatThrownBy(() ->
                preventionManager.getPreventionsByDemographicNo(mockLoggedInInfo, TEST_DEMO_NO)
            ).isInstanceOf(RuntimeException.class)
             .hasMessageContaining("missing required sec object");
        }

        @Test
        @DisplayName("should not call DAO when security check fails")
        void shouldNotCallDao_whenSecurityCheckFails() {
            // Given - must deny BOTH String and int overloads of hasPrivilege
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_prevention"), anyString(), any()))
                .thenReturn(false);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_prevention"), anyString(), anyInt()))
                .thenReturn(false);

            // When
            try {
                preventionManager.getPreventionsByDemographicNo(mockLoggedInInfo, TEST_DEMO_NO);
            } catch (RuntimeException _) {
                // expected
            }

            // Then
            verify(mockPreventionDao, never()).findUniqueByDemographicId(any());
        }

        @Test
        @DisplayName("should return empty list when no preventions exist")
        void shouldReturnEmptyList_whenNoPreventionsExist() {
            // Given
            when(mockPreventionDao.findUniqueByDemographicId(TEST_DEMO_NO))
                .thenReturn(Collections.emptyList());

            // When
            List<Prevention> results = preventionManager.getPreventionsByDemographicNo(
                mockLoggedInInfo, TEST_DEMO_NO);

            // Then
            assertThat(results).isEmpty();
        }
    }

    /**
     * Tests for {@link PreventionManagerImpl#getPreventionExtByPrevention(io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer)}.
     */
    @Nested
    @DisplayName("getPreventionExtByPrevention")
    @Tag("read")
    class GetPreventionExtByPrevention {

        @Test
        @DisplayName("should return extensions when prevention ID is valid")
        void shouldReturnExtensions_whenPreventionIdValid() {
            // Given
            List<PreventionExt> expected = List.of(
                createTestPreventionExt(TEST_PREVENTION_ID, "lot", "ABC123"),
                createTestPreventionExt(TEST_PREVENTION_ID, "route", "IM")
            );
            when(mockPreventionExtDao.findByPreventionId(TEST_PREVENTION_ID)).thenReturn(expected);

            // When
            List<PreventionExt> results = preventionManager.getPreventionExtByPrevention(
                mockLoggedInInfo, TEST_PREVENTION_ID);

            // Then
            assertThat(results).hasSize(2);
            verify(mockPreventionExtDao).findByPreventionId(TEST_PREVENTION_ID);
        }

        @Test
        @DisplayName("should return empty list when no extensions exist")
        void shouldReturnEmptyList_whenNoExtensionsExist() {
            // Given
            when(mockPreventionExtDao.findByPreventionId(TEST_PREVENTION_ID))
                .thenReturn(Collections.emptyList());

            // When
            List<PreventionExt> results = preventionManager.getPreventionExtByPrevention(
                mockLoggedInInfo, TEST_PREVENTION_ID);

            // Then
            assertThat(results).isEmpty();
        }
    }

    /**
     * Tests for {@link PreventionManagerImpl#addPreventionWithExts(Prevention, HashMap)}.
     */
    @Nested
    @DisplayName("addPreventionWithExts")
    @Tag("create")
    class AddPreventionWithExts {

        @Test
        @DisplayName("should persist prevention and all extensions")
        void shouldPersistPreventionAndExtensions_whenExtsProvided() {
            // Given
            Prevention prevention = createTestPreventionWithId(TEST_PREVENTION_ID);
            HashMap<String, String> exts = new HashMap<>();
            exts.put("lot", "ABC123");
            exts.put("route", "IM");

            // When
            preventionManager.addPreventionWithExts(prevention, exts);

            // Then
            verify(mockPreventionDao).persist(prevention);
            verify(mockPreventionExtDao, times(2)).persist(any(PreventionExt.class));
        }

        @Test
        @DisplayName("should persist prevention only when extensions are null")
        void shouldPersistPreventionOnly_whenExtsNull() {
            // Given
            Prevention prevention = createTestPrevention();

            // When
            preventionManager.addPreventionWithExts(prevention, null);

            // Then
            verify(mockPreventionDao).persist(prevention);
            verify(mockPreventionExtDao, never()).persist(any());
        }

        @Test
        @DisplayName("should not persist anything when prevention is null")
        void shouldNotPersist_whenPreventionNull() {
            // When
            preventionManager.addPreventionWithExts(null, new HashMap<>());

            // Then
            verify(mockPreventionDao, never()).persist(any());
            verify(mockPreventionExtDao, never()).persist(any());
        }

        @Test
        @DisplayName("should skip extensions with empty keys or values")
        void shouldSkipExtensions_whenKeysOrValuesEmpty() {
            // Given
            Prevention prevention = createTestPreventionWithId(TEST_PREVENTION_ID);
            HashMap<String, String> exts = new HashMap<>();
            exts.put("lot", "ABC123");
            exts.put("", "shouldSkip");
            exts.put("emptyVal", "");

            // When
            preventionManager.addPreventionWithExts(prevention, exts);

            // Then
            verify(mockPreventionDao).persist(prevention);
            // Only "lot" -> "ABC123" should be persisted; empty key and empty value are skipped
            verify(mockPreventionExtDao, times(1)).persist(any(PreventionExt.class));
        }

        @Test
        @DisplayName("should persist prevention with empty extensions map")
        void shouldPersistPrevention_whenExtsMapEmpty() {
            // Given
            Prevention prevention = createTestPrevention();
            HashMap<String, String> exts = new HashMap<>();

            // When
            preventionManager.addPreventionWithExts(prevention, exts);

            // Then
            verify(mockPreventionDao).persist(prevention);
            verify(mockPreventionExtDao, never()).persist(any());
        }
    }

    /**
     * Tests for hide prevention item methods:
     * {@link PreventionManagerImpl#isHidePrevItemExist()},
     * {@link PreventionManagerImpl#hideItem(String)},
     * {@link PreventionManagerImpl#getCustomPreventionItems()},
     * {@link PreventionManagerImpl#getHiddenItems()},
     * {@link PreventionManagerImpl#addCustomPreventionItems(String)}.
     */
    @Nested
    @DisplayName("Hide Prevention Items")
    @Tag("read")
    @Tag("update")
    class HidePreventionItems {

        @Test
        @DisplayName("should return true when hidden items property exists")
        void shouldReturnTrue_whenHiddenItemsExist() {
            // Given
            Property prop = new Property();
            prop.setName("hide_prevention_item");
            prop.setValue("Flu,Td");
            when(mockPropertyDao.findByName("hide_prevention_item"))
                .thenReturn(List.of(prop));

            // When
            boolean result = preventionManager.isHidePrevItemExist();

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should return false when no hidden items property exists")
        void shouldReturnFalse_whenNoHiddenItemsExist() {
            // Given
            when(mockPropertyDao.findByName("hide_prevention_item"))
                .thenReturn(Collections.emptyList());

            // When
            boolean result = preventionManager.isHidePrevItemExist();

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should return true when item is in hidden list")
        void shouldReturnTrue_whenItemIsHidden() {
            // Given
            Property prop = new Property();
            prop.setName("hide_prevention_item");
            prop.setValue("Flu, Td, HPV");
            when(mockPropertyDao.checkByName("hide_prevention_item")).thenReturn(prop);

            // When
            boolean result = preventionManager.hideItem("Td");

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should return false when item is not in hidden list")
        void shouldReturnFalse_whenItemNotHidden() {
            // Given
            Property prop = new Property();
            prop.setName("hide_prevention_item");
            prop.setValue("Flu, Td, HPV");
            when(mockPropertyDao.checkByName("hide_prevention_item")).thenReturn(prop);

            // When
            boolean result = preventionManager.hideItem("MMR");

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should return false when no hide property exists for hideItem")
        void shouldReturnFalse_whenNoPropertyExistsForHideItem() {
            // Given
            when(mockPropertyDao.checkByName("hide_prevention_item")).thenReturn(null);

            // When
            boolean result = preventionManager.hideItem("Flu");

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should return items from property via SpringUtils for getCustomPreventionItems")
        void shouldReturnItems_whenPropertyExists() {
            // Given - getCustomPreventionItems uses SpringUtils.getBean(PropertyDao.class)
            Property prop = new Property();
            prop.setName("hide_prevention_item");
            prop.setValue("Flu,Td");
            when(mockPropertyDao.checkByName("hide_prevention_item")).thenReturn(prop);

            // When
            String result = preventionManager.getCustomPreventionItems();

            // Then
            assertThat(result).isEqualTo("Flu,Td");
        }

        @Test
        @DisplayName("should return empty string when no custom items property exists")
        void shouldReturnEmptyString_whenNoCustomItemsExist() {
            // Given
            when(mockPropertyDao.checkByName("hide_prevention_item")).thenReturn(null);

            // When
            String result = preventionManager.getCustomPreventionItems();

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should split the hidden items as hideItem does, at commas with the white space around them dropped")
        void shouldSplitHiddenItems_asHideItemSplitsThem() {
            // The values String.split("\\s*,\\s*") gives for each, without the empty entries.
            assertThat(hiddenItems("Flu,HPV")).containsExactlyInAnyOrder("Flu", "HPV");
            assertThat(hiddenItems("Flu , \tPAP\r\n, \u000B\fHepB\r , , Td"))
                    .containsExactlyInAnyOrder("Flu", "PAP", "HepB", "Td");
            // Spaces inside a name stay, and so do those before the first name and after the last.
            assertThat(hiddenItems(" Flu shot , HPV-9 ")).containsExactlyInAnyOrder(" Flu shot", "HPV-9 ");
            assertThat(hiddenItems("Flu, ,,HPV,")).containsExactlyInAnyOrder("Flu", "HPV");
            // A non-breaking space is not \s, so it is part of the name.
            assertThat(hiddenItems("Flu\u00A0, HPV")).containsExactlyInAnyOrder("Flu\u00A0", "HPV");
        }

        @Test
        @DisplayName("should hide nothing when the clinic has not set the hidden items")
        void shouldHideNothing_whenTheSettingIsMissingOrEmpty() {
            assertThat(hiddenItems("")).isEmpty();
            when(mockPropertyDao.checkByName("hide_prevention_item")).thenReturn(null);
            assertThat(preventionManager.getHiddenItems()).isEmpty();
        }

        private Set<String> hiddenItems(String setting) {
            Property prop = mock(Property.class);   // its setter would trim the value
            when(prop.getValue()).thenReturn(setting);
            when(mockPropertyDao.checkByName("hide_prevention_item")).thenReturn(prop);
            return preventionManager.getHiddenItems();
        }

        @Test
        @DisplayName("should update existing property when adding custom items")
        void shouldUpdateExistingProperty_whenAddingCustomItems() {
            // Given
            Property existingProp = new Property();
            existingProp.setName("hide_prevention_item");
            existingProp.setValue("Flu");
            when(mockPropertyDao.checkByName("hide_prevention_item"))
                .thenReturn(existingProp);

            // When
            preventionManager.addCustomPreventionItems("Flu,Td,HPV");

            // Then
            verify(mockPropertyDao).merge(existingProp);
            verify(mockPropertyDao, never()).persist(any());
            assertThat(existingProp.getValue()).isEqualTo("Flu,Td,HPV");
        }

        @Test
        @DisplayName("should create the property when the row it was read from is gone")
        void shouldCreateTheProperty_whenTheRowIsGoneBeforeTheSave() {
            // Given: a listing still sees the setting, but the single read used for the save finds
            // no row (another session removed it in between). The save must not fail on it.
            Property listed = new Property();
            listed.setName("hide_prevention_item");
            when(mockPropertyDao.findByName("hide_prevention_item")).thenReturn(List.of(listed));
            when(mockPropertyDao.checkByName("hide_prevention_item")).thenReturn(null);

            // When
            preventionManager.addCustomPreventionItems("Flu");

            // Then
            verify(mockPropertyDao, never()).merge(any());
            verify(mockPropertyDao).persist(argThat(prop ->
                prop instanceof Property
                && "hide_prevention_item".equals(((Property) prop).getName())
                && "Flu".equals(((Property) prop).getValue())));
        }

        @Test
        @DisplayName("should create new property when no existing property for custom items")
        void shouldCreateNewProperty_whenNoExistingProperty() {
            // Given
            when(mockPropertyDao.findByName("hide_prevention_item"))
                .thenReturn(Collections.emptyList());

            // When
            preventionManager.addCustomPreventionItems("Flu,Td");

            // Then
            verify(mockPropertyDao).persist(argThat(prop ->
                prop instanceof Property
                && "hide_prevention_item".equals(((Property) prop).getName())
                && "Flu,Td".equals(((Property) prop).getValue())
            ));
        }
    }

    /**
     * Tests for prevention stop-sign logic:
     * {@link PreventionManagerImpl#isDisabled()},
     * {@link PreventionManagerImpl#isCreated()},
     * {@link PreventionManagerImpl#getPreventionStopSigns()},
     * {@link PreventionManagerImpl#isPrevDisabled(String)}.
     */
    @Nested
    @DisplayName("Prevention Stop Signs")
    @Tag("read")
    class PreventionStopSigns {

        @Test
        @DisplayName("should report disabled when master stop sign is set")
        void shouldReturnDisabled_whenMasterIsSet() {
            // Given
            Property masterProp = new Property();
            masterProp.setName("hide_prevention_stop_signs");
            masterProp.setValue("master");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(masterProp));

            // When
            boolean result = preventionManager.isDisabled();

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should report not disabled when false stop sign is set")
        void shouldReturnNotDisabled_whenFalseIsSet() {
            // Given
            Property falseProp = new Property();
            falseProp.setName("hide_prevention_stop_signs");
            falseProp.setValue("false");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(falseProp));

            // When
            boolean result = preventionManager.isDisabled();

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should enable notifications when no stop sign properties exist")
        void shouldReturnEnabled_whenNoPropertiesExist() {
            // Given - no properties in database
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(Collections.emptyList());

            // When
            boolean result = preventionManager.isDisabled();

            // Then
            assertThat(result).isFalse();
            assertThat(preventionManager.checkNames("[Flu=FAKE overdue warning]"))
                    .isEqualTo("[FAKE overdue warning]");
        }

        @Test
        @DisplayName("should report not disabled when specific items are set")
        void shouldReturnNotDisabled_whenSpecificItemsExist() {
            // Given
            Property itemsProp = new Property();
            itemsProp.setName("hide_prevention_stop_signs");
            itemsProp.setValue("[Flu][Td]");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(itemsProp));

            // When
            boolean result = preventionManager.isDisabled();

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should parse specific disabled prevention names from bracket format")
        void shouldParsePreventionNames_whenBracketFormatUsed() {
            // Given
            Property itemsProp = new Property();
            itemsProp.setName("hide_prevention_stop_signs");
            itemsProp.setValue("[Flu][Td][HPV]");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(itemsProp));

            // When
            Set<String> stopSigns = preventionManager.getPreventionStopSigns();

            // Then
            assertThat(stopSigns).containsExactlyInAnyOrder("Flu", "Td", "HPV");
        }

        @Test
        @DisplayName("should return true when specific prevention is disabled")
        void shouldReturnTrue_whenSpecificPreventionIsDisabled() {
            // Given
            Property itemsProp = new Property();
            itemsProp.setName("hide_prevention_stop_signs");
            itemsProp.setValue("[Flu][Td]");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(itemsProp));

            // When
            boolean result = preventionManager.isPrevDisabled("Flu");

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should return false when specific prevention is not disabled")
        void shouldReturnFalse_whenSpecificPreventionIsNotDisabled() {
            // Given
            Property itemsProp = new Property();
            itemsProp.setName("hide_prevention_stop_signs");
            itemsProp.setValue("[Flu][Td]");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(itemsProp));

            // When
            boolean result = preventionManager.isPrevDisabled("MMR");

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should report created when stop sign properties exist")
        void shouldReturnTrue_whenStopSignPropertiesExist() {
            // Given
            Property prop = new Property();
            prop.setName("hide_prevention_stop_signs");
            prop.setValue("false");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(prop));

            // When
            boolean result = preventionManager.isCreated();

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should report not created when no stop sign properties exist")
        void shouldReturnFalse_whenNoStopSignPropertiesExist() {
            // Given
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(Collections.emptyList());

            // When
            boolean result = preventionManager.isCreated();

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should answer from the full stop-sign setting while another day sheet is still reading it (#6894)")
        void shouldAnswerFromFullStopSigns_whileAnotherRequestIsStillReadingThem() throws Exception {
            // Given: the first read of the setting stalls inside the database call
            Property itemsProp = new Property();
            itemsProp.setName("hide_prevention_stop_signs");
            itemsProp.setValue("[Flu][Td]");
            CountDownLatch firstReadStarted = new CountDownLatch(1);
            CountDownLatch releaseFirstRead = new CountDownLatch(1);
            AtomicInteger reads = new AtomicInteger();
            when(mockPropertyDao.findByName("hide_prevention_stop_signs")).thenAnswer(invocation -> {
                if (reads.incrementAndGet() == 1) {
                    firstReadStarted.countDown();
                    releaseFirstRead.await(10, TimeUnit.SECONDS);
                }
                return List.of(itemsProp);
            });
            ExecutorService requests = Executors.newFixedThreadPool(2);
            try {
                Future<Boolean> stalledRead = requests.submit(() -> preventionManager.isPrevDisabled("Flu"));
                assertThat(firstReadStarted.await(10, TimeUnit.SECONDS)).isTrue();

                // When: a second request asks while the first is still reading
                Future<Boolean> askedMeanwhile = requests.submit(() -> preventionManager.isPrevDisabled("Flu"));
                releaseFirstRead.countDown();

                // Then: both see Flu's stop sign as hidden
                assertThat(askedMeanwhile.get(10, TimeUnit.SECONDS)).isTrue();
                assertThat(stalledRead.get(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                releaseFirstRead.countDown();
                requests.shutdownNow();
            }
        }

        @Test
        @DisplayName("should publish the setting read last when two day sheets read it at once (#6894)")
        void shouldPublishTheSettingReadLast_whenTwoReadsOverlap() throws Exception {
            // Given: the first read stalls inside the database call with the setting as it was
            Property before = new Property();
            before.setName("hide_prevention_stop_signs");
            before.setValue("[Flu]");
            Property after = new Property();
            after.setName("hide_prevention_stop_signs");
            after.setValue("[Td]");
            CountDownLatch firstReadStarted = new CountDownLatch(1);
            CountDownLatch releaseFirstRead = new CountDownLatch(1);
            AtomicInteger reads = new AtomicInteger();
            when(mockPropertyDao.findByName("hide_prevention_stop_signs")).thenAnswer(invocation -> {
                if (reads.incrementAndGet() == 1) {
                    firstReadStarted.countDown();
                    releaseFirstRead.await(10, TimeUnit.SECONDS);
                    return List.of(before);
                }
                return List.of(after);
            });
            ExecutorService requests = Executors.newFixedThreadPool(2);
            try {
                Future<Boolean> firstRead = requests.submit(() -> preventionManager.isDisabled());
                assertThat(firstReadStarted.await(10, TimeUnit.SECONDS)).isTrue();

                // When: a second day sheet reads the setting meanwhile
                Future<Boolean> secondRead = requests.submit(() -> preventionManager.isDisabled());

                // Then: it does not query the database until the first read has published. Had it queried first
                // (before a settings change) and published last, the older setting would have stayed published.
                assertThatThrownBy(() -> secondRead.get(300, TimeUnit.MILLISECONDS))
                        .isInstanceOf(java.util.concurrent.TimeoutException.class);
                assertThat(reads).hasValue(1);

                releaseFirstRead.countDown();
                firstRead.get(10, TimeUnit.SECONDS);
                secondRead.get(10, TimeUnit.SECONDS);
                assertThat(reads).hasValue(2);
                assertThat(preventionManager.getPreventionStopSigns()).containsExactly("Td");
                assertThat(preventionManager.isPrevDisabled("Flu")).isFalse();
            } finally {
                releaseFirstRead.countDown();
                requests.shutdownNow();
            }
        }

        @Test
        @DisplayName("should reuse the set the day sheet refreshed and refuse changes to it (#6894)")
        void shouldReuseUnmodifiableSnapshot_afterDaySheetRefresh() {
            // Given
            Property itemsProp = new Property();
            itemsProp.setName("hide_prevention_stop_signs");
            itemsProp.setValue("[Flu]");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(itemsProp));

            // When
            boolean disabled = preventionManager.isDisabled();
            Set<String> stopSigns = preventionManager.getPreventionStopSigns();

            // Then
            assertThat(disabled).isFalse();
            assertThat(stopSigns).containsExactly("Flu");
            assertThatThrownBy(() -> stopSigns.add("Td")).isInstanceOf(UnsupportedOperationException.class);
            verify(mockPropertyDao, times(1)).findByName("hide_prevention_stop_signs");
        }
    }

    /**
     * Tests for {@link PreventionManagerImpl#setDisabledPreventions(List)} and
     * {@link PreventionManagerImpl#getDisabledPreventions()}.
     */
    @Nested
    @DisplayName("Set and Get Disabled Preventions")
    @Tag("read")
    @Tag("update")
    class DisabledPreventions {
        @Test
        void shouldRejectIncompleteSelections_beforeRemovingSavedRows() {
            assertThat(preventionManager.setDisabledPreventions(List.of())).isFalse();
            assertThat(preventionManager.setDisabledPreventions(List.of("Flu", " "))).isFalse();
            assertThat(preventionManager.setDisabledPreventions(List.of("master", "Flu"))).isFalse();
            assertThat(preventionManager.setDisabledPreventions(List.of("x".repeat(254)))).isFalse();
            verify(mockPropertyDao, never()).removeByName(any());
        }

        @Test
        void shouldRetainSnapshotUntilCommit_whenReplacingMultipleRows() {
            List<Property> rows = new ArrayList<>();
            Property master = new Property();
            master.setValue("master");
            rows.add(master);
            when(mockPropertyDao.findByName("hide_prevention_stop_signs")).thenReturn(rows);
            doAnswer(call -> { rows.clear(); return null; }).when(mockPropertyDao).removeByName("hide_prevention_stop_signs");
            doAnswer(call -> { rows.add(call.getArgument(0)); return null; }).when(mockPropertyDao).persist(any(Property.class));
            assertThat(preventionManager.getPreventionStopSigns()).containsExactly("master");
            List<String> selected = List.of("a".repeat(160), "b".repeat(140), "Flu");
            TransactionSynchronizationManager.initSynchronization();
            try {
                assertThat(preventionManager.setDisabledPreventions(selected)).isTrue();
                assertThat(rows).hasSize(2).allMatch(row -> row.getValue().length() <= 255);
                assertThat(preventionManager.getDisabledPreventions()).isEqualTo(selected);
                assertThat(preventionManager.getPreventionStopSigns()).containsExactly("master");
                TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());
                assertThat(preventionManager.getPreventionStopSigns()).containsExactlyInAnyOrderElementsOf(selected);
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
            assertThat(preventionManager.setDisabledPreventions(List.of("false"))).isTrue();
            assertThat(preventionManager.getPreventionStopSigns()).containsExactly("false");
        }

        @Test
        void shouldRetainSnapshot_whenPersistenceFails() {
            Property row = new Property();
            row.setValue("[Flu]");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs")).thenReturn(List.of(row));
            var existing = preventionManager.getPreventionStopSigns();
            doThrow(new IllegalStateException("synthetic")).when(mockPropertyDao).persist(any(Property.class));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> preventionManager.setDisabledPreventions(List.of("master")));
            assertThat(preventionManager.getPreventionStopSigns()).isSameAs(existing);
        }


        @Test
        @DisplayName("should return false when null list is provided")
        void shouldReturnFalse_whenListIsNull() {
            // When
            boolean result = preventionManager.setDisabledPreventions(null);

            // Then
            assertThat(result).isFalse();
            verify(mockPropertyDao, never()).persist(any());
        }

        @Test
        @DisplayName("should save master value when master is provided")
        void shouldSaveMasterValue_whenMasterProvided() {
            // When
            boolean result = preventionManager.setDisabledPreventions(List.of("master"));

            // Then
            assertThat(result).isTrue();
            verify(mockPropertyDao).removeByName("hide_prevention_stop_signs");
            verify(mockPropertyDao).persist(argThat(prop ->
                prop instanceof Property
                && "hide_prevention_stop_signs".equals(((Property) prop).getName())
                && "master".equals(((Property) prop).getValue())
            ));
        }

        @Test
        @DisplayName("should save false value when false is provided")
        void shouldSaveFalseValue_whenFalseProvided() {
            // When
            boolean result = preventionManager.setDisabledPreventions(List.of("false"));

            // Then
            assertThat(result).isTrue();
            verify(mockPropertyDao).removeByName("hide_prevention_stop_signs");
            verify(mockPropertyDao).persist(argThat(prop ->
                prop instanceof Property
                && "false".equals(((Property) prop).getValue())
            ));
        }

        @Test
        @DisplayName("should save prevention names in bracket format")
        void shouldSavePreventionNames_whenListProvided() {
            // When
            boolean result = preventionManager.setDisabledPreventions(
                List.of("Flu", "Td", "HPV"));

            // Then
            assertThat(result).isTrue();
            verify(mockPropertyDao).removeByName("hide_prevention_stop_signs");
            verify(mockPropertyDao).persist(argThat(prop ->
                prop instanceof Property
                && "[Flu][Td][HPV]".equals(((Property) prop).getValue())
            ));
        }

        @Test
        @DisplayName("should parse disabled preventions from bracket format")
        void shouldParseDisabledPreventions_whenBracketFormatStored() {
            // Given
            Property prop = new Property();
            prop.setName("hide_prevention_stop_signs");
            prop.setValue("[Flu][Td][HPV]");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(prop));

            // When
            List<String> result = preventionManager.getDisabledPreventions();

            // Then
            assertThat(result).containsExactly("Flu", "Td", "HPV");
        }
    }

    /**
     * Tests for {@link PreventionManagerImpl#checkNames(String)}.
     * This method filters out disabled prevention warning names from a bracketed string.
     */
    @Nested
    @DisplayName("checkNames")
    @Tag("read")
    class CheckNames {

        @Test
        @DisplayName("should filter out disabled preventions and keep enabled ones")
        void shouldFilterOutPreventions_whenDisabled() {
            // Given - "Flu" is disabled, "MMR" is not
            Property itemsProp = new Property();
            itemsProp.setName("hide_prevention_stop_signs");
            itemsProp.setValue("[Flu]");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(itemsProp));

            String input = "[Flu=Flu vaccine overdue][MMR=MMR vaccine overdue]";

            // When
            String result = preventionManager.checkNames(input);

            // Then
            assertThat(result).isEqualTo("[MMR vaccine overdue]");
        }

        @Test
        @DisplayName("should return empty string when all preventions are disabled")
        void shouldReturnEmptyString_whenAllDisabled() {
            // Given
            Property itemsProp = new Property();
            itemsProp.setName("hide_prevention_stop_signs");
            itemsProp.setValue("[Flu][Td]");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(itemsProp));

            String input = "[Flu=Flu vaccine overdue][Td=Td booster overdue]";

            // When
            String result = preventionManager.checkNames(input);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should return all items when none are disabled")
        void shouldReturnAllItems_whenNoneDisabled() {
            // Given - module enabled with no specific items disabled
            Property prop = new Property();
            prop.setName("hide_prevention_stop_signs");
            prop.setValue("false");
            when(mockPropertyDao.findByName("hide_prevention_stop_signs"))
                .thenReturn(List.of(prop));

            String input = "[Flu=Flu overdue][MMR=MMR overdue]";

            // When
            String result = preventionManager.checkNames(input);

            // Then
            assertThat(result).isEqualTo("[Flu overdue][MMR overdue]");
        }
    }

    /**
     * Tests for date-based query methods:
     * {@link PreventionManagerImpl#getUpdatedAfterDate},
     * {@link PreventionManagerImpl#getByDemographicIdUpdatedAfterDate},
     * {@link PreventionManagerImpl#getPreventionsByProgramProviderDemographicDate}.
     */
    @Nested
    @DisplayName("Date-Based Queries")
    @Tag("read")
    @Tag("query")
    class DateBasedQueries {

        @Test
        @DisplayName("should return preventions updated after specified date")
        void shouldReturnPreventions_whenUpdatedAfterDate() {
            // Given
            Date cutoffDate = new Date();
            List<Prevention> expected = List.of(createTestPrevention());
            when(mockPreventionDao.findByUpdateDate(cutoffDate, 10)).thenReturn(expected);

            // When
            List<Prevention> results = preventionManager.getUpdatedAfterDate(
                mockLoggedInInfo, cutoffDate, 10);

            // Then
            assertThat(results).hasSize(1);
            verify(mockPreventionDao).findByUpdateDate(cutoffDate, 10);
        }

        @Test
        @DisplayName("should return preventions by demographic and date")
        void shouldReturnPreventions_whenFilteredByDemographicAndDate() {
            // Given
            Date cutoffDate = new Date();
            List<Prevention> expected = List.of(createTestPrevention());
            when(mockPreventionDao.findByDemographicIdAfterDatetimeExclusive(TEST_DEMO_NO, cutoffDate))
                .thenReturn(expected);

            // When
            List<Prevention> results = preventionManager.getByDemographicIdUpdatedAfterDate(
                mockLoggedInInfo, TEST_DEMO_NO, cutoffDate);

            // Then
            assertThat(results).hasSize(1);
            verify(mockPreventionDao).findByDemographicIdAfterDatetimeExclusive(TEST_DEMO_NO, cutoffDate);
        }

        @Test
        @DisplayName("should return preventions by program provider demographic and date")
        void shouldReturnPreventions_whenFilteredByProgramProviderDemographicDate() {
            // Given
            Calendar cal = Calendar.getInstance();
            List<Prevention> expected = List.of(createTestPrevention());
            when(mockPreventionDao.findByProviderDemographicLastUpdateDate(
                eq(TEST_PROVIDER), eq(TEST_DEMO_NO), any(Date.class), eq(50)))
                .thenReturn(expected);

            // When
            List<Prevention> results = preventionManager.getPreventionsByProgramProviderDemographicDate(
                mockLoggedInInfo, 1, TEST_PROVIDER, TEST_DEMO_NO, cal, 50);

            // Then
            assertThat(results).hasSize(1);
            verify(mockPreventionDao).findByProviderDemographicLastUpdateDate(
                eq(TEST_PROVIDER), eq(TEST_DEMO_NO), any(Date.class), eq(50));
        }
    }

    /**
     * Tests for {@link PreventionManagerImpl#getImmunizationsByDemographic(io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer)}.
     * This method delegates to getPreventionsByDemographicNo and filters for immunizations.
     */
    @Nested
    @DisplayName("getImmunizationsByDemographic")
    @Tag("read")
    class GetImmunizationsByDemographic {

        @Test
        @DisplayName("should return empty list when no preventions exist for demographic")
        void shouldReturnEmptyImmunizations_whenNoPreventionsExist() {
            // Given
            when(mockPreventionDao.findUniqueByDemographicId(TEST_DEMO_NO))
                .thenReturn(Collections.emptyList());

            // When
            List<Prevention> results = preventionManager.getImmunizationsByDemographic(
                mockLoggedInInfo, TEST_DEMO_NO);

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("should enforce security check before retrieving immunizations")
        void shouldEnforceSecurityCheck_whenRetrievingImmunizations() {
            // Given - must deny BOTH String and int overloads of hasPrivilege
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_prevention"), anyString(), any()))
                .thenReturn(false);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_prevention"), anyString(), anyInt()))
                .thenReturn(false);

            // When / Then
            assertThatThrownBy(() ->
                preventionManager.getImmunizationsByDemographic(mockLoggedInInfo, TEST_DEMO_NO)
            ).isInstanceOf(RuntimeException.class)
             .hasMessageContaining("missing required sec object");
        }
    }

    @Test
    void shouldReloadAfterExpiryWhenAnotherNodeUpdatedSettings() {
        Property original = new Property();
        original.setValue("[Td]");
        Property changed = new Property();
        changed.setValue("[Flu]");
        when(mockPropertyDao.findByName("hide_prevention_stop_signs")).thenReturn(List.of(original)).thenReturn(List.of(changed));
        assertThat(preventionManager.getPreventionStopSigns()).containsExactly("Td");
        org.springframework.test.util.ReflectionTestUtils.setField(preventionManager, "publishedAt",
                System.nanoTime() - java.util.concurrent.TimeUnit.MINUTES.toNanos(1));
        assertThat(preventionManager.getPreventionStopSigns()).containsExactly("Flu");
    }

    @Test
    void shouldNotPublishPendingStopSigns_whenTheWritingTransactionRollsBack() {
        String key = "hide_prevention_stop_signs";
        Property original = new Property();
        original.setValue("[Td]");
        Property pending = new Property();
        pending.setValue("master");
        when(mockPropertyDao.findByName(key)).thenReturn(List.of(original), List.of(pending));
        assertThat(preventionManager.getPreventionStopSigns()).containsExactly("Td");
        org.springframework.test.util.ReflectionTestUtils.setField(preventionManager, "publishedAt",
                System.nanoTime() - java.util.concurrent.TimeUnit.MINUTES.toNanos(1));
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThat(preventionManager.setDisabledPreventions(List.of("master"))).isTrue();
            assertThat(preventionManager.getPreventionStopSigns()).containsExactly("master");
            assertThat(preventionManager.isDisabled()).isTrue();
            TransactionSynchronizationManager.getSynchronizations().forEach(sync ->
                    sync.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK));
        } finally {
            TransactionSynchronizationManager.clear();
        }
        when(mockPropertyDao.findByName(key)).thenReturn(List.of(original));
        assertThat(preventionManager.getPreventionStopSigns()).containsExactly("Td");
    }

    @Test
    void shouldLockBeforeCheckingAnEmptyRevision_whenTwoEditorsSubmitTheirFirstSave() {
        String key = "hide_prevention_stop_signs";
        String revision = PreventionManager.selectionRevision(List.of());
        Property saved = new Property();
        saved.setValue("[Flu]");
        when(mockPropertyDao.findByNameForUpdate(key)).thenReturn(List.of(), List.of(saved));
        assertThat(preventionManager.updateDisabledPreventions(List.of("Flu"), revision)).isTrue();
        assertThat(preventionManager.updateDisabledPreventions(List.of("Td"), revision)).isFalse();
        var calls = inOrder(coordination, mockPropertyDao);
        for (int attempt = 0; attempt < 2; attempt++) {
            calls.verify(coordination).lockRoutingReport(ProviderLabRoutingDao.PROVIDER_LINKING_RULES_LOCK + 1);
            calls.verify(mockPropertyDao).findByNameForUpdate(key);
        }
        verify(mockPropertyDao, times(1)).removeByName(key);
        verify(mockPropertyDao, times(1)).persist(any(Property.class));
    }

    @Test
    void shouldRefuseStaleSelectionBeforeDeletingLockedRows() {
        Property changed = new Property();
        changed.setValue("[Flu]");
        String key = "hide_prevention_stop_signs";
        when(mockPropertyDao.findByNameForUpdate(key)).thenReturn(List.of(changed));
        assertThat(preventionManager.updateDisabledPreventions(List.of("master"),
                PreventionManager.selectionRevision(List.of("Td")))).isFalse();
        verify(mockPropertyDao, never()).removeByName(key);
        assertThat(preventionManager.updateDisabledPreventions(List.of("master"),
                PreventionManager.selectionRevision(List.of("Flu")))).isTrue();
        verify(mockPropertyDao).removeByName(key);
    }

    @Test
    void shouldPublishOneSnapshotAndReturnIndependentLists_whenTypesAreReadConcurrently() throws Exception {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var manager = new PreventionManagerImpl(
                mockPreventionDao,
                mockPreventionExtDao,
                mockPropertyDao,
                coordination,
                mockPreventionDS,
                mockSecurityInfoManager) {
            @Override
            List<java.util.HashMap<String, String>> configuredPreventionTypes() {
                calls.incrementAndGet();
                return List.of(new java.util.HashMap<>(java.util.Map.of("name", " Td ")),
                        new java.util.HashMap<>(java.util.Map.of("name", "Flu")));
            }
        };
        var ready = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var results = new java.util.ArrayList<java.util.concurrent.Future<List<String>>>();
            for (int i = 0; i < 12; i++) {
                results.add(pool.submit(() -> {
                    ready.await();
                    return manager.getPreventionTypeList();
                }));
            }
            ready.countDown();
            for (var result : results) {
                var copy = result.get(5, java.util.concurrent.TimeUnit.SECONDS);
                assertThat(copy).containsExactly("Td", "Flu");
                copy.clear();
            }
        }
        assertThat(manager.getPreventionTypeList()).containsExactly("Td", "Flu");
        assertThat(calls.get()).isEqualTo(1);
    }

    /** A schedule reads many patients at once, after checking and loading them itself. */
    @Test
    @DisplayName("should build warnings from a loaded patient without checking or reading the patient again")
    void shouldBuildWarnings_fromLoadedPatient() throws Exception {
        DemographicManager demographicManager = mock(DemographicManager.class);
        registerMock(DemographicManager.class, demographicManager);
        when(mockPreventionDao.findActiveByDemoId(TEST_DEMO_NO)).thenReturn(List.of());
        doAnswer(call -> {
            var prevention = call.<io.github.carlos_emr.carlos.prevention.Prevention>getArgument(0);
            prevention.addWarning("Flu", "FAKE flu is overdue");
            return prevention;
        }).when(mockPreventionDS).getMessages(any());
        Demographic patient = new Demographic();
        patient.setDemographicNo(TEST_DEMO_NO);
        patient.setSex("F");

        assertThat(preventionManager.getWarnings(patient)).isEqualTo("[Flu=FAKE flu is overdue]\n");

        verify(mockPreventionDao).findActiveByDemoId(TEST_DEMO_NO);
        verifyNoInteractions(demographicManager);
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), any());
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), anyInt());
    }

    /** The legacy day sheet passes a number only, so the patient is read through the checked manager. */
    @Test
    @DisplayName("should read the patient through the access-checked manager when only a number is given")
    void shouldBuildWarnings_fromPatientNumber() throws Exception {
        DemographicManager demographicManager = mock(DemographicManager.class);
        registerMock(DemographicManager.class, demographicManager);
        Demographic patient = new Demographic();
        patient.setDemographicNo(TEST_DEMO_NO);
        patient.setSex("F");
        when(demographicManager.getDemographic(mockLoggedInInfo, TEST_DEMO_NO)).thenReturn(patient);
        when(mockPreventionDao.findActiveByDemoId(TEST_DEMO_NO)).thenReturn(List.of());
        doAnswer(call -> {
            var prevention = call.<io.github.carlos_emr.carlos.prevention.Prevention>getArgument(0);
            assertThat(prevention.getSex()).isEqualTo("F");
            prevention.addWarning("Flu", "FAKE flu is overdue");
            return prevention;
        }).when(mockPreventionDS).getMessages(any());

        assertThat(preventionManager.getWarnings(mockLoggedInInfo, String.valueOf(TEST_DEMO_NO)))
                .isEqualTo("[Flu=FAKE flu is overdue]\n");

        verify(demographicManager).getDemographic(mockLoggedInInfo, TEST_DEMO_NO);
    }

    @Test
    @DisplayName("should pass on a rule failure for a loaded patient, and show a warning for the lookup by number")
    void shouldReportRuleFailure_forEitherPatientLookup() throws Exception {
        DemographicManager demographicManager = mock(DemographicManager.class);
        registerMock(DemographicManager.class, demographicManager);
        Demographic patient = new Demographic();
        patient.setDemographicNo(TEST_DEMO_NO);
        when(demographicManager.getDemographic(mockLoggedInInfo, TEST_DEMO_NO)).thenReturn(patient);
        when(mockPreventionDao.findActiveByDemoId(TEST_DEMO_NO)).thenReturn(List.of());
        Exception checked = new Exception("FAKE rule failure");
        IllegalArgumentException unchecked = new IllegalArgumentException("FAKE rule failure");
        when(mockPreventionDS.getMessages(any())).thenThrow(checked, unchecked, checked);

        assertThatThrownBy(() -> preventionManager.getWarnings(patient)).isInstanceOf(IllegalStateException.class)
                .hasCause(checked);
        assertThatThrownBy(() -> preventionManager.getWarnings(patient)).isSameAs(unchecked);
        assertThat(preventionManager.getWarnings(mockLoggedInInfo, String.valueOf(TEST_DEMO_NO))).contains("Prevention warnings are unavailable");
    }

    @Test
    @DisplayName("should pass on a refused patient read instead of answering no warnings")
    void shouldThrow_whenPatientNumberRefused() {
        DemographicManager demographicManager = mock(DemographicManager.class);
        registerMock(DemographicManager.class, demographicManager);
        when(demographicManager.getDemographic(mockLoggedInInfo, TEST_DEMO_NO))
                .thenThrow(new SecurityException("missing required sec object (_demographic)"));

        assertThatThrownBy(() -> preventionManager.getWarnings(mockLoggedInInfo, String.valueOf(TEST_DEMO_NO)))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockPreventionDS);
    }
}
