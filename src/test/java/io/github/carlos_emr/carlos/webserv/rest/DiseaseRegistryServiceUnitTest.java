/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DiagnosisTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DxQuickList;
import io.github.carlos_emr.carlos.webserv.rest.to.model.IssueTo1;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DiseaseRegistryService} privilege enforcement.
 *
 * <p>Verifies that every endpoint enforces the {@code _newCasemgmt.DxRegistry}
 * security object before reading or writing disease-registry data.</p>
 *
 * <p>The two demographic-scoped endpoints are additionally checked <em>per patient</em>
 * (issue #2280): the privilege call must carry the requested {@code demographicNo}, not
 * {@code null}, so a patient-specific restriction can deny a caller who holds the module
 * privilege generally. A missing {@code demographicNo} must be rejected as a 400 before
 * the unboxing privilege call rather than surfacing as a 500.</p>
 *
 * @see DiseaseRegistryService
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("DiseaseRegistryService Unit Tests")
@Tag("unit")
@Tag("fast")
class DiseaseRegistryServiceUnitTest extends CarlosUnitTestBase {

    private static final String DX_REGISTRY = "_newCasemgmt.DxRegistry";

    @Mock
    private QuickListDao mockQuickListDao;

    @Mock
    private DxresearchDAO mockDxresearchDao;

    @Mock
    private IssueDAO mockIssueDao;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    private DiseaseRegistryService service;

    @BeforeEach
    void setUp() throws Exception {
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("101");
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setIp("127.0.0.1");

        final LoggedInInfo capturedInfo = loggedInInfo;
        service = new DiseaseRegistryService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return capturedInfo;
            }
        };

        inject("quickListDao", mockQuickListDao);
        inject("dxresearchDao", mockDxresearchDao);
        inject("issueDao", mockIssueDao);
        inject("securityInfoManager", mockSecurityInfoManager);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);
    }

    private void inject(String fieldName, Object value) throws Exception {
        Field field = DiseaseRegistryService.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(service, value);
    }

    @Test
    @DisplayName("should return quick lists when caller has DxRegistry read privilege")
    @Tag("read")
    void shouldReturnQuickLists_whenCallerHasReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(DX_REGISTRY), eq("r"), any())).thenReturn(true);
        when(mockQuickListDao.findAll()).thenReturn(Collections.<QuickList>emptyList());

        List<?> result = service.getQuickLists();

        assertThat(result).isEmpty();
        verify(mockQuickListDao).findAll();
    }

    @Test
    @DisplayName("should describe a quick-list code stored under the older name ichppc as an ichppccode code (#4989)")
    @Tag("read")
    void shouldDescribeIchppcRowsAsIchppccode_whenListingQuickLists() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(DX_REGISTRY), eq("r"), any())).thenReturn(true);
        QuickList seeded = new QuickList();
        seeded.setQuickListName("List1");
        seeded.setDxResearchCode("Z901");
        seeded.setCodingSystem("ichppc");
        when(mockQuickListDao.findAll()).thenReturn(List.of(seeded));
        when(mockDxresearchDao.getDescription("ichppccode", "Z901")).thenReturn("FAKE seeded diagnosis");

        List<DxQuickList> result = service.getQuickLists();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getDxList()).singleElement().satisfies(dx -> {
            assertThat(dx.getCode()).isEqualTo("Z901");
            assertThat(dx.getCodingSystem()).isEqualTo("ichppccode");
            assertThat(dx.getDescription()).isEqualTo("FAKE seeded diagnosis");
        });
    }

    @Test
    @DisplayName("should deny quick lists when caller lacks DxRegistry read privilege")
    @Tag("read")
    void shouldDenyQuickLists_whenCallerLacksReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.getQuickLists())
            .isInstanceOf(SecurityException.class)
            .hasMessage("missing required sec object (_newCasemgmt.DxRegistry)");

        verify(mockQuickListDao, never()).findAll();
    }

    @Test
    @DisplayName("should return matching issue when caller has DxRegistry read privilege")
    @Tag("read")
    void shouldReturnMatchingIssue_whenCallerHasReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(DX_REGISTRY), eq("r"), any())).thenReturn(true);
        when(mockIssueDao.findIssueByTypeAndCode("icd9", "250")).thenReturn(mock(Issue.class));

        DiagnosisTo1 dx = new DiagnosisTo1();
        dx.setCodingSystem("icd9");
        dx.setCode("250");
        Response response = service.findLikeIssues(dx);

        assertThat(response.getStatus()).isEqualTo(Response.Status.OK.getStatusCode());
        verify(mockIssueDao).findIssueByTypeAndCode("icd9", "250");
    }

    @Test
    @DisplayName("should deny findLikeIssues when caller lacks DxRegistry read privilege")
    @Tag("read")
    void shouldDenyFindLikeIssues_whenCallerLacksReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.findLikeIssues(new DiagnosisTo1()))
            .isInstanceOf(SecurityException.class)
            .hasMessage("missing required sec object (_newCasemgmt.DxRegistry)");

        verify(mockIssueDao, never()).findIssueByTypeAndCode(anyString(), anyString());
    }

    @Test
    @DisplayName("should persist new entry when caller has DxRegistry write privilege")
    @Tag("create")
    void shouldPersistNewEntry_whenCallerHasWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(DX_REGISTRY), eq("w"), eq("123"))).thenReturn(true);
        when(mockDxresearchDao.activeEntryExists(123, "icd9", "250")).thenReturn(false);

        IssueTo1 issue = new IssueTo1();
        issue.setType("icd9");
        issue.setCode("250");
        Response response = service.addToDiseaseRegistry(123, issue);

        assertThat(response.getStatus()).isEqualTo(Response.Status.OK.getStatusCode());
        verify(mockDxresearchDao).persist(any(Dxresearch.class));
        verify(mockSecurityInfoManager).hasPrivilege(any(), eq(DX_REGISTRY), eq("w"), eq("123"));
    }

    @Test
    void shouldIdentifyThePersistedCodingSystem_withoutRecordingTheDiagnosisCode() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(DX_REGISTRY), eq("w"), any())).thenReturn(true);
        IssueTo1 issue = new IssueTo1();
        issue.setType("icd9");
        issue.setCode("PRIVATE_DIAGNOSIS_CODE");
        org.mockito.Mockito.doAnswer(call -> { ((Dxresearch) call.getArgument(0)).setDxresearchNo(81); return null; })
                .when(mockDxresearchDao).persist(any(Dxresearch.class));
        service.addToDiseaseRegistry(123, issue);
        var data = org.mockito.ArgumentCaptor.forClass(String.class);
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(any(LoggedInInfo.class),
                eq("Dxresearch.add"), eq("dxresearch"), eq("81"), eq("123"), data.capture()));
        assertThat(data.getValue()).contains("dxresearchId=81", "codingSystem=icd9").doesNotContain("PRIVATE_DIAGNOSIS_CODE");
    }

    @Test
    @DisplayName("should not persist duplicate entry when an active entry already exists")
    @Tag("create")
    void shouldNotPersistDuplicate_whenActiveEntryAlreadyExists() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(DX_REGISTRY), eq("w"), eq("123"))).thenReturn(true);
        when(mockDxresearchDao.activeEntryExists(123, "icd9", "250")).thenReturn(true);

        IssueTo1 issue = new IssueTo1();
        issue.setType("icd9");
        issue.setCode("250");
        Response response = service.addToDiseaseRegistry(123, issue);

        assertThat(response.getStatus()).isEqualTo(Response.Status.OK.getStatusCode());
        verify(mockDxresearchDao, never()).persist(any());
    }

    @Test
    @DisplayName("should deny add when caller lacks DxRegistry write privilege")
    @Tag("create")
    void shouldDenyAdd_whenCallerLacksWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.addToDiseaseRegistry(123, new IssueTo1()))
            .isInstanceOf(jakarta.ws.rs.ForbiddenException.class)
            .hasMessage("Patient module access denied");

        verify(mockDxresearchDao, never()).activeEntryExists(anyInt(), anyString(), anyString());
        verify(mockDxresearchDao, never()).persist(any());
    }

    @Test
    @DisplayName("should return disease registry when caller has DxRegistry read privilege")
    @Tag("read")
    void shouldReturnDiseaseRegistry_whenCallerHasReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(DX_REGISTRY), eq("r"), eq("123"))).thenReturn(true);
        when(mockDxresearchDao.getByDemographicNo(123)).thenReturn(Collections.<Dxresearch>emptyList());

        Response response = service.getDiseaseRegistry(123);

        assertThat(response.getStatus()).isEqualTo(Response.Status.OK.getStatusCode());
        verify(mockDxresearchDao).getByDemographicNo(123);
        verify(mockSecurityInfoManager).hasPrivilege(any(), eq(DX_REGISTRY), eq("r"), eq("123"));
    }

    @Test
    @DisplayName("should deny disease registry when caller lacks DxRegistry read privilege")
    @Tag("read")
    void shouldDenyDiseaseRegistry_whenCallerLacksReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.getDiseaseRegistry(123))
            .isInstanceOf(jakarta.ws.rs.ForbiddenException.class)
            .hasMessage("Patient module access denied");

        verify(mockDxresearchDao, never()).getByDemographicNo(anyInt());
    }

    @Test
    @DisplayName("should scope the add privilege check to the requested patient")
    @Tag("create")
    void shouldScopeAddPrivilegeCheck_toRequestedPatient() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(DX_REGISTRY), eq("w"), eq("123"))).thenReturn(false);

        IssueTo1 issue = new IssueTo1();
        issue.setType("icd9");
        issue.setCode("250");

        assertThatThrownBy(() -> service.addToDiseaseRegistry(123, issue))
            .isInstanceOf(jakarta.ws.rs.ForbiddenException.class)
            .hasMessage("Patient module access denied");

        // A module-wide (demographicNo == null) check would have let this through.
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), isNull());
        verify(mockDxresearchDao, never()).activeEntryExists(anyInt(), anyString(), anyString());
        verify(mockDxresearchDao, never()).persist(any());
    }

    @Test
    @DisplayName("should scope the disease registry read privilege check to the requested patient")
    @Tag("read")
    void shouldScopeDiseaseRegistryPrivilegeCheck_toRequestedPatient() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq(DX_REGISTRY), eq("r"), eq("123"))).thenReturn(false);

        assertThatThrownBy(() -> service.getDiseaseRegistry(123))
            .isInstanceOf(jakarta.ws.rs.ForbiddenException.class)
            .hasMessage("Patient module access denied");

        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), isNull());
        verify(mockDxresearchDao, never()).getByDemographicNo(anyInt());
    }

    @Test
    @DisplayName("should reject add when demographicNo is missing")
    @Tag("create")
    void shouldRejectAdd_whenDemographicNoMissing() {
        IssueTo1 issue = new IssueTo1();

        assertThatThrownBy(() -> service.addToDiseaseRegistry(null, issue))
            .isInstanceOf(BadRequestException.class);

        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), anyInt());
        verify(mockDxresearchDao, never()).persist(any());
    }

    @Test
    @DisplayName("should reject disease registry read when demographicNo is missing")
    @Tag("read")
    void shouldRejectDiseaseRegistry_whenDemographicNoMissing() {
        assertThatThrownBy(() -> service.getDiseaseRegistry(null))
            .isInstanceOf(BadRequestException.class);

        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), anyInt());
        verify(mockDxresearchDao, never()).getByDemographicNo(anyInt());
    }
}
